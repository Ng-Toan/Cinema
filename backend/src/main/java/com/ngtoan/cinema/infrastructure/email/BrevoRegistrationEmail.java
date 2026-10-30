package com.ngtoan.cinema.infrastructure.email;

import com.ngtoan.cinema.application.registration.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;

@Component
public class BrevoRegistrationEmail implements RegistrationEmail {
    private final RestClient client;
    private final String apiKey,senderEmail,senderName;
    public BrevoRegistrationEmail(@Value("${cinema.brevo.api-key:}") String apiKey,
            @Value("${cinema.brevo.sender-email:}") String senderEmail,
            @Value("${cinema.brevo.sender-name:Cinema}") String senderName,
            @Value("${cinema.brevo.base-url:https://api.brevo.com/v3}") String baseUrl,
            @Value("${cinema.brevo.timeout-seconds:10}") int timeout) {
        this.apiKey=apiKey;this.senderEmail=senderEmail;this.senderName=senderName;
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(timeout)).build());
        factory.setReadTimeout(Duration.ofSeconds(timeout));
        client=RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
    }
    public void send(String email,String code,int seconds) {
        deliver(email,code,seconds,false);
    }
    public void sendReset(String email,String code,int seconds){deliver(email,code,seconds,true);}
    private void deliver(String email,String code,int seconds,boolean reset) {
        if (apiKey.isBlank() || senderEmail.isBlank()) throw new RegistrationException("EMAIL_UNAVAILABLE","Dịch vụ gửi email chưa được cấu hình.",503);
        String validity=seconds%60==0?seconds/60+" phút":seconds+" giây";
        String subject=reset?"Mã đặt lại mật khẩu Cinema":"Mã xác minh đăng ký Cinema";
        String text=(reset?"Mã đặt lại mật khẩu Cinema của bạn là ":"Mã xác minh email đăng ký Cinema của bạn là ")+code+". Mã có hiệu lực "+validity+". Không chia sẻ mã này. Nếu bạn không yêu cầu, hãy bỏ qua email.";
        try {
            var response=client.post().uri("/smtp/email").header("api-key",apiKey).body(Map.of(
                "sender",Map.of("email",senderEmail,"name",senderName),"to",List.of(Map.of("email",email)),
                "subject",subject,"textContent",text,"htmlContent","<html><body><p>"+text+"</p></body></html>"))
                .retrieve().toBodilessEntity();
            if(response.getStatusCode().value()!=201) throw new RegistrationException("EMAIL_UNKNOWN","Chưa xác nhận được dịch vụ tiếp nhận email. Vui lòng chờ rồi gửi lại.",503);
        } catch (RestClientResponseException e) {
            // Never expose/log provider response bodies, headers or credentials.
            throw new RegistrationException("EMAIL_UNAVAILABLE",e.getStatusCode().value()==429?
                "Dịch vụ email đang bận. Vui lòng chờ rồi gửi lại.":"Chưa gửi được email. Vui lòng thử lại sau.",503);
        } catch (RestClientException e) {
            throw new RegistrationException("EMAIL_UNKNOWN","Chưa xác định email đã được gửi hay chưa. Mã của yêu cầu này không dùng được; vui lòng chờ rồi gửi lại.",503);
        }
    }
}
