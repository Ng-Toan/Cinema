package com.ngtoan.cinema.domain.entity;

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
@Table(name = "BookingSeat", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class BookingSeat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "BookingSeatID", nullable = false, columnDefinition = "bigint")
    private Long bookingSeatId;

    @Setter
    @Column(name = "BookingID", nullable = false, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @Column(name = "ShowtimeID", nullable = false, columnDefinition = "bigint")
    private Long showtimeId;

    @Setter
    @Column(name = "ShowtimeSeatID", nullable = false, columnDefinition = "bigint")
    private Long showtimeSeatId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "SeatCodeSnapshot", nullable = false, columnDefinition = "nvarchar(10)", length = 10)
    private String seatCodeSnapshot;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "SeatTypeNameSnapshot", nullable = false, columnDefinition = "nvarchar(50)", length = 50)
    private String seatTypeNameSnapshot;

    @Setter
    @Column(name = "UnitPriceSnapshot", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Setter
    @Column(name = "HoldGeneration", nullable = false, columnDefinition = "int")
    private Integer holdGeneration;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public BookingSeat(Long bookingId, Long showtimeId, Long showtimeSeatId, String seatCodeSnapshot, String seatTypeNameSnapshot, BigDecimal unitPriceSnapshot, Integer holdGeneration) {
        this.bookingId = bookingId;
        this.showtimeId = showtimeId;
        this.showtimeSeatId = showtimeSeatId;
        this.seatCodeSnapshot = seatCodeSnapshot;
        this.seatTypeNameSnapshot = seatTypeNameSnapshot;
        this.unitPriceSnapshot = unitPriceSnapshot;
        this.holdGeneration = holdGeneration;
    }
}
