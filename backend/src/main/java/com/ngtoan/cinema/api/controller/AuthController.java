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
    private final String issuer,audience,sameSite;private final boolean secure;
    public AuthController(AuthService service,JwtEncoder encoder,Clock clock,@Value("${cinema.auth.issuer:cinema}") String issuer,
        @Value("${cinema.auth.audience:cinema-web}") String audience,@Value("${cinema.auth.cookie-secure:true}") boolean secure,
        @Value("${cinema.auth.cookie-same-site:Strict}") String sameSite,@Value("${cinema.auth.local-http:false}") boolean localHttp,
        @Value("${cinema.registration.frontend-origin}") String origin) {
        this.service=service;this.encoder=encoder;this.clock=clock;this.issuer=issuer;this.audience=audience;this.secure=secure;this.sameSite=sameSite;
        if(!List.of("Strict","Lax","None").contains(sameSite)||(!secure&&(!localHttp||!(origin.startsWith("http://localhost:")||origin.startsWith("http://127.0.0.1:"))))||("None".equals(sameSite)&&!secure))throw new IllegalArgumentException("Unsafe authentication cookie configuration");
    }
    private String cookie(String raw,Duration age) {return ResponseCookie.from("cinema_refresh",raw).httpOnly(true).secure(secure).sameSite(sameSite).path("/api/auth").maxAge(age).build().toString();}
    private ResponseEntity<Credentials> response(AuthService.Session s) {
        Instant now=clock.instant(),expires=now.plusSeconds(900);
        var claims=JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(s.user.accountId()).issuedAt(now).expiresAt(expires).claim("family",s.family.toString()).build();
        String token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookie(s.refresh,Duration.between(now,s.expires))).body(new Credentials(token,expires,s.user));
    }
    @GetMapping("/csrf") public ResponseEntity<Map<String,String>> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("headerName",token.getHeaderName(),"token",token.getToken()));
    }
    @PostMapping("/login") public ResponseEntity<Credentials> login(@Valid @RequestBody Login input,HttpServletRequest request) {return response(service.login(input.email,input.password,request.getRemoteAddr()));}
    @PostMapping("/refresh") public ResponseEntity<Credentials> refresh(@CookieValue(name="cinema_refresh",required=false) String raw) {return response(service.refresh(raw));}
    @PostMapping("/logout") public ResponseEntity<Void> logout(@CookieValue(name="cinema_refresh",required=false) String raw) {
        service.logout(raw);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookie("",Duration.ZERO)).build();
    }
    @GetMapping("/me") public ResponseEntity<AuthService.User> me(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.current(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family"))));
    }
}
