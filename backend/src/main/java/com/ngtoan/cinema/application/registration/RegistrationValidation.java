package com.ngtoan.cinema.application.registration;

import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.stereotype.Component;
import java.text.Normalizer;
import java.time.*;
import java.util.*;

@Component
public class RegistrationValidation {
    private final Validator validator;
    public RegistrationValidation(Validator validator) { this.validator=validator; }
    private record EmailValue(@NotBlank @Email @Size(max=254) String value) {}
    public String email(String input) {
        String value=input==null?"":input.strip();
        if (!validator.validate(new EmailValue(value)).isEmpty() || value.toUpperCase(Locale.ROOT).length()>254 || !value.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+"))
            throw RegistrationException.invalid(Map.of("email","Email không hợp lệ (tối đa 254 ký tự)."));
        return value.toUpperCase(Locale.ROOT);
    }
    public record Profile(String fullName, String email, String phone, LocalDate dateOfBirth) {}
    private static final Set<String> COMMON = Set.of("password123456789", "123456789abcdefg", "qwerty1234567890", "1234567890abcdef", "passwordpassword1");
    public Profile profile(String fullName, String email, String phone, LocalDate dob, String password, String confirm, Clock clock) {
        email(email);
        var result=personal(fullName,phone,dob,clock,false);
        password(password,confirm);
        return new Profile(result.fullName(),email.strip(),result.phone(),dob);
    }
    public Profile personal(String fullName,String phone,LocalDate dob,Clock clock,boolean optional) {
        var errors=new LinkedHashMap<String,String>();
        String name=Normalizer.normalize(fullName==null?"":fullName,Normalizer.Form.NFC).replaceAll("[\\p{Zs} ]+"," ").strip();
        if (name.length()<2 || name.length()>100 || !name.matches("[\\p{L}\\p{M} '\u2019\\-]+") || !name.matches(".*\\p{L}.*") || (fullName!=null && java.util.regex.Pattern.compile("[\\p{Cc}\\p{Cf}]").matcher(fullName).find()))
            errors.put("fullName","Họ tên cần 2–100 ký tự, gồm chữ, khoảng trắng, dấu nháy hoặc gạch nối.");
        String p=phone==null?"":phone.strip();
        if (!(optional && phone==null) && !p.matches("0[35789][0-9]{8}")) errors.put("phone","Số điện thoại cần 10 chữ số, bắt đầu 03/05/07/08/09.");
        LocalDate today=LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")));
        if (dob==null ? !optional : dob.isAfter(today)) errors.put("dateOfBirth","Ngày sinh hợp lệ và không ở tương lai.");
        else if (dob!=null && dob.plusYears(13).isAfter(today)) errors.put("dateOfBirth","Bạn cần đủ 13 tuổi để tạo tài khoản.");
        if (!errors.isEmpty()) throw RegistrationException.invalid(errors);
        return new Profile(name,null,phone==null?null:p,dob);
    }
    public void password(String password,String confirm) {
        var errors=new LinkedHashMap<String,String>();
        int length=password==null?0:password.codePointCount(0,password.length());
        if (length<10 || length>20 || !password.codePoints().anyMatch(Character::isLetter) || !password.codePoints().anyMatch(Character::isDigit)
                || COMMON.contains(password.toLowerCase(Locale.ROOT))) errors.put("password","Mật khẩu cần 10–20 ký tự, có chữ và số, không quá phổ biến.");
        if (confirm==null || confirm.isEmpty() || password==null || !password.equals(confirm)) errors.put("confirmPassword","Mật khẩu xác nhận chưa khớp.");
        if (!errors.isEmpty()) throw RegistrationException.invalid(errors);
    }
}
