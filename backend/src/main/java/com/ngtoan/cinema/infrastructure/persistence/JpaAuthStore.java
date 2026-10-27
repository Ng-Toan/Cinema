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
    public Account email(String email) {
        return em.createQuery("select a from Account a where a.normalizedEmail=:e",Account.class).setParameter("e",email).getResultStream().findFirst().orElse(null);
    }
    public Account account(long id,boolean lock) { return lock ? em.find(Account.class,id,LockModeType.PESSIMISTIC_WRITE) : em.find(Account.class,id); }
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
    public void revoke(UUID family,LocalDateTime now) {
        em.createQuery("update AuthSession s set s.status='REVOKED',s.revokedAt=:n,s.revokeReason='Logout or replay' where s.tokenFamilyId=:f and s.status<>'REVOKED'")
            .setParameter("n",now).setParameter("f",family).executeUpdate();
        em.clear();
    }
}
