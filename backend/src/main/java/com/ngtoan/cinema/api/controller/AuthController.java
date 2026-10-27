package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.auth.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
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
    public static class Credentials {
        public final String accessToken;public final Instant expiresAt;public final AuthService.User user;
        Credentials(String token,Instant expires,AuthService.User user){accessToken=token;expiresAt=expires;this.user=user;}
    }
    private final AuthService service;private final JwtEncoder encoder;private final Clock clock;
    private final String issuer,audience;
    private final com.ngtoan.cinema.infrastructure.security.SessionCookies cookies;
    private final GoogleFlows flows;
    public AuthController(AuthService service,JwtEncoder encoder,Clock clock,@Value("${cinema.auth.issuer:cinema}") String issuer,
        @Value("${cinema.auth.audience:cinema-web}") String audience,
        com.ngtoan.cinema.infrastructure.security.SessionCookies cookies,GoogleFlows flows) {
        this.service=service;this.encoder=encoder;this.clock=clock;this.issuer=issuer;this.audience=audience;this.cookies=cookies;this.flows=flows;
    }
    private ResponseEntity<Credentials> response(AuthService.Session s,boolean clearFlow) {
        Instant now=clock.instant(),expires=now.plusSeconds(900);
        var claims=JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(s.user.accountId()).issuedAt(now).expiresAt(expires).claim("family",s.family.toString()).build();
        String token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
        var response=ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.refresh(s.refresh,Duration.between(now,s.expires)));
        if(clearFlow)response.header(HttpHeaders.SET_COOKIE,cookies.flow("",true));
        return response.body(new Credentials(token,expires,s.user));
    }
    @GetMapping("/csrf") public ResponseEntity<Map<String,String>> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("headerName",token.getHeaderName(),"token",token.getToken()));
    }
    @PostMapping("/login") public ResponseEntity<Credentials> login(@Valid @RequestBody Login input,HttpServletRequest request) {flows.cancel(com.ngtoan.cinema.infrastructure.security.SessionCookies.flowId(request));return response(service.login(input.email,input.password,request.getRemoteAddr()),true);}
    @PostMapping("/refresh") public ResponseEntity<Credentials> refresh(@CookieValue(name="cinema_refresh",required=false) String raw) {return response(service.refresh(raw),false);}
    @PostMapping("/logout") public ResponseEntity<Void> logout(@CookieValue(name="cinema_refresh",required=false) String raw,jakarta.servlet.http.HttpServletRequest request) {
        flows.cancel(com.ngtoan.cinema.infrastructure.security.SessionCookies.flowId(request));
        service.logout(raw);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.refresh("",Duration.ZERO),cookies.flow("",true)).build();
    }
    @GetMapping("/me") public ResponseEntity<AuthService.User> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.current(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family"))));
    }
}
