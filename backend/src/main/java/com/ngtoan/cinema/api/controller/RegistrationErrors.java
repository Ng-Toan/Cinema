package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.registration.RegistrationException;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice(assignableTypes=RegistrationController.class)
public class RegistrationErrors {
    public record Error(String code,String message,Map<String,String> fields) {}
    @ExceptionHandler(RegistrationException.class)
    ResponseEntity<Error> registration(RegistrationException e) {
        var builder=ResponseEntity.status(e.status).cacheControl(CacheControl.noStore());
        if(e.retryAfter>0) builder.header("Retry-After",Long.toString(e.retryAfter));
        return builder.body(new Error(e.code,e.getMessage(),e.fields));
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Error> unreadable() {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore()).body(new Error("INVALID_REQUEST","Dữ liệu không hợp lệ. Kiểm tra ngày sinh và mã thử thách.",Map.of()));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<Error> unexpected() {
        return ResponseEntity.status(503).cacheControl(CacheControl.noStore()).body(new Error("TEMPORARILY_UNAVAILABLE","Chưa thể xử lý yêu cầu. Vui lòng thử lại.",Map.of()));
    }
}
