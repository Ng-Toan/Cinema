package com.ngtoan.cinema.application.auth;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;
import com.ngtoan.cinema.application.registration.RegistrationValidation;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import java.time.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
public class AuthService {
    public record User(String accountId,String fullName,String email,String role) {}
    // Credentials intentionally have no generated toString.
    public static final class Session {
        public final User user; public final UUID family; public final String refresh; public final Instant expires;
        Session(Account a,UUID f,String r,Instant e) {user=user(a);family=f;refresh=r;expires=e;}
    }
    private final AuthStore store; private final PasswordEncoder encoder; private final RegistrationValidation validation;
    private final LoginLimiter limiter; private final Clock clock; private final SecureRandom random; private final TransactionTemplate tx;
    private final String dummy;
    public AuthService(AuthStore store,PasswordEncoder encoder,RegistrationValidation validation,LoginLimiter limiter,Clock clock,SecureRandom random,PlatformTransactionManager manager) {
        this.store=store;this.encoder=encoder;this.validation=validation;this.limiter=limiter;this.clock=clock;this.random=random;
        tx=new TransactionTemplate(manager);dummy=encoder.encode(UUID.randomUUID().toString());
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }
    private static User user(Account a) { return new User(a.getAccountId().toString(),a.getFullName(),a.getEmail(),a.getRole().name()); }
    private static boolean eligible(Account a) { return a!=null&&a.getStatus()==AccountStatus.ACTIVE&&a.isEmailVerified(); }
    public static byte[] hash(String token) {
        try { return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)); }
        catch(NoSuchAlgorithmException e) {throw new IllegalStateException(e);}
    }
    private String randomToken() { byte[] b=new byte[32];random.nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    public Session login(String input,String password,String ip) {
        String email=validation.email(input);limiter.check(email,ip);
        Account candidate=tx.execute(s->store.email(email));
        String saved=candidate==null?null:candidate.getPasswordHash();
        boolean matches=encoder.matches(password==null?"":password,saved==null?dummy:saved);
        if(!matches||saved==null||!eligible(candidate)) throw new AuthFailure(401);
        return tx.execute(s->{
            Account a=store.account(candidate.getAccountId(),true);
            if(!eligible(a)||!Objects.equals(saved,a.getPasswordHash())) throw new AuthFailure(401);
            return create(a,UUID.randomUUID(),null,clock.instant().plus(Duration.ofDays(7)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        });
    }
    private Session create(Account a,UUID family,Long parent,Instant expires) {
        String raw=randomToken();
        store.insert(AuthSession.builder().accountId(a.getAccountId()).tokenFamilyId(family).parentAuthSessionId(parent)
            .refreshTokenHash(hash(raw)).status(AuthSessionStatus.ACTIVE).expiresAt(LocalDateTime.ofInstant(expires,ZoneOffset.UTC)).build());
        return new Session(a,family,raw,expires);
    }
    public Session refresh(String raw) {
        if(raw==null||raw.length()!=43) throw new AuthFailure(401);
        Session result=tx.execute(s->{
            AuthSession old=store.token(hash(raw));if(old==null)return null;
            UUID family=old.getTokenFamilyId();store.lockFamily(family);old=store.token(hash(raw));
            if(old.getStatus()==AuthSessionStatus.USED) {store.revoke(family,now());return null;}
            Account a=store.account(old.getAccountId(),true);
            if(old.getStatus()!=AuthSessionStatus.ACTIVE||!old.getExpiresAt().isAfter(now())||!eligible(a)) {store.revoke(family,now());return null;}
            old.setStatus(AuthSessionStatus.USED);old.setUsedAt(now());store.flush();
            return create(a,family,old.getAuthSessionId(),old.getExpiresAt().toInstant(ZoneOffset.UTC));
        });
        // Replay revocation has committed before the error is thrown.
        if(result==null)throw new AuthFailure(401);return result;
    }
    public void logout(String raw) {
        if(raw==null||raw.length()!=43)return;
        tx.executeWithoutResult(s->{AuthSession old=store.token(hash(raw));if(old!=null){UUID f=old.getTokenFamilyId();store.lockFamily(f);store.revoke(f,now());}});
    }
    public User current(long id,UUID family) {
        return tx.execute(s->{
            Account a=store.account(id,false);AuthSession active=store.active(family,id);
            if(!eligible(a)||active==null||!active.getExpiresAt().isAfter(now()))throw new AuthFailure(401);
            return user(a);
        });
    }
}
