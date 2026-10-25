package com.ngtoan.cinema.application.registration;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

@Service
public class RegistrationService {
    private final RegistrationStore store;
    private final RegistrationEmail email;
    private final RegistrationPolicy policy;
    private final RegistrationValidation validation;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final SecureRandom random;
    private final TransactionTemplate tx;
    public RegistrationService(RegistrationStore store,RegistrationEmail email,RegistrationPolicy policy,
            RegistrationValidation validation,PasswordEncoder encoder,Clock clock,SecureRandom random,PlatformTransactionManager manager) {
        this.store=store;this.email=email;this.policy=policy;this.validation=validation;this.encoder=encoder;this.clock=clock;this.random=random;
        tx=new TransactionTemplate(manager);
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC); }
    private static Instant instant(LocalDateTime date) { return date.toInstant(ZoneOffset.UTC); }
    public record Sent(UUID challengeId,Instant expiresAt,Instant resendAt,Instant serverTime) {}
    // Deliberately no record/toString: verification credentials must never appear in diagnostics.
    public static final class Verified {
        public final String verificationToken;
        public final Instant expiresAt;
        public final Instant serverTime;
        Verified(String token,Instant expires,Instant now) { verificationToken=token;expiresAt=expires;serverTime=now; }
    }
    public record Registered(Long accountId,String fullName,String email) {}
    public Sent send(String fullName,String input,String phone,LocalDate dob,String password,String confirm,String ip) {
        // Same validation as final registration; no profile/password is persisted or hashed here.
        validation.profile(fullName,input,phone,dob,password,confirm,clock);
        String normalized=validation.email(input);
        // Fail closed before reserving; no committed default secret in any environment.
        if (policy.getHmacSecret().getBytes(StandardCharsets.UTF_8).length<32)
            throw new RegistrationException("EMAIL_UNAVAILABLE","Dịch vụ xác minh chưa được cấu hình.",503);
        UUID id=UUID.randomUUID();
        String code=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));
        var c=tx.execute(status -> {
            store.lockSends();
            LocalDateTime time=now();
            var sameEmail=store.recentEmail(normalized,time.minusSeconds(Math.max(policy.getWindowSeconds(),policy.getResendSeconds())));
            LocalDateTime retry=time;
            if (!sameEmail.isEmpty()) retry=sameEmail.getLast().getResendAt();
            var emailWindow=sameEmail.stream().filter(x->x.getCreatedAt().isAfter(time.minusSeconds(policy.getWindowSeconds()))).toList();
            var ipWindow=store.recentIp(ip,time.minusSeconds(policy.getWindowSeconds()));
            if (emailWindow.size()>=policy.getEmailHourlyLimit()) retry=max(retry,emailWindow.getFirst().getCreatedAt().plusSeconds(policy.getWindowSeconds()));
            if (ipWindow.size()>=policy.getIpHourlyLimit()) retry=max(retry,ipWindow.getFirst().getCreatedAt().plusSeconds(policy.getWindowSeconds()));
            if (retry.isAfter(time)) throw new RegistrationException("RATE_LIMIT","Vui lòng chờ trước khi gửi lại mã.",429,
                Math.max(1,(Duration.between(time,retry).toMillis()+999)/1000),Map.of());
            boolean exists=store.emailExists(normalized);
            // Once accepted, old proof/code is invalid, even if the new delivery fails or is ambiguous.
            if (!exists) store.invalidate(normalized,time);
            var challenge=new RegistrationChallenge();
            challenge.setChallengeId(id);challenge.setNormalizedEmail(normalized);challenge.setClientIp(ip);
            challenge.setCodeHash(hmac(id,code));challenge.setStatus(exists?"FAILED":"SENDING");
            challenge.setExpiresAt(time.plusSeconds(policy.getOtpSeconds()));challenge.setResendAt(time.plusSeconds(policy.getResendSeconds()));
            challenge.setCreatedAt(time);challenge.setUpdatedAt(time);store.insert(challenge);
            return challenge;
        });
        // Count existing-address probes too, without sending mail or touching the account.
        if (c.getStatus().equals("FAILED")) throw duplicate();
        try { email.send(input.strip(),code,policy.getOtpSeconds()); }
        catch (RegistrationException failure) {
            finish(id,failure.code.equals("EMAIL_UNKNOWN")?"UNKNOWN":"FAILED");
            throw failure;
        }
        boolean active=finish(id,"ACTIVE");
        if (!active) throw new RegistrationException("CHALLENGE_REPLACED","Yêu cầu đã được thay thế. Vui lòng dùng lần gửi mới nhất.",409);
        return new Sent(id,instant(c.getExpiresAt()),instant(c.getResendAt()),clock.instant());
    }
    private boolean finish(UUID id,String state) {
        return Boolean.TRUE.equals(tx.execute(s -> {
            var c=store.lock(id);
            if (c==null || !c.getStatus().equals("SENDING")) return false;
            c.transition(state,now());return true;
        }));
    }
    private static LocalDateTime max(LocalDateTime a,LocalDateTime b) { return a.isAfter(b)?a:b; }
    private static RegistrationException duplicate() { return new RegistrationException("EMAIL_EXISTS","Email đã được sử dụng.",409); }
    private static RegistrationException otpError(String code,String message) { return new RegistrationException(code,message,400); }
    public Verified verify(UUID id,String code) {
        // Returning the error commits failed attempts; throwing inside the transaction would roll them back.
        Object result=tx.execute(s -> {
            var c=store.lock(id);var time=now();
            if (c==null || !c.getStatus().equals("ACTIVE")) return otpError("OTP_UNAVAILABLE","Mã không còn khả dụng hoặc đã được xác nhận.");
            if (!c.getExpiresAt().isAfter(time)) return otpError("OTP_EXPIRED","Mã OTP đã hết hạn. Vui lòng gửi lại.");
            if (c.getFailedAttempts()>=policy.getMaxAttempts()) return otpError("OTP_LOCKED","Đã hết số lần thử. Vui lòng gửi lại mã.");
            if (code==null || !code.matches("[0-9]{6}") || !MessageDigest.isEqual(c.getCodeHash(),hmac(id,code))) {
                c.setFailedAttempts(c.getFailedAttempts()+1);c.setUpdatedAt(time);
                return otpError(c.getFailedAttempts()>=policy.getMaxAttempts()?"OTP_LOCKED":"OTP_INVALID",
                    c.getFailedAttempts()>=policy.getMaxAttempts()?"Đã hết số lần thử. Vui lòng gửi lại mã.":"Mã OTP chưa đúng.");
            }
            byte[] bytes=new byte[32];random.nextBytes(bytes);
            String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            c.setTokenHash(hash(token));c.setVerificationExpiresAt(time.plusSeconds(policy.getVerificationSeconds()));
            c.transition("VERIFIED",time);
            return new Verified(token,instant(c.getVerificationExpiresAt()),clock.instant());
        });
        if (result instanceof RegistrationException error) throw error;
        return (Verified)result;
    }
    public Registered register(String fullName,String inputEmail,String phone,LocalDate dob,String password,String confirm,String token) {
        var profile=validation.profile(fullName,inputEmail,phone,dob,password,confirm,clock);
        String normalized=validation.email(inputEmail);
        if (token==null || !token.matches("[A-Za-z0-9_-]{43}")) throw proofError();
        // Reject invalid/expired proof before doing any password hashing. Recheck under the final lock
        // after hashing, since resend, expiry or another registration may win in between.
        tx.executeWithoutResult(s -> requireProof(store.lockToken(hash(token)),normalized,now()));
        String passwordHash=encoder.encode(password); // Costly hashing stays outside the final database lock.
        try {
            return tx.execute(s -> {
                var c=store.lockToken(hash(token));var time=now();
                requireProof(c,normalized,time);
                if (store.emailExists(normalized)) throw duplicate();
                var account=Account.builder().fullName(profile.fullName()).email(profile.email()).normalizedEmail(normalized)
                    .phone(profile.phone()).passwordHash(passwordHash).role(AccountRole.CUSTOMER).status(AccountStatus.ACTIVE).emailVerified(true).build();
                account.setDateOfBirth(profile.dateOfBirth());
                store.create(account);c.transition("USED",time);
                return new Registered(account.getAccountId(),account.getFullName(),account.getEmail());
            });
        } catch (DataIntegrityViolationException e) { throw duplicate(); }
    }
    private static void requireProof(RegistrationChallenge c,String email,LocalDateTime time) {
        if (c==null || !c.getStatus().equals("VERIFIED") || !c.getNormalizedEmail().equals(email)
                || !c.getVerificationExpiresAt().isAfter(time)) throw proofError();
    }
    private static RegistrationException proofError() {
        return new RegistrationException("VERIFICATION_INVALID","Quyền xác minh đã hết hạn, đã dùng hoặc không khớp email. Vui lòng xác minh lại.",400);
    }
    private byte[] hmac(UUID id,String code) {
        try {
            Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(policy.getHmacSecret().getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return mac.doFinal(("REGISTER:"+id+":"+code).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) { throw new IllegalStateException("HMAC unavailable"); }
    }
    private static byte[] hash(String token) {
        try { return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
}
