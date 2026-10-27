package com.ngtoan.cinema;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.registration.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthenticationIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired AuthService auth;
    @Autowired RegistrationService registration;
    @Autowired RegistrationPolicy policy;
    @Autowired JdbcTemplate jdbc;
    @Autowired PasswordEncoder encoder;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean Clock clock;
    @MockitoBean RegistrationEmail sender;
    String email,password="  Mật khẩu 123🌟  ";long id;
    @BeforeEach void setup() {
        email="auth-"+UUID.randomUUID()+"@example.test";
        policy.setHmacSecret("auth-test-only-hmac-key-at-least-32bytes");
        var code=new java.util.concurrent.atomic.AtomicReference<String>();
        doAnswer(i->{code.set(i.getArgument(1));return null;}).when(sender).send(eq(email),anyString(),anyInt());
        var challenge=registration.send("Nguyễn An",email,"0912345678",LocalDate.of(2000,1,1),password,password,UUID.randomUUID().toString());
        var proof=registration.verify(challenge.challengeId(),code.get());
        id=registration.register("Nguyễn An",email,"0912345678",LocalDate.of(2000,1,1),password,password,proof.verificationToken).accountId();
    }
    @AfterEach void clean() {
        jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);
        jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);
        jdbc.update("DELETE dbo.RegistrationChallenge WHERE NormalizedEmail=?",email.toUpperCase(Locale.ROOT));
    }
    AuthService.Session login() {return auth.login("  "+email.toUpperCase(Locale.ROOT)+"  ",password,UUID.randomUUID().toString());}
    void denied(org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {assertThatThrownBy(action).isInstanceOfSatisfying(AuthFailure.class,e->assertThat(e.status).isEqualTo(401));}
    @Test void registrationPbkdf2UnicodeAndSpacesAndNoTruncation() {
        assertThat(login().user.accountId()).isEqualTo(Long.toString(id));
        denied(()->auth.login(email,password.strip(),"bad-spaces"));
        denied(()->auth.login(email,password+"x","bad-suffix"));
        denied(()->auth.login("missing-"+email,password,"missing"));
        assertThat(jdbc.queryForObject("SELECT PasswordHash FROM dbo.Account WHERE AccountID=?",String.class,id)).startsWith("{pbkdf2}");
    }
    @Test void passwordBeyond72BytesIsNotTruncatedAndAbsoluteExpiryIsEnforced() {
        String longPassword="A1"+"🌟".repeat(18);
        jdbc.update("UPDATE dbo.Account SET PasswordHash=? WHERE AccountID=?",encoder.encode(longPassword),id);
        var session=auth.login(email,longPassword,UUID.randomUUID().toString());
        denied(()->auth.login(email,"A1"+"🌟".repeat(17)+"✨",UUID.randomUUID().toString()));
        doReturn(session.expires.plusSeconds(1)).when(clock).instant();
        denied(()->auth.refresh(session.refresh));denied(()->auth.current(id,session.family));
    }    @Test void rotationHashAbsoluteExpiryAndReplayRevocationCommit() {
        var first=login();var child=auth.refresh(first.refresh);
        assertThat(child.expires).isEqualTo(first.expires);
        assertThat(child.refresh).isNotEqualTo(first.refresh);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT RefreshTokenHash FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",byte[].class,id)).isEqualTo(AuthService.hash(child.refresh));
        denied(()->auth.refresh(first.refresh));
        denied(()->auth.current(id,first.family));
        denied(()->auth.refresh(child.refresh));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='REVOKED'",Integer.class,id)).isEqualTo(2);
    }
    @Test void logoutLockAndRoleChangesAreImmediate() {
        var s=login();
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",id);
        assertThat(auth.current(id,s.family).role()).isEqualTo("ADMIN");
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",id);
        assertThat(auth.current(id,s.family).role()).isEqualTo("CUSTOMER");
        jdbc.update("UPDATE dbo.Account SET Status='LOCKED' WHERE AccountID=?",id);denied(()->auth.current(id,s.family));denied(this::login);
        jdbc.update("UPDATE dbo.Account SET Status='PENDING_VERIFICATION',EmailVerified=0 WHERE AccountID=?",id);denied(this::login);
        jdbc.update("UPDATE dbo.Account SET Status='ACTIVE',EmailVerified=1,PasswordHash=NULL,GoogleSubject=? WHERE AccountID=?",UUID.randomUUID().toString(),id);denied(this::login);
        auth.logout(s.refresh);denied(()->auth.current(id,s.family));
    }
    @Test void independentConnectionsRefreshRaceRevokesFamily() throws Exception {
        var first=login();var gate=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            Callable<Boolean> refresh=()->{gate.await(10,TimeUnit.SECONDS);try{auth.refresh(first.refresh);return true;}catch(AuthFailure e){return false;}};
            var a=pool.submit(refresh);var b=pool.submit(refresh);
            assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        denied(()->auth.current(id,first.family));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,id)).isZero();
    }
    @Test void refreshLogoutRaceAlwaysEndsRevoked() throws Exception {
        var first=login();var gate=new CyclicBarrier(2);
        try(var pool=Executors.newFixedThreadPool(2)) {
            var a=pool.submit(()->{gate.await(10,TimeUnit.SECONDS);try{auth.refresh(first.refresh);}catch(AuthFailure ignored){}return true;});
            var b=pool.submit(()->{gate.await(10,TimeUnit.SECONDS);auth.logout(first.refresh);return true;});
            a.get(20,TimeUnit.SECONDS);b.get(20,TimeUnit.SECONDS);
        }
        denied(()->auth.current(id,first.family));
    }
}
