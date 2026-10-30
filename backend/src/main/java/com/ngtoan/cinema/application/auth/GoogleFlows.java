package com.ngtoan.cinema.application.auth;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import java.time.*;
import java.security.SecureRandom;
import java.util.*;

/** Bounded, single-process, five-minute browser grants. No provider credentials are retained here. */
@Service
public class GoogleFlows {
    public enum Phase { READY, AUTHORIZING, VALIDATING, VERIFIED, COMPLETE, CANCELLED }
    public static final class Flow {
        public final AccountSecurity.Purpose purpose;
        public final AccountSecurity.Binding binding;
        public final Instant started;
        public final Instant expires;
        public final String returnTo;
        private Phase phase=Phase.READY;
        private GoogleIdentity identity;
        private Instant verifiedAt;
        private UUID family;
        private String target;
        Flow(Instant expires,String returnTo) {this(expires,returnTo,AccountSecurity.Purpose.LOGIN,null,expires.minusSeconds(300));}
        Flow(Instant expires,String returnTo,AccountSecurity.Purpose purpose,AccountSecurity.Binding binding,Instant started){this.expires=expires;this.returnTo=returnTo;this.purpose=purpose;this.binding=binding;this.started=started;}
    }
    public static final class Completion {
        public final AuthService.Session session;public final String returnTo;
        Completion(AuthService.Session session,String returnTo){this.session=session;this.returnTo=returnTo;}
    }
    private final Map<String,Flow> flows=new HashMap<>();
    private final Clock clock;private final SecureRandom random;private final AuthService auth;private final int capacity;
    @org.springframework.beans.factory.annotation.Autowired private AccountSecurity security;
    @org.springframework.beans.factory.annotation.Autowired private GooglePasswordGrants passwordGrants;
    public String beginSecurity(String previous,AccountSecurity.Binding binding,AccountSecurity.Purpose purpose){
        if(purpose==AccountSecurity.Purpose.LOGIN)throw new GoogleFailure("invalid_action");
        cancel(previous);byte[] b=new byte[32];random.nextBytes(b);String id=Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        synchronized(flows){flows.entrySet().removeIf(e->!live(e.getValue()));if(flows.size()>=capacity)throw new GoogleFailure("busy");flows.put(id,new Flow(clock.instant().plusSeconds(300),"/account",purpose,binding,clock.instant()));}return id;
    }
    public String returnPath(Flow f,String outcome){return f!=null&&f.purpose!=AccountSecurity.Purpose.LOGIN?"/account?tab="+(f.purpose==AccountSecurity.Purpose.SET_PASSWORD?"security":"links")+"&google="+outcome:"/login?google="+outcome;}
    public void verifySecurityBinding(Flow f,GoogleIdentity identity){
        if(f==null)throw new GoogleFailure("expired");
        if(f.purpose!=AccountSecurity.Purpose.LOGIN)security.validate(f.binding);
        if(f.purpose==AccountSecurity.Purpose.SET_PASSWORD&&!Objects.equals(identity.subject(),f.binding.subject()))throw new GoogleFailure("subject_mismatch");
    }
    public record SecurityCompletion(boolean passwordReady,AuthService.User user){}
    public SecurityCompletion completeSecurity(String id,long account,UUID family){
        Flow f=find(id);if(f==null)throw new GoogleFailure("expired");synchronized(f){
            requireBinding(f,account,family);security.validate(f.binding);
            if(f.purpose==AccountSecurity.Purpose.SET_PASSWORD){
                if(f.phase==Phase.COMPLETE)return new SecurityCompletion(security.passwordStatus(account,family).passwordReady(),null);
                check(f,Phase.VERIFIED);passwordGrants.issue(f.binding,f.verifiedAt);f.identity=null;f.phase=Phase.COMPLETE;return new SecurityCompletion(true,null);
            }
            check(f,Phase.VERIFIED);
            if(f.purpose!=AccountSecurity.Purpose.LINK_GOOGLE)throw new GoogleFailure("invalid_action");
            var user=security.link(f.binding,f.identity);f.identity=null;f.phase=Phase.COMPLETE;return new SecurityCompletion(false,user);
        }
    }
    private void requireBinding(Flow f,long account,UUID family){if(f.binding==null||f.binding.account()!=account||!f.binding.family().equals(family))throw new GoogleFailure("session_changed");}
    public void setupPassword(String id,long account,UUID family,String password,String confirm){
        Flow f=find(id);if(f==null)throw new GoogleFailure("expired");
        synchronized(f){requireBinding(f,account,family);if(f.purpose!=AccountSecurity.Purpose.SET_PASSWORD||f.phase!=Phase.COMPLETE)throw new GoogleFailure("invalid_action");}
        security.setupRecent(account,family,password,confirm);
    }
    public GoogleFlows(Clock clock,SecureRandom random,AuthService auth,@Value("${cinema.google.flow-capacity:1000}") int capacity){
        this.clock=clock;this.random=random;this.auth=auth;this.capacity=capacity;if(capacity<1)throw new IllegalArgumentException("Invalid Google flow capacity");
    }
    public static String safeReturnTo(String value) {
        if(value==null||value.length()>2048||!value.startsWith("/")||value.startsWith("//")||value.contains("\\")||value.contains("%")||value.codePoints().anyMatch(c->c<32||c==127)||value.matches("^/(login|register|forgot-password|reset-password|auth)([/?#].*)?$"))return "/";
        return value;
    }
    public String begin(String previous,String refresh,String returnTo) {
        auth.requireAnonymous(refresh);cancel(previous);
        byte[] bytes=new byte[32];random.nextBytes(bytes);String id=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        synchronized(flows){flows.entrySet().removeIf(e->!e.getValue().expires.isAfter(clock.instant()));if(flows.size()>=capacity)throw new GoogleFailure("busy");flows.put(id,new Flow(clock.instant().plusSeconds(300),safeReturnTo(returnTo)));}
        return id;
    }
    public Flow find(String id) {
        if(id==null||id.length()!=43)return null;
        synchronized(flows){flows.entrySet().removeIf(e->!e.getValue().expires.isAfter(clock.instant()));return flows.get(id);}
    }
    public boolean live(Flow f) {return f!=null&&f.expires.isAfter(clock.instant());}
    public boolean ready(Flow f){if(f==null)return false;synchronized(f){return live(f)&&f.phase==Phase.READY;}}
    public void authorize(Flow f){synchronized(f){check(f,Phase.READY);f.phase=Phase.AUTHORIZING;}}
    public void validating(Flow f){synchronized(f){check(f,Phase.AUTHORIZING);f.phase=Phase.VALIDATING;}}
    public void verified(Flow f,GoogleIdentity identity){verifySecurityBinding(f,identity);synchronized(f){check(f,Phase.VALIDATING);f.identity=identity;f.verifiedAt=clock.instant();f.phase=Phase.VERIFIED;}}
    public Completion complete(String id,String refresh){return complete(id,refresh,null);}
    public Completion complete(String id,String refresh,String fullName) {
        Flow f=find(id);if(f==null)throw new GoogleFailure("expired");
        synchronized(f){
            if(!live(f))throw new GoogleFailure("expired");
            if(f.phase==Phase.COMPLETE){if(!Objects.equals(f.family,auth.sessionFamily(refresh)))throw new GoogleFailure("session_changed");return new Completion(null,f.target);}
            check(f,Phase.VERIFIED);auth.requireAnonymous(refresh);
            if(f.purpose!=AccountSecurity.Purpose.LOGIN)throw new GoogleFailure("invalid_action");
            var identity=f.identity;
            if(fullName!=null && !AuthService.validGoogleName(identity.fullName()))identity=new GoogleIdentity(identity.subject(),identity.email(),identity.emailVerified(),fullName,identity.picture(),identity.authTime());
            var session=auth.googleLogin(identity,f.started);
            if(!session.user.hasPassword()&&passwordGrants!=null){
                try{passwordGrants.issue(new AccountSecurity.Binding(Long.parseLong(session.user.accountId()),session.family,session.securityVersion,session.googleSubject),f.verifiedAt);}
                catch(RuntimeException e){auth.revokeFamily(session.family);throw e;}
            }
            f.family=session.family;f.identity=null;f.phase=Phase.COMPLETE;
            String target=session.user.role().equals("ADMIN")?"/admin":(f.returnTo.matches("^/admin([/?#].*)?$")?"/":f.returnTo);
            f.target=target;return new Completion(session,target);
        }
    }
    public void cancel(String id) {
        Flow f=find(id);if(f==null)return;
        synchronized(f){f.phase=Phase.CANCELLED;f.identity=null;if(f.family!=null)auth.revokeFamily(f.family);}
    }
    public void forget(String id) {synchronized(flows){flows.remove(id);}}
    public void fail(Flow f){if(f!=null)synchronized(f){f.phase=Phase.CANCELLED;f.identity=null;}}
    private void check(Flow f,Phase expected){if(!live(f)||f.phase!=expected)throw new GoogleFailure("expired");}
}
