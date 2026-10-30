package com.ngtoan.cinema.application.auth;

import com.ngtoan.cinema.application.registration.*;
import com.ngtoan.cinema.domain.entity.Account;
import com.ngtoan.cinema.domain.enums.AccountStatus;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;

@Service
public class AccountSecurity {
    public enum Purpose { LOGIN, LINK_GOOGLE, SET_PASSWORD }
    public record Binding(long account,UUID family,long version,String subject) {}
    private final AuthStore store;private final AuthService auth;private final PasswordEncoder encoder;
    private final RegistrationValidation validation;private final LoginLimiter limiter;private final Clock clock;private final TransactionTemplate tx;
    @org.springframework.beans.factory.annotation.Autowired private GooglePasswordGrants passwordGrants;
    public AccountSecurity(AuthStore store,AuthService auth,PasswordEncoder encoder,RegistrationValidation validation,LoginLimiter limiter,Clock clock,PlatformTransactionManager manager){
        this.store=store;this.auth=auth;this.encoder=encoder;this.validation=validation;this.limiter=limiter;this.clock=clock;tx=new TransactionTemplate(manager);
    }
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}
    private Account live(long id,UUID family){
        Account a=store.account(id,true);var active=store.active(family,id);
        if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||active==null||!active.getExpiresAt().isAfter(now()))throw new AuthFailure(401);
        return a;
    }
    public AuthService.User profile(long id,UUID family){return auth.current(id,family);}
    /** Omitted fields keep their values. Explicit JSON null clears only phone/dateOfBirth. */
    public AuthService.User update(long id,UUID family,Map<String,Object> fields){
        if(!Set.of("fullName","phone","dateOfBirth").containsAll(fields.keySet()))throw RegistrationException.invalid(Map.of("profile","Chỉ được sửa họ tên, số điện thoại và ngày sinh."));
        return tx.execute(s->{
            Account a=live(id,family);
            try {
                String name=fields.containsKey("fullName")?(String)fields.get("fullName"):a.getFullName();
                String phone=fields.containsKey("phone")?(String)fields.get("phone"):a.getPhone();
                LocalDate dob=fields.containsKey("dateOfBirth")?(fields.get("dateOfBirth")==null?null:LocalDate.parse((String)fields.get("dateOfBirth"))):a.getDateOfBirth();
                var p=validation.personal(name,phone,dob,clock,true);
                a.setFullName(p.fullName());a.setPhone(p.phone());a.setDateOfBirth(p.dateOfBirth());store.reload(a);return AuthService.user(a);
            }catch(ClassCastException|java.time.format.DateTimeParseException e){throw RegistrationException.invalid(Map.of("profile","Dữ liệu hồ sơ không hợp lệ."));}
        });
    }
    private Account checkedPassword(long id,UUID family,String password,String ip){
        var a=tx.execute(s->live(id,family));limiter.check("security:"+id,ip);
        if(a.getPasswordHash()==null||password==null||password.length()>1024||!encoder.matches(password,a.getPasswordHash()))throw RegistrationException.invalid(Map.of("currentPassword","Mật khẩu hiện tại chưa đúng."));
        return a;
    }
    private void unchanged(Account a,Account before){if(a.getSecurityVersion()!=before.getSecurityVersion()||!Objects.equals(a.getPasswordHash(),before.getPasswordHash())||!Objects.equals(a.getGoogleSubject(),before.getGoogleSubject()))throw new GoogleFailure("session_changed");}
    public String hashNew(String password,String confirm){validation.password(password,confirm);return encoder.encode(password);}
    public AuthService.Session change(long id,UUID family,String current,String password,String confirm,String ip){
        Account before=checkedPassword(id,family,current,ip);String hash=hashNew(password,confirm);
        return tx.execute(s->{Account a=live(id,family);unchanged(a,before);Instant expires=store.active(family,id).getExpiresAt().toInstant(ZoneOffset.UTC);a.setPasswordHash(hash);revoke(a);return auth.replacement(a,expires);});
    }
    public Binding prepare(long id,UUID family,Purpose purpose,String current,String ip){
        Account before=purpose==Purpose.LINK_GOOGLE?checkedPassword(id,family,current,ip):null;
        return tx.execute(s->{Account a=live(id,family);if(before!=null)unchanged(a,before);
            if(purpose==Purpose.LINK_GOOGLE?(a.getPasswordHash()==null||a.getGoogleSubject()!=null):(a.getPasswordHash()!=null||a.getGoogleSubject()==null))throw new GoogleFailure("invalid_action");
            return new Binding(id,family,a.getSecurityVersion(),a.getGoogleSubject());});
    }
    private Account bound(Binding b){Account a=live(b.account(),b.family());if(a.getSecurityVersion()!=b.version())throw new GoogleFailure("security_version_changed");if(!Objects.equals(a.getGoogleSubject(),b.subject()))throw new GoogleFailure("subject_mismatch");return a;}
    public void validate(Binding b){tx.executeWithoutResult(s->bound(b));}
    public record SetupStatus(boolean passwordReady,Instant expiresAt){}
    public SetupStatus passwordStatus(long id,UUID family){
        Binding b=tx.execute(s->{Account a=live(id,family);return a.getPasswordHash()==null&&a.getGoogleSubject()!=null?new Binding(id,family,a.getSecurityVersion(),a.getGoogleSubject()):null;});
        Instant expires=b==null?null:passwordGrants.expires(b);return new SetupStatus(expires!=null,expires);
    }
    public void cancelSetup(UUID family){passwordGrants.cancel(family);}
    public AuthService.Session setupRecent(long id,UUID family,String password,String confirm){
        Binding b=prepare(id,family,Purpose.SET_PASSWORD,null,"");
        if(passwordGrants.expires(b)==null)throw new GoogleFailure("google_verification_expired");
        String hash=hashNew(password,confirm);
        return passwordGrants.consume(b,expires->tx.execute(s->{Account a=bound(b);if(!expires.isAfter(clock.instant()))throw new GoogleFailure("google_verification_expired");if(a.getPasswordHash()!=null||a.getGoogleSubject()==null)throw new GoogleFailure("invalid_action");Instant sessionExpiry=store.active(family,id).getExpiresAt().toInstant(ZoneOffset.UTC);a.setPasswordHash(hash);revoke(a);return auth.replacement(a,sessionExpiry);}));
    }
    public void requireCookieFamily(String raw,UUID family){if(!family.equals(auth.sessionFamily(raw)))throw new GoogleFailure("session_changed");}
    public AuthService.User link(Binding b,GoogleIdentity identity){
        if(identity==null||!identity.emailVerified()||identity.subject()==null||!identity.subject().matches("[A-Za-z0-9_-]{1,255}"))throw new GoogleFailure("invalid_identity");
        String email=validation.email(identity.email());
        try{return tx.execute(s->{store.lockGoogle(identity.subject(),email);Account a=bound(b);
            if(a.getPasswordHash()==null||a.getGoogleSubject()!=null||!email.equals(a.getNormalizedEmail()))throw new GoogleFailure("link_mismatch");
            Account other=store.google(identity.subject());if(other!=null)throw new GoogleFailure("subject_in_use");
            a.setGoogleSubject(identity.subject());a.setAvatarUrl(GoogleAvatar.safe(identity.picture()));a.setSecurityVersion(a.getSecurityVersion()+1);store.reload(a);return AuthService.user(a);
        });}catch(org.springframework.dao.DataIntegrityViolationException e){
            for(Throwable c=e;c!=null;c=c.getCause())if(c instanceof java.sql.SQLException sql&&(sql.getErrorCode()==2601||sql.getErrorCode()==2627)&&sql.getMessage().contains("IX_Account_14"))throw new GoogleFailure("subject_in_use");throw e;
        }
    }
    public void unlink(long id,UUID family,String current,String ip){Account before=checkedPassword(id,family,current,ip);tx.executeWithoutResult(s->{Account a=live(id,family);unchanged(a,before);
        if(a.getGoogleSubject()==null||a.getPasswordHash()==null)throw new GoogleFailure("invalid_action");a.setGoogleSubject(null);a.setAvatarUrl(null);revoke(a);
    });}
    public void revoke(Account a){a.setSecurityVersion(a.getSecurityVersion()+1);store.revokeAccount(a.getAccountId(),now());}
}
