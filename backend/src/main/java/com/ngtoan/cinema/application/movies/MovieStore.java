package com.ngtoan.cinema.application.movies;
import com.ngtoan.cinema.domain.entity.*;
import java.time.*;import java.util.*;
public interface MovieStore {
 List<Movie> search(Movies.Query query,LocalDate today,LocalDateTime now);
 long count(Movies.Query query,LocalDate today,LocalDateTime now);
 Movie find(long id,boolean lock); void save(Movie movie); void reload(Movie movie); void delete(Movie movie);
 List<Genre> genres(boolean publicOnly); Map<Long,List<Genre>> genresFor(List<Long> ids);
 void replaceGenres(long id,List<Long> genres); boolean hasShowtime(long id); boolean startsBefore(long id, LocalDateTime boundary); boolean hasHistory(long id);
 Set<Long> withShowtimes(List<Long> ids); Set<Long> withHistory(List<Long> ids);
 Set<Long> serving(List<Long> ids,LocalDateTime now); void audit(AuditRecord record);
 void addAsset(MovieAsset asset); MovieAsset asset(String key,boolean lock); boolean referenced(String key,boolean publicOnly);
 List<String> expiredAssets(LocalDateTime before); void deleteAsset(MovieAsset asset);
}
