package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.admin.AdminAccounts;
import com.ngtoan.cinema.application.auth.AuthFailure;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import java.util.Map;
@RestControllerAdvice(assignableTypes=AdminAccountsController.class)
public class AdminAccountsErrors {
    private ResponseEntity<?> error(int status,String code,String message){return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).body(Map.of("code",code,"message",message));}
    @ExceptionHandler(AdminAccounts.Failure.class) ResponseEntity<?> business(AdminAccounts.Failure e){return error(e.status,e.code,e.getMessage());}
    @ExceptionHandler(AuthFailure.class) ResponseEntity<?> auth(AuthFailure e){return error(e.status,"session_invalid",e.getMessage());}
    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,org.springframework.http.converter.HttpMessageNotReadableException.class,org.springframework.web.bind.MissingServletRequestParameterException.class}) ResponseEntity<?> invalid(){return error(400,"invalid_request","Dữ liệu không hợp lệ.");}
    @ExceptionHandler(Exception.class) ResponseEntity<?> unavailable(){return error(503,"result_unknown","Chưa thể xác nhận kết quả. Vui lòng tải lại trạng thái trước khi thử lại.");}
}
