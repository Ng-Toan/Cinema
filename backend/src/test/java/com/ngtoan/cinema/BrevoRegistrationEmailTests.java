package com.ngtoan.cinema;

import com.ngtoan.cinema.infrastructure.email.BrevoRegistrationEmail;
import com.ngtoan.cinema.application.registration.RegistrationException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import java.net.InetSocketAddress;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.assertj.core.api.Assertions.*;

class BrevoRegistrationEmailTests {
    @Test void brevoAcceptsCorrectTransactionalPayloadAndSanitizesHttpFailures() throws Exception {
        AtomicInteger status=new AtomicInteger(201),requests=new AtomicInteger();AtomicReference<String> body=new AtomicReference<>(),key=new AtomicReference<>();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/smtp/email",exchange->{
            requests.incrementAndGet();body.set(new String(exchange.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));key.set(exchange.getRequestHeaders().getFirst("api-key"));
            byte[] reply="provider-private-detail".getBytes();exchange.sendResponseHeaders(status.get(),reply.length);exchange.getResponseBody().write(reply);exchange.close();
        });server.start();
        try {
            var sender=new BrevoRegistrationEmail("test-only-key","sender@example.test","Cinema","http://127.0.0.1:"+server.getAddress().getPort(),2);
            sender.send("receiver@example.test","001234",300);
            assertThat(key.get()).isEqualTo("test-only-key");assertThat(body.get()).contains("textContent","htmlContent","001234","5 phút").doesNotContain("campaign");
            sender.sendReset("receiver@example.test","001234",300);
            assertThat(body.get()).contains("Mã đặt lại mật khẩu Cinema").doesNotContain("Mã xác minh đăng ký Cinema");
            for(int value:new int[]{400,401,403,429,500,503}) {
                status.set(value);assertThatThrownBy(()->sender.send("receiver@example.test","001234",300)).isInstanceOfSatisfying(RegistrationException.class,e-> {
                    assertThat(e.status).isEqualTo(503);assertThat(e.getMessage()).doesNotContain("provider-private-detail","test-only-key","001234");assertThat(e.getCause()).isNull();
                });
            }
            assertThat(requests.get()).isEqualTo(8);
        } finally { server.stop(0); }
    }
    @Test void timeoutIsAmbiguousAndIsNotRetried() throws Exception {
        AtomicInteger requests=new AtomicInteger();CountDownLatch release=new CountDownLatch(1);
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/smtp/email",exchange->{requests.incrementAndGet();try{release.await(5,TimeUnit.SECONDS);}catch(InterruptedException e){Thread.currentThread().interrupt();}exchange.close();});server.start();
        try {
            var sender=new BrevoRegistrationEmail("test","sender@example.test","Cinema","http://127.0.0.1:"+server.getAddress().getPort(),1);
            assertThatThrownBy(()->sender.send("receiver@example.test","001234",300)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.code).isEqualTo("EMAIL_UNKNOWN"));
            assertThat(requests.get()).isEqualTo(1);
        } finally {release.countDown();server.stop(0);}
    }
}
