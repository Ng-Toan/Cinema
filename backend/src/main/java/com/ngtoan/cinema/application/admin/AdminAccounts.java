package com.ngtoan.cinema.application.admin;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.time.*;
import java.util.*;

@Service
public class AdminAccounts {
    public record Actor(long id, UUID family) {}
    public record Query(String keyword, AccountRole role, AccountStatus status, int page, int size, String sort, boolean ascending) {}
    public record LockInfo(String action, String reason, Instant occurredAt) {}
    public record View(String accountId, String fullName, String email, String phone, LocalDate dateOfBirth,
                       String avatarUrl, AccountRole role, AccountStatus status, boolean emailVerified,
                       boolean hasPassword, boolean googleLinked, Instant createdAt, Instant updatedAt,
                       String revision, LockInfo lastStatusChange) {}
    public record Page(List<View> items, long total, int page, int size) {}
    public static class Failure extends RuntimeException {
        public final int status; public final String code;
        public Failure(int status,String code,String message){super(message);this.status=status;this.code=code;}
    }
    private final AdminAccountStore store; private final AuthStore auth; private final Clock clock; private final TransactionTemplate tx;
    public AdminAccounts(AdminAccountStore store,AuthStore auth,Clock clock,PlatformTransactionManager manager){this.store=store;this.auth=auth;this.clock=clock;tx=new TransactionTemplate(manager);}
    private Instant instant(LocalDateTime time){return time==null?null:time.toInstant(ZoneOffset.UTC);}
    private void actor(Actor actor,boolean lock){
        Account a=auth.account(actor.id(),lock);AuthSession session=auth.active(actor.family(),actor.id());
        if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||session==null||!session.getExpiresAt().toInstant(ZoneOffset.UTC).isAfter(clock.instant()))throw new AuthFailure(401);
        if(a.getRole()!=AccountRole.ADMIN)throw new Failure(403,"forbidden","Bạn không có quyền quản lý tài khoản.");
    }
    private View view(Account a){
        AuditRecord audit=store.latest(a.getAccountId());
        return new View(a.getAccountId().toString(),a.getFullName(),a.getEmail(),a.getPhone(),a.getDateOfBirth(),GoogleAvatar.safe(a.getAvatarUrl()),a.getRole(),a.getStatus(),a.isEmailVerified(),a.getPasswordHash()!=null,a.getGoogleSubject()!=null,instant(a.getCreatedAt()),instant(a.getUpdatedAt()),audit==null?"0":audit.getAuditRecordId().toString(),audit==null?null:new LockInfo(audit.getAction(),audit.getReason(),instant(audit.getOccurredAt())));
    }
    public Page list(Actor actor,Query query){return tx.execute(s->{actor(actor,false);return new Page(store.search(query).stream().map(this::view).toList(),store.count(query),query.page(),query.size());});}
    public View detail(Actor actor,long id){return tx.execute(s->{actor(actor,false);return view(required(id,false));});}
    private Account required(long id,boolean lock){var a=auth.account(id,lock);if(a==null)throw new Failure(404,"not_found","Không tìm thấy tài khoản.");return a;}
    public View change(Actor actor,long id,boolean locking,String reason,String expectedState,String revision){
        String normalizedReason=reason==null?"":reason.replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$","");
        if(normalizedReason.isEmpty()||normalizedReason.length()>1000||normalizedReason.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))throw new Failure(400,"invalid_reason","Lý do bắt buộc, tối đa 1.000 ký tự.");
        if(revision==null||!revision.matches("0|[1-9][0-9]{0,18}")||expectedState==null)throw new Failure(400,"invalid_request","Thiếu trạng thái hoặc phiên bản đã xem.");
        if(id==actor.id())throw new Failure(403,"protected_account","Không được thay đổi trạng thái tài khoản của chính mình.");
        return tx.execute(s->{
            // Match refresh/logout: actor family first, then Account locks in numeric order.
            // Serialize actor logout as well as account-wide revocation/role changes.
            auth.lockFamily(actor.family());
            if(actor.id()<id){actor(actor,true);required(id,true);}else{required(id,true);actor(actor,true);}
            Account a=required(id,false);
            if(a.getRole()!=AccountRole.CUSTOMER)throw new Failure(403,"protected_account","Chỉ được khóa hoặc mở khóa khách hàng.");
            if(a.getStatus()==AccountStatus.PENDING_VERIFICATION)throw new Failure(409,"invalid_transition","Tài khoản chờ xác minh không thể khóa hoặc mở khóa.");
            AccountStatus before=locking?AccountStatus.ACTIVE:AccountStatus.LOCKED;
            View current=view(a);
            if(a.getStatus()!=before||!before.name().equals(expectedState)||!current.revision().equals(revision))throw new Failure(409,"account_changed","Dữ liệu tài khoản đã thay đổi. Vui lòng tải lại.");
            a.setStatus(locking?AccountStatus.LOCKED:AccountStatus.ACTIVE);
            a.setSecurityVersion(a.getSecurityVersion()+1);
            LocalDateTime now=LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);
            auth.revokeAccount(id,now);
            // Action encodes both states. Existing audit identity is a moderation-only ABA token,
            // independent of SecurityVersion and millisecond trigger timestamps.
            store.audit(AuditRecord.builder().actorAccountId(actor.id()).action(locking?"ACCOUNT_ACTIVE_TO_LOCKED":"ACCOUNT_LOCKED_TO_ACTIVE").targetType("Account").targetReference(Long.toString(id)).reason(normalizedReason).occurredAt(now).build());
            auth.reload(a);
            return view(a);
        });
    }
}
