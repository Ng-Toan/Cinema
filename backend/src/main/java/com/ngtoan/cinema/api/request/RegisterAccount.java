package com.ngtoan.cinema.api.request;
import lombok.Getter;
import lombok.Setter;
import java.time.LocalDate;
@Getter @Setter
public class RegisterAccount {
    private String fullName,email,phone,password,confirmPassword,verificationToken;
    private LocalDate dateOfBirth;
}
