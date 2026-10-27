package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.AuthFailure;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.Map;
@RestControllerAdvice(assignableTypes={AuthController.class,GoogleController.class})
public class AuthErrors {
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,org.springframework.http.converter.HttpMessageNotReadableException.class,com.ngtoan.cinema.application.registration.RegistrationException.class}) ResponseEntity<?> invalid() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(Map.of("message","Dữ liệu đăng nhập không hợp lệ."));
    }
    @ExceptionHandler(com.ngtoan.cinema.application.auth.GoogleFailure.class) ResponseEntity<?> google(com.ngtoan.cinema.application.auth.GoogleFailure e) {
        return ResponseEntity.status(409).cacheControl(CacheControl.noStore()).body(Map.of("code",e.code,"message",e.getMessage()));
    }
    @ExceptionHandler(AuthFailure.class) ResponseEntity<?> auth(AuthFailure e) {
        var response=ResponseEntity.status(e.status).cacheControl(CacheControl.noStore());
        if(e.retryAfter>0)response.header("Retry-After",Long.toString(e.retryAfter));
        return response.body(Map.of("message",e.getMessage()));
    }
    @ExceptionHandler(org.springframework.dao.DataAccessException.class) ResponseEntity<?> busy() {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(Map.of("message","Dịch vụ phiên tạm thời không khả dụng. Vui lòng đăng nhập lại nếu refresh bị gián đoạn."));
    }
}
