package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.SeatStatus;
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
@Table(name = "Seat", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Seat {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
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
    @Column(name = "SeatCode", nullable = false, columnDefinition = "nvarchar(10)", length = 10)
    private String seatCode;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "RowLabel", nullable = false, columnDefinition = "nvarchar(10)", length = 10)
    private String rowLabel;

    @Setter
    @Column(name = "SeatNumber", nullable = false, columnDefinition = "int")
    private Integer seatNumber;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private SeatStatus status;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Seat(Long roomId, Long seatTypeId, String seatCode, String rowLabel, Integer seatNumber, SeatStatus status) {
        this.roomId = roomId;
        this.seatTypeId = seatTypeId;
        this.seatCode = seatCode;
        this.rowLabel = rowLabel;
        this.seatNumber = seatNumber;
        this.status = status;
    }
}
