package com.ngtoan.cinema.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import org.springframework.web.cors.*;
import java.util.List;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/** Registration uses explicit one-time proof; other application APIs remain protected. */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {
    @Bean
    SecurityFilterChain applicationSecurity(HttpSecurity http,RegistrationPolicy policy) throws Exception {
        var cors=new CorsConfiguration();
        cors.setAllowedOrigins(List.of(policy.getFrontendOrigin()));
        cors.setAllowedMethods(List.of("POST","OPTIONS"));
        cors.setAllowedHeaders(List.of("Content-Type"));
        cors.setExposedHeaders(List.of("Retry-After"));
        var source=new UrlBasedCorsConfigurationSource();source.registerCorsConfiguration("/api/auth/**",cors);
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/auth/registration/otp","/api/auth/registration/otp/verify","/api/auth/register").permitAll()
                .anyRequest().authenticated())
                .cors(c -> c.configurationSource(source))
                // These endpoints accept no cookie/session authority; all other CSRF protection remains.
                .csrf(c -> c.ignoringRequestMatchers("/api/auth/registration/otp","/api/auth/registration/otp/verify","/api/auth/register"))
                .sessionManagement(s -> s.sessionCreationPolicy(org.springframework.security.config.http.SessionCreationPolicy.STATELESS))
                .exceptionHandling(e -> e.authenticationEntryPoint((req,res,ex)->res.sendError(401)))
                .build();
    }
}
