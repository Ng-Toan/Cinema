package com.ngtoan.cinema;

import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.test.web.servlet.MockMvc;
import java.time.*;
import java.util.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AuthenticationSecurityTests extends SqlServerIntegrationSupport {
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;@Autowired AuthService auth;@Autowired JwtEncoder encoder;@Autowired JwtDecoder decoder;
    String email;long id;AuthService.Session session;
    @BeforeEach void setup() {
        email="security-"+UUID.randomUUID()+"@example.test";
        jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified,DateOfBirth) VALUES(?,?,?,'CUSTOMER','ACTIVE',?,1,'2000-01-01')","Nguyễn An",email,email.toUpperCase(Locale.ROOT),passwords.encode("Password 12345"));
        id=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);
        session=auth.login(email,"Password 12345",UUID.randomUUID().toString());
    }
    @AfterEach void clean() {jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    String token(String issuer,String audience,Instant expiry,String family) {
        var claims=JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(Long.toString(id)).issuedAt(Instant.now().minusSeconds(5)).expiresAt(expiry);
        if(family!=null)claims.claim("family",family);
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims.build())).getTokenValue();
    }
    String token(){return token("cinema","cinema-web",Instant.now().plusSeconds(900),session.family.toString());}
    @Test void jwtClaimsAndSignatureAreValidated() throws Exception {
        for(String invalid:List.of(token("wrong","cinema-web",Instant.now().plusSeconds(900),session.family.toString()),token("cinema","wrong",Instant.now().plusSeconds(900),session.family.toString()),token("cinema","cinema-web",Instant.now().minusSeconds(1),session.family.toString()),token("cinema","cinema-web",Instant.now().plusSeconds(900),null))) {
            mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+invalid)).andExpect(status().isUnauthorized());
        }
        String valid=token();String[] pieces=valid.split("\\.");
        pieces[2]=(pieces[2].startsWith("A")?"B":"A")+pieces[2].substring(1);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+String.join(".",pieces))).andExpect(status().isUnauthorized());
        String header=Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"HS256\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+header+"."+pieces[1]+"."+pieces[2])).andExpect(status().isUnauthorized());
    }
    @Test void accessUsesLiveRoleAndFamilyAndStringAccountId() throws Exception {
        String token=token();
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token)).andExpect(status().isOk()).andExpect(jsonPath("$.accountId").value(Long.toString(id))).andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(get("/api/admin/unimplemented").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",id);
        mvc.perform(get("/api/admin/unimplemented").header("Authorization","Bearer "+token)).andExpect(status().isNotFound());
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",id);
        mvc.perform(get("/api/admin/unimplemented").header("Authorization","Bearer "+token)).andExpect(status().isForbidden());
        auth.logout(session.refresh);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token)).andExpect(status().isUnauthorized());
    }
    @Test void customerAndAdminAreMutuallyExclusiveButShareSessionEndpoints() throws Exception {
        String bearer="Bearer "+token();
        var csrfResponse=mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andReturn().getResponse();
        var csrfCookie=csrfResponse.getCookie("XSRF-TOKEN");assertThat(csrfCookie).isNotNull();
        String csrfToken=com.jayway.jsonpath.JsonPath.read(csrfResponse.getContentAsString(),"$.token");
        mvc.perform(get("/api/auth/account").header("Authorization",bearer)).andExpect(status().isOk());
        mvc.perform(get("/api/customer/unimplemented").header("Authorization",bearer)).andExpect(status().isNotFound());
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",id);
        mvc.perform(get("/api/auth/me").header("Authorization",bearer)).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(get("/api/admin/unimplemented").header("Authorization",bearer)).andExpect(status().isNotFound());
        for(String path:List.of("/api/auth/account","/api/auth/account/password/status","/api/customer/unimplemented","/api/booking/unimplemented"))
            mvc.perform(get(path).header("Authorization",bearer)).andExpect(status().isForbidden());
        for(String path:List.of("/api/auth/account/password","/api/auth/account/password/setup","/api/auth/account/google/link","/api/customer/bookings"))
            mvc.perform(post(path).cookie(csrfCookie).header("X-XSRF-TOKEN",csrfToken).header("Authorization",bearer).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        mvc.perform(patch("/api/auth/account").cookie(csrfCookie).header("X-XSRF-TOKEN",csrfToken).header("Authorization",bearer).contentType("application/json").content("{\"fullName\":\"Không được sửa\"}")).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT FullName FROM dbo.Account WHERE AccountID=?",String.class,id)).isEqualTo("Nguyễn An");
        mvc.perform(post("/api/auth/refresh").cookie(csrfCookie).header("X-XSRF-TOKEN",csrfToken).cookie(new jakarta.servlet.http.Cookie("cinema_refresh",session.refresh))).andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("ADMIN"));
    }
    @Test void loginRateLimitIsGenericAndIncludesRetryAfter() throws Exception {
        String unknown="missing-"+UUID.randomUUID()+"@example.test";
        for(int i=0;i<10;i++)mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json").content("{\"email\":\""+unknown+"\",\"password\":\"secret-wrong-password\"}"))
            .andExpect(status().isUnauthorized()).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("secret-wrong-password"))));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType("application/json").content("{\"email\":\""+unknown+"\",\"password\":\"secret-wrong-password\"}"))
            .andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
    }    @Test void csrfAndSecureCookieAndNoClearRefreshInJson() throws Exception {
        for(String path:List.of("login","refresh","logout"))mvc.perform(post("/api/auth/"+path).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        var csrfResponse=mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk()).andExpect(jsonPath("$.token").isString()).andExpect(header().string("Cache-Control","no-store")).andReturn().getResponse();
        String csrfToken=com.jayway.jsonpath.JsonPath.read(csrfResponse.getContentAsString(),"$.token");
        var result=mvc.perform(post("/api/auth/login").cookie(csrfResponse.getCookie("XSRF-TOKEN")).header("X-XSRF-TOKEN",csrfToken).contentType("application/json").content("{\"email\":\""+email+"\",\"password\":\"Password 12345\",\"role\":\"ADMIN\"}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("CUSTOMER")).andExpect(jsonPath("$.refreshToken").doesNotExist()).andExpect(header().string("Cache-Control","no-store")).andReturn();
        String cookie=result.getResponse().getHeader("Set-Cookie");assertThat(cookie).contains("HttpOnly","Secure","SameSite=Strict","Path=/api/auth");
        String refresh=cookie.split(";",2)[0].split("=",2)[1];assertThat(result.getResponse().getContentAsString()).doesNotContain(refresh);
        mvc.perform(post("/api/auth/logout").with(csrf()).cookie(new jakarta.servlet.http.Cookie("cinema_refresh",refresh)))
            .andExpect(status().isNoContent()).andExpect(header().string("Set-Cookie",org.hamcrest.Matchers.containsString("Max-Age=0")));
    }
}
