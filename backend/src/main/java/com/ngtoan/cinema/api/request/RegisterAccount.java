package com.ngtoan.cinema.api.request;
import lombok.Getter;
import lombok.Setter;
@Getter @Setter
public class RegisterAccount extends RegistrationDetails {
    private String verificationToken;
}
