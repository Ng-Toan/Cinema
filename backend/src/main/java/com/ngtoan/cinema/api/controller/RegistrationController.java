package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.registration.*;
import com.ngtoan.cinema.api.request.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class RegistrationController {
    private final RegistrationService service;
    public RegistrationController(RegistrationService service) { this.service=service; }
    @PostMapping("/registration/otp")
    public ResponseEntity<?> send(@RequestBody SendRegistrationOtp request,HttpServletRequest http) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.send(request.getFullName(),request.getEmail(),request.getPhone(),request.getDateOfBirth(),request.getPassword(),request.getConfirmPassword(),http.getRemoteAddr()));
    }
    @PostMapping("/registration/otp/verify")
    public ResponseEntity<?> verify(@RequestBody VerifyRegistrationOtp request) {
        if(request.challengeId()==null) throw RegistrationException.invalid(java.util.Map.of("challengeId","Thiếu mã thử thách."));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.verify(request.challengeId(),request.code()));
    }
    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody RegisterAccount request) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(service.register(request.getFullName(),request.getEmail(),request.getPhone(),request.getDateOfBirth(),request.getPassword(),request.getConfirmPassword(),request.getVerificationToken()));
    }
}
