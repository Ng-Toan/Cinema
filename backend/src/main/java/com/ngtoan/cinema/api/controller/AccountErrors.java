package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.*;
import com.ngtoan.cinema.application.registration.RegistrationException;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.Map;
@RestControllerAdvice(assignableTypes={AccountController.class,PasswordResetController.class})
public class AccountErrors {
    @ExceptionHandler(RegistrationException.class) ResponseEntity<?> invalid(RegistrationException e){var r=ResponseEntity.status(e.status).cacheControl(CacheControl.noStore());if(e.retryAfter>0)r.header("Retry-After",Long.toString(e.retryAfter));return r.body(Map.of("code",e.code,"message",e.getMessage(),"fields",e.fields));}
    @ExceptionHandler(AuthFailure.class) ResponseEntity<?> auth(AuthFailure e){var r=ResponseEntity.status(e.status).cacheControl(CacheControl.noStore());if(e.retryAfter>0)r.header("Retry-After",Long.toString(e.retryAfter));return r.body(Map.of("message",e.getMessage()));}
    @ExceptionHandler(GoogleFailure.class) ResponseEntity<?> google(GoogleFailure e){return ResponseEntity.status(409).cacheControl(CacheControl.noStore()).body(Map.of("code",e.code,"message","google_verification_expired".equals(e.code)?"Lần xác minh Google đã quá 5 phút hoặc không còn hiệu lực. Vui lòng xác minh Google lại.":"Thao tác Google không còn hợp lệ hoặc không khớp tài khoản. Vui lòng thử lại."));}
    @ExceptionHandler(org.springframework.http.converter.HttpMessageNotReadableException.class) ResponseEntity<?> body(){return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("message","Dữ liệu không hợp lệ."));}
    @ExceptionHandler(Exception.class) ResponseEntity<?> other(){return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(Map.of("message","Chưa thể xác nhận kết quả. Vui lòng tải lại trạng thái trước khi thử lại."));}
}
