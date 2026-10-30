package com.ngtoan.cinema.application.auth;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import java.time.*;
import java.util.*;

/** Backend-only, bounded one-process evidence of an OIDC completion, never an auth_time claim. */
@Component
public class GooglePasswordGrants {
    private static final class Grant {
        final AccountSecurity.Binding binding;final Instant verifiedAt;volatile boolean used;
        Grant(AccountSecurity.Binding binding,Instant verifiedAt){this.binding=binding;this.verifiedAt=verifiedAt;}
    }
    private final Map<UUID,Grant> grants=new HashMap<>();private final Clock clock;private final int capacity;
    public GooglePasswordGrants(Clock clock,@Value("${cinema.google.password-grant-capacity:1000}") int capacity){this.clock=clock;this.capacity=capacity;if(capacity<1)throw new IllegalArgumentException("Invalid Google grant capacity");}
    private boolean live(Grant g){return g!=null&&!g.used&&!g.verifiedAt.isAfter(clock.instant())&&g.verifiedAt.plusSeconds(300).isAfter(clock.instant());}
    public void issue(AccountSecurity.Binding binding,Instant verifiedAt){
        if(binding.subject()==null||verifiedAt==null||verifiedAt.isAfter(clock.instant())||!verifiedAt.plusSeconds(300).isAfter(clock.instant()))throw new GoogleFailure("google_verification_expired");
        synchronized(grants){grants.entrySet().removeIf(e->!live(e.getValue()));if(!grants.containsKey(binding.family())&&grants.size()>=capacity)throw new GoogleFailure("busy");grants.put(binding.family(),new Grant(binding,verifiedAt));}
    }
    private Grant find(UUID family){synchronized(grants){grants.entrySet().removeIf(e->!live(e.getValue()));return grants.get(family);}}
    public void cancel(UUID family){synchronized(grants){grants.remove(family);}}
    public Instant expires(AccountSecurity.Binding binding){var g=find(binding.family());if(g==null)return null;synchronized(g){return live(g)&&g.binding.equals(binding)?g.verifiedAt.plusSeconds(300):null;}}
    public <T> T consume(AccountSecurity.Binding binding,java.util.function.Function<Instant,T> committedAction){
        var g=find(binding.family());if(g==null)throw new GoogleFailure("google_verification_expired");
        synchronized(g){
            if(!live(g)||!g.binding.equals(binding))throw new GoogleFailure("google_verification_expired");
            // The action locks/rechecks Account and commits before marking the in-memory proof used.
            // A crash after commit cannot replay: the security generation and sessions changed in SQL.
            T result=committedAction.apply(g.verifiedAt.plusSeconds(300));g.used=true;
            synchronized(grants){if(grants.get(binding.family())==g)grants.remove(binding.family());}
            return result;
        }
    }
}
