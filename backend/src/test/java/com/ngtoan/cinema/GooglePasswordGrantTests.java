package com.ngtoan.cinema;
import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.assertj.core.api.Assertions.*;
class GooglePasswordGrantTests {
    @Test void fixedBackendOidcTimestampBoundedAndTiedToEveryBindingField(){
        var now=new AtomicReference<>(Instant.parse("2026-10-28T00:00:00Z"));
        Clock clock=new Clock(){public Instant instant(){return now.get();}public ZoneId getZone(){return ZoneOffset.UTC;}public Clock withZone(ZoneId zone){return this;}};
        var grants=new GooglePasswordGrants(clock,1);var family=UUID.randomUUID();var b=new AccountSecurity.Binding(1,family,4,"test-google-subject");
        grants.issue(b,now.get());var expires=grants.expires(b);
        for(var wrong:List.of(new AccountSecurity.Binding(2,family,4,b.subject()),new AccountSecurity.Binding(1,UUID.randomUUID(),4,b.subject()),new AccountSecurity.Binding(1,family,5,b.subject()),new AccountSecurity.Binding(1,family,4,"other-test-subject")))assertThat(grants.expires(wrong)).isNull();
        assertThatThrownBy(()->grants.issue(new AccountSecurity.Binding(2,UUID.randomUUID(),0,"other"),now.get())).isInstanceOf(GoogleFailure.class);
        now.set(now.get().plusSeconds(299));assertThat(grants.expires(b)).isEqualTo(expires);
        now.set(expires);assertThat(grants.expires(b)).isNull();assertThatThrownBy(()->grants.consume(b,e->true)).isInstanceOf(GoogleFailure.class);
    }
    @Test void failedCommitDoesNotConsumeAndSuccessfulCommitCannotReplay(){
        var grants=new GooglePasswordGrants(Clock.systemUTC(),2);var b=new AccountSecurity.Binding(1,UUID.randomUUID(),0,"test-google-subject");grants.issue(b,Instant.now());
        assertThatThrownBy(()->grants.consume(b,e->{throw new IllegalStateException("Test rollback");})).isInstanceOf(IllegalStateException.class);assertThat(grants.expires(b)).isNotNull();
        boolean consumed=grants.consume(b,e->true);assertThat(consumed).isTrue();assertThat(grants.expires(b)).isNull();assertThatThrownBy(()->grants.consume(b,e->true)).isInstanceOf(GoogleFailure.class);
    }
}
