package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.audit.Audits;import com.ngtoan.cinema.application.movies.Movies;
import java.time.LocalDate;import java.util.UUID;import org.springframework.http.*;import org.springframework.security.core.annotation.AuthenticationPrincipal;import org.springframework.security.oauth2.jwt.Jwt;import org.springframework.web.bind.annotation.*;
@RestController @RequestMapping("/api/admin/audit") public class AuditsController {
    private final Audits service;public AuditsController(Audits service){this.service=service;}
    @GetMapping ResponseEntity<?> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(required=false)LocalDate from,@RequestParam(required=false)LocalDate to,@RequestParam(defaultValue="")String group,@RequestParam(defaultValue="")String action,@RequestParam(defaultValue="")String actor,@RequestParam(defaultValue="")String outcome,@RequestParam(defaultValue="")String keyword,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size){return ok(service.list(actor(jwt),from,to,group,action,actor,outcome,keyword,page,size));}
    @GetMapping("/{id}") ResponseEntity<?> detail(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){return ok(service.detail(actor(jwt),id));}
    private static Movies.Actor actor(Jwt jwt){return jwt==null?null:new Movies.Actor(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));}
    private static ResponseEntity<?> ok(Object value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
}
