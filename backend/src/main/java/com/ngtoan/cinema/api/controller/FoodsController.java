package com.ngtoan.cinema.api.controller;

import com.ngtoan.cinema.application.food.*;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
public class FoodsController {
    private final Foods foods;
    public FoodsController(Foods foods) { this.foods=foods; }

    @GetMapping("/api/admin/foods")
    ResponseEntity<List<FoodStore.Product>> admin() { return response(foods.menu(false)); }

    @PostMapping("/api/admin/foods")
    ResponseEntity<Void> add(@RequestBody Foods.Input input) {
        foods.save(null,input);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/api/admin/foods/{id}")
    ResponseEntity<Void> edit(@PathVariable long id,@RequestBody Foods.Input input) {
        foods.save(id,input);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/foods")
    ResponseEntity<List<FoodStore.Product>> menu() { return response(foods.menu(true)); }

    @GetMapping("/api/seat-holds/{booking}/foods")
    ResponseEntity<Foods.Order> order(@AuthenticationPrincipal Jwt jwt,@PathVariable long booking) {
        return response(foods.read(Long.parseLong(jwt.getSubject()),booking));
    }

    @PatchMapping("/api/seat-holds/{booking}/foods")
    ResponseEntity<Foods.Result> change(@AuthenticationPrincipal Jwt jwt,@PathVariable long booking,@RequestBody Foods.Change change) {
        return response(foods.change(Long.parseLong(jwt.getSubject()),booking,change));
    }

    private static <T> ResponseEntity<T> response(T value) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
    }
}
