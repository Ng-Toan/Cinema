package com.ngtoan.cinema;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @ActiveProfiles("local")
class MoviesBrowserTests {
    @DynamicPropertySource static void isolated(DynamicPropertyRegistry r){SqlServerIntegrationSupport.isolatedDatabase(r);r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4245");}
    static final Path storage;static{try{storage=Files.createTempDirectory("cinema-movie-browser-");}catch(Exception e){throw new ExceptionInInitializerError(e);}}
    @DynamicPropertySource static void movieStorage(DynamicPropertyRegistry r){r.add("cinema.movies.storage-root",storage::toString);}
    @Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;@LocalServerPort int port;
    @Test void actualHttpAdminAccountsAndOptionalBrowser()throws Exception{
        String prefix="qa-"+UUID.randomUUID(),admin=prefix+"-admin@example.test",customer=prefix+"-customer@example.test", second=prefix+"-second@example.test";List<Long> ids=new ArrayList<>();Process process=null;String originalRoomStatus=jdbc.queryForObject("SELECT Status FROM dbo.Room WHERE Name=N'Phòng 07'",String.class);
        try{
            for(String email:List.of(admin,customer,second)){
                jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,?,'ACTIVE',?,1)",email.equals(admin)?"Admin QA":"Khách QA",email,email.toUpperCase(Locale.ROOT),email.equals(admin)?"ADMIN":"CUSTOMER",passwords.encode("Browser test 123"));ids.add(jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email));
            }
            if(!"true".equals(System.getenv("CINEMA_MOVIE_BROWSER"))){
                var client=java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).build();String origin="http://127.0.0.1:"+port;
                var response=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());String csrf=com.jayway.jsonpath.JsonPath.read(response.body(),"$.token");
                var login=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/login")).header("X-XSRF-TOKEN",csrf).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"email\":\""+admin+"\",\"password\":\"Browser test 123\"}")).build(),java.net.http.HttpResponse.BodyHandlers.ofString());assertThat(login.statusCode()).isEqualTo(200);String token=com.jayway.jsonpath.JsonPath.read(login.body(),"$.accessToken");
                var list=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/admin/accounts?keyword="+prefix)).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());assertThat(list.statusCode()).isEqualTo(200);assertThat(list.body()).contains(customer).doesNotContain("passwordHash");return;
            }

            var builder=new ProcessBuilder("node","scripts/movies-e2e.mjs").directory(Path.of("..","frontend").toAbsolutePath().normalize().toFile()).redirectErrorStream(true);
            builder.environment().put("CINEMA_E2E_BACKEND","http://127.0.0.1:"+port);builder.environment().put("CINEMA_E2E_ADMIN",admin);builder.environment().put("CINEMA_E2E_CUSTOMER",customer);
            if ("true".equals(System.getenv("CINEMA_SEAT_BROWSER"))) builder.environment().put("CINEMA_E2E_SECOND_CUSTOMER",second);

            process=builder.start();assertThat(process.waitFor(110,TimeUnit.SECONDS)).as("Admin browser completed").isTrue();
            String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(process.exitValue()).as("Browser status: %s",output).isZero();
            
        }finally{if(process!=null&&process.isAlive())process.destroy();for(long account:ids){
                jdbc.update("DELETE dbo.IdempotencyRequest WHERE AccountID=?",account);
                jdbc.update("UPDATE dbo.ShowtimeSeat SET Status='AVAILABLE',CurrentHoldBookingID=NULL,CurrentHoldGeneration=NULL,HoldExpiresAt=NULL,CurrentBookingSeatID=NULL WHERE CurrentHoldBookingID IN (SELECT BookingID FROM dbo.Booking WHERE AccountID=?) OR CurrentBookingSeatID IN (SELECT bs.BookingSeatID FROM dbo.BookingSeat bs JOIN dbo.Booking b ON b.BookingID=bs.BookingID WHERE b.AccountID=?)",account,account);
                jdbc.update("DELETE t FROM dbo.Ticket t JOIN dbo.BookingSeat bs ON bs.BookingSeatID=t.BookingSeatID JOIN dbo.Booking b ON b.BookingID=bs.BookingID WHERE b.AccountID=?",account);
                jdbc.update("UPDATE dbo.Booking SET ConfirmingPaymentAttemptID=NULL WHERE AccountID=?",account);
                jdbc.update("DELETE p FROM dbo.PaymentAttempt p JOIN dbo.Booking b ON b.BookingID=p.BookingID WHERE b.AccountID=?",account);
                jdbc.update("DELETE dbo.BookingSeat WHERE BookingID IN (SELECT BookingID FROM dbo.Booking WHERE AccountID=?)",account);
                jdbc.update("DELETE dbo.BookingFood WHERE BookingID IN (SELECT BookingID FROM dbo.Booking WHERE AccountID=?)",account);
                jdbc.update("DELETE dbo.Booking WHERE AccountID=?",account);
                jdbc.update("DELETE dbo.FoodProduct WHERE Name=?", "Nước QA "+prefix.substring(3,11));
            }for(long actorId:ids){var movies=jdbc.queryForList("SELECT TargetReference FROM dbo.AuditRecord WHERE ActorAccountID=? AND TargetType='Movie'",String.class,actorId);for(String movie:movies){jdbc.update("DELETE dbo.ShowtimeSeat WHERE ShowtimeID IN (SELECT ShowtimeID FROM dbo.Showtime WHERE MovieID=?)",Long.parseLong(movie));jdbc.update("DELETE dbo.ShowtimePrice WHERE ShowtimeID IN (SELECT ShowtimeID FROM dbo.Showtime WHERE MovieID=?)",Long.parseLong(movie));jdbc.update("DELETE dbo.Showtime WHERE MovieID=?",Long.parseLong(movie));jdbc.update("DELETE dbo.MovieGenre WHERE MovieID=?",Long.parseLong(movie));jdbc.update("DELETE dbo.Movie WHERE MovieID=?",Long.parseLong(movie));}jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID=? AND TargetType='Movie'",actorId);jdbc.update("DELETE dbo.MovieAsset WHERE OwnerAccountID=?",actorId);}try(var files=Files.list(storage)){for(Path file:files.toList())Files.deleteIfExists(file);}Files.deleteIfExists(storage);jdbc.update("UPDATE dbo.Room SET Status=? WHERE Name=N'Phòng 07'",originalRoomStatus);for(long id:ids){jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='Account' AND TargetReference=?",Long.toString(id));jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);}for(long id:ids)jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    }
}
