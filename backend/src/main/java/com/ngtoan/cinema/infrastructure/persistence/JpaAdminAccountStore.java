package com.ngtoan.cinema.infrastructure.persistence;
import com.ngtoan.cinema.application.admin.*;
import com.ngtoan.cinema.domain.entity.*;
import jakarta.persistence.*;
import org.springframework.stereotype.Repository;
import java.util.*;

@Repository
public class JpaAdminAccountStore implements AdminAccountStore {
    @PersistenceContext private EntityManager em;
    private String where(AdminAccounts.Query q){return " where 1=1"+(q.keyword().isEmpty()?"":" and (a.fullName like :keyword escape '!' or a.email like :keyword escape '!' or a.phone like :keyword escape '!')")+(q.role()==null?"":" and a.role=:role")+(q.status()==null?"":" and a.status=:status");}
    private <T> TypedQuery<T> bind(TypedQuery<T> query,AdminAccounts.Query q){
        if(!q.keyword().isEmpty())query.setParameter("keyword","%"+q.keyword().replace("!","!!").replace("%","!%").replace("_","!_").replace("[","![")+"%");
        if(q.role()!=null)query.setParameter("role",q.role());if(q.status()!=null)query.setParameter("status",q.status());return query;
    }
    public List<Account> search(AdminAccounts.Query q){
        String column=switch(q.sort()){case "fullName"->"fullName";case "email"->"email";case "phone"->"phone";case "role"->"role";case "status"->"status";case "createdAt"->"createdAt";default->throw new IllegalArgumentException("Unsupported sort");};
        String direction=q.ascending()?" asc":" desc";
        return bind(em.createQuery("select a from Account a"+where(q)+" order by a."+column+direction+", a.accountId"+direction,Account.class),q).setFirstResult(Math.multiplyExact(q.page(),q.size())).setMaxResults(q.size()).getResultList();
    }
    public long count(AdminAccounts.Query q){return bind(em.createQuery("select count(a) from Account a"+where(q),Long.class),q).getSingleResult();}
    public AuditRecord latest(long id){return em.createQuery("select r from AuditRecord r where r.targetType='Account' and r.targetReference=:id and r.action in ('ACCOUNT_ACTIVE_TO_LOCKED','ACCOUNT_LOCKED_TO_ACTIVE') order by r.auditRecordId desc",AuditRecord.class).setParameter("id",Long.toString(id)).setMaxResults(1).getResultStream().findFirst().orElse(null);}
    public void audit(AuditRecord record){em.persist(record);em.flush();em.createNativeQuery("UPDATE dbo.AuditRecord SET ActorNameSnapshot=:actorName,ActorKind='ADMIN',TargetNameSnapshot=:targetName,FunctionGroup='ACCOUNTS',Outcome='SUCCESS',Changes=:changes WHERE AuditRecordID=:id").setParameter("actorName",com.ngtoan.cinema.application.audit.Audits.safe(em.find(com.ngtoan.cinema.domain.entity.Account.class,record.getActorAccountId()).getFullName())).setParameter("targetName",com.ngtoan.cinema.application.audit.Audits.safe(em.find(com.ngtoan.cinema.domain.entity.Account.class,Long.valueOf(record.getTargetReference())).getFullName())).setParameter("id",record.getAuditRecordId()).setParameter("changes",record.getAction().equals("ACCOUNT_ACTIVE_TO_LOCKED")?"{\"status\":{\"before\":\"ACTIVE\",\"after\":\"LOCKED\"}}":"{\"status\":{\"before\":\"LOCKED\",\"after\":\"ACTIVE\"}}").executeUpdate();}
}
