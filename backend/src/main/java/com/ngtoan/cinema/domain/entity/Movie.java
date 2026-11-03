package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.MovieStatus;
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
import java.time.LocalDate;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "Movie", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Movie {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "MovieID", nullable = false, columnDefinition = "bigint")
    private Long movieId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Title", nullable = false, columnDefinition = "nvarchar(200)", length = 200)
    private String title;

    @Setter
    @JdbcTypeCode(SqlTypes.LONG32NVARCHAR)
    @Column(name = "Description", nullable = true, columnDefinition = "nvarchar(max)", length = 2147483647)
    private String description;

    @Setter
    @Column(name = "DurationMinutes", nullable = true, columnDefinition = "int")
    private Integer durationMinutes;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "AgeRating", nullable = true, columnDefinition = "varchar(10)", length = 10)
    private String ageRating;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "PosterUrl", nullable = true, columnDefinition = "nvarchar(1000)", length = 1000)
    private String posterUrl;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private MovieStatus status;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Version @Column(name="Version", nullable=false,columnDefinition="bigint")
    private long version;
    @Setter @Column(name="ReleaseDate", columnDefinition="date")
    private LocalDate releaseDate;
    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="Director", columnDefinition="nvarchar(200)", length=200)
    private String director;
    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="Country", columnDefinition="nvarchar(100)", length=100)
    private String country;
    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="Language", columnDefinition="nvarchar(100)", length=100)
    private String language;
    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="BackdropUrl", columnDefinition="nvarchar(1000)", length=1000)
    private String backdropUrl;
    @Setter @Column(name="TrailerVideoId", length=11, columnDefinition="varchar(11)")
    private String trailerVideoId;

    @Builder
    public Movie(String title, String description, Integer durationMinutes, String ageRating, String posterUrl, MovieStatus status) {
        this.title = title;
        this.description = description;
        this.durationMinutes = durationMinutes;
        this.ageRating = ageRating;
        this.posterUrl = posterUrl;
        this.status = status;
    }
}
