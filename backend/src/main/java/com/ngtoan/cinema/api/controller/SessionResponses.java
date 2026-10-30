package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.AuthService;
import com.ngtoan.cinema.infrastructure.security.SessionCookies;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import java.time.*;
import java.util.*;

/** Login, refresh and in-profile credential changes share the same JWT/cookie policy. */
@Component
public class SessionResponses {
    public static final class Credentials {
        public final String accessToken,sessionFamily,replacesFamily;public final Instant expiresAt;public final AuthService.User user;
        Credentials(String access,Instant expires,AuthService.Session session,UUID previous){accessToken=access;expiresAt=expires;user=session.user;sessionFamily=session.family.toString();replacesFamily=previous==null?null:previous.toString();}
    }
    private final JwtEncoder encoder;private final Clock clock;private final SessionCookies cookies;private final String issuer,audience;
    public SessionResponses(JwtEncoder encoder,Clock clock,SessionCookies cookies,@Value("${cinema.auth.issuer:cinema}") String issuer,@Value("${cinema.auth.audience:cinema-web}") String audience){this.encoder=encoder;this.clock=clock;this.cookies=cookies;this.issuer=issuer;this.audience=audience;}
    public ResponseEntity<Credentials> response(AuthService.Session session,boolean clearFlow,UUID previous){
        Instant now=clock.instant(),expires=now.plusSeconds(900);
        var claims=JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience)).subject(session.user.accountId()).issuedAt(now).expiresAt(expires).claim("family",session.family.toString()).build();
        String token=encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(),claims)).getTokenValue();
        var response=ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE,cookies.refresh(session.refresh,Duration.between(now,session.expires)));
        if(clearFlow)response.header(HttpHeaders.SET_COOKIE,cookies.flow("",true));
        return response.body(new Credentials(token,expires,session,previous));
    }
}
