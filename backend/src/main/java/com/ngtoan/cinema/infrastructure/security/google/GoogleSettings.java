package com.ngtoan.cinema.infrastructure.security.google;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import lombok.Getter;
import lombok.Setter;

@Component @ConfigurationProperties("cinema.google") @Getter @Setter
public class GoogleSettings {
    private boolean enabled;
    private String clientId="";
    private String clientSecret="";
    private String backendOrigin="http://localhost:8080";
    public void validate(){
        if(!enabled)return;
        if(clientId.isBlank())throw new IllegalStateException("Missing CINEMA_GOOGLE_CLIENT_ID");
        if(clientSecret.isBlank())throw new IllegalStateException("Missing CINEMA_GOOGLE_CLIENT_SECRET");
        try {var uri=java.net.URI.create(backendOrigin);if(uri.getHost()==null||uri.getUserInfo()!=null||uri.getQuery()!=null||uri.getFragment()!=null||!uri.getPath().isEmpty()||!(uri.getScheme().equals("https")||uri.getScheme().equals("http")&&java.util.List.of("localhost","127.0.0.1").contains(uri.getHost())))throw new IllegalArgumentException();}
        catch(Exception e){throw new IllegalStateException("Invalid CINEMA_GOOGLE_BACKEND_ORIGIN");}
    }
}
