package com.ngtoan.cinema;

import com.ngtoan.cinema.application.notifications.*;
import com.ngtoan.cinema.application.movies.Movies;
import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.infrastructure.notifications.NotificationOutbox;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc(print=org.springframework.boot.webmvc.test.autoconfigure.MockMvcPrint.NONE)
class NotificationsIntegrationTests extends SqlServerIntegrationSupport {
    @Autowired Notifications service;@Autowired NotificationStore store;@Autowired AuthService auth;@Autowired JdbcTemplate jdbc;@Autowired PasswordEncoder passwords;
    @Autowired org.springframework.transaction.PlatformTransactionManager manager;@Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired org.springframework.security.oauth2.jwt.JwtEncoder encoder;@Autowired NotificationOutbox worker;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean org.springframework.messaging.simp.SimpMessagingTemplate messages;
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @Autowired org.springframework.messaging.simp.user.SimpUserRegistry users;
    @org.springframework.test.context.DynamicPropertySource static void config(org.springframework.test.context.DynamicPropertyRegistry r){r.add("cinema.notifications.worker-delay-ms",()->"86400000");r.add("cinema.registration.frontend-origin",()->"http://127.0.0.1:4277");r.add("cinema.auth.cookie-secure",()->"false");r.add("cinema.auth.local-http",()->"true");}
    long customer,admin,other;Movies.Actor actor,moderator,second;AuthService.Session session,adminSession;String prefix;
    @BeforeEach void setup(){prefix="notice-"+UUID.randomUUID();customer=account("CUSTOMER");admin=account("ADMIN");other=account("ADMIN");session=login(customer);adminSession=login(admin);actor=new Movies.Actor(customer,session.family);moderator=new Movies.Actor(admin,adminSession.family);second=new Movies.Actor(other,login(other).family);}
    long account(String role){String email=UUID.randomUUID()+"@example.test";return jdbc.queryForObject("INSERT dbo.Account(FullName,Email,NormalizedEmail,Role,Status,PasswordHash,EmailVerified) OUTPUT inserted.AccountID VALUES(?,?,?,?,'ACTIVE',?,1)",Long.class,prefix,email,email.toUpperCase(Locale.ROOT),role,passwords.encode("Notice fixture 12345"));}
    AuthService.Session login(long id){return auth.login(jdbc.queryForObject("SELECT Email FROM dbo.Account WHERE AccountID=?",String.class,id),"Notice fixture 12345",prefix);}
    @AfterEach void cleanup(){org.mockito.Mockito.reset(messages);NotificationTestCleanup.remove(jdbc,customer,admin,other);for(long id:new long[]{customer,admin,other}){jdbc.update("DELETE dbo.AuthSession WHERE AccountID=?",id);jdbc.update("DELETE dbo.Account WHERE AccountID=?",id);}}
    void emit(String key,Long owner,boolean admins){new TransactionTemplate(manager).executeWithoutResult(t->{store.lock(true);store.emit(UUID.nameUUIDFromBytes((prefix+key).getBytes(java.nio.charset.StandardCharsets.UTF_8)),"REVIEW_CREATED","Đánh giá mới",prefix+" · Nội dung sự kiện đã lưu.","Review","123","REVIEWS",false,null,owner,admins,customer);});}
    String token(long id,AuthService.Session session){return encoder.encode(org.springframework.security.oauth2.jwt.JwtEncoderParameters.from(org.springframework.security.oauth2.jwt.JwsHeader.with(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build(),org.springframework.security.oauth2.jwt.JwtClaimsSet.builder().issuer("cinema").audience(List.of("cinema-web")).subject(Long.toString(id)).issuedAt(Instant.now().minusSeconds(1)).expiresAt(Instant.now().plusSeconds(900)).claim("family",session.family.toString()).build())).getTokenValue();}
    @Test void durableRecipientsDedupeAndRollback(){
        emit("one",null,true);emit("one",null,true);
        assertThat(service.summary(moderator).unread()).isEqualTo(1);assertThat(service.summary(second).unread()).isEqualTo(1);assertThat(service.summary(actor).unread()).isZero();
        jdbc.update("UPDATE dbo.Account SET Status='LOCKED' WHERE AccountID=?",other);emit("two",null,true);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.Notification WHERE AccountID=?",Integer.class,other)).isEqualTo(1);
        var tx=new TransactionTemplate(manager);tx.executeWithoutResult(t->{emit("rolledback",customer,false);t.setRollbackOnly();});assertThat(service.summary(actor).unread()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?)",Integer.class,UUID.nameUUIDFromBytes((prefix+"rolledback").getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString())).isZero();
    }
    @Test void ownedReadIsIdempotentAndReadAllCannotSwallowNewNotifications()throws Exception{
        emit("one",null,true);var page=service.list(moderator,false,"ALL",0,1);long id=Long.parseLong(page.items().getFirst().id());
        assertThatThrownBy(()->service.read(actor,id)).isInstanceOf(Movies.Failure.class);service.read(moderator,id);var readAt=service.list(moderator,false,"ALL",0,10).items().getFirst().readAt();service.read(moderator,id);
        assertThat(service.list(moderator,false,"ALL",0,10).items().getFirst().readAt()).isEqualTo(readAt);assertThat(service.summary(second).unread()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.OutboxEvent WHERE EventType='NOTIFICATIONS_READ' AND AggregateReference=?",Integer.class,Long.toString(admin))).isEqualTo(1);
        emit("old",null,true);String boundary=service.summary(moderator).throughId();
        try(var pool=Executors.newFixedThreadPool(2)){var gate=new CountDownLatch(1);var a=pool.submit(()->{gate.await();return service.readAll(moderator,boundary);});var b=pool.submit(()->{gate.await();emit("new",null,true);return true;});gate.countDown();a.get(15,TimeUnit.SECONDS);b.get(15,TimeUnit.SECONDS);}
        assertThat(service.summary(moderator).unread()).isEqualTo(1);assertThat(service.list(moderator,true,"ALL",0,10).items()).allMatch(n->Long.parseLong(n.id())>Long.parseLong(boundary));
        var first=service.list(moderator,false,"ALL",0,1);var next=service.list(moderator,false,"ALL",1,1);assertThat(first.total()).isEqualTo(3);assertThat(first.items().getFirst().id()).isNotEqualTo(next.items().getFirst().id());
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());mvc.perform(get("/api/notifications").header("Authorization","Bearer "+token(customer,session))).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
        mvc.perform(post("/api/notifications/"+id+"/read").with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()).header("Authorization","Bearer "+token(customer,session))).andExpect(status().isNotFound());
    }
    @Test void failedRealtimeRetriesWithoutLosingInbox(){
        emit("delivery",customer,false);String event=UUID.nameUUIDFromBytes((prefix+"delivery").getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        org.mockito.Mockito.doThrow(new org.springframework.messaging.MessagingException("fixture offline")).when(messages).convertAndSendToUser(org.mockito.ArgumentMatchers.anyString(),org.mockito.ArgumentMatchers.eq("/queue/notifications"),org.mockito.ArgumentMatchers.any(Object.class));
        worker.publish();assertThat(service.summary(actor).unread()).isEqualTo(1);assertThat(jdbc.queryForObject("SELECT Status FROM dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?)",String.class,event)).isEqualTo("PENDING");
        org.mockito.Mockito.reset(messages);jdbc.update("UPDATE dbo.OutboxEvent SET AvailableAt=DATEADD(second,-1,SYSUTCDATETIME()) WHERE EventID=CONVERT(uniqueidentifier,?)",event);worker.publish();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?)",String.class,event)).isEqualTo("PUBLISHED");assertThat(service.summary(actor).unread()).isEqualTo(1);
        jdbc.update("UPDATE dbo.OutboxEvent SET Status='PROCESSING',LeaseToken=NEWID(),LeaseUntil=DATEADD(second,-1,SYSUTCDATETIME()) WHERE EventID=CONVERT(uniqueidentifier,?)",event);worker.publish();
        assertThat(jdbc.queryForObject("SELECT Status FROM dbo.OutboxEvent WHERE EventID=CONVERT(uniqueidentifier,?)",String.class,event)).isEqualTo("PUBLISHED");assertThat(service.summary(actor).unread()).isEqualTo(1);
    }
    static class Socket implements java.net.http.WebSocket.Listener,AutoCloseable {
        java.net.http.WebSocket socket;final BlockingQueue<String> frames=new LinkedBlockingQueue<>();final StringBuilder chunks=new StringBuilder();
        Socket(int port,String token)throws Exception{socket=java.net.http.HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(java.net.URI.create("ws://127.0.0.1:"+port+"/ws/seats"),this).get(5,TimeUnit.SECONDS);send("CONNECT\naccept-version:1.2\nheart-beat:0,0\n"+(token==null?"":"Authorization:Bearer "+token+"\n")+"\n\0");assertThat(frames.poll(5,TimeUnit.SECONDS)).startsWith("CONNECTED");}
        public void onOpen(java.net.http.WebSocket ws){ws.request(1);}
        public CompletionStage<?> onText(java.net.http.WebSocket ws,CharSequence text,boolean last){chunks.append(text);if(last){frames.add(chunks.toString());chunks.setLength(0);}ws.request(1);return null;}
        void send(String text){socket.sendText(text,true).join();}public void close(){socket.abort();}
    }
    @Test void websocketRequiresOwnAuthenticatedSubscriptionAndDeliversPrivately()throws Exception{
        try(var a=new Socket(port,token(customer,session));var b=new Socket(port,token(admin,adminSession));var anonymous=new Socket(port,null)){
            a.send("SUBSCRIBE\nid:a\ndestination:/user/queue/notifications\n\n\0");b.send("SUBSCRIBE\nid:b\ndestination:/user/queue/notifications\n\n\0");
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(System.nanoTime()<deadline&&(users.getUser(Long.toString(customer))==null||users.getUser(Long.toString(customer)).getSessions().stream().allMatch(s->s.getSubscriptions().isEmpty())))Thread.sleep(20);
            emit("private",customer,false);worker.publish();String frame=a.frames.poll(5,TimeUnit.SECONDS);assertThat(frame).startsWith("MESSAGE").contains("eventId");assertThat(b.frames.poll(300,TimeUnit.MILLISECONDS)).isNull();
            anonymous.send("SUBSCRIBE\nid:bad\ndestination:/user/queue/notifications\n\n\0");assertThat(anonymous.frames.poll(5,TimeUnit.SECONDS)).startsWith("ERROR");
            b.send("SUBSCRIBE\nid:wrong\ndestination:/user/"+customer+"/queue/notifications\n\n\0");assertThat(b.frames.poll(5,TimeUnit.SECONDS)).startsWith("ERROR");
        }
    }
    @Test void optionalLiveBrowserChecksClientAdminAndReadSync()throws Exception{
        if(!"true".equals(System.getenv("CINEMA_NOTIFICATIONS_BROWSER")))return;
        emit("offline-client",customer,false);emit("offline-admin",null,true);
        var builder=new ProcessBuilder("node","--test","tests/notifications-live.mjs").directory(new java.io.File("../frontend")).redirectErrorStream(true);var env=builder.environment();
        env.put("CINEMA_LIVE_NOTICE_API","http://127.0.0.1:"+port);env.put("CINEMA_LIVE_NOTICE_TOKEN",token(customer,session));env.put("CINEMA_LIVE_NOTICE_ACCOUNT",Long.toString(customer));env.put("CINEMA_LIVE_NOTICE_FAMILY",session.family.toString());
        env.put("CINEMA_LIVE_NOTICE_ADMIN_TOKEN",token(admin,adminSession));env.put("CINEMA_LIVE_NOTICE_ADMIN_ACCOUNT",Long.toString(admin));env.put("CINEMA_LIVE_NOTICE_ADMIN_FAMILY",adminSession.family.toString());
        var publisher=Executors.newSingleThreadScheduledExecutor();publisher.scheduleWithFixedDelay(worker::publish,0,250,TimeUnit.MILLISECONDS);
        try{var process=builder.start();String output=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);assertThat(process.waitFor(150,TimeUnit.SECONDS)).isTrue();assertThat(process.exitValue()).as(output).isZero();}finally{publisher.shutdownNow();publisher.awaitTermination(5,TimeUnit.SECONDS);}
    }
}
