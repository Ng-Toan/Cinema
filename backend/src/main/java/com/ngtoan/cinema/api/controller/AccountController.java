package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import com.ngtoan.cinema.infrastructure.security.google.GoogleCallbackDiagnostics;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.time.Duration;

@RestController @RequestMapping("/api/auth/account")
public class AccountController {
    private final AccountSecurity service;private final GoogleFlows flows;private final SessionCookies cookies;private final boolean googleEnabled;
    @org.springframework.beans.factory.annotation.Autowired private SessionResponses responses;
    public AccountController(AccountSecurity service,GoogleFlows flows,SessionCookies cookies,@org.springframework.beans.factory.annotation.Value("${cinema.google.enabled:false}") boolean googleEnabled){this.service=service;this.flows=flows;this.cookies=cookies;this.googleEnabled=googleEnabled;}
    private long id(Jwt j){return Long.parseLong(j.getSubject());}private UUID family(Jwt j){return UUID.fromString(j.getClaimAsString("family"));}
    @GetMapping public ResponseEntity<?> get(@AuthenticationPrincipal Jwt j){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.profile(id(j),family(j)));}
    @PatchMapping public ResponseEntity<?> patch(@AuthenticationPrincipal Jwt j,@RequestBody Map<String,Object> fields){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.update(id(j),family(j),fields));}
    // Mutable DTO deliberately has no credential-bearing toString.
    public static class Password {public String currentPassword,newPassword,confirmPassword;}
    private ResponseEntity<Void> signedOut(){return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.refresh("",Duration.ZERO),cookies.flow("",true)).build();}
    @PostMapping("/password") public ResponseEntity<?> change(@AuthenticationPrincipal Jwt j,@RequestBody Password p,HttpServletRequest r,@CookieValue(name="cinema_refresh",required=false) String raw){service.requireCookieFamily(raw,family(j));var replacement=service.change(id(j),family(j),p.currentPassword,p.newPassword,p.confirmPassword,r.getRemoteAddr());return responses.response(replacement,true,family(j));}
    @PostMapping("/google/link") public ResponseEntity<?> link(@AuthenticationPrincipal Jwt j,@RequestBody Password p,HttpServletRequest r){return begin(j,p,AccountSecurity.Purpose.LINK_GOOGLE,r);}
    @PostMapping("/password/reauth") public ResponseEntity<?> reauth(@AuthenticationPrincipal Jwt j,HttpServletRequest r){return begin(j,null,AccountSecurity.Purpose.SET_PASSWORD,r);}
    @GetMapping("/password/status") public ResponseEntity<?> passwordStatus(@AuthenticationPrincipal Jwt j){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.passwordStatus(id(j),family(j)));}
    private ResponseEntity<?> begin(Jwt j,Password p,AccountSecurity.Purpose purpose,HttpServletRequest r){
        if(!googleEnabled)throw new GoogleFailure("unavailable");
        var binding=service.prepare(id(j),family(j),purpose,p==null?null:p.currentPassword,r.getRemoteAddr());
        String flow=flows.beginSecurity(SessionCookies.flowId(r),binding,purpose);
        GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.START,GoogleCallbackDiagnostics.Code.STARTED,flows.find(flow));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.flow(flow,false)).body(Map.of("authorizationPath","/oauth2/authorization/google"));
    }
    @PostMapping("/google/complete") public ResponseEntity<?> complete(@AuthenticationPrincipal Jwt j,@CookieValue(name=SessionCookies.FLOW,required=false) String flow){
        try{var result=flows.completeSecurity(flow,id(j),family(j));GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.COMPLETE,GoogleCallbackDiagnostics.Code.COMPLETED,flows.find(flow));return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);}
        catch(RuntimeException e){GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.COMPLETE,GoogleCallbackDiagnostics.classify(e),flows.find(flow));throw e;}
    }
    @PostMapping("/password/setup") public ResponseEntity<?> setup(@AuthenticationPrincipal Jwt j,@RequestBody Password p,@CookieValue(name=SessionCookies.FLOW,required=false) String flow,@CookieValue(name="cinema_refresh",required=false) String raw){
        try{service.requireCookieFamily(raw,family(j));var replacement=service.setupRecent(id(j),family(j),p.newPassword,p.confirmPassword);GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.SETUP,GoogleCallbackDiagnostics.Code.PASSWORD_SET,flows.find(flow));return responses.response(replacement,true,family(j));}
        catch(RuntimeException e){GoogleCallbackDiagnostics.event(GoogleCallbackDiagnostics.Stage.SETUP,GoogleCallbackDiagnostics.classify(e),flows.find(flow));throw e;}
    }
    @PostMapping("/google/unlink") public ResponseEntity<Void> unlink(@AuthenticationPrincipal Jwt j,@RequestBody Password p,HttpServletRequest r){service.unlink(id(j),family(j),p.currentPassword,r.getRemoteAddr());return signedOut();}
    @PostMapping("/google/cancel") public ResponseEntity<Void> cancel(@AuthenticationPrincipal Jwt j,@CookieValue(name=SessionCookies.FLOW,required=false) String flow){flows.cancel(flow);flows.forget(flow);service.cancelSetup(family(j));return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.flow("",true)).build();}
}
