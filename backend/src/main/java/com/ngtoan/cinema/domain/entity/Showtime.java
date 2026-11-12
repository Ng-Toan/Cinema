package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.ShowtimeStatus;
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
@Table(name = "Showtime", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Showtime {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ShowtimeID", nullable = false, columnDefinition = "bigint")
    private Long showtimeId;

    @Setter
    @Column(name = "MovieID", nullable = false, columnDefinition = "bigint")
    private Long movieId;

    @Setter
    @Column(name = "RoomID", nullable = false, columnDefinition = "bigint")
    private Long roomId;

    @Setter
    @Column(name = "StartAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime startAt;

    @Setter
    @Column(name = "EndAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime endAt;

    @Setter
    @Column(name = "CleanupMinutes", nullable = false, columnDefinition = "int")
    private Integer cleanupMinutes;

    @Column(name = "SalesCloseAt", columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime salesCloseAt;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private ShowtimeStatus status;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "Version", nullable = false, columnDefinition = "bigint")
    private Long version;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "CancellationReason", columnDefinition = "nvarchar(1000)", length = 1000)
    private String cancellationReason;

    @Column(name="SalesCapacitySnapshot",columnDefinition="int",insertable=false,updatable=false)
    private Integer salesCapacitySnapshot;
    @Column(name="CapacityCapturedAt",columnDefinition="datetime2(3)",insertable=false,updatable=false)
    private LocalDateTime capacityCapturedAt;
    @Column(name="CapacityRoomID",columnDefinition="bigint",insertable=false,updatable=false)
    private Long capacityRoomId;
    @Column(name="CapacityGeneration",nullable=false,columnDefinition="int",insertable=false,updatable=false)
    private Integer capacityGeneration;

    @Builder
    public Showtime(Long movieId, Long roomId, LocalDateTime startAt, LocalDateTime endAt, Integer cleanupMinutes, ShowtimeStatus status) {
        this.movieId = movieId;
        this.roomId = roomId;
        this.startAt = startAt;
        this.endAt = endAt;
        this.cleanupMinutes = cleanupMinutes;
        this.status = status;
    }
}
