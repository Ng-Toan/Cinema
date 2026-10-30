package com.ngtoan.cinema;

import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;

class GoogleAccountIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired AuthService auth;@Autowired JdbcTemplate jdbc;@Autowired GoogleFlows flows;
    String prefix,email,subject;
    @BeforeEach void setup(){prefix="google-"+UUID.randomUUID();email=prefix+"@example.test";subject=UUID.randomUUID().toString();}
    @AfterEach void clean(){jdbc.update("DELETE dbo.AuthSession WHERE AccountID IN (SELECT AccountID FROM dbo.Account WHERE Email LIKE ?)",prefix+"%");jdbc.update("DELETE dbo.Account WHERE Email LIKE ?",prefix+"%");}
    GoogleIdentity identity(){return new GoogleIdentity(subject,email,true,"Nguyễn An");}
    void denied(String code,org.assertj.core.api.ThrowableAssert.ThrowingCallable action){assertThatThrownBy(action).isInstanceOfSatisfying(GoogleFailure.class,e->assertThat(e.code).isEqualTo(code));}
    @Test void newGoogleAccountAndExistingSubjectKeepProfileAndLiveRole(){
        var first=auth.googleLogin(identity());long id=Long.parseLong(first.user.accountId());
        var row=jdbc.queryForMap("SELECT Role,Status,PasswordHash,Phone,DateOfBirth,EmailVerified FROM dbo.Account WHERE AccountID=?",id);
        assertThat(row.get("Role")).isEqualTo("CUSTOMER");assertThat(row.get("PasswordHash")).isNull();assertThat(row.get("Phone")).isNull();assertThat(row.get("DateOfBirth")).isNull();
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",id);
        var again=auth.googleLogin(new GoogleIdentity(subject,"changed@example.test",true,"Changed name"));
        assertThat(again.user.accountId()).isEqualTo(first.user.accountId());assertThat(again.user.email()).isEqualTo(email);assertThat(again.user.fullName()).isEqualTo("Nguyễn An");assertThat(again.user.role()).isEqualTo("ADMIN");
        auth.logout(again.refresh);assertThatThrownBy(()->auth.current(id,again.family)).isInstanceOf(AuthFailure.class);
        jdbc.update("UPDATE dbo.Account SET Status='LOCKED' WHERE AccountID=?",id);denied("account_unavailable",()->auth.googleLogin(identity()));
    }
    @Test void adminGoogleCompletionAlwaysTargetsAdminInsteadOfCustomerReturnTo(){
        var first=auth.googleLogin(identity());
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN' WHERE AccountID=?",Long.parseLong(first.user.accountId()));
        String id=flows.begin(null,null,"/orders");var flow=flows.find(id);
        flows.authorize(flow);flows.validating(flow);flows.verified(flow,identity());
        var complete=flows.complete(id,null);
        assertThat(complete.returnTo).isEqualTo("/admin");
        assertThat(complete.session.user.role()).isEqualTo("ADMIN");
        flows.forget(id);
    }
    @Test void rejectsUnverifiedInvalidOrMissingIdentityAndRequiresRealName(){
        denied("invalid_identity",()->auth.googleLogin(new GoogleIdentity(subject,email,false,"An")));
        denied("invalid_identity",()->auth.googleLogin(new GoogleIdentity("bad subject",email,true,"An")));
        denied("invalid_identity",()->auth.googleLogin(new GoogleIdentity(subject,null,true,"An")));
        denied("profile_required",()->auth.googleLogin(new GoogleIdentity(subject,email,true,null)));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isZero();
    }
    @Test void duplicateEmailNeverLinksPasswordOrAnotherSubject(){
        jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'CUSTOMER','ACTIVE','test-fixture-only',1)","An",email,email.toUpperCase(Locale.ROOT));
        denied("existing_account",()->auth.googleLogin(identity()));
        assertThat(jdbc.queryForObject("SELECT GoogleSubject FROM dbo.Account WHERE Email=?",String.class,email)).isNull();
        jdbc.update("UPDATE dbo.Account SET GoogleSubject=?,PasswordHash=NULL WHERE Email=?",UUID.randomUUID().toString(),email);
        denied("existing_account",()->auth.googleLogin(identity()));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.AuthSession s JOIN dbo.Account a ON a.AccountID=s.AccountID WHERE a.Email=?",Integer.class,email)).isZero();
    }
    @Test void independentConcurrentTransactionsCreateOneAccountPerSubject()throws Exception{
        var gate=new CyclicBarrier(2);try(var pool=Executors.newFixedThreadPool(2)){
            Callable<String> login=()->{gate.await(10,TimeUnit.SECONDS);return auth.googleLogin(identity()).user.accountId();};
            var a=pool.submit(login);var b=pool.submit(login);assertThat(a.get(20,TimeUnit.SECONDS)).isEqualTo(b.get(20,TimeUnit.SECONDS));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isEqualTo(1);
    }
    @Test void concurrentSubjectsWithSameEmailDoNotMerge()throws Exception{
        var gate=new CyclicBarrier(2);try(var pool=Executors.newFixedThreadPool(2)){
            Callable<Boolean> login=()->{gate.await(10,TimeUnit.SECONDS);try{auth.googleLogin(new GoogleIdentity(UUID.randomUUID().toString(),email,true,"An"));return true;}catch(GoogleFailure e){return false;}};
            var a=pool.submit(login);var b=pool.submit(login);assertThat(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Account WHERE Email=?",Integer.class,email)).isEqualTo(1);
    }
}
