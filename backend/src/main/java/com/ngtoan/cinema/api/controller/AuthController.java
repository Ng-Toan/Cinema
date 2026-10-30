package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.auth.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public static class Login {
        @NotBlank @Size(max=254) public String email;
        @NotBlank @Size(max=1024) public String password;
    }
    private final AuthService service;private final SessionResponses responses;
    private final com.ngtoan.cinema.infrastructure.security.SessionCookies cookies;
    private final GoogleFlows flows;
    @org.springframework.beans.factory.annotation.Autowired private org.springframework.security.web.csrf.CookieCsrfTokenRepository csrfTokens;
    public AuthController(AuthService service,SessionResponses responses,com.ngtoan.cinema.infrastructure.security.SessionCookies cookies,GoogleFlows flows) {
        this.service=service;this.responses=responses;this.cookies=cookies;this.flows=flows;
    }
    @GetMapping("/csrf") public ResponseEntity<Map<String,String>> csrf(CsrfToken token,HttpServletRequest request,HttpServletResponse response) {
        // Reissue at /api even when a pre-upgrade browser sent only the legacy /api/auth cookie.
        // Expire that narrower cookie so the browser cannot select a different token on auth calls.
        csrfTokens.saveToken(token,request,response);
        response.addHeader(HttpHeaders.SET_COOKIE,ResponseCookie.from("XSRF-TOKEN","").httpOnly(true).path("/api/auth").maxAge(Duration.ZERO).build().toString());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("headerName",token.getHeaderName(),"token",token.getToken()));
    }
    @PostMapping("/login") public ResponseEntity<SessionResponses.Credentials> login(@Valid @RequestBody Login input,HttpServletRequest request) {flows.cancel(com.ngtoan.cinema.infrastructure.security.SessionCookies.flowId(request));return responses.response(service.login(input.email,input.password,request.getRemoteAddr()),true,null);}
    @PostMapping("/refresh") public ResponseEntity<SessionResponses.Credentials> refresh(@CookieValue(name="cinema_refresh",required=false) String raw) {return responses.response(service.refresh(raw),false,null);}
    @PostMapping("/logout") public ResponseEntity<Void> logout(@CookieValue(name="cinema_refresh",required=false) String raw,jakarta.servlet.http.HttpServletRequest request) {
        flows.cancel(com.ngtoan.cinema.infrastructure.security.SessionCookies.flowId(request));
        service.logout(raw);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.refresh("",Duration.ZERO),cookies.flow("",true)).build();
    }
    @GetMapping("/me") public ResponseEntity<AuthService.User> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.current(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family"))));
    }
}
