package com.ngtoan.cinema.infrastructure.persistence;

import com.ngtoan.cinema.application.news.*;
import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.NewsArticleStatus;
import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Repository;

@Repository
public class JpaNewsStore implements NewsStore {
    @PersistenceContext private EntityManager em;
    @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;
    public void lock(boolean write) {
        // Like the session lock: access a table first to begin SQL Server's transaction on a lazy JPA connection.
        em.createNativeQuery("SELECT TOP (1) NewsArticleID FROM dbo.NewsArticle").getResultList();
        em.createNativeQuery("DECLARE @r int; EXEC @r=sys.sp_getapplock @Resource='Cinema.News',@LockMode=:mode,@LockOwner='Transaction',@LockTimeout=10000; IF @r<0 THROW 51000,'News busy',1;").setParameter("mode",write?"Exclusive":"Shared").executeUpdate();
    }
    private static final String FIELDS="n.newsArticleId,n.title,n.slug,n.category,n.summary,n.imageUrl,n.status,n.publishedAt,n.updatedAt,n.featured,n.version";
    private String where(String category,String status,String keyword,boolean pub,List<Long> excluded) {
        return " where 1=1"+(pub?" and n.status=com.ngtoan.cinema.domain.enums.NewsArticleStatus.PUBLISHED and n.publishedAt<=:now":"")+
            (category.isEmpty()?"":" and n.category=:category")+(pub||status.isEmpty()?"":" and n.status=:status")+
            (keyword.isEmpty()?"":" and n.title like :keyword escape '!'")+(excluded.isEmpty()?"":" and n.newsArticleId not in :excluded");
    }
    private <T> TypedQuery<T> bind(TypedQuery<T> q,String category,String status,String keyword,boolean pub,List<Long> excluded,LocalDateTime now) {
        if(pub)q.setParameter("now",now);if(!category.isEmpty())q.setParameter("category",category);
        if(!pub&&!status.isEmpty())q.setParameter("status",NewsArticleStatus.valueOf(status));
        if(!keyword.isEmpty())q.setParameter("keyword","%"+keyword.replace("!","!!").replace("%","!%").replace("_","!_").replace("[","![")+"%");
        if(!excluded.isEmpty())q.setParameter("excluded",excluded);return q;
    }
    private News.Card card(Object[] r) {return new News.Card(r[0].toString(),(String)r[1],((String)r[2]).toLowerCase(Locale.ROOT),(String)r[3],(String)r[4],News.imageUrl((String)r[5]),((NewsArticleStatus)r[6]).name(),News.instant((LocalDateTime)r[7]),News.instant((LocalDateTime)r[8]),(Boolean)r[9],r[10].toString());}
    public List<News.Card> cards(String category,String status,String keyword,boolean pub,List<Long> excluded,int page,int size,LocalDateTime now) {
        String order=pub?"n.publishedAt desc,n.newsArticleId desc":"n.updatedAt desc,n.newsArticleId desc";
        return bind(em.createQuery("select "+FIELDS+" from NewsArticle n"+where(category,status,keyword,pub,excluded)+" order by "+order,Object[].class),category,status,keyword,pub,excluded,now).setFirstResult(page*size).setMaxResults(size).getResultList().stream().map(this::card).toList();
    }
    public long count(String category,String status,String keyword,boolean pub,List<Long> excluded,LocalDateTime now){return bind(em.createQuery("select count(n) from NewsArticle n"+where(category,status,keyword,pub,excluded),Long.class),category,status,keyword,pub,excluded,now).getSingleResult();}
    public List<News.Card> spotlight(String category,LocalDateTime now) {
        return bind(em.createQuery("select "+FIELDS+" from NewsArticle n"+where(category,"","",true,List.of())+" order by n.featured desc,n.publishedAt desc,n.newsArticleId desc",Object[].class),category,"","",true,List.of(),now).setMaxResults(3).getResultList().stream().map(this::card).toList();
    }
    public List<News.Card> related(NewsArticle article,LocalDateTime now) {
        return em.createQuery("select "+FIELDS+" from NewsArticle n where n.status=com.ngtoan.cinema.domain.enums.NewsArticleStatus.PUBLISHED and n.publishedAt<=:now and n.newsArticleId<>:id order by case when n.category=:category then 0 else 1 end,n.publishedAt desc,n.newsArticleId desc",Object[].class)
            .setParameter("now",now).setParameter("id",article.getNewsArticleId()).setParameter("category",article.getCategory()).setMaxResults(3).getResultList().stream().map(this::card).toList();
    }
    public NewsArticle find(long id){return em.find(NewsArticle.class,id);}
    public NewsArticle bySlug(String slug){return em.createQuery("select n from NewsArticle n where n.slug=:slug",NewsArticle.class).setParameter("slug",slug).getResultList().stream().findFirst().orElse(null);}
    public boolean slugTaken(String slug,Long except){var q=em.createQuery("select count(n) from NewsArticle n where n.slug=:slug"+(except==null?"":" and n.newsArticleId<>:id"),Long.class).setParameter("slug",slug);if(except!=null)q.setParameter("id",except);return q.getSingleResult()>0;}
    public void clearFeatured(Long except,long actor) {
        var previous=em.createQuery("select n.newsArticleId from NewsArticle n where n.featured=true",Long.class).getResultList().stream().filter(id->!Objects.equals(id,except)).toList();
        var before=new HashMap<Long,Map<String,String>>();for(long id:previous)before.put(id,audits.snapshot("NewsArticle",id));
        var q=em.createQuery("update NewsArticle n set n.featured=false,n.version=n.version+1 where n.featured=true"+(except==null?"":" and n.newsArticleId<>:id"));
        if(except!=null)q.setParameter("id",except);q.executeUpdate();
        for(long id:previous)audits.changed(actor,"NEWS_FEATURED_REPLACED","NewsArticle",id,before.get(id));
    }
    public void save(NewsArticle article){if(article.getNewsArticleId()==null)em.persist(article);em.flush();em.refresh(article);}
    public void delete(NewsArticle article){em.remove(article);em.flush();}
}
