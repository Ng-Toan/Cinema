package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.reviews.Reviews;
import com.ngtoan.cinema.application.movies.Movies;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
public class ReviewsController {
    private final Reviews reviews;public ReviewsController(Reviews reviews){this.reviews=reviews;}
    @GetMapping("/api/movies/{movie}/reviews") public ResponseEntity<?> list(@PathVariable long movie,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="6")int size){return ok(reviews.list(movie,page,size));}
    @GetMapping("/api/movies/{movie}/reviews/me") public ResponseEntity<?> mine(@AuthenticationPrincipal Jwt jwt,@PathVariable long movie){return ok(reviews.personal(actor(jwt),movie));}
    @PostMapping("/api/movies/{movie}/reviews") public ResponseEntity<?> create(@AuthenticationPrincipal Jwt jwt,@PathVariable long movie,@RequestBody Reviews.Input input){return ok(reviews.save(actor(jwt),movie,null,input));}
    @PatchMapping("/api/movies/{movie}/reviews/{id}") public ResponseEntity<?> edit(@AuthenticationPrincipal Jwt jwt,@PathVariable long movie,@PathVariable long id,@RequestBody Reviews.Input input){return ok(reviews.save(actor(jwt),movie,id,input));}
    @DeleteMapping("/api/movies/{movie}/reviews/{id}") public ResponseEntity<?> delete(@AuthenticationPrincipal Jwt jwt,@PathVariable long movie,@PathVariable long id,@RequestParam String version){reviews.delete(actor(jwt),movie,id,version);return ok(java.util.Map.of("deleted",true));}
    @GetMapping("/api/admin/reviews") public ResponseEntity<?> admin(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="")String keyword,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size){return ok(reviews.admin(actor(jwt),keyword,status,page,size));}
    @GetMapping("/api/admin/reviews/{id}") public ResponseEntity<?> detail(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){return ok(reviews.detail(actor(jwt),id));}
    @PatchMapping("/api/admin/reviews/{id}") public ResponseEntity<?> moderate(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestBody Reviews.Moderation input){return ok(reviews.moderate(actor(jwt),id,input));}
    private static Movies.Actor actor(Jwt jwt){return jwt==null?null:new Movies.Actor(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));}
    private static <T> ResponseEntity<T> ok(T body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);}
}
