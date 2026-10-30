package com.ngtoan.cinema.infrastructure.persistence;
import com.ngtoan.cinema.application.auth.ResetStore;
import com.ngtoan.cinema.domain.entity.PasswordResetChallenge;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import java.util.*;
@Repository
public class JpaResetStore implements ResetStore {
    @PersistenceContext EntityManager em;
    public void lockSends(){em.createNativeQuery("SELECT TOP (1) AccountID FROM dbo.Account").getResultList();em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource='cinema-reset-sends',@LockMode='Exclusive',@LockOwner='Transaction',@LockTimeout=5000; IF @r<0 THROW 51000,'Reset busy',1;").executeUpdate();em.clear();}
    public List<PasswordResetChallenge> recent(String email,String ip,LocalDateTime since){return em.createQuery("select c from PasswordResetChallenge c where (c.normalizedEmail=:e or c.clientIp=:i) and c.createdAt>:s order by c.createdAt",PasswordResetChallenge.class).setParameter("e",email).setParameter("i",ip).setParameter("s",since).getResultList();}
    public void invalidate(String email){em.createQuery("update PasswordResetChallenge c set c.status='INVALID' where c.normalizedEmail=:e and c.status in ('SENDING','ACTIVE','VERIFIED')").setParameter("e",email).executeUpdate();em.clear();}
    public void insert(PasswordResetChallenge c){em.persist(c);em.flush();}
    public PasswordResetChallenge find(UUID id,boolean lock){var c=id==null?null:em.find(PasswordResetChallenge.class,id);if(lock&&c!=null)em.refresh(c,LockModeType.PESSIMISTIC_WRITE);return c;}
    public PasswordResetChallenge proof(byte[] hash){return em.createQuery("select c from PasswordResetChallenge c where c.proofHash=:h",PasswordResetChallenge.class).setParameter("h",hash).getResultStream().findFirst().orElse(null);}
}
