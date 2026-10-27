package com.ngtoan.cinema.infrastructure.security;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import java.time.Duration;
import java.util.List;

@Component
public class SessionCookies {
    public static final String FLOW="cinema_google_flow";
    private final boolean secure;private final String sameSite;
    public SessionCookies(@Value("${cinema.auth.cookie-secure:true}") boolean secure,@Value("${cinema.auth.cookie-same-site:Strict}") String sameSite,
            @Value("${cinema.auth.local-http:false}") boolean localHttp,@Value("${cinema.registration.frontend-origin}") String origin){
        this.secure=secure;this.sameSite=sameSite;
        if(!List.of("Strict","Lax","None").contains(sameSite)||(!secure&&(!localHttp||!(origin.startsWith("http://localhost:")||origin.startsWith("http://127.0.0.1:"))))||("None".equals(sameSite)&&!secure))throw new IllegalArgumentException("Unsafe authentication cookie configuration");
    }
    public String refresh(String raw,Duration age){return ResponseCookie.from("cinema_refresh",raw).httpOnly(true).secure(secure).sameSite(sameSite).path("/api/auth").maxAge(age).build().toString();}
    public String flow(String id,boolean clear){return ResponseCookie.from(FLOW,id).httpOnly(true).secure(secure).sameSite("Lax").path("/").maxAge(clear?Duration.ZERO:Duration.ofMinutes(5)).build().toString();}
    public static String flowId(jakarta.servlet.http.HttpServletRequest request){if(request.getCookies()!=null)for(var c:request.getCookies())if(FLOW.equals(c.getName()))return c.getValue();return null;}
}
