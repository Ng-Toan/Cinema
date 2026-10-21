package com.ngtoan.cinema.infrastructure.security;

import com.ngtoan.cinema.application.registration.RegistrationPolicy;
import org.springframework.context.annotation.*;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.crypto.password.*;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Map;

@Configuration
@EnableConfigurationProperties(RegistrationPolicy.class)
public class RegistrationConfiguration {
    @Bean Clock registrationClock() { return Clock.systemUTC(); }
    @Bean SecureRandom registrationRandom() { return new SecureRandom(); }
    @Bean PasswordEncoder passwordEncoder() {
        // PBKDF2 accepts the full UTF-8 input; no BCrypt 72-byte truncation.
        return new DelegatingPasswordEncoder("pbkdf2",Map.of("pbkdf2",Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8()));
    }
}
