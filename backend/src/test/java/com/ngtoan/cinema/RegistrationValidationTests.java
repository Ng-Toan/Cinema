package com.ngtoan.cinema;

import com.ngtoan.cinema.application.registration.*;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.time.*;
import static org.assertj.core.api.Assertions.*;

class RegistrationValidationTests {
    final RegistrationValidation validation=new RegistrationValidation(Validation.buildDefaultValidatorFactory().getValidator());
    final Clock clock=Clock.fixed(Instant.parse("2026-10-21T17:01:00Z"),ZoneOffset.UTC);
    final String password="Mật khẩu mới 2026";
    @Test void unicodeNamesOptionalPhoneAndVietnamBirthdayAreSupported() {
        var p=validation.profile("  Đào   O’Neil-An  "," a.b+tag@Example.com ","",LocalDate.of(2026,10,22),password,password,clock);
        assertThat(p.fullName()).isEqualTo("Đào O’Neil-An");assertThat(p.phone()).isNull();
        assertThat(validation.email(" a.b+tag@Example.com ")).isEqualTo("A.B+TAG@EXAMPLE.COM");
    }
    @Test void invalidNamesPhonesFutureBirthdaysAndPasswordsAreRejected() {
        for(String name:new String[]{"--", "Nguyễn 1", "🌟 Name", "A\nB"})
            assertThatThrownBy(()->validation.profile(name,"a@example.com",null,LocalDate.of(2000,1,1),password,password,clock)).isInstanceOf(RegistrationException.class);
        for(String phone:new String[]{"0123456789","091234567８","+84912345678"})
            assertThatThrownBy(()->validation.profile("Đào","a@example.com",phone,LocalDate.of(2000,1,1),password,password,clock)).isInstanceOf(RegistrationException.class);
        for(String pass:new String[]{"password123456789","short1","a".repeat(15),"1".repeat(15),"a1"+"x".repeat(63)})
            assertThatThrownBy(()->validation.profile("Đào","a@example.com",null,LocalDate.of(2000,1,1),pass,pass,clock)).isInstanceOf(RegistrationException.class);
        assertThatThrownBy(()->validation.profile("Đào","a@example.com",null,LocalDate.of(2026,10,23),password,password,clock)).isInstanceOf(RegistrationException.class);
    }
}
