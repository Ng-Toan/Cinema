package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.registration.*;
import com.ngtoan.cinema.domain.entity.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.*;

@Repository
public class JpaRegistrationStore implements RegistrationStore {
    @PersistenceContext private EntityManager em;
    public void lockSends() {
        // SQL Server JDBC defers opening the server transaction until a table statement.
        em.createNativeQuery("SELECT TOP (1) ChallengeID FROM dbo.RegistrationChallenge").getResultList();
        // Serialize only reservation/rate decisions, never network I/O. Shared across instances.
        em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource='cinema-registration-send', @LockMode='Exclusive', @LockOwner='Transaction', @LockTimeout=5000; IF @r<0 THROW 51000, 'Registration busy', 1;").executeUpdate();
    }
    public boolean emailExists(String email) {
        return em.createQuery("select count(a) from Account a where a.normalizedEmail=:email",Long.class).setParameter("email",email).getSingleResult()>0;
    }
    public List<RegistrationChallenge> recentEmail(String email,LocalDateTime since) {
        // Let SQL Server compare emails with the same collation as the Account unique key.
        return em.createQuery("select c from RegistrationChallenge c where c.normalizedEmail=:email and c.createdAt>:since order by c.createdAt",RegistrationChallenge.class)
            .setParameter("email",email).setParameter("since",since).getResultList();
    }
    public List<RegistrationChallenge> recentIp(String ip,LocalDateTime since) {
        return em.createQuery("select c from RegistrationChallenge c where c.clientIp=:ip and c.createdAt>:since order by c.createdAt",RegistrationChallenge.class)
            .setParameter("ip",ip).setParameter("since",since).getResultList();
    }
    public void invalidate(String email,LocalDateTime now) {
        em.createQuery("update RegistrationChallenge c set c.status='INVALIDATED',c.updatedAt=:now where c.normalizedEmail=:email and c.status in ('SENDING','ACTIVE','VERIFIED')")
            .setParameter("email",email).setParameter("now",now).executeUpdate();
    }
    public void insert(RegistrationChallenge c) { em.persist(c); em.flush(); }
    public RegistrationChallenge lock(UUID id) { return em.find(RegistrationChallenge.class,id,LockModeType.PESSIMISTIC_WRITE); }
    public RegistrationChallenge lockToken(byte[] hash) {
        return em.createQuery("select c from RegistrationChallenge c where c.tokenHash=:hash",RegistrationChallenge.class)
            .setParameter("hash",hash).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultStream().findFirst().orElse(null);
    }
    public Account create(Account account) { em.persist(account); em.flush(); return account; }
}
