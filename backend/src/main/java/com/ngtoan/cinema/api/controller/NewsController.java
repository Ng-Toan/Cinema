package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.news.News;
import com.ngtoan.cinema.application.movies.Movies;
import java.util.UUID;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
public class NewsController {
    private final News service;
    public NewsController(News service){this.service=service;}
    @GetMapping("/api/news") public ResponseEntity<?> list(@RequestParam(defaultValue="")String category,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="6")int size){return ok(service.page(null,category,"","",page,size,true));}
    @GetMapping("/api/news/{slug}") public ResponseEntity<?> article(@PathVariable String slug){return ok(service.publicDetail(slug));}
    @GetMapping("/api/admin/news") public ResponseEntity<?> admin(@AuthenticationPrincipal Jwt jwt,@RequestParam(defaultValue="")String category,@RequestParam(defaultValue="")String status,@RequestParam(defaultValue="")String keyword,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="10")int size){return ok(service.page(actor(jwt),category,status,keyword,page,size,false));}
    @GetMapping("/api/admin/news/{id}") public ResponseEntity<?> detail(@AuthenticationPrincipal Jwt jwt,@PathVariable long id){return ok(service.detail(actor(jwt),id));}
    @PostMapping("/api/admin/news") public ResponseEntity<?> create(@AuthenticationPrincipal Jwt jwt,@RequestBody News.Input input){return ok(service.save(actor(jwt),null,input));}
    @PatchMapping("/api/admin/news/{id}") public ResponseEntity<?> save(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestBody News.Input input){return ok(service.save(actor(jwt),id,input));}
    @DeleteMapping("/api/admin/news/{id}") public ResponseEntity<?> delete(@AuthenticationPrincipal Jwt jwt,@PathVariable long id,@RequestParam String version){service.delete(actor(jwt),id,version);return ok(java.util.Map.of("deleted",true));}
    @GetMapping("/api/news-assets/{key}") public ResponseEntity<?> image(@PathVariable String key) {
        if(!News.SEED_IMAGES.contains(key))throw new Movies.Failure(404,"not_found","Không tìm thấy ảnh.");
        var resource=new ClassPathResource("news-media/"+key);
        if(!resource.exists())throw new Movies.Failure(404,"not_found","Không tìm thấy ảnh.");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff").contentType(MediaType.parseMediaType(key.endsWith(".jpg")?"image/jpeg":"image/webp")).body(resource);
    }
    private static Movies.Actor actor(Jwt jwt){return jwt==null?null:new Movies.Actor(Long.parseLong(jwt.getSubject()),UUID.fromString(jwt.getClaimAsString("family")));}
    private static <T> ResponseEntity<T> ok(T value){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);}
}
