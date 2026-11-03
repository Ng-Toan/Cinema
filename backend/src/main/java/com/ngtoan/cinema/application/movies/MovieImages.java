package com.ngtoan.cinema.application.movies;
public interface MovieImages {
 String write(byte[] content); boolean exists(String key); byte[] read(String key); void delete(String key); java.util.List<String> expiredFiles(java.time.Instant before);
}
