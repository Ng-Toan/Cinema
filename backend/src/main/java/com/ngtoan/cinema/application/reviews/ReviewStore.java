package com.ngtoan.cinema.application.reviews;

import com.ngtoan.cinema.domain.entity.Review;
import java.time.LocalDateTime;
import java.util.List;

public interface ReviewStore {
    void lock(boolean write);
    boolean movie(long id,boolean published);
    LocalDateTime eligibleEnd(long account,long movie);
    Review active(long account,long movie);
    Review find(long id);
    Reviews.Summary summary(long movie);
    List<Reviews.PublicReview> publicPage(long movie,int page,int size);
    List<Reviews.AdminReview> adminPage(String search,String status,int page,int size);
    long adminCount(String search,String status);
    Reviews.PublicReview publicView(Review review);
    Reviews.AdminReview adminView(Review review);
    void save(Review review);
    void audit(long actor,Review review,String action,LocalDateTime now);
}
