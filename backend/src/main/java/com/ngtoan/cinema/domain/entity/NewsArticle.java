package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.NewsArticleStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "NewsArticle", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class NewsArticle {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "NewsArticleID", nullable = false, columnDefinition = "bigint")
    private Long newsArticleId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Title", nullable = false, columnDefinition = "nvarchar(200)", length = 200)
    private String title;

    @Setter
    @JdbcTypeCode(SqlTypes.LONG32NVARCHAR)
    @Column(name = "Content", nullable = false, columnDefinition = "nvarchar(max)", length = 2147483647)
    private String content;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "ImageUrl", nullable = true, columnDefinition = "nvarchar(1000)", length = 1000)
    private String imageUrl;

    @Setter @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="Slug",nullable=false,columnDefinition="varchar(160)",length=160)
    private String slug;
    @Setter @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="Category",nullable=false,columnDefinition="varchar(20)",length=20)
    private String category;
    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name="Summary",nullable=false,columnDefinition="nvarchar(500)",length=500)
    private String summary;
    @Setter @Column(name="IsFeatured",nullable=false,columnDefinition="bit")
    private boolean featured;
    @Version @Column(name="Version",nullable=false,columnDefinition="bigint")
    private long version;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private NewsArticleStatus status;

    @Setter
    @Column(name = "PublishedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime publishedAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public NewsArticle(String title, String content, String imageUrl, NewsArticleStatus status, LocalDateTime publishedAt) {
        this.title = title;
        this.content = content;
        this.imageUrl = imageUrl;
        this.status = status;
        this.publishedAt = publishedAt;
    }
}
