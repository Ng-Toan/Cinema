package com.ngtoan.cinema.api.request;

import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;

/** Shared form fields for pre-send validation and final registration; no sensitive toString. */
@Getter @Setter
public class RegistrationDetails {
    private String fullName,email,phone,password,confirmPassword;
    private LocalDate dateOfBirth;
}
