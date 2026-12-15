package com.ngtoan.cinema.infrastructure.security;

import org.springframework.context.annotation.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import org.springframework.web.cors.*;
import java.util.List;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.authentication.AbstractAuthenticationToken;

@Configuration
public class SecurityConfiguration {
    @Bean CookieCsrfTokenRepository csrfTokens(
            @org.springframework.beans.factory.annotation.Value("${cinema.auth.cookie-secure:true}") boolean secure,
            @org.springframework.beans.factory.annotation.Value("${cinema.auth.cookie-same-site:Strict}") String sameSite){
        var repository=new CookieCsrfTokenRepository();
        repository.setCookieCustomizer(c->c.httpOnly(true).secure(secure).sameSite(sameSite).path("/api"));
        return repository;
    }
    @Bean @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain applicationSecurity(HttpSecurity http,RegistrationPolicy policy,JwtDecoder decoder,Converter<Jwt,AbstractAuthenticationToken> authConverter,
            CookieCsrfTokenRepository csrf) throws Exception {
        var origin=java.net.URI.create(policy.getFrontendOrigin());
        if(origin.getHost()==null||!List.of("http","https").contains(origin.getScheme())||origin.getUserInfo()!=null||origin.getQuery()!=null||origin.getFragment()!=null||!(origin.getPath().isEmpty()))throw new IllegalArgumentException("Configure a specific frontend origin without a path");
        var cors=new CorsConfiguration();cors.setAllowedOrigins(List.of(policy.getFrontendOrigin()));
        cors.setAllowCredentials(true);cors.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type","Authorization","X-XSRF-TOKEN","Idempotency-Key"));cors.setExposedHeaders(List.of("Retry-After"));
        var source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/api/**",cors);
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health","/ws/seats","/api/auth/csrf","/api/auth/google/capability","/api/chat/capability").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/chat").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/auth/password-reset/otp","/api/auth/password-reset/verify","/api/auth/password-reset/complete").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/auth/login","/api/auth/refresh","/api/auth/logout","/api/auth/google/start","/api/auth/google/complete","/api/auth/google/cancel","/api/auth/google/finish","/api/auth/registration/otp","/api/auth/registration/otp/verify","/api/auth/register").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET,"/api/movies/*/reviews","/api/news","/api/news/*","/api/news-assets/*","/api/movies","/api/movies/*","/api/genres","/api/movie-assets/*","/api/showtimes","/api/payments/vnpay/ipn").permitAll()
                .requestMatchers("/api/auth/me","/api/notifications","/api/notifications/**").authenticated()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .anyRequest().hasRole("CUSTOMER"))
                .oauth2ResourceServer(o->o.jwt(j->j.decoder(decoder).jwtAuthenticationConverter(authConverter)))
                .cors(c->c.configurationSource(source))
                .csrf(c->{c.csrfTokenRepository(csrf).csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                    .ignoringRequestMatchers("/api/auth/registration/otp","/api/auth/registration/otp/verify","/api/auth/register");
                    // Resource-server defaults ignore all bearer requests. Cookie/session changes still need CSRF.
                    c.addObjectPostProcessor(new org.springframework.security.config.ObjectPostProcessor<org.springframework.security.web.csrf.CsrfFilter>(){
                        public <O extends org.springframework.security.web.csrf.CsrfFilter> O postProcess(O filter){filter.setRequireCsrfProtectionMatcher(r->org.springframework.security.web.csrf.CsrfFilter.DEFAULT_CSRF_MATCHER.matches(r)&&!java.util.Set.of("/api/auth/registration/otp","/api/auth/registration/otp/verify","/api/auth/register").contains(r.getRequestURI().substring(r.getContextPath().length())));return filter;}
                    });
                })
                .sessionManagement(s->s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
                .exceptionHandling(e->e.authenticationEntryPoint((req,res,ex)->res.setStatus(401)).accessDeniedHandler((req,res,ex)->res.setStatus(403))).build();
    }
}
