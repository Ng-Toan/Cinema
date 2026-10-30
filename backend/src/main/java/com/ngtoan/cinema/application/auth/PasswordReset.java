package com.ngtoan.cinema.application.auth;

import com.ngtoan.cinema.application.registration.*;
import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.AccountStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.security.*;
import java.time.*;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Service
public class PasswordReset {
    private final java.util.concurrent.ThreadPoolExecutor deliveries=new java.util.concurrent.ThreadPoolExecutor(2,2,0,java.util.concurrent.TimeUnit.SECONDS,new java.util.concurrent.ArrayBlockingQueue<>(100),r->{var t=new Thread(r,"cinema-reset-delivery");t.setDaemon(true);return t;});
    @jakarta.annotation.PreDestroy void stop(){deliveries.shutdown();}
    private final ResetStore reset;private final AuthStore accounts;private final AccountSecurity security;
    private final ResetEmail sender;private final RegistrationPolicy policy;private final RegistrationValidation validation;
    private final Clock clock;private final SecureRandom random;private final TransactionTemplate tx;
    public PasswordReset(ResetStore reset,AuthStore accounts,AccountSecurity security,ResetEmail sender,RegistrationPolicy policy,RegistrationValidation validation,Clock clock,SecureRandom random,PlatformTransactionManager manager){this.reset=reset;this.accounts=accounts;this.security=security;this.sender=sender;this.policy=policy;this.validation=validation;this.clock=clock;this.random=random;tx=new TransactionTemplate(manager);}
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}
    private static long waitSeconds(LocalDateTime now,LocalDateTime until){return Math.max(0,(Duration.between(now,until).toMillis()+999)/1000);}
    private static boolean eligible(Account a){return a!=null&&a.getStatus()==AccountStatus.ACTIVE&&a.isEmailVerified()&&a.getPasswordHash()!=null;}
    private static RegistrationException invalid(){return new RegistrationException("RESET_INVALID","Mã hoặc quyền đặt lại mật khẩu không còn hợp lệ. Vui lòng yêu cầu lại.",400);}
    private byte[] hmac(UUID id,String code){
        if(policy.getHmacSecret().getBytes(StandardCharsets.UTF_8).length<32)throw new RegistrationException("EMAIL_UNAVAILABLE","Dịch vụ xác minh chưa được cấu hình.",503);
        try{var mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(policy.getHmacSecret().getBytes(StandardCharsets.UTF_8),"HmacSHA256"));return mac.doFinal(("RESET_PASSWORD:"+id+":"+code).getBytes(StandardCharsets.UTF_8));}catch(GeneralSecurityException e){throw new IllegalStateException("HMAC unavailable");}
    }
    public record Sent(UUID challengeId,Instant expiresAt,Instant resendAt,Instant serverTime,String message) {}
    public Sent send(String input,String ip){
        String email=validation.email(input);UUID id=UUID.randomUUID();String code=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));byte[] hash=hmac(id,code);
        var c=tx.execute(s->{reset.lockSends();var time=now();var recent=reset.recent(email,ip,time.minusSeconds(Math.max(3600,policy.getWindowSeconds())));
            long retry=0;var byEmail=recent.stream().filter(x->x.getNormalizedEmail().equals(email)).toList();
            if(!byEmail.isEmpty())retry=waitSeconds(time,byEmail.getLast().getResendAt());
            if(byEmail.size()>=Math.min(5,policy.getEmailHourlyLimit()))retry=Math.max(retry,waitSeconds(time,byEmail.getFirst().getCreatedAt().plusSeconds(Math.max(3600,policy.getWindowSeconds()))));
            var byIp=recent.stream().filter(x->x.getClientIp().equals(ip)).toList();if(byIp.size()>=Math.min(20,policy.getIpHourlyLimit()))retry=Math.max(retry,waitSeconds(time,byIp.getFirst().getCreatedAt().plusSeconds(Math.max(3600,policy.getWindowSeconds()))));
            if(retry>0)throw new RegistrationException("RATE_LIMIT","Vui lòng chờ trước khi gửi lại mã.",429,retry,Map.of());
            Account a=accounts.email(email);Long accountId=eligible(a)?a.getAccountId():null;long version=eligible(a)?a.getSecurityVersion():0;reset.invalidate(email);
            var value=new PasswordResetChallenge();value.setChallengeId(id);value.setAccountId(accountId);value.setSecurityVersion(version);
            value.setNormalizedEmail(email);value.setClientIp(ip);value.setCodeHash(hash);value.setStatus("SENDING");value.setCreatedAt(time);value.setExpiresAt(time.plusSeconds(300));value.setResendAt(time.plusSeconds(Math.max(60,policy.getResendSeconds())));reset.insert(value);return value;
        });
        // Delivery is outside database locks. Decoys expose the same accepted contract even if delivery fails.
        Runnable delivery=()->{
            String status="ACTIVE";
            try{if(c.getAccountId()!=null)sender.send(input.strip(),code,300);}catch(RegistrationException e){status=e.code.equals("EMAIL_UNKNOWN")?"UNKNOWN":"FAILED";}catch(RuntimeException e){status="UNKNOWN";}
            String finalStatus=status;
            tx.executeWithoutResult(s->{var value=reset.find(id,true);if(value!=null&&value.getStatus().equals("SENDING"))value.setStatus(finalStatus);});
        };
        try{deliveries.execute(delivery);}catch(java.util.concurrent.RejectedExecutionException e){tx.executeWithoutResult(s->{var value=reset.find(id,true);if(value!=null&&value.getStatus().equals("SENDING"))value.setStatus("FAILED");});}
        // Both decoys and eligible requests queue delivery; public latency does not wait on Brevo.
        return new Sent(id,c.getExpiresAt().toInstant(ZoneOffset.UTC),c.getResendAt().toInstant(ZoneOffset.UTC),clock.instant(),"Nếu tài khoản đủ điều kiện, mã đã được yêu cầu gửi. Nếu chưa nhận được, chờ hết hạn gửi lại rồi thử lại.");
    }
    public static final class Verified {public final String verificationToken;public final Instant expiresAt;Verified(String t,Instant e){verificationToken=t;expiresAt=e;}}
    public Verified verify(UUID id,String code){
        Object result=tx.execute(s->{var c=reset.find(id,true);var time=now();
            if(c==null||!c.getStatus().equals("ACTIVE")||!c.getExpiresAt().isAfter(time)||c.getFailedAttempts()>=5)return invalid();
            boolean matches=code!=null&&code.matches("[0-9]{6}")&&MessageDigest.isEqual(c.getCodeHash(),hmac(id,code));
            if(!matches||c.getAccountId()==null){c.setFailedAttempts(c.getFailedAttempts()+1);return invalid();}
            byte[] b=new byte[32];random.nextBytes(b);String proof=Base64.getUrlEncoder().withoutPadding().encodeToString(b);c.setProofHash(AuthService.hash(proof));c.setProofExpiresAt(time.plusSeconds(300));c.setStatus("VERIFIED");return new Verified(proof,c.getProofExpiresAt().toInstant(ZoneOffset.UTC));
        });
        if(result instanceof RegistrationException e)throw e;return (Verified)result;
    }
    private Account proof(PasswordResetChallenge c){if(c==null||c.getAccountId()==null||!c.getStatus().equals("VERIFIED")||c.getProofExpiresAt()==null||!c.getProofExpiresAt().isAfter(now()))throw invalid();
        Account a=accounts.account(c.getAccountId(),true);if(!eligible(a)||a.getSecurityVersion()!=c.getSecurityVersion())throw invalid();return a;}
    public void complete(String token,String password,String confirm){
        if(token==null||!token.matches("[A-Za-z0-9_-]{43}"))throw invalid();byte[] hash=AuthService.hash(token);
        tx.executeWithoutResult(s->proof(reset.proof(hash)));String encoded=security.hashNew(password,confirm);
        tx.executeWithoutResult(s->{var found=reset.proof(hash);if(found==null)throw invalid();Account a=accounts.account(found.getAccountId(),true);var c=reset.find(found.getChallengeId(),true);proof(c);c.setStatus("USED");a.setPasswordHash(encoded);security.revoke(a);});
    }
}
