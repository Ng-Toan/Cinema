package com.ngtoan.cinema.application.registration;

import jakarta.validation.constraints.Min;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties("cinema.registration")
@Validated @Getter @Setter
public class RegistrationPolicy {
    @Min(1) private int otpSeconds=300;
    @Min(1) private int resendSeconds=60;
    @Min(1) private int verificationSeconds=600;
    @Min(1) private int emailHourlyLimit=5;
    @Min(1) private int ipHourlyLimit=20;
    @Min(1) private int windowSeconds=3600;
    // Schema bounds attempts to 5 as well.
    @Min(1) @jakarta.validation.constraints.Max(5) private int maxAttempts=5;
    private String hmacSecret="";
    private String frontendOrigin="http://localhost:5173";
}
