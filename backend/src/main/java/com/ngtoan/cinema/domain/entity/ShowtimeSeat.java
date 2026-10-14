package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.ShowtimeSeatStatus;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "ShowtimeSeat", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class ShowtimeSeat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ShowtimeSeatID", nullable = false, columnDefinition = "bigint")
    private Long showtimeSeatId;

    @Setter
    @Column(name = "ShowtimeID", nullable = false, columnDefinition = "bigint")
    private Long showtimeId;

    @Setter
    @Column(name = "SeatID", nullable = false, columnDefinition = "bigint")
    private Long seatId;

    @Setter
    @Column(name = "RoomID", nullable = false, columnDefinition = "bigint")
    private Long roomId;

    @Setter
    @Column(name = "SeatTypeID", nullable = false, columnDefinition = "bigint")
    private Long seatTypeId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "SeatCodeSnapshot", nullable = false, columnDefinition = "nvarchar(10)", length = 10)
    private String seatCodeSnapshot;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private ShowtimeSeatStatus status;

    @Setter
    @Column(name = "CurrentHoldBookingID", nullable = true, columnDefinition = "bigint")
    private Long currentHoldBookingId;

    @Setter
    @Column(name = "HoldExpiresAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime holdExpiresAt;

    @Setter
    @Column(name = "CurrentBookingSeatID", nullable = true, columnDefinition = "bigint")
    private Long currentBookingSeatId;

    @Setter
    @Column(name = "CurrentHoldGeneration", nullable = true, columnDefinition = "int")
    private Integer currentHoldGeneration;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public ShowtimeSeat(Long showtimeId, Long seatId, Long roomId, Long seatTypeId, String seatCodeSnapshot, ShowtimeSeatStatus status, Long currentHoldBookingId, LocalDateTime holdExpiresAt, Long currentBookingSeatId, Integer currentHoldGeneration) {
        this.showtimeId = showtimeId;
        this.seatId = seatId;
        this.roomId = roomId;
        this.seatTypeId = seatTypeId;
        this.seatCodeSnapshot = seatCodeSnapshot;
        this.status = status;
        this.currentHoldBookingId = currentHoldBookingId;
        this.holdExpiresAt = holdExpiresAt;
        this.currentBookingSeatId = currentBookingSeatId;
        this.currentHoldGeneration = currentHoldGeneration;
    }
}
