package com.ngtoan.cinema.api.controller;
import com.ngtoan.cinema.application.notifications.Notifications;
import com.ngtoan.cinema.application.movies.Movies;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
@RestController
public class NotificationsController {
    private final Notifications service;public NotificationsController(Notifications service){this.service=service;}
    public record ReadAll(String throughId) {}
    @GetMapping("/api/notifications") ResponseEntity<?> list(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="false")boolean unread,@RequestParam(defaultValue="ALL")String group,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size){return ok(service.list(actor(jwt),unread,group,page,size));}
    @GetMapping("/api/notifications/summary") ResponseEntity<?> summary(@AuthenticationPrincipal Jwt jwt){return ok(service.summary(actor(jwt)));}
    @PostMapping("/api/notifications/{id}/read") ResponseEntity<?> read(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){return ok(service.read(actor(jwt),id));}
    @PostMapping("/api/notifications/read-all") ResponseEntity<?> readAll(@AuthenticationPrincipal Jwt jwt,@RequestBody ReadAll body){return ok(service.readAll(actor(jwt),body.throughId()));}
    private static Movies.Actor actor(Jwt jwt){return jwt==null?null:new Movies.Actor(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));}
    private static <T> ResponseEntity<T> ok(T body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
}
