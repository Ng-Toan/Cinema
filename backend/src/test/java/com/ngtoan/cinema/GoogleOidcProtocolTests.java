package com.ngtoan.cinema;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import com.nimbusds.jose.*;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.*;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.client.registration.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest @ActiveProfiles("local") @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
@org.springframework.context.annotation.Import(GoogleOidcProtocolTests.ProviderConfig.class)
class GoogleOidcProtocolTests {
    static final RSAKey KEY,OTHER;
    static final HttpServer PROVIDER;
    static final AtomicReference<Spec> SPEC=new AtomicReference<>();
    static final java.util.concurrent.atomic.AtomicInteger TOKEN_CALLS=new java.util.concurrent.atomic.AtomicInteger();
    static {
        try{
            KEY=new RSAKeyGenerator(2048).keyID("test-oidc-key").generate();OTHER=new RSAKeyGenerator(2048).keyID("other").generate();
            PROVIDER=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            PROVIDER.createContext("/jwks",exchange->{if(SPEC.get()!=null&&SPEC.get().mode.equals("jwk_error")){exchange.sendResponseHeaders(500,-1);exchange.close();return;}byte[] data=new JWKSet(KEY.toPublicJWK()).toString().getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,data.length);exchange.getResponseBody().write(data);exchange.close();});
            PROVIDER.createContext("/token",exchange->{
                TOKEN_CALLS.incrementAndGet();var spec=SPEC.get();
                String request=new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8);
                try{
                    if(spec.mode.equals("timeout"))Thread.sleep(5500);
                    if(spec.mode.equals("delayed"))Thread.sleep(500);
                    if(spec.mode.equals("token_error")||!params(request).containsKey("code_verifier")){exchange.sendResponseHeaders(400,-1);return;}
                    var claims=new JWTClaimsSet.Builder().issuer(spec.mode.equals("issuer")?"https://wrong.example":provider()).audience(spec.mode.equals("audience")?"other-client":"test-google-client")
                        .issueTime(Date.from(Instant.now().minusSeconds(5))).expirationTime(Date.from(Instant.now().plusSeconds(spec.mode.equals("expired")?-300:300)))
                        .subject(spec.mode.equals("subject")?null:spec.subject).claim("email",spec.mode.equals("email")?null:spec.email).claim("email_verified",!spec.mode.equals("unverified"))
                        .claim("name",spec.mode.equals("name")?null:"Nguyễn An").claim("picture","https://lh3.googleusercontent.com/a/fake-provider-picture")
                        .claim("auth_time",spec.mode.equals("no_auth_time")?null:Date.from(Instant.now().minusSeconds(spec.mode.equals("old_auth_time")?600:0)))
                        .claim("nonce",spec.mode.equals("missing_nonce")?null:spec.mode.equals("nonce")?"wrong-test-nonce":spec.nonce).build();
                    var jwt=new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(spec.mode.equals("jwk_error")?"unpublished-test-key":KEY.getKeyID()).build(),claims);jwt.sign(new RSASSASigner(spec.mode.equals("signature")?OTHER:KEY));
                    byte[] data=("{\"access_token\":\"test-provider-access-only\",\"token_type\":\"Bearer\",\"expires_in\":300,\"id_token\":\""+jwt.serialize()+"\"}").getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,data.length);exchange.getResponseBody().write(data);
                }catch(Exception ignored){ /* no credential-bearing diagnostics from the fake provider */ }
                finally{exchange.close();}
            });
            PROVIDER.setExecutor(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor());PROVIDER.start();
        }catch(Exception e){throw new ExceptionInInitializerError("Unable to start isolated OIDC provider");}
    }
    record Spec(String mode,String nonce,String subject,String email){}
    record Grant(Cookie cookie,Map<String,String> query){}
    static String provider(){return "http://127.0.0.1:"+PROVIDER.getAddress().getPort();}
    static Map<String,String> params(String input){var map=new HashMap<String,String>();if(input!=null)for(String part:input.split("&")){String[] p=part.split("=",2);map.put(URLDecoder.decode(p[0],StandardCharsets.UTF_8),p.length==1?"":URLDecoder.decode(p[1],StandardCharsets.UTF_8));}return map;}
    @TestConfiguration static class ProviderConfig {
        @Bean @Primary ClientRegistrationRepository testClients(){return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId("google").clientId("test-google-client").clientSecret("test-only-not-real")
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST).authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE).redirectUri("http://localhost:8080/login/oauth2/code/google")
            .scope("openid","email","profile").authorizationUri(provider()+"/authorize").tokenUri(provider()+"/token").jwkSetUri(provider()+"/jwks").issuerUri(provider()).userNameAttributeName("sub").build());}
    }
    @DynamicPropertySource static void isolatedDatabase(DynamicPropertyRegistry r){SqlServerIntegrationSupport.isolatedDatabase(r);r.add("cinema.google.enabled",()->"true");r.add("cinema.google.client-id",()->"test-google-client");r.add("cinema.google.client-secret",()->"test-only-not-real");}
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired GoogleFlows flows;@Autowired AuthService auth;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean Clock clock;
    String prefix,email,subject;
    @BeforeEach void setup(){prefix="oidc-"+UUID.randomUUID();email=prefix+"@example.test";subject=prefix;TOKEN_CALLS.set(0);}
    @AfterEach void clean(){jdbc.update("DELETE dbo.AuthSession WHERE AccountID IN (SELECT AccountID FROM dbo.Account WHERE Email LIKE ?)",prefix+"%");jdbc.update("DELETE dbo.Account WHERE Email LIKE ?",prefix+"%");}
    Grant begin()throws Exception{
        var response=mvc.perform(post("/api/auth/google/start").with(csrf()).contentType("application/json").content("{\"returnTo\":\"/orders\"}")).andExpect(status().isOk()).andReturn().getResponse();
        var cookie=response.getCookie(SessionCookies.FLOW);assertThat(cookie!=null&&cookie.isHttpOnly()).isTrue();assertThat(response.getHeader("Set-Cookie").contains("SameSite=Lax")).isTrue();
        var redirect=mvc.perform(get("/oauth2/authorization/google").cookie(cookie).header("Host","hostile.example").header("X-Forwarded-Host","hostile.example")).andExpect(status().is3xxRedirection()).andReturn().getResponse();
        var query=params(URI.create(redirect.getRedirectedUrl()).getRawQuery());
        assertThat("S256".equals(query.get("code_challenge_method"))).isTrue();assertThat("http://localhost:8080/login/oauth2/code/google".equals(query.get("redirect_uri"))).isTrue();assertThat(query.containsKey("state")&&query.containsKey("nonce")).isTrue();
        return new Grant(cookie,query);
    }
    MvcResult callback(Grant g,String mode)throws Exception{
        SPEC.set(new Spec(mode,g.query.get("nonce"),subject,email));
        return mvc.perform(get("/login/oauth2/code/google").cookie(g.cookie).param("state",g.query.get("state")).param("code","test-code-only")).andExpect(status().is3xxRedirection()).andReturn();
    }
    Cookie complete(Grant g)throws Exception{
        return mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isOk()).andExpect(jsonPath("$.returnTo").value("/orders")).andExpect(jsonPath("$.accessToken").doesNotExist()).andReturn().getResponse().getCookie("cinema_refresh");
    }
    // The owner policy trusts our verified OIDC completion, not a provider credential-entry timestamp.
    @Test void googleOnlySetupAcceptsMissingOrOldAuthTimeAfterVerifiedOidcWithoutMaxAge()throws Exception{
        for(String mode:List.of("no_auth_time","old_auth_time","ok")){
            email=prefix+"-"+mode+"@example.test";subject=prefix+"-"+mode;
            var created=auth.googleLogin(new GoogleIdentity(subject,email,true,"Nguyễn An"));long id=Long.parseLong(created.user.accountId());
            var binding=security.prepare(id,created.family,AccountSecurity.Purpose.SET_PASSWORD,null,prefix);
            String flow=flows.beginSecurity(null,binding,AccountSecurity.Purpose.SET_PASSWORD);var cookie=new Cookie(SessionCookies.FLOW,flow);
            var redirect=mvc.perform(get("/oauth2/authorization/google").cookie(cookie)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
            var query=params(URI.create(redirect.getRedirectedUrl()).getRawQuery());assertThat(query.containsKey("max_age")).isFalse();assertThat(query.containsKey("claims")).isFalse();
            var g=new Grant(cookie,query);var result=callback(g,mode);
            assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("http://localhost:5173/account?tab=security&google=complete");
            assertThat(flows.completeSecurity(flow,id,created.family).passwordReady()).isTrue();
            assertThat(flows.completeSecurity(flow,id,created.family).passwordReady()).isTrue(); // Readiness retry does not mint a new timestamp.
            var replacement=security.setupRecent(id,created.family,"Password 12345","Password 12345");
            assertThatThrownBy(()->auth.current(id,created.family)).isInstanceOf(AuthFailure.class);
            assertThat(auth.current(id,replacement.family).hasPassword()).isTrue();assertThat(replacement.family).isNotEqualTo(created.family);
        }
    }
    @Test void actualOidcLoginIssuesFiveMinutePasswordGrantAndRefreshDoesNotExtendIt()throws Exception{
        var g=begin();callback(g,"no_auth_time");var refresh=complete(g);var session=auth.refresh(refresh.getValue());long id=Long.parseLong(session.user.accountId());
        var initial=security.passwordStatus(id,session.family);assertThat(initial.passwordReady()).isTrue();
        org.mockito.Mockito.doReturn(initial.expiresAt().minusSeconds(1)).when(clock).instant();
        var child=auth.refresh(session.refresh);assertThat(security.passwordStatus(id,child.family).expiresAt()).isEqualTo(initial.expiresAt());
        org.mockito.Mockito.doReturn(initial.expiresAt()).when(clock).instant();
        assertThat(security.passwordStatus(id,child.family).passwordReady()).isFalse();
        assertThatThrownBy(()->security.setupRecent(id,child.family,"Password 12345","Password 12345")).isInstanceOfSatisfying(GoogleFailure.class,e->assertThat(e.code).isEqualTo("google_verification_expired"));
        assertThat(auth.current(id,child.family).hasPassword()).isFalse();
        var binding=security.prepare(id,child.family,AccountSecurity.Purpose.SET_PASSWORD,null,prefix);String flow=flows.beginSecurity(null,binding,AccountSecurity.Purpose.SET_PASSWORD);var cookie=new Cookie(SessionCookies.FLOW,flow);
        var redirect=mvc.perform(get("/oauth2/authorization/google").cookie(cookie)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
        callback(new Grant(cookie,params(URI.create(redirect.getRedirectedUrl()).getRawQuery())),"old_auth_time");
        flows.completeSecurity(flow,id,child.family);assertThat(security.passwordStatus(id,child.family).passwordReady()).isTrue();
    }
    @Test void linkingUsesRealHttpOidcWithoutReplacingTheExistingCinemaSession()throws Exception{
        jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'CUSTOMER','ACTIVE',?,1)","Tên đã sửa",email,email.toUpperCase(Locale.ROOT),passwordEncoder.encode("Password 12345"));
        var session=auth.login(email,"Password 12345",prefix);long id=Long.parseLong(session.user.accountId());
        var binding=security.prepare(id,session.family,AccountSecurity.Purpose.LINK_GOOGLE,"Password 12345",prefix);
        String flow=flows.beginSecurity(null,binding,AccountSecurity.Purpose.LINK_GOOGLE);var cookie=new Cookie(SessionCookies.FLOW,flow);
        var redirect=mvc.perform(get("/oauth2/authorization/google").cookie(cookie)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
        var g=new Grant(cookie,params(URI.create(redirect.getRedirectedUrl()).getRawQuery()));
        assertThat(callback(g,"ok").getResponse().getRedirectedUrl()).isEqualTo("http://localhost:5173/account?tab=links&google=complete");
        var user=flows.completeSecurity(flow,id,session.family).user();assertThat(user.fullName()).isEqualTo("Tên đã sửa");assertThat(user.googleLinked()).isTrue();assertThat(user.avatarUrl()).isNotNull();
        assertThat(auth.current(id,session.family).googleLinked()).isTrue();assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=?",Integer.class,id)).isEqualTo(1);
    }
    @Autowired AccountSecurity security;@Autowired org.springframework.security.crypto.password.PasswordEncoder passwordEncoder;
    @Test void setupCallbackDiagnosesSubjectSessionAndVersionWithoutGrantingPassword()throws Exception{
        var created=auth.googleLogin(new GoogleIdentity(subject,email,true,"Nguyễn An"));long id=Long.parseLong(created.user.accountId());
        for(String reason:List.of("subject","version","session")){
            var binding=security.prepare(id,created.family,AccountSecurity.Purpose.SET_PASSWORD,null,prefix);
            String flow=flows.beginSecurity(null,binding,AccountSecurity.Purpose.SET_PASSWORD);var cookie=new Cookie(SessionCookies.FLOW,flow);
            var redirect=mvc.perform(get("/oauth2/authorization/google").cookie(cookie)).andExpect(status().is3xxRedirection()).andReturn().getResponse();
            var g=new Grant(cookie,params(URI.create(redirect.getRedirectedUrl()).getRawQuery()));
            String saved=subject;
            if(reason.equals("subject"))subject=subject+"wrong";
            if(reason.equals("version"))jdbc.update("UPDATE dbo.Account SET SecurityVersion=SecurityVersion+1 WHERE AccountID=?",id);
            if(reason.equals("session"))auth.logout(created.refresh);
            var result=callback(g,"ok");subject=saved;
            String diagnostic=reason.equals("subject")?"SUBJECT_MISMATCH":reason.equals("version")?"SECURITY_VERSION_CHANGED":"SESSION_INVALID";
            assertThat(result.getResponse().getRedirectedUrl()).isEqualTo("http://localhost:5173/account?tab=security&google=failed&google_error="+diagnostic);
            assertThatThrownBy(()->flows.completeSecurity(flow,id,created.family)).isInstanceOf(reason.equals("session")?AuthFailure.class:GoogleFailure.class);
        }
        assertThat(jdbc.queryForObject("SELECT PasswordHash FROM dbo.Account WHERE AccountID=?",String.class,id)).isNull();
    }
    @Test void fullHttpOidcFlowUsesPkceNonceAndSameCinemaSessionWithoutHttpSession()throws Exception{
        for(String endpoint:List.of("start","complete","finish","cancel"))mvc.perform(post("/api/auth/google/"+endpoint).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        var g=begin();var result=callback(g,"ok");
        assertThat("http://localhost:5173/login?google=complete".equals(result.getResponse().getRedirectedUrl())).isTrue();
        assertThat(result.getResponse().getCookie("JSESSIONID")).isNull();assertThat(result.getRequest().getSession(false)).isNull();
        mvc.perform(get("/api/auth/me").cookie(g.cookie)).andExpect(status().isUnauthorized());
        var cookie=complete(g);assertThat(cookie!=null&&cookie.isHttpOnly()).isTrue();
        var session=auth.refresh(cookie.getValue());assertThat(session.user.role()).isEqualTo("CUSTOMER");
        mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie,new Cookie("cinema_refresh",session.refresh))).andExpect(status().isOk()).andExpect(header().doesNotExist("Set-Cookie"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isEqualTo(1);
        mvc.perform(post("/api/auth/google/finish").with(csrf()).cookie(g.cookie)).andExpect(status().isNoContent()).andExpect(cookie().maxAge(SessionCookies.FLOW,0));
    }
    @Test void stateMissingCookieWrongStateAndReplayNeverReachTokenEndpointTwice()throws Exception{
        var g=begin();
        mvc.perform(get("/oauth2/authorization/google").cookie(g.cookie)).andExpect(status().is4xxClientError());
        mvc.perform(get("/login/oauth2/code/google").param("state",g.query.get("state")).param("code","test-code-only")).andExpect(status().is3xxRedirection());assertThat(TOKEN_CALLS.get()).isZero();
        mvc.perform(get("/login/oauth2/code/google").cookie(g.cookie).param("state","wrong-test-state").param("code","test-code-only")).andExpect(status().is3xxRedirection());assertThat(TOKEN_CALLS.get()).isZero();
        callback(g,"ok");callback(g,"ok");assertThat(TOKEN_CALLS.get()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isZero();
    }
    @Test void frameworkRejectsInvalidIdTokensBeforeAnyAccountOrSession()throws Exception{
        for(String mode:List.of("nonce","missing_nonce","signature","issuer","audience","expired","subject","token_error","jwk_error","timeout")){
            var g=begin();var result=callback(g,mode);
            assertThat("http://localhost:5173/login?google=failed".equals(result.getResponse().getRedirectedUrl())).as(mode).isTrue();
            mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isConflict());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isZero();
    }
    @Test void unverifiedEmailAndMissingNameHaveSafeExplicitOutcomes()throws Exception{
        var g=begin();callback(g,"unverified");mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_identity"));
        g=begin();callback(g,"name");mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("profile_required"));
        mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie).contentType("application/json").content("{\"fullName\":\"Nguyễn An\"}")).andExpect(status().isOk());
    }
    @Test void logoutAndPasswordLoginInvalidatePendingAndVerifiedCallbacks()throws Exception{
        var g=begin();callback(g,"ok");mvc.perform(post("/api/auth/logout").with(csrf()).cookie(g.cookie)).andExpect(status().isNoContent());
        mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isConflict());
        g=begin();mvc.perform(post("/api/auth/login").with(csrf()).cookie(g.cookie).contentType("application/json").content("{\"email\":\"missing@example.test\",\"password\":\"wrong-test-password\"}")).andExpect(status().isUnauthorized());
        callback(g,"ok");mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isZero();
    }
    @Test void expiredStateNeverExchangesCodeAndSignedInBrowserMustLogoutFirst()throws Exception{
        var g=begin();org.mockito.Mockito.doReturn(Instant.now().plusSeconds(301)).when(clock).instant();
        var result=callback(g,"ok");assertThat(result.getResponse().getRedirectedUrl().endsWith("?google=failed")).isTrue();assertThat(TOKEN_CALLS.get()).isZero();
        org.mockito.Mockito.reset(clock);
        var session=auth.googleLogin(new GoogleIdentity(subject,email,true,"An"));
        mvc.perform(post("/api/auth/google/start").with(csrf()).cookie(new Cookie("cinema_refresh",session.refresh)).contentType("application/json").content("{\"returnTo\":\"/\"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("already_signed_in"));
        assertThat(auth.current(Long.parseLong(session.user.accountId()),session.family).accountId()).isEqualTo(session.user.accountId());
    }    @Test void concurrentCompletionCreatesOnlyOneAccountAndSession()throws Exception{
        var g=begin();callback(g,"ok");var gate=new java.util.concurrent.CyclicBarrier(2);
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            java.util.concurrent.Callable<Integer> complete=()->{gate.await(10,java.util.concurrent.TimeUnit.SECONDS);return mvc.perform(post("/api/auth/google/complete").with(csrf()).cookie(g.cookie)).andReturn().getResponse().getStatus();};
            var a=pool.submit(complete);var b=pool.submit(complete);assertThat(List.of(a.get(20,java.util.concurrent.TimeUnit.SECONDS),b.get(20,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(200,409);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession s JOIN dbo.Account a ON a.AccountID=s.AccountID WHERE a.Email=?",Integer.class,email)).isEqualTo(1);
    }
    @Test void logoutWhileProviderHttpIsInFlightCannotRestoreSession()throws Exception{
        var g=begin();try(var pool=java.util.concurrent.Executors.newSingleThreadExecutor()){
            var callback=pool.submit(()->callback(g,"delayed"));long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while(TOKEN_CALLS.get()==0&&System.nanoTime()<deadline)Thread.sleep(10);
            assertThat(TOKEN_CALLS.get()).isEqualTo(1);
            mvc.perform(post("/api/auth/logout").with(csrf()).cookie(g.cookie)).andExpect(status().isNoContent());
            var result=callback.get(15,java.util.concurrent.TimeUnit.SECONDS);assertThat(result.getResponse().getRedirectedUrl().endsWith("?google=failed")).isTrue();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isZero();
    }    @Test void cancelAndExternalInitiationAreSafeAndErrorIsAllowlisted()throws Exception{
        mvc.perform(get("/oauth2/authorization/google")).andExpect(status().is4xxClientError());
        var g=begin();var result=mvc.perform(get("/login/oauth2/code/google").cookie(g.cookie).param("state",g.query.get("state")).param("error","access_denied").param("error_description","untrusted-provider-text")).andExpect(status().is3xxRedirection()).andReturn();
        assertThat("http://localhost:5173/login?google=cancelled".equals(result.getResponse().getRedirectedUrl())).isTrue();assertThat(result.getResponse().getHeader("Referrer-Policy")).isEqualTo("no-referrer");
    }
}

