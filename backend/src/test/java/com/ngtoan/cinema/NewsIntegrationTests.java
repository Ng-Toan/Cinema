package com.ngtoan.cinema;

import com.ngtoan.cinema.application.news.*;
import com.ngtoan.cinema.application.movies.*;
import com.ngtoan.cinema.application.auth.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class NewsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired News news;@Autowired AuthService auth;@Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;
    @Autowired Movies movies;@Autowired MovieStore movieStore;@Autowired MovieImages imageFiles;
    @Autowired MockMvc mvc;@Autowired PlatformTransactionManager manager;@Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    static final java.nio.file.Path storage;static{try{storage=java.nio.file.Files.createTempDirectory("cinema-news-test-");}catch(Exception e){throw new ExceptionInInitializerError(e);}}
    @org.springframework.test.context.DynamicPropertySource static void frontend(org.springframework.test.context.DynamicPropertyRegistry registry){registry.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4268");registry.add("cinema.auth.cookie-secure",()->"false");registry.add("cinema.auth.local-http",()->"true");registry.add("cinema.movies.storage-root",storage::toString);}
    long account,otherAccount;Movies.Actor actor;AuthService.Session session;String prefix;List<Long> articles=new ArrayList<>();Long originalFeatured;
    @BeforeEach void setup(){prefix="news-"+UUID.randomUUID();String email=prefix+"@example.test";
        originalFeatured=jdbc.queryForList("SELECT NewsArticleID FROM dbo.NewsArticle WHERE IsFeatured=1",Long.class).stream().findFirst().orElse(null);
        jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'ADMIN','ACTIVE',?,1)",prefix,email,email.toUpperCase(Locale.ROOT),passwords.encode("News test 12345"));
        account=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);session=auth.login(email,"News test 12345",prefix);actor=new Movies.Actor(account,session.family);
    }
    @AfterEach void cleanup(){var owned=new HashSet<>(articles);owned.addAll(jdbc.queryForList("SELECT TargetReference FROM dbo.AuditRecord WHERE TargetType='NewsArticle' AND Action='NEWS_CREATED' AND ActorAccountID IN (?,?)",String.class,account,otherAccount).stream().map(Long::valueOf).toList());for(long id:owned)jdbc.update("DELETE dbo.NewsArticle WHERE NewsArticleID=?",id);
        if(originalFeatured!=null)jdbc.update("UPDATE dbo.NewsArticle SET IsFeatured=1 WHERE NewsArticleID=?",originalFeatured);
        jdbc.update("DELETE dbo.MovieAsset WHERE OwnerAccountID=?",account);jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID=?",account);jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",account);jdbc.update("DELETE dbo.Account WHERE AccountID=?",account);
        if(otherAccount>0){jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID=?",otherAccount);jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",otherAccount);jdbc.update("DELETE dbo.Account WHERE AccountID=?",otherAccount);}
    }
    @AfterAll static void files()throws Exception{try(var files=java.nio.file.Files.list(storage)){for(var file:files.toList()){if(!file.toAbsolutePath().normalize().startsWith(storage.toAbsolutePath().normalize()))throw new IllegalStateException();java.nio.file.Files.deleteIfExists(file);}}java.nio.file.Files.deleteIfExists(storage);}
    News.Input input(String slug,String state,boolean featured,String version){return new News.Input("Bài viết "+prefix,slug,"MOVIES","Mô tả tiếng Việt", "seed:space.jpg","## Một đề mục\n\nNội dung bài viết an toàn với **định dạng** và [lịch chiếu](/showtimes).",state,featured,version);}
    News.Detail create(String status,boolean featured){var d=news.save(actor,null,input(prefix+"-"+articles.size(),status,featured,null));articles.add(Long.valueOf(d.article().id()));return d;}
    String bearer(){return "Bearer "+encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(account)).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(900)).claim("family",session.family.toString()).build())).getTokenValue();}
    @Test void publicReadIsAnonymousButDraftHiddenAndAdminStayProtected()throws Exception{
        var draft=create("DRAFT",false);mvc.perform(get("/api/news")).andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"));
        mvc.perform(get("/api/news/"+draft.article().slug())).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/news")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/news").header("Authorization",bearer())).andExpect(status().isOk());
        var pub=news.save(actor,Long.valueOf(draft.article().id()),input(draft.article().slug(),"PUBLISHED",false,draft.article().version()));
        mvc.perform(get("/api/news/"+pub.article().slug())).andExpect(status().isOk()).andExpect(jsonPath("$.article.slug").value(pub.article().slug()));
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",account);
        mvc.perform(get("/api/admin/news").header("Authorization",bearer())).andExpect(status().isForbidden());
        assertThatThrownBy(()->news.save(actor,null,input(prefix,"DRAFT",false,null))).isInstanceOf(Movies.Failure.class);
    }
    @Test void slugTransitionsAndFirstPublicationAreStable(){
        var a=create("PUBLISHED",false);var id=Long.valueOf(a.article().id());
        assertThatThrownBy(()->news.save(actor,null,input(a.article().slug(),"DRAFT",false,null))).isInstanceOf(Movies.Failure.class).hasMessageContaining("Slug");
        assertThatThrownBy(()->news.save(actor,id,input(a.article().slug(),"DRAFT",false,a.article().version()))).isInstanceOf(Movies.Failure.class);
        var hidden=news.save(actor,id,input(a.article().slug(),"HIDDEN",false,a.article().version()));
        assertThatThrownBy(()->news.publicDetail(hidden.article().slug())).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->news.delete(actor,id,hidden.article().version())).isInstanceOf(Movies.Failure.class);
        var restored=news.save(actor,id,input(hidden.article().slug(),"PUBLISHED",false,hidden.article().version()));
        assertThat(restored.article().publishedAt()).isEqualTo(a.article().publishedAt());
        assertThatThrownBy(()->news.save(actor,id,input(restored.article().slug(),"HIDDEN",false,a.article().version()))).isInstanceOf(Movies.Failure.class).hasMessageContaining("đã thay đổi");
        var draft=create("DRAFT",false);news.delete(actor,Long.valueOf(draft.article().id()),draft.article().version());
    }
    @Test void concurrentFeaturedSwapsStayUniqueAndPublicPagesDoNotDuplicate()throws Exception{
        var a=create("PUBLISHED",false);var b=create("PUBLISHED",false);
        String email=prefix+"-second@example.test";jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'ADMIN','ACTIVE',?,1)",prefix,email,email.toUpperCase(Locale.ROOT),passwords.encode("News test 12345"));
        otherAccount=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);var otherSession=auth.login(email,"News test 12345",prefix+"other");var other=new Movies.Actor(otherAccount,otherSession.family);
        try(var pool=Executors.newFixedThreadPool(2)){
            var one=pool.submit(()->news.save(actor,Long.valueOf(a.article().id()),input(a.article().slug(),"PUBLISHED",true,a.article().version())));
            var two=pool.submit(()->news.save(other,Long.valueOf(b.article().id()),input(b.article().slug(),"PUBLISHED",true,b.article().version())));
            one.get(15,TimeUnit.SECONDS);two.get(15,TimeUnit.SECONDS);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.NewsArticle WHERE IsFeatured=1",Integer.class)).isEqualTo(1);
        var page=news.page(null,"MOVIES","","",0,1,true);var ids=page.featured().stream().map(News.Card::id).toList();
        assertThat(page.items()).noneMatch(c->ids.contains(c.id()));
        var next=news.page(null,"MOVIES","","",1,1,true);assertThat(next.items()).noneMatch(c->page.items().stream().anyMatch(o->o.id().equals(c.id())));
        var featured=page.featured().getFirst();var d=news.detail(actor,Long.parseLong(featured.id()));
        news.save(actor,Long.valueOf(featured.id()),input(d.article().slug(),"HIDDEN",true,d.article().version()));
        assertThat(news.page(null,"MOVIES","","",0,6,true).featured()).noneMatch(c->c.id().equals(featured.id()));
    }
    @Test void featuredSwapPreservesExistingWindowsNewlinesAndRejectsOtherControls() {
        var first=create("PUBLISHED",true);var second=create("PUBLISHED",false);
        long id=Long.parseLong(second.article().id());
        String content="## Bài viết có sẵn\r\n\r\nNội dung tiếng Việt.\rĐoạn tiếp theo.";
        jdbc.update("UPDATE dbo.NewsArticle SET Content=? WHERE NewsArticleID=?",content,id);
        var existing=news.detail(actor,id);var card=existing.article();
        var saved=news.save(actor,id,new News.Input(card.title(),card.slug(),card.category(),card.summary(),existing.imageKey(),existing.content(),card.status(),true,card.version()));
        assertThat(saved.content()).isEqualTo(content.replace("\r\n","\n").replace('\r','\n'));
        assertThat(saved.article().featured()).isTrue();
        assertThat(news.detail(actor,Long.parseLong(first.article().id())).article().featured()).isFalse();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.NewsArticle WHERE IsFeatured=1",Integer.class)).isEqualTo(1);
        assertThatThrownBy(()->news.save(actor,id,new News.Input(card.title(),card.slug(),card.category(),card.summary(),existing.imageKey(),"Nội dung\u0000không hợp lệ",card.status(),false,saved.article().version()))).isInstanceOf(Movies.Failure.class);
        assertThat(news.detail(actor,id).article().featured()).isTrue();
    }
    @Test void seedReplayDoesNotOverwriteEditedArticleOrDuplicate() {
        new TransactionTemplate(manager).executeWithoutResult(tx->{
            Long seed=jdbc.queryForObject("SELECT NewsArticleID FROM dbo.NewsArticle WHERE SeedKey='cinema-editorial-01'",Long.class);
            jdbc.update("UPDATE dbo.NewsArticle SET Title=N'Admin edited',Slug=? WHERE NewsArticleID=?",prefix,seed);
            try {String sql=new String(new org.springframework.core.io.ClassPathResource("db/migration/V17__news_editorial_seed.sql").getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
                for(String batch:sql.split("(?m)^GO\\s*$"))if(!batch.isBlank())jdbc.execute(batch);
            }catch(Exception e){throw new RuntimeException(e);}
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.NewsArticle WHERE SeedKey LIKE 'cinema-editorial-%'",Integer.class)).isEqualTo(10);
            assertThat(jdbc.queryForObject("SELECT Title FROM dbo.NewsArticle WHERE NewsArticleID=?",String.class,seed)).isEqualTo("Admin edited");
            tx.setRollbackOnly();
        });
    }
    @Test void contentRejectsHtmlAndUnsafeLinksAndRelatedRemainPublished(){
        assertThatThrownBy(()->News.validateContent("<script>alert(1)</script>")).isInstanceOf(Movies.Failure.class);
        assertThatThrownBy(()->News.validateContent("[x](javascript:alert(1))")).isInstanceOf(Movies.Failure.class);
        assertThat(News.safeLink("/\\evil.example")).isFalse();assertThat(News.safeLink("//evil.example")).isFalse();
        var a=create("PUBLISHED",false);var related=news.publicDetail(a.article().slug()).related();
        assertThat(related).hasSizeLessThanOrEqualTo(3).allMatch(c->c.status().equals("PUBLISHED")&&!c.id().equals(a.article().id()));
    }
    @Test void legacyGeneratedSlugCanBeReadAndListProjectionOmitsContent()throws Exception {
        long id=jdbc.queryForObject("INSERT dbo.NewsArticle(Title,Content,Status,PublishedAt) OUTPUT inserted.NewsArticleID VALUES(N'Legacy',N'<b>Old text</b>','PUBLISHED',SYSUTCDATETIME())",Long.class);articles.add(id);
        var detail=news.detail(actor,id);
        assertThat(detail.article().slug()).isEqualTo(detail.article().slug().toLowerCase(Locale.ROOT));
        assertThat(news.publicDetail(detail.article().slug()).article().id()).isEqualTo(Long.toString(id));
        mvc.perform(get("/api/news")).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].content").doesNotExist()).andExpect(jsonPath("$.featured[0].content").doesNotExist());
    }
    @Test void newsImagesUseSharedStorageAndAreNotGarbageCollectedWhileReferenced()throws Exception {
        var bytes=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(16,16,java.awt.image.BufferedImage.TYPE_INT_RGB),"jpeg",bytes);
        String key=movies.upload(actor,bytes.toByteArray());var base=input(prefix,"DRAFT",false,null);
        var draft=news.save(actor,null,new News.Input(base.title(),base.slug(),base.category(),base.summary(),key,base.content(),base.status(),false,null));articles.add(Long.valueOf(draft.article().id()));
        jdbc.update("UPDATE dbo.MovieAsset SET CreatedAt=DATEADD(day,-2,SYSUTCDATETIME()) WHERE AssetKey=?",key);
        movies.cleanup();assertThat(imageFiles.exists(key)).isTrue();
        mvc.perform(get("/api/movie-assets/"+key)).andExpect(status().isNotFound());
        var published=news.save(actor,Long.valueOf(draft.article().id()),new News.Input(base.title(),base.slug(),base.category(),base.summary(),key,base.content(),"PUBLISHED",false,draft.article().version()));
        mvc.perform(get(published.article().imageUrl())).andExpect(status().isOk()).andExpect(content().contentType("image/jpeg"));
        news.save(actor,Long.valueOf(draft.article().id()),new News.Input(base.title(),base.slug(),base.category(),base.summary(),key,base.content(),"HIDDEN",false,published.article().version()));
        mvc.perform(get(published.article().imageUrl())).andExpect(status().isNotFound());
        movies.cleanup();assertThat(imageFiles.exists(key)).isTrue();
    }
    @Test void realHttpPublicNewsAndOptionalLiveBrowser()throws Exception {
        var client=java.net.http.HttpClient.newHttpClient();var result=client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+port+"/api/news")).GET().build(),java.net.http.HttpResponse.BodyHandlers.ofString());
        assertThat(result.statusCode()).isEqualTo(200);assertThat(result.body()).contains("nhung-chuyen-phieu-luu-tren-man-anh-lon");
        if("true".equals(System.getenv("CINEMA_NEWS_BROWSER"))) {
            var builder=new ProcessBuilder("node","--test","tests/news-live.mjs").directory(java.nio.file.Path.of("../frontend").toFile()).redirectErrorStream(true);
            builder.environment().put("CINEMA_LIVE_NEWS_API","http://127.0.0.1:"+port);
            builder.environment().put("CINEMA_LIVE_NEWS_TOKEN",bearer().substring(7));builder.environment().put("CINEMA_LIVE_NEWS_ACCOUNT",Long.toString(account));builder.environment().put("CINEMA_LIVE_NEWS_FAMILY",session.family.toString());
            var process=builder.start();
            var output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            assertThat(process.waitFor(120,TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).as(output).isZero();
        }
    }
}
