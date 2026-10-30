package com.ngtoan.cinema;
import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.registration.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AccountProfileSecurityTests extends SqlServerIntegrationSupport {
    @Autowired MockMvc mvc;@Autowired JdbcTemplate jdbc;@Autowired AuthService auth;@Autowired AccountSecurity security;@Autowired PasswordReset reset;@Autowired GoogleFlows flows;
    @Autowired PasswordEncoder passwords;@Autowired JwtEncoder jwt;@Autowired RegistrationPolicy policy;
    @MockitoBean ResetEmail sender;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean Clock clock;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean AuthStore store;
    long id;String email,prefix;AuthService.Session session;String current="  Mật khẩu 123🌟  ",next="Mật khẩu 67890";
    AtomicReference<String> code=new AtomicReference<>();
    @BeforeEach void setup(){prefix="profile-"+UUID.randomUUID();email=prefix+"@example.test";
        policy.setHmacSecret("isolated-profile-reset-hmac-key-at-least-32");
        jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Phone,DateOfBirth,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'0912345678','2000-01-01','CUSTOMER','ACTIVE',?,1)","Nguyễn An",email,email.toUpperCase(Locale.ROOT),passwords.encode(current));
        id=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);session=auth.login(email,current,prefix);
        doAnswer(i->{code.set(i.getArgument(1));return null;}).when(sender).send(eq(email),anyString(),anyInt());
    }
    @AfterEach void clean(){jdbc.update("DELETE dbo.PasswordResetChallenge WHERE NormalizedEmail LIKE ?",prefix+"%");jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    String token(){return token(session);}
    String token(AuthService.Session selected){return jwt.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(id)).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(900)).claim("family",selected.family.toString()).build())).getTokenValue();}
    String ip(){return UUID.randomUUID().toString();}
    void unavailable(){assertThatThrownBy(()->auth.current(id,session.family)).isInstanceOf(AuthFailure.class);}
    @Test void httpProfileUsesPrincipalAllowlistNoStoreAndStringId()throws Exception{
        mvc.perform(get("/api/auth/account")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/account").header("Authorization","Bearer "+token())).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.accountId").value(Long.toString(id))).andExpect(jsonPath("$.hasPassword").value(true)).andExpect(jsonPath("$.googleSubject").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(patch("/api/auth/account").header("Authorization","Bearer "+token()).contentType("application/json").content("{\"fullName\":\"Tên Mới\"}")).andExpect(status().isForbidden());
        for(String key:List.of("accountId","email","role","status","googleSubject","avatarUrl","securityVersion"))mvc.perform(patch("/api/auth/account").with(csrf()).header("Authorization","Bearer "+token()).contentType("application/json").content("{\""+key+"\":\"ADMIN\"}")).andExpect(status().isBadRequest());
        mvc.perform(patch("/api/auth/account").with(csrf()).header("Authorization","Bearer "+token()).contentType("application/json").content("{\"fullName\":\"  Nguyễn  Ánh  \"}")).andExpect(status().isOk()).andExpect(jsonPath("$.fullName").value("Nguyễn Ánh")).andExpect(jsonPath("$.phone").value("0912345678"));
    }
    @Test void optionalGoogleProfileNullPatchAndUnicodeValidation(){
        var values=new HashMap<String,Object>();values.put("phone",null);values.put("dateOfBirth",null);
        var user=security.update(id,session.family,values);assertThat(user.phone()).isNull();assertThat(user.dateOfBirth()).isNull();
        for(var bad:List.of(Map.<String,Object>of("fullName","123"),Map.<String,Object>of("phone","+84912345678"),Map.<String,Object>of("dateOfBirth","2020-01-01")))assertThatThrownBy(()->security.update(id,session.family,bad)).isInstanceOf(RegistrationException.class);
    }
    @Test void changingPasswordRequiresCurrentExactHashAndRevokesEveryFamilyAndJwt()throws Exception{
        auth.login(email,current,ip());String bearer=token();
        assertThatThrownBy(()->security.change(id,session.family,current.strip(),next,next,ip())).isInstanceOf(RegistrationException.class);
        var replacement=security.change(id,session.family,current,next,next,ip());unavailable();
        assertThat(replacement.family).isNotEqualTo(session.family);assertThat(replacement.expires).isEqualTo(session.expires);
        assertThat(auth.current(id,replacement.family).hasPassword()).isTrue();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,id)).isEqualTo(1);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+bearer)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+token(replacement))).andExpect(status().isOk());
        assertThat(auth.login(email,next,ip()).user.accountId()).isEqualTo(Long.toString(id));
    }
    @Test void profileAndPasswordRacePreservesBothChanges()throws Exception{
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(()->{try{security.update(id,session.family,Map.of("fullName","Tên Đã Sửa"));return true;}catch(AuthFailure e){return false;}});
            var b=pool.submit(()->security.change(id,session.family,current,next,next,ip()));b.get(15,TimeUnit.SECONDS);boolean updated=a.get(15,TimeUnit.SECONDS);
            assertThat(auth.login(email,next,ip()).user.fullName()).isEqualTo(updated?"Tên Đã Sửa":"Nguyễn An");
        }
    }
    GoogleFlows.Flow verified(String flow,GoogleIdentity identity){var f=flows.find(flow);flows.authorize(f);flows.validating(f);flows.verified(f,identity);return f;}
    @Test void explicitLinkRequiresSameEmailKeepsFamilyAndUnlinkRevokesAndClearsAvatar(){
        var binding=security.prepare(id,session.family,AccountSecurity.Purpose.LINK_GOOGLE,current,ip());
        String flow=flows.beginSecurity(null,binding,AccountSecurity.Purpose.LINK_GOOGLE);
        verified(flow,new GoogleIdentity(prefix,email,true,"Provider Name","https://lh3.googleusercontent.com/a/test",null));
        var result=flows.completeSecurity(flow,id,session.family);assertThat(result.user().googleLinked()).isTrue();assertThat(result.user().fullName()).isEqualTo("Nguyễn An");assertThat(auth.current(id,session.family).avatarUrl()).isNotNull();
        assertThatThrownBy(()->flows.completeSecurity(flow,id,session.family)).isInstanceOf(GoogleFailure.class);
        security.unlink(id,session.family,current,ip());unavailable();
        var user=auth.login(email,current,ip()).user;assertThat(user.googleLinked()).isFalse();assertThat(user.avatarUrl()).isNull();
    }
    @Test void wrongEmailAndOldBindingsAfterPasswordOrLogoutAreRejected(){
        var binding=security.prepare(id,session.family,AccountSecurity.Purpose.LINK_GOOGLE,current,ip());
        assertThatThrownBy(()->security.link(binding,new GoogleIdentity(prefix,"other@example.test",true,"An"))).isInstanceOf(GoogleFailure.class);
        security.change(id,session.family,current,next,next,ip());
        assertThatThrownBy(()->security.link(binding,new GoogleIdentity(prefix,email,true,"An"))).isInstanceOf(AuthFailure.class);
    }
    @Test void googleOnlySetupRequiresFreshCorrectPurposeAndOneUseProof()throws Exception{
        jdbc.update("UPDATE dbo.Account SET GoogleSubject=?,PasswordHash=NULL WHERE AccountID=?",prefix,id);
        var b=security.prepare(id,session.family,AccountSecurity.Purpose.SET_PASSWORD,null,ip());String flow=flows.beginSecurity(null,b,AccountSecurity.Purpose.SET_PASSWORD);
        var f=flows.find(flow);flows.authorize(f);flows.validating(f);
        flows.verified(f,new GoogleIdentity(prefix,email,true,"An",null,null));
        assertThat(flows.completeSecurity(flow,id,session.family).passwordReady()).isTrue();
        assertThatThrownBy(()->flows.setupPassword(flow,id,UUID.randomUUID(),next,next)).isInstanceOf(GoogleFailure.class);
        try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> call=()->{try{flows.setupPassword(flow,id,session.family,next,next);return true;}catch(AuthFailure|GoogleFailure e){return false;}};
            var one=pool.submit(call);var two=pool.submit(call);assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        unavailable();assertThat(auth.login(email,next,ip()).user.hasPassword()).isTrue();
    }
    PasswordReset.Sent sent()throws Exception{var s=reset.send(email,ip());for(int i=0;i<100;i++){if("ACTIVE".equals(jdbc.queryForObject("SELECT Status FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",String.class,s.challengeId())))return s;Thread.sleep(20);}throw new AssertionError("Fake delivery did not finish");}
    @Test void resetIsPurposeSeparatedWrongAttemptsCommitAndReplayFails()throws Exception{
        var sent=sent();String wrong=code.get().equals("000000")?"000001":"000000";
        for(int i=0;i<5;i++)assertThatThrownBy(()->reset.verify(sent.challengeId(),wrong)).isInstanceOf(RegistrationException.class);
        assertThat(jdbc.queryForObject("SELECT FailedAttempts FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",Integer.class,sent.challengeId())).isEqualTo(5);
        assertThatThrownBy(()->reset.verify(sent.challengeId(),code.get())).isInstanceOf(RegistrationException.class);
        jdbc.update("UPDATE dbo.PasswordResetChallenge SET ResendAt=DATEADD(second,-1,SYSUTCDATETIME()) WHERE ChallengeID=?",sent.challengeId());
        var fresh=sent();var proof=reset.verify(fresh.challengeId(),code.get());reset.complete(proof.verificationToken,next,next);unavailable();
        assertThatThrownBy(()->reset.complete(proof.verificationToken,current,current)).isInstanceOf(RegistrationException.class);
        assertThat(auth.login(email,next,ip()).user.hasPassword()).isTrue();
    }
    @Test void resetOldProofInvalidAfterPasswordChangeAndExpiry()throws Exception{
        var s=sent();var proof=reset.verify(s.challengeId(),code.get());security.change(id,session.family,current,next,next,ip());
        assertThatThrownBy(()->reset.complete(proof.verificationToken,current,current)).isInstanceOf(RegistrationException.class);
        assertThat(auth.login(email,next,ip()).user.hasPassword()).isTrue();
    }
    @Test void anonymousResetHasSameContractDoesNotSendForGoogleOnlyOrUnknownAndRequiresCsrf()throws Exception{
        jdbc.update("UPDATE dbo.Account SET GoogleSubject=?,PasswordHash=NULL WHERE AccountID=?",prefix,id);
        var google=reset.send(email,ip());var absent=reset.send(prefix+"missing@example.test",ip());
        assertThat(google.message()).isEqualTo(absent.message());assertThat(Duration.between(google.serverTime(),google.expiresAt()).toSeconds()).isBetween(295L,300L);
        verify(sender,never()).send(anyString(),anyString(),anyInt());
        mvc.perform(post("/api/auth/password-reset/otp").contentType("application/json").content("{\"email\":\""+prefix+"new@example.test\"}")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/password-reset/otp").with(csrf()).contentType("application/json").content("{\"email\":\""+prefix+"new@example.test\"}")).andExpect(status().isAccepted()).andExpect(jsonPath("$.challengeId").isString());
    }
    @Test void resetDeliveryUnknownAndCooldownAreCountedNoAutomaticRetry()throws Exception{
        doThrow(new RegistrationException("EMAIL_UNKNOWN","Không rõ",503)).when(sender).send(anyString(),anyString(),anyInt());
        var s=reset.send(email,ip());for(int i=0;i<100;i++){if("UNKNOWN".equals(jdbc.queryForObject("SELECT Status FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",String.class,s.challengeId())))break;Thread.sleep(20);}
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",String.class,s.challengeId())).isEqualTo("UNKNOWN");
        assertThatThrownBy(()->reset.send(email,ip())).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.status).isEqualTo(429));
        verify(sender,times(1)).send(anyString(),anyString(),anyInt());assertThatThrownBy(()->reset.verify(s.challengeId(),"123456")).isInstanceOf(RegistrationException.class);
    }
    @Test void avatarAllowlistRejectsArbitraryUrlsAndMissingPictures(){
        for(String value:List.of("http://lh3.googleusercontent.com/a","https://lh3.googleusercontent.com.evil.test/a","https://x@lh3.googleusercontent.com/a","data:image/svg+xml,x","javascript:alert(1)","https://localhost/a"))assertThat(GoogleAvatar.safe(value)).isNull();
        assertThat(GoogleAvatar.safe("https://lh3.googleusercontent.com/a/test")).isNotNull();assertThat(GoogleAvatar.safe(null)).isNull();
    }
    @Test void resetResendExpiryAndRegistrationProofCannotBeReused()throws Exception{
        var first=sent();String old=code.get();var proof=reset.verify(first.challengeId(),old);
        jdbc.update("UPDATE dbo.PasswordResetChallenge SET ResendAt=DATEADD(second,-1,SYSUTCDATETIME()) WHERE ChallengeID=?",first.challengeId());
        var second=sent();assertThatThrownBy(()->reset.complete(proof.verificationToken,next,next)).isInstanceOf(RegistrationException.class);
        jdbc.update("UPDATE dbo.PasswordResetChallenge SET ExpiresAt=DATEADD(second,-1,SYSUTCDATETIME()) WHERE ChallengeID=?",second.challengeId());assertThatThrownBy(()->reset.verify(second.challengeId(),code.get())).isInstanceOf(RegistrationException.class);
        assertThatThrownBy(()->reset.complete(Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]),next,next)).isInstanceOf(RegistrationException.class);
        assertThat(auth.current(id,session.family).hasPassword()).isTrue();
    }
    @Test void simultaneousResetOnlyOneCommitsAndRefreshCannotRestoreRevokedSession()throws Exception{
        var s=sent();var proof=reset.verify(s.challengeId(),code.get());
        try(var pool=Executors.newFixedThreadPool(3)){
            Callable<Boolean> change=()->{try{reset.complete(proof.verificationToken,next,next);return true;}catch(RegistrationException e){return false;}};
            var one=pool.submit(change);var two=pool.submit(change);var refresh=pool.submit(()->{try{return auth.refresh(session.refresh);}catch(AuthFailure e){return null;}});
            assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);var rotated=refresh.get(15,TimeUnit.SECONDS);
            unavailable();if(rotated!=null)assertThatThrownBy(()->auth.refresh(rotated.refresh)).isInstanceOf(AuthFailure.class);
        }
    }
    @Test void occupiedSubjectAndLastMethodAndLockedAccountAreRejected(){
        String occupied=prefix+"other";jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,GoogleSubject,EmailVerified) VALUES(?,?,?,'CUSTOMER','ACTIVE',?,1)","Other",prefix+"other@example.test",(prefix+"other@example.test").toUpperCase(Locale.ROOT),occupied);
        try{var b=security.prepare(id,session.family,AccountSecurity.Purpose.LINK_GOOGLE,current,ip());assertThatThrownBy(()->security.link(b,new GoogleIdentity(occupied,email,true,"An"))).isInstanceOf(GoogleFailure.class);}
        finally{jdbc.update("DELETE dbo.Account WHERE GoogleSubject=?",occupied);}
        jdbc.update("UPDATE dbo.Account SET PasswordHash=NULL,GoogleSubject=? WHERE AccountID=?",prefix,id);
        assertThatThrownBy(()->security.unlink(id,session.family,current,ip())).isInstanceOf(RegistrationException.class);
        var b=security.prepare(id,session.family,AccountSecurity.Purpose.SET_PASSWORD,null,ip());String f=flows.beginSecurity(null,b,AccountSecurity.Purpose.SET_PASSWORD);verified(f,new GoogleIdentity(prefix,email,true,"An",null,Instant.now()));
        flows.completeSecurity(f,id,session.family);auth.logout(session.refresh);assertThatThrownBy(()->flows.setupPassword(f,id,session.family,next,next)).isInstanceOf(AuthFailure.class);
        assertThat(jdbc.queryForObject("SELECT PasswordHash FROM dbo.Account WHERE AccountID=?",String.class,id)).isNull();
    }
    @Test void refreshReadBeforeSecurityChangeMustRereadAfterWaitingForAccount()throws Exception{
        var read=new CountDownLatch(1);var release=new CountDownLatch(1);
        doAnswer(call->{if(Thread.currentThread().getName().equals("profile-refresh-race")){read.countDown();if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Test lock timeout");}return call.callRealMethod();}).when(store).account(id,true);
        try(var pool=Executors.newSingleThreadExecutor(r->new Thread(r,"profile-refresh-race"))){
            var future=pool.submit(()->{try{auth.refresh(session.refresh);return true;}catch(AuthFailure e){return false;}});
            try{assertThat(read.await(5,TimeUnit.SECONDS)).isTrue();security.change(id,session.family,current,next,next,ip());}finally{release.countDown();}
            assertThat(future.get(10,TimeUnit.SECONDS)).isFalse();unavailable();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND TokenFamilyID=? AND Status='ACTIVE'",Integer.class,id,session.family)).isZero();
        }
    }
    @Test void httpPasswordChangeReplacesFamilyAndRequiresMatchingRefreshCookie()throws Exception{
        String oldToken=token();var independent=auth.login(email,current,ip());
        String body="{\"currentPassword\":\"  Mật khẩu 123🌟  \",\"newPassword\":\"Mật khẩu 67890\",\"confirmPassword\":\"Mật khẩu 67890\"}";
        mvc.perform(post("/api/auth/account/password").with(csrf()).header("Authorization","Bearer "+oldToken).cookie(new jakarta.servlet.http.Cookie("cinema_refresh",independent.refresh)).contentType("application/json").content(body)).andExpect(status().isConflict());
        var result=mvc.perform(post("/api/auth/account/password").with(csrf()).header("Authorization","Bearer "+oldToken).cookie(new jakarta.servlet.http.Cookie("cinema_refresh",session.refresh)).contentType("application/json").content(body)).andExpect(status().isOk()).andExpect(jsonPath("$.accessToken").isString()).andExpect(jsonPath("$.sessionFamily").isString()).andExpect(jsonPath("$.replacesFamily").value(session.family.toString())).andExpect(jsonPath("$.user.hasPassword").value(true)).andReturn().getResponse();
        String newToken=com.jayway.jsonpath.JsonPath.read(result.getContentAsString(),"$.accessToken");
        var cookie=result.getCookie("cinema_refresh");assertThat(cookie!=null&&cookie.isHttpOnly()&&cookie.getSecure()).isTrue();
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+newToken)).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+oldToken)).andExpect(status().isUnauthorized());
        assertThatThrownBy(()->auth.refresh(independent.refresh)).isInstanceOf(AuthFailure.class);
        assertThat(auth.refresh(cookie.getValue()).user.hasPassword()).isTrue();
    }
}
