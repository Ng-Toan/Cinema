package com.ngtoan.cinema.domain.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicInsert;
import java.time.LocalDateTime;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "MovieGenre", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class MovieGenre {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "MovieGenreID", nullable = false, columnDefinition = "bigint")
    private Long movieGenreId;

    @Setter
    @Column(name = "MovieID", nullable = false, columnDefinition = "bigint")
    private Long movieId;

    @Setter
    @Column(name = "GenreID", nullable = false, columnDefinition = "bigint")
    private Long genreId;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public MovieGenre(Long movieId, Long genreId) {
        this.movieId = movieId;
        this.genreId = genreId;
    }
}
