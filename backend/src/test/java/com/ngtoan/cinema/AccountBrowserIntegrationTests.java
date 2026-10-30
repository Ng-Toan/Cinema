package com.ngtoan.cinema;
import com.ngtoan.cinema.application.auth.ResetEmail;
import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @ActiveProfiles("local")
class AccountBrowserIntegrationTests {
    @DynamicPropertySource static void isolated(DynamicPropertyRegistry r){SqlServerIntegrationSupport.isolatedDatabase(r);r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4222");}
    @Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;@Autowired RegistrationPolicy policy;@MockitoBean ResetEmail sender;@LocalServerPort int port;
    @Test void actualHttpProfileAndOptionalProvisionedBrowser()throws Exception{
        String email="browser-"+UUID.randomUUID()+"@example.test";long id=0;Process process=null;
        var codes=new ArrayBlockingQueue<String>(1);doAnswer(i->{codes.offer(i.getArgument(1));return null;}).when(sender).send(eq(email),anyString(),anyInt());policy.setHmacSecret("browser-isolated-test-hmac-secret-at-least-32");
        try{
            jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'CUSTOMER','ACTIVE',?,1)","Browser Test",email,email.toUpperCase(Locale.ROOT),passwords.encode("Browser test 123"));id=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);
            if(!"true".equals(System.getenv("CINEMA_BROWSER_INTEGRATION"))){
                // CI backend always tests a real HTTP server; local opt-in additionally drives Chromium.
                var client=java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).build();String origin="http://127.0.0.1:"+port;
                var response=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                String csrf=com.jayway.jsonpath.JsonPath.read(response.body(),"$.token");
                var login=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/login")).header("X-XSRF-TOKEN",csrf).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"email\":\""+email+"\",\"password\":\"Browser test 123\"}")).build(),java.net.http.HttpResponse.BodyHandlers.ofString());
                assertThat(login.statusCode()).isEqualTo(200);String bearer=com.jayway.jsonpath.JsonPath.read(login.body(),"$.accessToken");
                var profile=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/account")).header("Authorization","Bearer "+bearer).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());assertThat(profile.statusCode()).isEqualTo(200);
                var fresh=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());String currentCsrf=com.jayway.jsonpath.JsonPath.read(fresh.body(),"$.token");
                var patch=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/account")).header("Authorization","Bearer "+bearer).header("X-XSRF-TOKEN",currentCsrf).header("Content-Type","application/json").method("PATCH",java.net.http.HttpRequest.BodyPublishers.ofString("{\"fullName\":\"Tên Kiểm Thử\"}")).build(),java.net.http.HttpResponse.BodyHandlers.discarding());assertThat(patch.statusCode()).isEqualTo(200);
                return;
            }
            var builder=new ProcessBuilder("node","scripts/account-e2e.mjs").directory(Path.of("..","frontend").toAbsolutePath().normalize().toFile()).redirectErrorStream(true);
            builder.environment().put("CINEMA_E2E_BACKEND","http://127.0.0.1:"+port);builder.environment().put("CINEMA_E2E_EMAIL",email);
            process=builder.start();String code=codes.poll(75,TimeUnit.SECONDS);assertThat(code!=null).as("Fake email reached browser reset step").isTrue();
            // The test OTP travels only through child stdin, never logs, arguments, storage or reports.
            process.getOutputStream().write((code+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));process.getOutputStream().flush();
            assertThat(process.waitFor(75,TimeUnit.SECONDS)).as("Browser integration completed").isTrue();assertThat(process.exitValue()).as("Browser integration exit status").isZero();
            assertThat(jdbc.queryForObject("SELECT FullName FROM dbo.Account WHERE AccountID=?",String.class,id)).isEqualTo("Tên Kiểm Thử");
        }finally{if(process!=null&&process.isAlive())process.destroy();jdbc.update("DELETE dbo.PasswordResetChallenge WHERE NormalizedEmail=?",email.toUpperCase(Locale.ROOT));if(id>0){jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}}
    }
}
