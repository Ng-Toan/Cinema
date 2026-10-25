package com.ngtoan.cinema;

import com.ngtoan.cinema.application.registration.*;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

class RegistrationValidationTests {
    final RegistrationValidation validation=new RegistrationValidation(Validation.buildDefaultValidatorFactory().getValidator());
    final Clock clock=Clock.fixed(Instant.parse("2026-10-21T17:01:00Z"),ZoneOffset.UTC);
    final String password="Mật khẩu mới 2026";
    void profile(String name,String phone,LocalDate dob,String pass,String confirm,Clock time) {
        validation.profile(name,"a@example.test",phone,dob,pass,confirm,time);
    }
    @Test void unicodeNamesRequiredPhoneAndOriginalEmailAreSupported() {
        var p=validation.profile("  Đào   O’Neil-An  "," a.b+tag@Example.com ","0912345678",LocalDate.of(2000,2,29),password,password,clock);
        assertThat(p.fullName()).isEqualTo("Đào O’Neil-An");assertThat(p.phone()).isEqualTo("0912345678");
        assertThat(validation.email(" a.b+tag@Example.com ")).isEqualTo("A.B+TAG@EXAMPLE.COM");
        assertThat(validation.profile("\u00a0Đào\u00a0  An\u00a0","a@example.test","0912345678",LocalDate.of(2000,1,1),password,password,clock).fullName()).isEqualTo("Đào An");
    }
    @Test void everyFieldIsRequired() {
        String[] names={"fullName","email","phone","dateOfBirth","password","confirmPassword"};
        for(String field:names) assertThatThrownBy(()->validation.profile(field.equals("fullName")?"":"Đào",field.equals("email")?"":"a@example.test",field.equals("phone")?"":"0912345678",field.equals("dateOfBirth")?null:LocalDate.of(2000,1,1),field.equals("password")?"":password,field.equals("confirmPassword")?"":password,clock))
            .isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey(field));
    }
    @Test void namesCannotContainNumbersEmojiOrOnlyPunctuation() {
        for(String name:new String[]{"--","  ","Nguyễn 1","🌟 Name","A\nB"})
            assertThatThrownBy(()->profile(name,"0912345678",LocalDate.of(2000,1,1),password,password,clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("fullName"));
    }
    @Test void phoneRequiresTenAsciiDigitsAndAcceptedPrefix() {
        for(String phone:Arrays.asList(null,"","0123456789","091234567","09123456789","091234567８","09abcdefgh","+84912345678"))
            assertThatThrownBy(()->profile("Đào",phone,LocalDate.of(2000,1,1),password,password,clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("phone"));
        for(String phone:List.of("0312345678","0512345678","0712345678","0812345678","0912345678")) profile("Đào",phone,LocalDate.of(2000,1,1),password,password,clock);
    }
    @Test void exactThirteenthBirthdayAndVietnamDayBoundaryAreEnforced() {
        LocalDate birthday=LocalDate.of(2013,10,22);
        Clock before=Clock.fixed(Instant.parse("2026-10-21T16:59:59Z"),ZoneOffset.UTC);
        Clock after=Clock.fixed(Instant.parse("2026-10-21T17:00:00Z"),ZoneOffset.UTC);
        assertThatThrownBy(()->profile("Đào","0912345678",birthday,password,password,before)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields.get("dateOfBirth")).isEqualTo("Bạn cần đủ 13 tuổi để tạo tài khoản."));
        profile("Đào","0912345678",birthday,password,password,after);
        for(LocalDate dob:List.of(LocalDate.of(2026,10,21),LocalDate.of(2026,10,23),LocalDate.of(2013,10,23)))
            assertThatThrownBy(()->profile("Đào","0912345678",dob,password,password,clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("dateOfBirth"));
    }
    @Test void leapDayAnniversaryClampsToFebruary28AsLocalDatePlusYears() {
        LocalDate dob=LocalDate.of(2012,2,29);
        Clock before=Clock.fixed(Instant.parse("2025-02-27T05:00:00Z"),ZoneOffset.UTC);
        Clock anniversary=Clock.fixed(Instant.parse("2025-02-28T05:00:00Z"),ZoneOffset.UTC);
        assertThatThrownBy(()->profile("Đào","0912345678",dob,password,password,before)).isInstanceOf(RegistrationException.class);
        profile("Đào","0912345678",dob,password,password,anniversary);
    }
    @Test void passwordBoundariesCodePointsAndExactConfirmationAreEnforced() {
        for(int length:new int[]{9,21}) {
            String pass="A1"+"🌟".repeat(length-2);
            assertThatThrownBy(()->profile("Đào","0912345678",LocalDate.of(2000,1,1),pass,pass,clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("password"));
        }
        for(int length:new int[]{10,20}) {String pass="A1"+"🌟".repeat(length-2);profile("Đào","0912345678",LocalDate.of(2000,1,1),pass,pass,clock);}
        for(String pass:List.of("abcdefghij","1234567890","password123456789"))
            assertThatThrownBy(()->profile("Đào","0912345678",LocalDate.of(2000,1,1),pass,pass,clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("password"));
        profile("Đào","0912345678",LocalDate.of(2000,1,1),"  Pass 123  ","  Pass 123  ",clock);
        assertThatThrownBy(()->profile("Đào","0912345678",LocalDate.of(2000,1,1),"  Pass 123  ","Pass 123",clock)).isInstanceOfSatisfying(RegistrationException.class,e->assertThat(e.fields).containsKey("confirmPassword"));
    }
}
