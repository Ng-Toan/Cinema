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
    public record User(String accountId,String fullName,String email,String role,String phone,LocalDate dateOfBirth,boolean emailVerified,boolean hasPassword,boolean googleLinked,String avatarUrl,long profileVersion) {}
    // Credentials intentionally have no generated toString.
    public static final class Session {
        public final User user; public final UUID family; public final String refresh; public final Instant expires;
        final long securityVersion;final String googleSubject;
        Session(Account a,UUID f,String r,Instant e) {user=user(a);family=f;refresh=r;expires=e;securityVersion=a.getSecurityVersion();googleSubject=a.getGoogleSubject();}
    }
    private final AuthStore store; private final PasswordEncoder encoder; private final RegistrationValidation validation;
    private final LoginLimiter limiter; private final Clock clock; private final SecureRandom random; private final TransactionTemplate tx;
    private final String dummy;
    public AuthService(AuthStore store,PasswordEncoder encoder,RegistrationValidation validation,LoginLimiter limiter,Clock clock,SecureRandom random,PlatformTransactionManager manager) {
        this.store=store;this.encoder=encoder;this.validation=validation;this.limiter=limiter;this.clock=clock;this.random=random;
        tx=new TransactionTemplate(manager);dummy=encoder.encode(UUID.randomUUID().toString());
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }
    public static User user(Account a) { return new User(a.getAccountId().toString(),a.getFullName(),a.getEmail(),a.getRole().name(),a.getPhone(),a.getDateOfBirth(),a.isEmailVerified(),a.getPasswordHash()!=null,a.getGoogleSubject()!=null,GoogleAvatar.safe(a.getAvatarUrl()),a.getUpdatedAt()==null?0:a.getUpdatedAt().toInstant(ZoneOffset.UTC).toEpochMilli()); }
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
        long version=candidate==null?-1:candidate.getSecurityVersion();
        boolean matches=encoder.matches(password==null?"":password,saved==null?dummy:saved);
        if(!matches||saved==null||!eligible(candidate)) throw new AuthFailure(401);
        return tx.execute(s->{
            Account a=store.account(candidate.getAccountId(),true);
            if(!eligible(a)||a.getSecurityVersion()!=version||!Objects.equals(saved,a.getPasswordHash())) throw new AuthFailure(401);
            return create(a,UUID.randomUUID(),null,clock.instant().plus(Duration.ofDays(7)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        });
    }
    public UUID sessionFamily(String raw) {
        if(raw==null||raw.length()!=43)return null;
        return tx.execute(s->{var token=store.token(hash(raw));if(token==null||(token.getStatus()!=AuthSessionStatus.ACTIVE&&token.getStatus()!=AuthSessionStatus.USED)||store.active(token.getTokenFamilyId(),token.getAccountId())==null||!token.getExpiresAt().isAfter(now())||!eligible(store.account(token.getAccountId(),false)))return null;return token.getTokenFamilyId();});
    }
    public void requireAnonymous(String raw){if(sessionFamily(raw)!=null)throw new GoogleFailure("already_signed_in");}
    public void revokeFamily(UUID family){tx.executeWithoutResult(s->{store.lockFamily(family);store.revoke(family,now());});}
    public static boolean validGoogleName(String name){return name!=null&&!name.isBlank()&&name.length()<=100&&name.codePoints().noneMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT);}
    public Session googleLogin(GoogleIdentity identity) {
        return googleLogin(identity,null);
    }
    public Session googleLogin(GoogleIdentity identity,Instant flowStarted) {
        if(identity==null||!identity.emailVerified()||identity.subject()==null||!identity.subject().matches("[A-Za-z0-9_-]{1,255}"))throw new GoogleFailure("invalid_identity");
        String normalized;
        try{normalized=validation.email(identity.email());}catch(com.ngtoan.cinema.application.registration.RegistrationException e){throw new GoogleFailure("invalid_identity");}
        try {
            return tx.execute(s->{
                store.lockGoogle(identity.subject(),normalized);
                Account a=store.google(identity.subject());
                if(a==null){
                    if(store.email(normalized)!=null)throw new GoogleFailure("existing_account");
                    String name=identity.fullName()==null?"":java.text.Normalizer.normalize(identity.fullName(),java.text.Normalizer.Form.NFC).strip();
                    if(!validGoogleName(name))throw new GoogleFailure("profile_required");
                    a=store.createAccount(Account.builder().fullName(name).email(identity.email().strip()).normalizedEmail(normalized).role(AccountRole.CUSTOMER).status(AccountStatus.ACTIVE).emailVerified(true).googleSubject(identity.subject()).build());
                }else{a=store.account(a.getAccountId(),true);if(!identity.subject().equals(a.getGoogleSubject()))throw new GoogleFailure("session_changed");}
                if(!eligible(a))throw new GoogleFailure("account_unavailable");
                if(flowStarted!=null&&store.moderatedSince(a.getAccountId(),LocalDateTime.ofInstant(flowStarted,ZoneOffset.UTC)))throw new GoogleFailure("session_changed");
                String picture=GoogleAvatar.safe(identity.picture());if(picture!=null)a.setAvatarUrl(picture);
                return create(a,UUID.randomUUID(),null,clock.instant().plus(Duration.ofDays(7)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
            });
        } catch(org.springframework.dao.DataIntegrityViolationException e) {
            boolean duplicate=false;
            for(Throwable cause=e;cause!=null;cause=cause.getCause())if(cause instanceof java.sql.SQLException sql && (sql.getErrorCode()==2601||sql.getErrorCode()==2627) && (sql.getMessage().contains("UQ_Account_1")||sql.getMessage().contains("IX_Account_14")))duplicate=true;
            if(!duplicate)throw e;
            // The failed transaction has rolled back, including a possible Account insert.
            Account linked=tx.execute(s->store.google(identity.subject()));
            if(linked==null)throw new GoogleFailure("existing_account");
            return tx.execute(s->{var a=store.account(linked.getAccountId(),true);if(!eligible(a)||!identity.subject().equals(a.getGoogleSubject()))throw new GoogleFailure("account_unavailable");if(flowStarted!=null&&store.moderatedSince(a.getAccountId(),LocalDateTime.ofInstant(flowStarted,ZoneOffset.UTC)))throw new GoogleFailure("session_changed");return create(a,UUID.randomUUID(),null,clock.instant().plus(Duration.ofDays(7)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));});
        }
    }
    Session replacement(Account a,Instant expires){store.reload(a);return create(a,UUID.randomUUID(),null,expires);}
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
            Account a=store.account(old.getAccountId(),true);
            // Account-wide security changes do not take a family lock. Re-read after waiting on Account.
            store.reloadSession(old);
            if(old.getStatus()==AuthSessionStatus.USED) {store.revoke(family,now());return null;}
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
