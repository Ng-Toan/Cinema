package com.ngtoan.cinema.application.news;

import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.movies.*;
import com.ngtoan.cinema.domain.entity.NewsArticle;
import com.ngtoan.cinema.domain.enums.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class News {
 @org.springframework.beans.factory.annotation.Autowired private com.ngtoan.cinema.application.audit.Audits audits;

    public record Card(String id,String title,String slug,String category,String summary,String imageUrl,String status,
                       Instant publishedAt,Instant updatedAt,boolean featured,String version) {}
    public record Page(List<Card> featured,List<Card> items,long total,int page,int size) {}
    public record Detail(Card article,String content,String imageKey,List<Card> related) {}
    public record Input(String title,String slug,String category,String summary,String imageKey,String content,String status,boolean featured,String version) {}
    public static final Set<String> CATEGORIES=Set.of("MOVIES","CINEMA","INSIGHTS");
    public static final Set<String> SEED_IMAGES=Set.of("space.jpg","anime.jpg","auditorium.webp","seats.webp","popcorn.webp");
    private final NewsStore store;private final AuthStore auth;private final MovieStore assets;private final MovieImages images;
    private final Clock clock;private final TransactionTemplate tx;
    public News(NewsStore store,AuthStore auth,MovieStore assets,MovieImages images,Clock clock,PlatformTransactionManager manager) {
        this.store=store;this.auth=auth;this.assets=assets;this.images=images;this.clock=clock;tx=new TransactionTemplate(manager);
    }
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),ZoneOffset.UTC);}
    private void actor(Movies.Actor actor) {
        if(actor==null)throw new AuthFailure(401);
        auth.lockFamily(actor.family());var a=auth.account(actor.id(),true);var s=auth.active(actor.family(),actor.id());
        if(a==null||a.getStatus()!=AccountStatus.ACTIVE||!a.isEmailVerified()||s==null||!s.getExpiresAt().isAfter(now()))throw new AuthFailure(401);
        if(a.getRole()!=AccountRole.ADMIN)throw error(403,"forbidden","Bạn không có quyền quản lý tin tức.");
    }
    public Page page(Movies.Actor actor,String category,String status,String keyword,int page,int size,boolean pub) {
        validateQuery(category,status,page,size);String search=Objects.toString(Movies.text(keyword,200),"");
        return tx.execute(t->{if(!pub)actor(actor);store.lock(false);var time=now();
            var featured=pub?store.spotlight(category,time):List.<Card>of();
            var ids=featured.stream().map(c->Long.valueOf(c.id())).toList();
            return new Page(featured,store.cards(category,status,search,pub,ids,page,size,time),store.count(category,status,search,pub,ids,time),page,size);
        });
    }
    public Detail publicDetail(String slug) {
        if(slug==null||!slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*")||slug.length()>160)throw missing();
        return tx.execute(t->{store.lock(false);var a=store.bySlug(slug);
            if(a==null||a.getStatus()!=NewsArticleStatus.PUBLISHED||a.getPublishedAt()==null||a.getPublishedAt().isAfter(now()))throw missing();
            return new Detail(card(a),a.getContent(),null,store.related(a,now()));});
    }
    public Detail detail(Movies.Actor actor,long id) {return tx.execute(t->{actor(actor);store.lock(false);var a=required(id);return new Detail(card(a),a.getContent(),a.getImageUrl(),List.of());});}
    public Detail save(Movies.Actor actor,Long id,Input input) {
        return tx.execute(t->{actor(actor);store.lock(true);var a=id==null?NewsArticle.builder().status(NewsArticleStatus.DRAFT).build():required(id);
            if(id!=null&&!Long.toString(a.getVersion()).equals(input.version()))throw error(409,"news_changed","Bài viết đã thay đổi. Tải lại trước khi sửa.");
            String title=requiredText(input.title(),200),slug=requiredText(input.slug(),160),summary=requiredText(input.summary(),500),content=requiredText(input.content()==null?null:input.content().replace("\r\n","\n").replace('\r','\n'),60000);
            if(!slug.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))throw error(400,"news_slug","Slug chỉ gồm chữ thường không dấu, số và dấu gạch nối.");
            if(store.slugTaken(slug,id))throw error(409,"news_slug_taken","Slug đã được sử dụng.");
            if(!CATEGORIES.contains(Objects.toString(input.category(),"")))throw error(400,"news_category","Danh mục không hợp lệ.");
            validateContent(content);String image=image(input.imageKey());
            NewsArticleStatus after;try{after=NewsArticleStatus.valueOf(input.status());}catch(Exception e){throw error(400,"news_status","Trạng thái không hợp lệ.");}
            var before=a.getStatus();boolean allowed=before==after||before==NewsArticleStatus.DRAFT&&after==NewsArticleStatus.PUBLISHED||before==NewsArticleStatus.PUBLISHED&&after==NewsArticleStatus.HIDDEN||before==NewsArticleStatus.HIDDEN&&after==NewsArticleStatus.PUBLISHED;
            if(!allowed||id==null&&after==NewsArticleStatus.HIDDEN)throw error(409,"news_transition","Bài đã công bố chỉ được ẩn hoặc công bố lại, không chuyển về nháp.");
            var auditBefore=id==null?Map.<String,String>of():audits.snapshot("NewsArticle",id);
            if(input.featured())store.clearFeatured(id,actor.id());
            a.setTitle(title);a.setSlug(slug);a.setCategory(input.category());a.setSummary(summary);a.setContent(content);a.setImageUrl(image);a.setStatus(after);a.setFeatured(input.featured());
            if(after==NewsArticleStatus.PUBLISHED&&a.getPublishedAt()==null)a.setPublishedAt(now());
            store.save(a);audits.changed(actor.id(),id==null?"NEWS_CREATED":!Objects.equals(auditBefore.get("status"),after.name())?"NEWS_"+after.name():"NEWS_UPDATED","NewsArticle",a.getNewsArticleId(),auditBefore);
            return new Detail(card(a),a.getContent(),a.getImageUrl(),List.of());
        });
    }
    public void delete(Movies.Actor actor,long id,String version) {tx.executeWithoutResult(t->{actor(actor);store.lock(true);var a=required(id);
        if(!Long.toString(a.getVersion()).equals(version))throw error(409,"news_changed","Bài viết đã thay đổi.");
        if(a.getStatus()!=NewsArticleStatus.DRAFT||a.getPublishedAt()!=null)throw error(409,"news_not_draft","Chỉ xóa bài nháp chưa từng công bố.");
        var auditBefore=audits.snapshot("NewsArticle",id);store.delete(a);audits.changed(actor.id(),"NEWS_DELETED","NewsArticle",id,auditBefore);});}
    private String image(String key) {
        if(key!=null&&key.startsWith("seed:")&&SEED_IMAGES.contains(key.substring(5)))return key;
        if(key==null||!key.matches("[a-f0-9-]{36}")||assets.asset(key,true)==null||!images.exists(key))throw error(400,"news_image","Chọn ảnh bìa đã tải lên hợp lệ.");
        return key;
    }
    public static void validateContent(String text) {
        if(text.matches("(?s).*<\\s*/?[A-Za-z][^>]*>.*"))throw error(400,"news_content","Dùng định dạng Markdown cơ bản, không nhập HTML.");
        var links=java.util.regex.Pattern.compile("\\]\\(([^)]*)\\)").matcher(text);
        while(links.find())if(!safeLink(links.group(1)))throw error(400,"news_link","Liên kết phải là HTTPS, HTTP hoặc đường dẫn nội bộ.");
    }
    public static boolean safeLink(String value) {
        if(value==null||value.chars().anyMatch(c->Character.isWhitespace(c)||Character.isISOControl(c))||value.contains("\\"))return false;
        if(value.startsWith("/")&&!value.startsWith("//"))return true;
        try{var u=java.net.URI.create(value);return Set.of("https","http").contains(Objects.toString(u.getScheme(),"").toLowerCase(Locale.ROOT))&&u.getHost()!=null&&u.getUserInfo()==null;}catch(Exception e){return false;}
    }
    private static String requiredText(String value,int length){String v=Movies.text(value,length);if(v==null)throw error(400,"news_required","Điền đầy đủ tiêu đề, slug, mô tả và nội dung.");return v;}
    private static void validateQuery(String category,String status,int page,int size){if(!category.isEmpty()&&!CATEGORIES.contains(category)||!status.isEmpty()&&!Set.of("DRAFT","PUBLISHED","HIDDEN").contains(status)||page<0||page>1000000||size<1||size>50)throw error(400,"news_query","Bộ lọc hoặc trang không hợp lệ.");}
    private NewsArticle required(long id){var a=store.find(id);if(a==null)throw missing();return a;}
    public static String imageUrl(String key){return key==null?null:key.startsWith("seed:")?"/api/news-assets/"+key.substring(5):key.matches("[a-f0-9-]{36}")?"/api/movie-assets/"+key:null;}
    public static Card card(NewsArticle a){return new Card(a.getNewsArticleId().toString(),a.getTitle(),a.getSlug().toLowerCase(Locale.ROOT),a.getCategory(),a.getSummary(),imageUrl(a.getImageUrl()),a.getStatus().name(),instant(a.getPublishedAt()),instant(a.getUpdatedAt()),a.isFeatured(),Long.toString(a.getVersion()));}
    public static Instant instant(LocalDateTime date){return date==null?null:date.toInstant(ZoneOffset.UTC);}
    private static Movies.Failure missing(){return error(404,"news_not_found","Bài viết không tồn tại hoặc chưa được công bố.");}
    private static Movies.Failure error(int status,String code,String message){return new Movies.Failure(status,code,message);}
}
