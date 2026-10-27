package com.ngtoan.cinema.infrastructure.security;

import com.ngtoan.cinema.application.auth.*;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.context.annotation.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import java.nio.file.*;

import java.time.Clock;
import java.util.*;

@Configuration
public class JwtConfiguration {
    @Bean RSAKey authKey(@Value("${cinema.auth.private-key:}") String privatePath,@Value("${cinema.auth.public-key:}") String publicPath) {
        try {
            var factory=java.security.KeyFactory.getInstance("RSA");
            var p=(java.security.interfaces.RSAPrivateKey)factory.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pem(privatePath,"PRIVATE KEY")));
            var q=(java.security.interfaces.RSAPublicKey)factory.generatePublic(new java.security.spec.X509EncodedKeySpec(pem(publicPath,"PUBLIC KEY")));
            if(q.getModulus().bitLength()<2048||!p.getModulus().equals(q.getModulus()))throw new IllegalArgumentException();
            return new RSAKey.Builder(q).privateKey(p).keyID("cinema-local").build();        } catch(Exception e) {throw new IllegalStateException("Configure matching RSA PEM keys (2048+ bits) outside the repository: cinema.auth.private-key/public-key");}
    }
    private static byte[] pem(String path,String type) throws Exception {
        String text=Files.readString(Path.of(path));
        if(!text.contains("-----BEGIN "+type+"-----"))throw new IllegalArgumentException();
        return Base64.getDecoder().decode(text.replace("-----BEGIN "+type+"-----","").replace("-----END "+type+"-----","").replaceAll("\\s", ""));
    }
    @Bean JwtEncoder authEncoder(RSAKey key) {return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));}
    @Bean JwtDecoder authDecoder(RSAKey key,Clock clock,@Value("${cinema.auth.issuer:cinema}") String issuer,@Value("${cinema.auth.audience:cinema-web}") String audience) throws Exception {
        var decoder=NimbusJwtDecoder.withPublicKey(key.toRSAPublicKey()).signatureAlgorithm(SignatureAlgorithm.RS256).build();
        var timestamp=new JwtTimestampValidator(java.time.Duration.ZERO);timestamp.setClock(clock);
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(timestamp,new JwtIssuerValidator(issuer),jwt->{
            try {
                if(!jwt.getAudience().contains(audience)||jwt.getExpiresAt()==null||jwt.getIssuedAt()==null||jwt.getIssuedAt().isAfter(clock.instant())||Long.parseLong(jwt.getSubject())<=0)throw new IllegalArgumentException();
                UUID.fromString(jwt.getClaimAsString("family"));return OAuth2TokenValidatorResult.success();
            } catch(Exception e) {return OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));}
        }));return decoder;
    }
    @Bean Converter<Jwt,AbstractAuthenticationToken> authConverter(AuthService service) {
        return jwt->{
            try {var user=service.current(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));
                return new JwtAuthenticationToken(jwt,List.of(new SimpleGrantedAuthority("ROLE_"+user.role())),user.accountId());
            } catch(AuthFailure|IllegalArgumentException e) {throw new InvalidBearerTokenException("Session is no longer valid");}
        };
    }
}
