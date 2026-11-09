package com.ngtoan.cinema.application.news;

import com.ngtoan.cinema.domain.entity.NewsArticle;
import java.time.LocalDateTime;
import java.util.List;

public interface NewsStore {
    void lock(boolean write);
    List<News.Card> cards(String category,String status,String keyword,boolean pub,List<Long> excluded,int page,int size,LocalDateTime now);
    long count(String category,String status,String keyword,boolean pub,List<Long> excluded,LocalDateTime now);
    List<News.Card> spotlight(String category,LocalDateTime now);
    List<News.Card> related(NewsArticle article,LocalDateTime now);
    NewsArticle find(long id);
    NewsArticle bySlug(String slug);
    boolean slugTaken(String slug,Long except);
    void clearFeatured(Long except);
    void save(NewsArticle article);
    void delete(NewsArticle article);
    void audit(long actor,NewsArticle article,String action,LocalDateTime now);
}
