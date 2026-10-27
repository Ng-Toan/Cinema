package com.ngtoan.cinema.application.auth;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.time.Clock;
import java.util.*;

/** Bounded process-local fixed windows. Restart clears counters; no account status changes. */
@Component
public class LoginLimiter {
    private record Window(long end,int attempts) {}
    private final Map<String,Window> windows=new HashMap<>();
    private final Clock clock;
    private final int emailLimit,ipLimit,capacity,seconds;
    public LoginLimiter(Clock clock,@Value("${cinema.auth.email-limit:10}") int emailLimit,
            @Value("${cinema.auth.ip-limit:50}") int ipLimit,@Value("${cinema.auth.limiter-capacity:20000}") int capacity,
            @Value("${cinema.auth.window-seconds:900}") int seconds) {
        this.clock=clock;this.emailLimit=emailLimit;this.ipLimit=ipLimit;this.capacity=capacity;this.seconds=seconds;
        if(emailLimit<1||ipLimit<1||capacity<2||seconds<1) throw new IllegalArgumentException("Invalid login limiter configuration");
    }
    public synchronized void check(String email,String ip) {
        long now=clock.instant().getEpochSecond();
        windows.entrySet().removeIf(e->e.getValue().end<=now);
        String e="e:"+email,i="i:"+ip;
        long retry=0;
        for (String key:List.of(e,i)) {
            Window w=windows.get(key);
            if(w!=null&&w.attempts>=(key.equals(e)?emailLimit:ipLimit)) retry=Math.max(retry,w.end-now);
        }
        if(retry>0) throw new AuthFailure(429,retry);
        int missing=(windows.containsKey(e)?0:1)+(windows.containsKey(i)?0:1);
        if(windows.size()+missing>capacity) throw new AuthFailure(429,seconds);
        for(String key:List.of(e,i)) { Window w=windows.get(key); windows.put(key,w==null?new Window(now+seconds,1):new Window(w.end,w.attempts+1)); }
    }
}
