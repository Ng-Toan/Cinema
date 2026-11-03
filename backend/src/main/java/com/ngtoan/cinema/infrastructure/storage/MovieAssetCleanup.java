package com.ngtoan.cinema.infrastructure.storage;
import com.ngtoan.cinema.application.movies.Movies;import org.springframework.context.annotation.Configuration;import org.springframework.scheduling.annotation.*;
@Configuration @EnableScheduling public class MovieAssetCleanup {
 private final Movies movies;public MovieAssetCleanup(Movies movies){this.movies=movies;}
 @Scheduled(fixedDelay=3600000,initialDelay=3600000) public void cleanup(){movies.cleanup();}
}
