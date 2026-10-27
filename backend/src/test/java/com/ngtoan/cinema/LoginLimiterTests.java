package com.ngtoan.cinema;
import com.ngtoan.cinema.application.auth.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.*;
class LoginLimiterTests {
    @Test void limitsBothKeysAndCapacityAndExpires() {
        var time=new java.util.concurrent.atomic.AtomicReference<>(Instant.EPOCH);
        Clock clock=new Clock(){public ZoneId getZone(){return ZoneOffset.UTC;} public Clock withZone(ZoneId z){return this;}public Instant instant(){return time.get();}};
        var limiter=new LoginLimiter(clock,2,3,4,60);
        limiter.check("a","1");limiter.check("a","1");
        assertThatThrownBy(()->limiter.check("a","2")).isInstanceOfSatisfying(AuthFailure.class,e->{assertThat(e.status).isEqualTo(429);assertThat(e.retryAfter).isEqualTo(60);});
        limiter.check("b","1");assertThatThrownBy(()->limiter.check("b","1")).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(()->limiter.check("c","2")).isInstanceOf(AuthFailure.class);
        time.set(Instant.EPOCH.plusSeconds(60));limiter.check("a","1");
    }
}
