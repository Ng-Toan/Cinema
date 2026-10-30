package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.auth.AuthStore;
import com.ngtoan.cinema.domain.entity.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.UUID;

@Repository
public class JpaAuthStore implements AuthStore {
    @PersistenceContext private EntityManager em;
    public Account google(String subject) {
        return em.createQuery("select a from Account a where a.googleSubject=:s",Account.class).setParameter("s",subject).getResultStream().filter(a->subject.equals(a.getGoogleSubject())).findFirst().orElse(null);
    }
    public void lockGoogle(String subject,String email) {
        em.createNativeQuery("SELECT TOP (1) AccountID FROM dbo.Account").getResultList();
        for(String key:java.util.List.of("subject:"+subject,"email:"+email)) {
            String resource="cinema-google-"+java.util.HexFormat.of().formatHex(com.ngtoan.cinema.application.auth.AuthService.hash(key));
            em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource=:r,@LockMode='Exclusive',@LockOwner='Transaction',@LockTimeout=5000; IF @r<0 THROW 51000,'Identity busy',1;").setParameter("r",resource).executeUpdate();
        }
        em.clear();
    }
    public Account createAccount(Account account){em.persist(account);em.flush();return account;}
    public Account email(String email) {
        return em.createQuery("select a from Account a where a.normalizedEmail=:e",Account.class).setParameter("e",email).getResultStream().findFirst().orElse(null);
    }
    public Account account(long id,boolean lock) {var a=em.find(Account.class,id);if(lock&&a!=null)em.refresh(a,LockModeType.PESSIMISTIC_WRITE);return a;}
    public AuthSession token(byte[] hash) {
        return em.createQuery("select s from AuthSession s where s.refreshTokenHash=:h",AuthSession.class).setParameter("h",hash).getResultStream().findFirst().orElse(null);
    }
    public void lockFamily(UUID family) {
        em.createNativeQuery("SELECT TOP (1) AuthSessionID FROM dbo.AuthSession").getResultList();
        em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource=:resource,@LockMode='Exclusive',@LockOwner='Transaction',@LockTimeout=5000; IF @r<0 THROW 51000,'Session busy',1;")
            .setParameter("resource","cinema-auth-"+family).executeUpdate();
        em.clear(); // Re-read after waiting; a competing rotation may have committed.
    }
    public AuthSession active(UUID family,long account) {
        return em.createQuery("select s from AuthSession s where s.tokenFamilyId=:f and s.accountId=:a and s.status='ACTIVE'",AuthSession.class)
            .setParameter("f",family).setParameter("a",account).getResultStream().findFirst().orElse(null);
    }
    public void insert(AuthSession s) { em.persist(s); em.flush(); }
    public void flush() { em.flush(); }
    public void reload(Account account){em.flush();em.refresh(account);}
    public void reloadSession(AuthSession session){em.refresh(session);}
    public boolean moderatedSince(long account,LocalDateTime since){return em.createQuery("select count(r) from AuditRecord r where r.targetType='Account' and r.targetReference=:id and r.action in ('ACCOUNT_ACTIVE_TO_LOCKED','ACCOUNT_LOCKED_TO_ACTIVE') and r.occurredAt>=:since",Long.class).setParameter("id",Long.toString(account)).setParameter("since",since.truncatedTo(java.time.temporal.ChronoUnit.MILLIS)).getSingleResult()>0;}
    public void revokeAccount(long account,LocalDateTime now){
        em.flush();
        em.createQuery("update AuthSession s set s.status='REVOKED',s.revokedAt=:n,s.revokeReason='Security change' where s.accountId=:a and s.status<>'REVOKED'").setParameter("n",now).setParameter("a",account).executeUpdate();
    }
    public void revoke(UUID family,LocalDateTime now) {
        em.createQuery("update AuthSession s set s.status='REVOKED',s.revokedAt=:n,s.revokeReason='Logout or replay' where s.tokenFamilyId=:f and s.status<>'REVOKED'")
            .setParameter("n",now).setParameter("f",family).executeUpdate();
        em.clear();
    }
}
