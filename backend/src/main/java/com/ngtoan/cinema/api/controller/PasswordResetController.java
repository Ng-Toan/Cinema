package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.auth.PasswordReset;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
@RestController @RequestMapping("/api/auth/password-reset")
public class PasswordResetController {
    private final PasswordReset reset;
    public PasswordResetController(PasswordReset reset){this.reset=reset;}
    public static class Input {public String email,code,verificationToken,newPassword,confirmPassword;public UUID challengeId;}
    @PostMapping("/otp") public ResponseEntity<?> send(@RequestBody Input p,HttpServletRequest r){return ResponseEntity.accepted().cacheControl(CacheControl.noStore()).body(reset.send(p.email,r.getRemoteAddr()));}
    @PostMapping("/verify") public ResponseEntity<?> verify(@RequestBody Input p){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reset.verify(p.challengeId,p.code));}
    @PostMapping("/complete") public ResponseEntity<Void> complete(@RequestBody Input p){reset.complete(p.verificationToken,p.newPassword,p.confirmPassword);return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();}
}
