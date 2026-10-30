package com.ngtoan.cinema.infrastructure.email;
import com.ngtoan.cinema.application.auth.ResetEmail;
import org.springframework.stereotype.Component;
@Component
public class BrevoResetEmail implements ResetEmail {
    private final BrevoRegistrationEmail brevo;
    public BrevoResetEmail(@org.springframework.beans.factory.annotation.Value("${cinema.brevo.api-key:}") String key,
        @org.springframework.beans.factory.annotation.Value("${cinema.brevo.sender-email:}") String email,
        @org.springframework.beans.factory.annotation.Value("${cinema.brevo.sender-name:Cinema}") String name,
        @org.springframework.beans.factory.annotation.Value("${cinema.brevo.base-url:https://api.brevo.com/v3}") String url,
        @org.springframework.beans.factory.annotation.Value("${cinema.brevo.timeout-seconds:10}") int timeout){this.brevo=new BrevoRegistrationEmail(key,email,name,url,timeout);}
    public void send(String email,String code,int seconds){brevo.sendReset(email,code,seconds);}
}
