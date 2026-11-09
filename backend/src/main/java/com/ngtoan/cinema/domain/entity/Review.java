package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.ReviewStatus;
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
@Table(name = "Review", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Review {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ReviewID", nullable = false, columnDefinition = "bigint")
    private Long reviewId;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @Column(name = "MovieID", nullable = false, columnDefinition = "bigint")
    private Long movieId;

    @Setter
    @JdbcTypeCode(SqlTypes.TINYINT)
    @Column(name = "Rating", nullable = false, columnDefinition = "tinyint")
    private Short rating;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Comment", nullable = false, columnDefinition = "nvarchar(2000)", length = 2000)
    private String comment;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private ReviewStatus status;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "ModerationReason", nullable = true, columnDefinition = "nvarchar(500)", length = 500)
    private String moderationReason;

    @Setter
    @Column(name = "EditedAt", columnDefinition = "datetime2(3)")
    private LocalDateTime editedAt;

    @Setter
    @Column(name = "ModeratedAt", columnDefinition = "datetime2(3)")
    private LocalDateTime moderatedAt;

    @Setter
    @Column(name = "ModeratedBy", columnDefinition = "bigint")
    private Long moderatedBy;

    @Version
    @Column(name = "Version", nullable = false, columnDefinition = "bigint")
    private long version;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Review(Long accountId, Long movieId, Short rating, String comment, ReviewStatus status, String moderationReason) {
        this.accountId = accountId;
        this.movieId = movieId;
        this.rating = rating;
        this.comment = comment;
        this.status = status;
        this.moderationReason = moderationReason;
    }
}
