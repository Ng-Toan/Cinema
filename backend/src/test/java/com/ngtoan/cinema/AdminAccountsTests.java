package com.ngtoan.cinema;

import com.ngtoan.cinema.application.admin.*;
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
import org.springframework.test.context.bean.override.mockito.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AdminAccountsTests extends SqlServerIntegrationSupport {
    @Autowired MockMvc mvc; @Autowired JdbcTemplate jdbc; @Autowired AuthService auth; @Autowired AdminAccounts admin;
    @Autowired AccountSecurity security; @Autowired GoogleFlows flows; @Autowired PasswordReset reset; @Autowired RegistrationPolicy policy;
    @Autowired JwtEncoder jwt;
    @MockitoSpyBean PasswordEncoder passwords;
    @MockitoSpyBean AuthStore store;
    @MockitoSpyBean AdminAccountStore accounts;
    @MockitoBean ResetEmail emailSender;
    List<Long> ids=new ArrayList<>();String prefix,email;long actorId,customerId,otherAdmin,pendingId;
    AuthService.Session actorSession,customerSession;AdminAccounts.Actor actor;String password="Admin test 12345";
    @BeforeEach void setup(){
        prefix="admin-"+UUID.randomUUID();email=prefix+"@example.test";
        actorId=create("Admin","ADMIN","ACTIVE",prefix+"-actor@example.test");
        otherAdmin=create("Admin Two","ADMIN","ACTIVE",prefix+"-other@example.test");
        customerId=create("Nguyễn Ánh %_[ "+prefix,"CUSTOMER","ACTIVE",email);
        pendingId=create("Pending "+prefix,"CUSTOMER","PENDING_VERIFICATION",prefix+"-pending@example.test");
        actorSession=auth.login(prefix+"-actor@example.test",password,ip());customerSession=auth.login(email,password,ip());actor=new AdminAccounts.Actor(actorId,actorSession.family);
        policy.setHmacSecret("isolated-admin-reset-key-at-least-32-characters");
    }
    long create(String name,String role,String status,String email){jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Phone,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'0912345678',?,?,?,1)",name,email,email.toUpperCase(Locale.ROOT),role,status,passwords.encode(password));long id=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);ids.add(id);return id;}
    @AfterEach void cleanup(){for(long id:ids){jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='Account' AND TargetReference=?",Long.toString(id));jdbc.update("DELETE dbo.PasswordResetChallenge WHERE AccountID=?",id);jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);}for(long id:ids)jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}
    String ip(){return UUID.randomUUID().toString();}
    org.springframework.test.web.servlet.request.RequestPostProcessor csrf(){return r->{String token=UUID.randomUUID().toString();r.setCookies(new jakarta.servlet.http.Cookie("XSRF-TOKEN",token));r.addHeader("X-XSRF-TOKEN",token);return r;};}
    String token(long id,AuthService.Session session){return jwt.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(id)).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(900)).claim("family",session.family.toString()).build())).getTokenValue();}
    String bearer(){return "Bearer "+token(actorId,actorSession);}
    AdminAccounts.View change(boolean lock){var v=admin.detail(actor,customerId);return admin.change(actor,customerId,lock,"  Kiểm tra trạng thái  ",v.status().name(),v.revision());}
    @Test void allEndpointsEnforceCurrentAdminAndCsrfAndNoStore()throws Exception{
        var response=mvc.perform(get("/api/auth/csrf")).andReturn().getResponse();
        for(String path:List.of("/api/admin/accounts","/api/admin/accounts/"+customerId)){
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
            mvc.perform(get(path).header("Authorization","Bearer "+token(customerId,customerSession))).andExpect(status().isForbidden());
            mvc.perform(get(path).header("Authorization",bearer())).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"));
        }
        for(String action:List.of("lock","unlock")){
            String path="/api/admin/accounts/"+customerId+"/"+action;
            mvc.perform(post(path).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
            mvc.perform(post(path).with(csrf()).header("Authorization","Bearer "+token(customerId,customerSession)).contentType("application/json").content("{}")).andExpect(status().isForbidden());
            mvc.perform(post(path).header("Authorization",bearer()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        }
        assertThat(response.getCookie("XSRF-TOKEN").getPath()).isEqualTo("/api");
        String csrfToken=com.jayway.jsonpath.JsonPath.read(response.getContentAsString(),"$.token");
        mvc.perform(post("/api/admin/accounts/"+customerId+"/lock").cookie(response.getCookie("XSRF-TOKEN")).header("X-XSRF-TOKEN",csrfToken).header("Authorization",bearer()).contentType("application/json").content("{\"reason\":\"test\",\"expectedState\":\"ACTIVE\",\"revision\":\"0\"}")).andExpect(status().isOk());
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",actorId);
        mvc.perform(get("/api/admin/accounts").header("Authorization",bearer())).andExpect(status().isForbidden());
    }
    @Test void dtoAllowlistAndValidationAndLiteralUnicodeSearch()throws Exception{
        String body=mvc.perform(get("/api/admin/accounts/"+customerId).header("Authorization",bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.accountId").value(Long.toString(customerId))).andExpect(jsonPath("$.hasPassword").value(true)).andExpect(jsonPath("$.googleLinked").value(false)).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("passwordHash","googleSubject","securityVersion","refresh","tokenHash");
        for(String keyword:List.of("Nguyễn Ánh %_[",email,"0912345678","%_["))mvc.perform(get("/api/admin/accounts").param("keyword",keyword).param("role","CUSTOMER").param("status","ACTIVE").header("Authorization",bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].accountId").value(Long.toString(customerId)));
        for(String[] invalid:List.of(new String[]{"page","-1"},new String[]{"size","101"},new String[]{"size","0"},new String[]{"role","OWNER"},new String[]{"status","DELETED"},new String[]{"sort","passwordHash,asc"},new String[]{"sort","email,sideways"},new String[]{"keyword","a".repeat(101)},new String[]{"page","2147483647"}))mvc.perform(get("/api/admin/accounts").param(invalid[0],invalid[1]).header("Authorization",bearer())).andExpect(status().isBadRequest());
        for(String sort:List.of("fullName","email","phone","role","status","createdAt"))mvc.perform(get("/api/admin/accounts").param("sort",sort+",asc").param("keyword",prefix).param("size","1").header("Authorization",bearer())).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(4)).andExpect(jsonPath("$.items.length()").value(1));
        var q=new AdminAccounts.Query(prefix,null,null,0,2,"phone",true);var first=admin.list(actor,q);var second=admin.list(actor,new AdminAccounts.Query(prefix,null,null,1,2,"phone",true));
        assertThat(first.items().stream().map(AdminAccounts.View::accountId).toList()).doesNotContainAnyElementsOf(second.items().stream().map(AdminAccounts.View::accountId).toList());
    }
    @Test void protectedTargetsPendingAndReasonAndConflictAreRejected()throws Exception{
        for(long id:List.of(actorId,otherAdmin))assertThatThrownBy(()->admin.change(actor,id,true,"reason","ACTIVE","0")).isInstanceOf(AdminAccounts.Failure.class).extracting(e->((AdminAccounts.Failure)e).status).isEqualTo(403);
        assertThatThrownBy(()->admin.change(actor,pendingId,false,"reason","LOCKED","0")).isInstanceOf(AdminAccounts.Failure.class);
        for(String reason:List.of(" ","\u00a0","a".repeat(1001)))assertThatThrownBy(()->admin.change(actor,customerId,true,reason,"ACTIVE","0")).isInstanceOf(AdminAccounts.Failure.class);
        mvc.perform(post("/api/admin/accounts/"+pendingId+"/unlock").with(csrf()).header("Authorization",bearer()).contentType("application/json").content("{\"reason\":\"test\",\"expectedState\":\"LOCKED\",\"revision\":\"0\"}")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("invalid_transition"));
        change(true);change(false);
        mvc.perform(post("/api/admin/accounts/"+customerId+"/lock").with(csrf()).header("Authorization",bearer()).contentType("application/json").content("{\"reason\":\"old request\",\"expectedState\":\"ACTIVE\",\"revision\":\"0\"}")).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetReference=?",Integer.class,Long.toString(customerId))).isEqualTo(2);
    }
    @Test void lockRevokesAllFamiliesUnlockRequiresFreshLoginAndAuditIsAtomic()throws Exception{
        String old=token(customerId,customerSession);var second=auth.login(email,password,ip());
        long version=jdbc.queryForObject("SELECT SecurityVersion FROM dbo.Account WHERE AccountID=?",Long.class,customerId);
        var locked=change(true);assertThat(locked.lastStatusChange().reason()).isEqualTo("Kiểm tra trạng thái");assertThat(locked.lastStatusChange().action()).isEqualTo("ACCOUNT_ACTIVE_TO_LOCKED");
        assertThat(jdbc.queryForObject("SELECT ActorAccountID FROM dbo.AuditRecord WHERE AuditRecordID=?",Long.class,Long.parseLong(locked.revision()))).isEqualTo(actorId);
        for(String raw:List.of(customerSession.refresh,second.refresh))assertThatThrownBy(()->auth.refresh(raw)).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(()->auth.login(email,password,ip())).isInstanceOf(AuthFailure.class);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+old)).andExpect(status().isUnauthorized());
        change(false);assertThat(jdbc.queryForObject("SELECT SecurityVersion FROM dbo.Account WHERE AccountID=?",Long.class,customerId)).isEqualTo(version+2);
        assertThatThrownBy(()->auth.refresh(customerSession.refresh)).isInstanceOf(AuthFailure.class);
        mvc.perform(get("/api/auth/me").header("Authorization","Bearer "+old)).andExpect(status().isUnauthorized());
        assertThat(auth.login(email,password,ip()).family).isNotEqualTo(customerSession.family);
    }
    @Test void auditFailureRollsBackStatusVersionAndRevocation(){
        doThrow(new IllegalStateException("test audit failure")).when(accounts).audit(any());
        assertThatThrownBy(()->change(true)).isInstanceOf(RuntimeException.class);
        assertThat(admin.detail(actor,customerId).status().name()).isEqualTo("ACTIVE");assertThat(admin.detail(actor,customerId).revision()).isEqualTo("0");
        assertThat(auth.current(customerId,customerSession.family)).isNotNull();assertThat(jdbc.queryForObject("SELECT SecurityVersion FROM dbo.Account WHERE AccountID=?",Long.class,customerId)).isZero();
    }
    @Test void twoAdminsCompetingProduceOneAudit()throws Exception{
        var other=auth.login(prefix+"-other@example.test",password,ip());var actor2=new AdminAccounts.Actor(otherAdmin,other.family);
        try(var pool=Executors.newFixedThreadPool(2)){
            var gate=new CountDownLatch(1);Callable<Boolean> call=()->{gate.await();try{admin.change(Thread.currentThread().getName().endsWith("1")?actor:actor2,customerId,true,"race","ACTIVE","0");return true;}catch(AdminAccounts.Failure e){assertThat(e.status).isEqualTo(409);return false;}};
            var one=pool.submit(call);var two=pool.submit(call);gate.countDown();assertThat(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuditRecord WHERE TargetReference=?",Integer.class,Long.toString(customerId))).isEqualTo(1);
    }
    // Pause only the worker immediately before Account lock, then commit moderation first.
    void delayedAccount(Runnable work,Runnable competing) throws Exception {delayedAccount(work,competing,1);}
    void delayedAccount(Runnable work,Runnable competing,int occurrence) throws Exception {
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<Thread> worker=new AtomicReference<>();AtomicInteger seen=new AtomicInteger();
        doAnswer(i->{if(Thread.currentThread()==worker.get()&&i.<Long>getArgument(0)==customerId&&Boolean.TRUE.equals(i.getArgument(1))&&seen.incrementAndGet()==occurrence){entered.countDown();if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}return i.callRealMethod();}).when(store).account(anyLong(),anyBoolean());
        try(var pool=Executors.newSingleThreadExecutor()){
            var task=pool.submit(()->{worker.set(Thread.currentThread());work.run();});
            try{assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();competing.run();}finally{release.countDown();}
            task.get(20,TimeUnit.SECONDS);
        }
    }
    @Test void inFlightPasswordLoginCannotSurviveLockUnlock()throws Exception{
        delayedAccount(()->assertThatThrownBy(()->auth.login(email,password,ip())).isInstanceOf(AuthFailure.class),()->{change(true);change(false);});
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,customerId)).isZero();
    }
    @Test void inFlightRefreshCannotResurrectRevokedFamily()throws Exception{
        delayedAccount(()->assertThatThrownBy(()->auth.refresh(customerSession.refresh)).isInstanceOf(AuthFailure.class),()->{change(true);change(false);});
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,customerId)).isZero();
    }
    @Test void passwordChangeAndResetAndGoogleProofsCannotRestoreAfterLockUnlock()throws Exception{
        var code=new AtomicReference<String>();doAnswer(i->{code.set(i.getArgument(1));return null;}).when(emailSender).send(eq(email),anyString(),anyInt());
        var challenge=reset.send(email,ip());for(int i=0;i<100&&code.get()==null;i++)Thread.sleep(20);assertThat(code.get()).isNotNull();
        for(int i=0;i<100&&!"ACTIVE".equals(jdbc.queryForObject("SELECT Status FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",String.class,challenge.challengeId()));i++)Thread.sleep(20);
        var proof=reset.verify(challenge.challengeId(),code.get());
        var binding=security.prepare(customerId,customerSession.family,AccountSecurity.Purpose.LINK_GOOGLE,password,ip());
        delayedAccount(()->assertThatThrownBy(()->security.change(customerId,customerSession.family,password,"New test 12345","New test 12345",ip())).isInstanceOf(AuthFailure.class),()->{change(true);change(false);},2);
        assertThatThrownBy(()->security.link(binding,new GoogleIdentity(prefix,email,true,"An"))).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(()->reset.complete(proof.verificationToken,"New test 12345","New test 12345")).isInstanceOf(RuntimeException.class);
        assertThat(auth.login(email,password,ip())).isNotNull();
    }
    @Test void googleLoginAndSetupWaitingAcrossLockUnlockFail()throws Exception{
        jdbc.update("UPDATE dbo.Account SET GoogleSubject=?,PasswordHash=NULL WHERE AccountID=?",prefix,customerId);
        String flow=flows.begin(null,null,"/");var f=flows.find(flow);flows.authorize(f);flows.validating(f);flows.verified(f,new GoogleIdentity(prefix,email,true,"An"));
        String setup=flows.beginSecurity(null,security.prepare(customerId,customerSession.family,AccountSecurity.Purpose.SET_PASSWORD,null,ip()),AccountSecurity.Purpose.SET_PASSWORD);var sf=flows.find(setup);flows.authorize(sf);flows.validating(sf);flows.verified(sf,new GoogleIdentity(prefix,email,true,"An"));flows.completeSecurity(setup,customerId,customerSession.family);
        change(true);assertThatThrownBy(()->auth.googleLogin(new GoogleIdentity(prefix,email,true,"An"))).isInstanceOf(GoogleFailure.class);change(false);
        assertThatThrownBy(()->flows.complete(flow,null)).isInstanceOf(GoogleFailure.class);
        assertThatThrownBy(()->security.setupRecent(customerId,customerSession.family,"New test 12345","New test 12345")).isInstanceOf(AuthFailure.class);
        assertThat(auth.googleLogin(new GoogleIdentity(prefix,email,true,"An"))).isNotNull();
    }
    @Test void setupAlreadyHashingCannotCreateReplacementAfterModeration()throws Exception{
        jdbc.update("UPDATE dbo.Account SET GoogleSubject=?,PasswordHash=NULL WHERE AccountID=?",prefix,customerId);
        String flow=flows.begin(null,null,"/");var f=flows.find(flow);flows.authorize(f);flows.validating(f);flows.verified(f,new GoogleIdentity(prefix,email,true,"An"));
        var google=flows.complete(flow,null).session;
        delayedAccount(()->assertThatThrownBy(()->security.setupRecent(customerId,google.family,"New test 12345","New test 12345")).isInstanceOf(AuthFailure.class),()->{change(true);change(false);},2);
        assertThat(jdbc.queryForObject("SELECT PasswordHash FROM dbo.Account WHERE AccountID=?",String.class,customerId)).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession WHERE AccountID=? AND Status='ACTIVE'",Integer.class,customerId)).isZero();
    }
    @Test void resetAlreadyHashingCannotRestoreAccessAfterModeration()throws Exception{
        var code=new AtomicReference<String>();doAnswer(i->{code.set(i.getArgument(1));return null;}).when(emailSender).send(eq(email),anyString(),anyInt());
        var challenge=reset.send(email,ip());for(int i=0;i<100&&code.get()==null;i++)Thread.sleep(20);
        for(int i=0;i<100&&!"ACTIVE".equals(jdbc.queryForObject("SELECT Status FROM dbo.PasswordResetChallenge WHERE ChallengeID=?",String.class,challenge.challengeId()));i++)Thread.sleep(20);
        var proof=reset.verify(challenge.challengeId(),code.get());
        delayedAccount(()->assertThatThrownBy(()->reset.complete(proof.verificationToken,"New test 12345","New test 12345")).isInstanceOf(RegistrationException.class),()->{change(true);change(false);},2);
        assertThat(auth.login(email,password,ip())).isNotNull();
    }
    @Test void actorRoleRevokedWhileWaitingIsCheckedInTransaction()throws Exception{
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicReference<Thread> worker=new AtomicReference<>();
        doAnswer(i->{if(Thread.currentThread()==worker.get()&&i.<Long>getArgument(0)==actorId&&Boolean.TRUE.equals(i.getArgument(1))){entered.countDown();release.await(15,TimeUnit.SECONDS);}return i.callRealMethod();}).when(store).account(anyLong(),anyBoolean());
        try(var pool=Executors.newSingleThreadExecutor()){
            var task=pool.submit(()->{worker.set(Thread.currentThread());assertThatThrownBy(()->admin.change(actor,customerId,true,"test","ACTIVE","0")).isInstanceOf(AdminAccounts.Failure.class);});
            try{assertThat(entered.await(10,TimeUnit.SECONDS)).isTrue();jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",actorId);}finally{release.countDown();}task.get(20,TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.Account WHERE AccountID=?",String.class,customerId)).isEqualTo("ACTIVE");
    }
}
