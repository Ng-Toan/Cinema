package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.admin.AdminAccounts;
import com.ngtoan.cinema.domain.enums.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.*;
import java.util.*;

@RestController
@RequestMapping("/api/admin/accounts")
public class AdminAccountsController {
    private final AdminAccounts service;
    public AdminAccountsController(AdminAccounts service){this.service=service;}
    private AdminAccounts.Actor actor(Jwt jwt){return new AdminAccounts.Actor(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));}
    private <T> ResponseEntity<T> ok(T body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
    private long id(String value){try{if(!value.matches("[1-9][0-9]{0,18}"))throw new IllegalArgumentException();return Long.parseLong(value);}catch(IllegalArgumentException e){throw invalid();}}
    private AdminAccounts.Failure invalid(){return new AdminAccounts.Failure(400,"invalid_query","Tham số không hợp lệ.");}
    @GetMapping public ResponseEntity<?> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="") String keyword,@RequestParam(required=false) AccountRole role,@RequestParam(required=false) AccountStatus status,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="createdAt,desc") String sort){
        if(keyword.length()>100||keyword.codePoints().anyMatch(Character::isISOControl)||page<0||size<1||size>100||(long)page*size>Integer.MAX_VALUE)throw invalid();
        String[] parts=sort.split(",",-1);
        if(parts.length!=2||!Set.of("fullName","email","phone","role","status","createdAt").contains(parts[0])||!Set.of("asc","desc").contains(parts[1]))throw invalid();
        return ok(service.list(actor(jwt),new AdminAccounts.Query(keyword.strip(),role,status,page,size,parts[0],parts[1].equals("asc"))));
    }
    @GetMapping("/{accountId}") public ResponseEntity<?> detail(@AuthenticationPrincipal Jwt jwt,@PathVariable String accountId){return ok(service.detail(actor(jwt),id(accountId)));}
    public static class Change {public String reason,expectedState,revision;}
    @PostMapping("/{accountId}/lock") public ResponseEntity<?> lock(@AuthenticationPrincipal Jwt jwt,@PathVariable String accountId,@RequestBody Change change){return ok(service.change(actor(jwt),id(accountId),true,change.reason,change.expectedState,change.revision));}
    @PostMapping("/{accountId}/unlock") public ResponseEntity<?> unlock(@AuthenticationPrincipal Jwt jwt,@PathVariable String accountId,@RequestBody Change change){return ok(service.change(actor(jwt),id(accountId),false,change.reason,change.expectedState,change.revision));}
}
