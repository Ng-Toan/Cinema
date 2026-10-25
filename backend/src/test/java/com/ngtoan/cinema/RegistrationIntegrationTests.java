package com.ngtoan.cinema;

import com.ngtoan.cinema.application.registration.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@org.springframework.boot.test.context.SpringBootTest
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class RegistrationIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired RegistrationService service;
    @Autowired JdbcTemplate jdbc;
    @Autowired RegistrationPolicy policy;
    @MockitoSpyBean PasswordEncoder encoder;
    @Autowired PlatformTransactionManager manager;
    @Autowired Flyway flyway;
    @MockitoBean RegistrationEmail emailSender;
    @MockitoBean Clock clock;
    @MockitoSpyBean SecureRandom random;
    final AtomicReference<Instant> time=new AtomicReference<>();
    String prefix, email, ip;
    final String password="A1"+"🌟".repeat(18);
    @BeforeEach void setup() {
        prefix="reg-"+UUID.randomUUID().toString().substring(0,12);
        email=prefix+"@example.test";ip=UUID.randomUUID().toString();
        time.set(Instant.parse("2026-10-21T17:30:00Z"));
        when(clock.instant()).thenAnswer(i->time.get());
        when(clock.withZone(any())).thenAnswer(i->Clock.fixed(time.get(),i.getArgument(0)));
        doReturn(1234).when(random).nextInt(1_000_000);
        policy.setHmacSecret("isolated-test-secret-never-production-32bytes");
    }
    @AfterEach void clean() {
        jdbc.update("DELETE dbo.Account WHERE NormalizedEmail LIKE ?",prefix.toUpperCase(Locale.ROOT)+"%");
        jdbc.update("DELETE dbo.RegistrationChallenge WHERE NormalizedEmail LIKE ?",prefix.toUpperCase(Locale.ROOT)+"%");
    }
    RegistrationService.Sent send() { return sendTo(email,ip); }
    RegistrationService.Sent sendTo(String target,String address) { return service.send("Nguyễn An",target,"0912345678",LocalDate.of(2000,2,29),password,password,address); }
    RegistrationService.Verified proof() { return service.verify(send().challengeId(),"001234"); }
    String detailsJson() {
        return "{\"fullName\":\"Nguyễn An\",\"email\":\""+email+"\",\"phone\":\"0912345678\",\"dateOfBirth\":\"2000-02-29\",\"password\":\"Spaces password 123\",\"confirmPassword\":\"Spaces password 123\"}";
    }
    RegistrationService.Registered register(String token,String target) {
        return service.register("  Nguyễn   Ánh-Đào  ",target,"0912345678",LocalDate.of(2000,2,29),password,password,token);
    }
    void advance(long seconds) { time.updateAndGet(v->v.plusSeconds(seconds)); }
    void error(String code,org.assertj.core.api.ThrowableAssert.ThrowingCallable action) {
        assertThatThrownBy(action).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.code).isEqualTo(code));
    }
    @Test void sendingAndVerifyingDoNotCreateAccountOrStoreClearCredentials() {
        doAnswer(invocation->{ assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();assertThat(invocation.getArgument(1,String.class)).hasSize(6).startsWith("00");return null; }).when(emailSender).send(anyString(),anyString(),anyInt());
        var sent=send();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isZero();
        var verified=service.verify(sent.challengeId(),"001234");
        verify(encoder,never()).encode(any());
        var row=jdbc.queryForMap("SELECT * FROM dbo.RegistrationChallenge WHERE ChallengeID=?",sent.challengeId());
        assertThat((byte[])row.get("CodeHash")).hasSize(32).isNotEqualTo("001234".getBytes(StandardCharsets.UTF_8));
        assertThat((byte[])row.get("TokenHash")).hasSize(32).isNotEqualTo(verified.verificationToken.getBytes(StandardCharsets.UTF_8));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isZero();
    }
    @Test void invalidProfileCannotReserveOrSendOtpThroughHttp() throws Exception {
        for(String invalid:List.of("{\"email\":\""+email+"\"}",detailsJson().replace("0912345678",""),detailsJson().replace("2000-02-29","2020-01-01"),detailsJson().replace("Spaces password 123","Short1"))) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/registration/otp").contentType("application/json").content(invalid))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isBadRequest());
        }
        verifyNoInteractions(emailSender);verify(encoder,never()).encode(any());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isZero();
    }
    @Test void invalidProofCannotTriggerHashingAndChangedProfileIsRevalidated() {
        error("VERIFICATION_INVALID",()->register("x".repeat(43),email));
        verify(encoder,never()).encode(any());
        String token=proof().verificationToken;
        error("VALIDATION",()->service.register("Nguyễn An",email,"",LocalDate.of(2000,2,29),password,password,token));
        verify(encoder,never()).encode(any());
        assertThat(register(token,email)).isNotNull();
    }
    @Test void proofExpiryDuringHashingIsRecheckedBeforeCreatingAccount() {
        String token=proof().verificationToken;
        doAnswer(invocation->{advance(600);return invocation.callRealMethod();}).when(encoder).encode(any());
        error("VERIFICATION_INVALID",()->register(token,email));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isZero();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",String.class,email.toUpperCase(Locale.ROOT))).isEqualTo("VERIFIED");
    }
    @Test void realHttpPipelineReturnsProofOnceAndCreatesOnlyCustomer() throws Exception {
        var post=org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/registration/otp").contentType("application/json").content(detailsJson());
        var sent=mvc.perform(post).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn();
        String id=com.jayway.jsonpath.JsonPath.read(sent.getResponse().getContentAsString(),"$.challengeId");
        var verified=mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/registration/otp/verify")
            .contentType("application/json").content("{\"challengeId\":\""+id+"\",\"code\":\"001234\"}"))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("Cache-Control","no-store")).andReturn();
        String token=com.jayway.jsonpath.JsonPath.read(verified.getResponse().getContentAsString(),"$.verificationToken");
        String payload="{\"phone\":\"0912345678\",\"fullName\":\"Nguyễn An\",\"email\":\""+email+"\",\"dateOfBirth\":\"2000-02-29\",\"password\":\"Spaces password 123\",\"confirmPassword\":\"Spaces password 123\",\"verificationToken\":\""+token+"\",\"role\":\"ADMIN\"}";
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/register").contentType("application/json").content(payload))
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isCreated())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.passwordHash").doesNotExist());
        assertThat(jdbc.queryForObject("SELECT Role FROM dbo.Account WHERE NormalizedEmail=?",String.class,email.toUpperCase(Locale.ROOT))).isEqualTo("CUSTOMER");
    }
    @Test void registrationCreatesSafeCustomerAndRoundTripsDateAndUnicodePassword() {
        var result=register(proof().verificationToken,email);
        var row=jdbc.queryForMap("SELECT * FROM dbo.Account WHERE AccountID=?",result.accountId());
        assertThat(row.get("Role")).isEqualTo("CUSTOMER");assertThat(row.get("Status")).isEqualTo("ACTIVE");
        assertThat(row.get("EmailVerified")).isEqualTo(true);assertThat(row.get("GoogleSubject")).isNull();assertThat(row.get("Phone")).isEqualTo("0912345678");
        assertThat(row.get("FullName")).isEqualTo("Nguyễn Ánh-Đào");assertThat(row.get("DateOfBirth").toString()).isEqualTo("2000-02-29");
        assertThat(encoder.matches(password,(String)row.get("PasswordHash"))).isTrue();
        assertThat(encoder.matches(password.substring(0,password.length()-2),(String)row.get("PasswordHash"))).isFalse();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",String.class,email.toUpperCase(Locale.ROOT))).isEqualTo("USED");
    }
    @Test void fiveWrongAttemptsCommitAndLockTheChallenge() {
        var id=send().challengeId();
        for(int i=1;i<=5;i++) { error(i==5?"OTP_LOCKED":"OTP_INVALID",()->service.verify(id,"000000"));
            assertThat(jdbc.queryForObject("SELECT FailedAttempts FROM dbo.RegistrationChallenge WHERE ChallengeID=?",Integer.class,id)).isEqualTo(i); }
        error("OTP_LOCKED",()->service.verify(id,"001234"));
    }
    @Test void expirationAndSingleVerificationAreEnforced() {
        var id=send().challengeId();advance(300);error("OTP_EXPIRED",()->service.verify(id,"001234"));
        var next=send().challengeId();service.verify(next,"001234");error("OTP_UNAVAILABLE",()->service.verify(next,"001234"));
    }
    @Test void resendCooldownCannotBeBypassedAndReplacesPriorCode() {
        var old=send();error("RATE_LIMIT",this::send);advance(59);error("RATE_LIMIT",this::send);
        advance(1);var next=send();error("OTP_UNAVAILABLE",()->service.verify(old.challengeId(),"001234"));
        assertThat(service.verify(next.challengeId(),"001234")).isNotNull();
    }
    @Test void emailHourlyLimitPersistsAcrossNewChallengesAndIpChanges() {
        for(int i=0;i<5;i++) { sendTo(email,UUID.randomUUID().toString());advance(60); }
        error("RATE_LIMIT",this::send);advance(3300);assertThat(send()).isNotNull();
    }
    @Test void ipHourlyLimitIsSharedAcrossEmails() {
        for(int i=0;i<20;i++) sendTo(prefix+i+"@example.test",ip);
        error("RATE_LIMIT",()->sendTo(prefix+"extra@example.test",ip));
    }
    @Test void simultaneousSendAcceptsOnlyOneReservation() throws Exception {
        var outcomes=race(()->send(),()->send());
        assertThat(outcomes.stream().filter(RegistrationService.Sent.class::isInstance).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
    }
    @Test void simultaneousVerifyCreatesOnlyOneProof() throws Exception {
        var id=send().challengeId();
        var outcomes=race(()->service.verify(id,"001234"),()->service.verify(id,"001234"));
        assertThat(outcomes.stream().filter(RegistrationService.Verified.class::isInstance).count()).isEqualTo(1);
    }
    @Test void simultaneousRegisterCreatesOnlyOneAccount() throws Exception {
        String token=proof().verificationToken;
        var outcomes=race(()->register(token,email),()->register(token,email));
        assertThat(outcomes.stream().filter(RegistrationService.Registered.class::isInstance).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
    }
    @Test void uniqueEmailGuardProtectsEvenTwoIndependentProofs() throws Exception {
        String first=proof().verificationToken,second=Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[32]);
        byte[] hash=java.security.MessageDigest.getInstance("SHA-256").digest(second.getBytes(StandardCharsets.UTF_8));
        // Simulate two independently issued proofs/another writer: UNIQUE must still be final authority.
        jdbc.update("INSERT dbo.RegistrationChallenge(ChallengeID,NormalizedEmail,ClientIP,Purpose,Status,CodeHash,FailedAttempts,ExpiresAt,ResendAt,TokenHash,VerificationExpiresAt,CreatedAt,UpdatedAt) SELECT NEWID(),NormalizedEmail,ClientIP,Purpose,Status,CodeHash,FailedAttempts,ExpiresAt,ResendAt,?,VerificationExpiresAt,CreatedAt,UpdatedAt FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",hash,email.toUpperCase(Locale.ROOT));
        var outcomes=race(()->register(first,email),()->register(second,email.toUpperCase(Locale.ROOT)));
        assertThat(outcomes.stream().filter(RegistrationService.Registered.class::isInstance).count()).isEqualTo(1);
        assertThat(outcomes).contains("EMAIL_EXISTS");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.RegistrationChallenge WHERE NormalizedEmail=? AND Status='VERIFIED'",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
    }
    @Test void resendRacingVerifyOrRegisterCannotReviveOldProof() throws Exception {
        var id=send().challengeId();advance(60);
        var outcomes=race(()->send(),()->service.verify(id,"001234"));
        assertThat(outcomes.stream().filter(RegistrationService.Sent.class::isInstance).count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.RegistrationChallenge WHERE ChallengeID=?",String.class,id)).isEqualTo("INVALIDATED");
        for(var value:outcomes) if(value instanceof RegistrationService.Verified v) error("VERIFICATION_INVALID",()->register(v.verificationToken,email));
        advance(60);String token=proof().verificationToken;advance(60);
        var second=race(()->send(),()->register(token,email));
        long accounts=second.stream().filter(RegistrationService.Registered.class::isInstance).count();
        assertThat(accounts).isBetween(0L,1L);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Long.class,email.toUpperCase(Locale.ROOT))).isEqualTo(accounts);
        error("VERIFICATION_INVALID",()->register(token,email));
    }
    @Test @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void successfulPipelineDoesNotLogCredentials(org.springframework.boot.test.system.CapturedOutput output) {
        var verified=proof();register(verified.verificationToken,email);
        assertThat(output.getAll()).doesNotContain(password,verified.verificationToken,"001234",policy.getHmacSecret());
    }
    @Test void wrongEmailExpiredAndUsedProofAreRejected() {
        String token=proof().verificationToken;
        error("VERIFICATION_INVALID",()->register(token,prefix+"other@example.test"));advance(600);
        error("VERIFICATION_INVALID",()->register(token,email));advance(60);
        String fresh=proof().verificationToken;register(fresh,email);error("VERIFICATION_INVALID",()->register(fresh,email));
    }
    @Test void registrationRollbackPreservesProof() {
        String token=proof().verificationToken;
        var tx=new TransactionTemplate(manager);
        tx.executeWithoutResult(s->{ register(token,email);s.setRollbackOnly(); });
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.RegistrationChallenge WHERE NormalizedEmail=?",String.class,email.toUpperCase(Locale.ROOT))).isEqualTo("VERIFIED");
        assertThat(register(token,email)).isNotNull();
    }
    @Test void existingEmailUsesConsistentNormalizationWithoutChangingAccount() {
        register(proof().verificationToken,email);advance(60);
        error("EMAIL_EXISTS",()->sendTo("  "+email.toUpperCase(Locale.ROOT)+"  ",ip));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE NormalizedEmail=?",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
    }
    @Test void failedAndAmbiguousDeliveryInvalidateOldCodeAndCountTowardCooldown() {
        var old=send();advance(60);
        doThrow(new RegistrationException("EMAIL_UNKNOWN","Unknown",503)).when(emailSender).send(anyString(),anyString(),anyInt());
        error("EMAIL_UNKNOWN",this::send);error("OTP_UNAVAILABLE",()->service.verify(old.challengeId(),"001234"));error("RATE_LIMIT",this::send);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.RegistrationChallenge WHERE NormalizedEmail=? AND Status='UNKNOWN'",Integer.class,email.toUpperCase(Locale.ROOT))).isEqualTo(1);
    }
    @Test void deliveryFinishingAfterAnotherSendCannotReactivateOldChallenge() throws Exception {
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        doAnswer(i->{entered.countDown();if(!release.await(10,TimeUnit.SECONDS)) throw new AssertionError("test coordination timeout");return null;})
            .doNothing().when(emailSender).send(anyString(),anyString(),anyInt());
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            var first=executor.submit(()->{try{return (Object)send();}catch(RegistrationException e){return e.code;}});
            assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();advance(60);
            var second=send();release.countDown();assertThat(first.get(10,TimeUnit.SECONDS)).isEqualTo("CHALLENGE_REPLACED");
            assertThat(service.verify(second.challengeId(),"001234")).isNotNull();
        } finally { release.countDown(); }
    }
    @Test void migrationAddsNullableDateWithoutInventingLegacyBirthdays() throws Exception {
        // Apply actual V1 Account definition then actual V2 in an isolated schema, all rolled back.
        String schema="regMigration"+UUID.randomUUID().toString().replace("-","");
        String v1=new String(getClass().getResourceAsStream("/db/migration/V1__cinema_schema.sql").readAllBytes(),StandardCharsets.UTF_8);
        String v2=new String(getClass().getResourceAsStream("/db/migration/V2__registration_email_verification.sql").readAllBytes(),StandardCharsets.UTF_8);
        try(var c=flyway.getConfiguration().getDataSource().getConnection()) {
            c.setAutoCommit(false);
            try {
                var db=new JdbcTemplate(new SingleConnectionDataSource(c,true));db.execute("CREATE SCHEMA "+schema);
                String account=Arrays.stream(v1.split("(?im)^GO\\s*$")).filter(s->s.contains("CREATE TABLE [dbo].[Account]")).findFirst().orElseThrow();
                db.execute(account.replace("[dbo]","["+schema+"]"));
                db.update("INSERT "+schema+".Account(FullName,Email,NormalizedEmail,Role,Status,EmailVerified,CreatedAt,UpdatedAt) VALUES('Legacy','legacy@example.test','LEGACY@EXAMPLE.TEST','CUSTOMER','ACTIVE',1,SYSUTCDATETIME(),SYSUTCDATETIME())");
                for(String batch:v2.replace("dbo.",schema+".").split("(?im)^GO\\s*$")) if(!batch.isBlank()) db.execute(batch);
                assertThat(db.queryForObject("SELECT COUNT(*) FROM "+schema+".Account WHERE DateOfBirth IS NULL",Integer.class)).isEqualTo(1);
                db.update("UPDATE "+schema+".Account SET DateOfBirth=?",java.sql.Date.valueOf("2000-02-29"));
                assertThat(db.queryForObject("SELECT DateOfBirth FROM "+schema+".Account",java.sql.Date.class).toLocalDate()).isEqualTo(LocalDate.of(2000,2,29));
            } finally { c.rollback(); }
        }
    }
    private List<Object> race(Callable<?> a,Callable<?> b) throws Exception {
        var start=new CountDownLatch(1);
        try(var executor=Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Object>> tasks=new ArrayList<>();
            for(var call:List.of(a,b)) tasks.add(executor.submit(()->{start.await();try{return call.call();}catch(RegistrationException e){return e.code;}}));
            start.countDown();var values=new ArrayList<>();for(var task:tasks) values.add(task.get(15,TimeUnit.SECONDS));return values;
        }
    }
}
