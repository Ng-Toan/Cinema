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
class AdminAccountsBrowserTests {
    @DynamicPropertySource static void isolated(DynamicPropertyRegistry r){SqlServerIntegrationSupport.isolatedDatabase(r);r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4235");}
    @Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;@LocalServerPort int port;
    @Test void actualHttpAdminAccountsAndOptionalBrowser()throws Exception{
        String prefix="qa-"+UUID.randomUUID(),admin=prefix+"-admin@example.test",customer=prefix+"-customer@example.test";List<Long> ids=new ArrayList<>();Process process=null;
        try{
            for(String email:List.of(admin,customer)){
                jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,?,'ACTIVE',?,1)",email.equals(admin)?"Admin QA":"Khách QA",email,email.toUpperCase(Locale.ROOT),email.equals(admin)?"ADMIN":"CUSTOMER",passwords.encode("Browser test 123"));ids.add(jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email));
            }
            if(!"true".equals(System.getenv("CINEMA_ADMIN_BROWSER"))){
                var client=java.net.http.HttpClient.newBuilder().cookieHandler(new java.net.CookieManager(null,java.net.CookiePolicy.ACCEPT_ALL)).build();String origin="http://127.0.0.1:"+port;
                var response=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/csrf")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());String csrf=com.jayway.jsonpath.JsonPath.read(response.body(),"$.token");
                var login=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/auth/login")).header("X-XSRF-TOKEN",csrf).header("Content-Type","application/json").POST(java.net.http.HttpRequest.BodyPublishers.ofString("{\"email\":\""+admin+"\",\"password\":\"Browser test 123\"}")).build(),java.net.http.HttpResponse.BodyHandlers.ofString());assertThat(login.statusCode()).isEqualTo(200);String token=com.jayway.jsonpath.JsonPath.read(login.body(),"$.accessToken");
                var list=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(origin+"/api/admin/accounts?keyword="+prefix)).header("Authorization","Bearer "+token).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());assertThat(list.statusCode()).isEqualTo(200);assertThat(list.body()).contains(customer).doesNotContain("passwordHash");return;
            }
            var builder=new ProcessBuilder("node","scripts/admin-accounts-e2e.mjs").directory(Path.of("..","frontend").toAbsolutePath().normalize().toFile()).redirectErrorStream(true);
            builder.environment().put("CINEMA_E2E_BACKEND","http://127.0.0.1:"+port);builder.environment().put("CINEMA_E2E_ADMIN",admin);builder.environment().put("CINEMA_E2E_CUSTOMER",customer);
            process=builder.start();assertThat(process.waitFor(110,TimeUnit.SECONDS)).as("Admin browser completed").isTrue();
            String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(process.exitValue()).as("Browser status: %s",output).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetType='Account' AND TargetReference=?",Integer.class,ids.get(1).toString())).isEqualTo(2);
        }finally{if(process!=null&&process.isAlive())process.destroy();for(long id:ids){jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='Account' AND TargetReference=?",Long.toString(id));jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);}for(long id:ids)jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    }
}
