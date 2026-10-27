package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.time.*;
import java.util.Map;

@RestController @RequestMapping("/api/auth/google")
public class GoogleController {
    private final GoogleFlows flows;private final SessionCookies cookies;private final Clock clock;private final boolean enabled;
    public GoogleController(GoogleFlows flows,SessionCookies cookies,Clock clock,@Value("${cinema.google.enabled:false}") boolean enabled){this.flows=flows;this.cookies=cookies;this.clock=clock;this.enabled=enabled;}
    public record Start(String returnTo){}
    @GetMapping("/capability") public ResponseEntity<?> capability(){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("enabled",enabled));}
    @PostMapping("/start") public ResponseEntity<?> start(@RequestBody Start input,@CookieValue(name=SessionCookies.FLOW,required=false) String previous,@CookieValue(name="cinema_refresh",required=false) String raw){
        available();String id=flows.begin(previous,raw,input.returnTo());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.flow(id,false)).body(Map.of("authorizationPath","/oauth2/authorization/google"));
    }
    public record Profile(String fullName){} 
    @PostMapping("/complete") public ResponseEntity<?> complete(@RequestBody(required=false) Profile profile,@CookieValue(name=SessionCookies.FLOW,required=false) String id,@CookieValue(name="cinema_refresh",required=false) String raw){
        available();var completed=flows.complete(id,raw,profile==null?null:profile.fullName());var response=ResponseEntity.ok().cacheControl(CacheControl.noStore());
        if(completed.session!=null)response.header(HttpHeaders.SET_COOKIE,cookies.refresh(completed.session.refresh,Duration.between(clock.instant(),completed.session.expires)));
        return response.body(Map.of("returnTo",completed.returnTo));
    }
    @PostMapping("/finish") public ResponseEntity<Void> finish(@CookieValue(name=SessionCookies.FLOW,required=false) String id){flows.forget(id);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.flow("",true)).build();}
    @PostMapping("/cancel") public ResponseEntity<Void> cancel(@CookieValue(name=SessionCookies.FLOW,required=false) String id){flows.cancel(id);flows.forget(id);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.flow("",true)).build();}
    private void available(){if(!enabled)throw new GoogleFailure("unavailable");}
}
