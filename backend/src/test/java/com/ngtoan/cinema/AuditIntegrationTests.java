package com.ngtoan.cinema;
import com.ngtoan.cinema.application.audit.*;import com.ngtoan.cinema.application.auth.*;import com.ngtoan.cinema.application.movies.*;import com.ngtoan.cinema.application.news.*;
import java.time.*;import java.util.*;
import org.junit.jupiter.api.*;import org.springframework.beans.factory.annotation.Autowired;import org.springframework.boot.test.context.SpringBootTest;import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;import org.springframework.jdbc.core.JdbcTemplate;import org.springframework.security.crypto.password.PasswordEncoder;import org.springframework.test.web.servlet.MockMvc;import org.springframework.transaction.PlatformTransactionManager;import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class AuditIntegrationTests extends SqlServerIntegrationSupport {
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @org.springframework.test.context.DynamicPropertySource static void frontend(org.springframework.test.context.DynamicPropertyRegistry r){r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4280");r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");}
    @Autowired Audits audits;@Autowired News news;@Autowired AuthService auth;@Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;@Autowired PlatformTransactionManager manager;@Autowired MockMvc mvc;@Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;
    long account;String prefix;AuthService.Session session;Movies.Actor actor;List<Long> articles=new ArrayList<>();
    @BeforeEach void setup(){prefix="audit-"+UUID.randomUUID().toString().replaceAll("[0-9]","x");String email=prefix+"@example.test";jdbc.update("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) VALUES(?,?,?,'ADMIN','ACTIVE',?,1)",prefix,email,email.toUpperCase(Locale.ROOT),passwords.encode("Audit test 12345"));account=jdbc.queryForObject("SELECT AccountID FROM dbo.Account WHERE Email=?",Long.class,email);session=auth.login(email,"Audit test 12345",prefix);actor=new Movies.Actor(account,session.family);}
    @AfterEach void cleanup(){for(long id:articles){jdbc.update("DELETE dbo.AuditRecord WHERE TargetType='NewsArticle' AND TargetReference=?",Long.toString(id));jdbc.update("DELETE dbo.NewsArticle WHERE NewsArticleID=?",id);}jdbc.update("DELETE dbo.AuditRecord WHERE ActorAccountID=?",account);jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",account);jdbc.update("DELETE dbo.Account WHERE AccountID=?",account);}
    News.Input input(String title,String content,String version){return new News.Input(title,prefix,"MOVIES","Mô tả","seed:space.jpg",content,"DRAFT",false,version);}
    News.Detail create(){var d=news.save(actor,null,input("Tên bài kiểm thử","Nội dung riêng tư không được ghi audit",null));articles.add(Long.valueOf(d.article().id()));return d;}
    AuditStore.Slice list(String keyword,int page,int size){return audits.list(actor,null,null,"","","","",keyword.equals(prefix)?Long.toString(account):keyword,page,size);}
    String bearer(){return "Bearer "+encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(account)).claim("family",session.family.toString()).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build())).getTokenValue();}
    @Test void actualChangesSnapshotNoopRollbackAndDeletedTarget() throws Exception {
        var d=create();long id=Long.parseLong(d.article().id());var initial=list(prefix,0,20);assertThat(initial.items()).hasSize(1);assertThat(initial.items().getFirst().actorName()).isEqualTo(prefix);assertThat(initial.items().getFirst().changes()).doesNotContain("Nội dung riêng tư");
        // Core SQL assertions always run; the optional browser is an extra check, not a skipped test.
        liveBrowserReadsCommittedAudit();
        var unchanged=news.save(actor,id,input(d.article().title(),d.content(),d.article().version()));assertThat(list(prefix,0,20).total()).isEqualTo(1);
        var changed=news.save(actor,id,input("Tên mới",d.content()+" sửa lần một",unchanged.article().version()));assertThat(list(prefix,0,20).total()).isEqualTo(2);
        new TransactionTemplate(manager).executeWithoutResult(tx->{news.save(actor,id,input("Sửa sẽ rollback","Không được lưu",changed.article().version()));tx.setRollbackOnly();});assertThat(list(prefix,0,20).total()).isEqualTo(2);
        jdbc.update("UPDATE dbo.Account SET FullName=N'Tên hiện tại khác' WHERE AccountID=?",account);assertThat(audits.detail(actor,Long.parseLong(initial.items().getFirst().id())).actorName()).isEqualTo(prefix);
        news.delete(actor,id,news.detail(actor,id).article().version());var last=list(prefix,0,20);assertThat(last.total()).isEqualTo(3);assertThat(last.items().getFirst().targetName()).isEqualTo("Tên mới");assertThat(audits.detail(actor,Long.parseLong(last.items().getFirst().id())).targetUrl()).isNull();
    }
    @Test void localDateBoundariesPaginationAndLegacyAreTruthful(){
        new TransactionTemplate(manager).executeWithoutResult(tx->{for(String at:List.of("2026-11-08T16:59:59.999","2026-11-08T17:00:00","2026-11-09T16:59:59.999","2026-11-09T17:00:00"))jdbc.update("INSERT dbo.AuditRecord(ActorAccountID,Action,TargetType,TargetReference,OccurredAt) VALUES(?,'LEGACY_ACTION','NewsArticle',?,?)",account,prefix,LocalDateTime.parse(at));});
        var day=audits.list(actor,LocalDate.of(2026,11,9),LocalDate.of(2026,11,9),"NEWS","LEGACY_ACTION","UNKNOWN","UNKNOWN",prefix,0,1);assertThat(day.total()).isEqualTo(2);assertThat(day.items()).hasSize(1);assertThat(day.items().getFirst().legacy()).isTrue();assertThat(day.items().getFirst().actorName()).isEqualTo("Tài khoản #"+account);
        var next=audits.list(actor,LocalDate.of(2026,11,9),LocalDate.of(2026,11,9),"NEWS","LEGACY_ACTION","UNKNOWN","UNKNOWN",prefix,1,1);assertThat(next.items().getFirst().id()).isNotEqualTo(day.items().getFirst().id());
        assertThatThrownBy(()->audits.list(actor,LocalDate.of(2026,11,10),LocalDate.of(2026,11,9),"","","","","",0,20)).isInstanceOf(Movies.Failure.class);assertThatThrownBy(()->list(prefix,0,51)).isInstanceOf(Movies.Failure.class);
    }
    @Test void apiAuthorizationAndNoSensitivePayload() throws Exception {
        var d=create();mvc.perform(get("/api/admin/audit")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/admin/audit").header("Authorization",bearer()).param("keyword",prefix)).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].actorId").value(Long.toString(account))).andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString(d.content()))));
        jdbc.update("UPDATE dbo.Account SET Role='CUSTOMER' WHERE AccountID=?",account);mvc.perform(get("/api/admin/audit").header("Authorization",bearer())).andExpect(status().isForbidden());
        jdbc.update("UPDATE dbo.Account SET Role='ADMIN',Status='LOCKED' WHERE AccountID=?",account);assertThatThrownBy(()->list(prefix,0,20)).isInstanceOf(AuthFailure.class);
    }
    @Test void adminFoodMutationThroughHttpHasRealActorAndNoopDoesNotAppend() throws Exception {
        String content="{\"name\":\""+prefix+"\",\"category\":\"DRINK\",\"description\":\"Riêng tư customer@example.test\",\"price\":25000,\"available\":true}";
        org.springframework.test.web.servlet.request.RequestPostProcessor csrf=r->{r.setCookies(new jakarta.servlet.http.Cookie("XSRF-TOKEN","fixture"));r.addHeader("X-XSRF-TOKEN","fixture");return r;};
        Long food=null;try{
            mvc.perform(post("/api/admin/foods").header("Authorization",bearer()).with(csrf).contentType("application/json").content(content)).andExpect(status().isNoContent());
            food=jdbc.queryForObject("SELECT FoodProductID FROM dbo.FoodProduct WHERE Name=?",Long.class,prefix);
            var events=list(prefix,0,20);assertThat(events.items()).hasSize(1);assertThat(events.items().getFirst().action()).isEqualTo("FOOD_CREATED");assertThat(events.items().getFirst().actorKind()).isEqualTo("ADMIN");assertThat(events.items().getFirst().changes()).doesNotContain("customer@example.test","Riêng tư");
            mvc.perform(patch("/api/admin/foods/"+food).header("Authorization",bearer()).with(csrf).contentType("application/json").content(content)).andExpect(status().isNoContent());assertThat(list(prefix,0,20).total()).isEqualTo(1);
            mvc.perform(patch("/api/admin/foods/"+food).header("Authorization",bearer()).with(csrf).contentType("application/json").content(content.replace("25000","30000"))).andExpect(status().isNoContent());assertThat(list(prefix,0,20).total()).isEqualTo(2);
        }finally{jdbc.update("DELETE dbo.FoodProduct WHERE Name=?",prefix);}
    }
    private void liveBrowserReadsCommittedAudit() throws Exception {
        if(!"true".equals(System.getenv("CINEMA_AUDIT_BROWSER"))) return;
        var builder=new ProcessBuilder("node","--test","tests/audit-live.mjs").directory(java.nio.file.Path.of("../frontend").toFile()).redirectErrorStream(true);
        builder.environment().put("CINEMA_LIVE_AUDIT_API","http://127.0.0.1:"+port);builder.environment().put("CINEMA_LIVE_AUDIT_TOKEN",bearer().substring(7));builder.environment().put("CINEMA_LIVE_AUDIT_ACCOUNT",Long.toString(account));builder.environment().put("CINEMA_LIVE_AUDIT_FAMILY",session.family.toString());
        var process=builder.start();var output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(process.waitFor(120,java.util.concurrent.TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).as(output).isZero();
    }
}
