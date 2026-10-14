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
@Table(name = "ShowtimePrice", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class ShowtimePrice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ShowtimePriceID", nullable = false, columnDefinition = "bigint")
    private Long showtimePriceId;

    @Setter
    @Column(name = "ShowtimeID", nullable = false, columnDefinition = "bigint")
    private Long showtimeId;

    @Setter
    @Column(name = "SeatTypeID", nullable = false, columnDefinition = "bigint")
    private Long seatTypeId;

    @Setter
    @Column(name = "UnitPrice", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public ShowtimePrice(Long showtimeId, Long seatTypeId, BigDecimal unitPrice) {
        this.showtimeId = showtimeId;
        this.seatTypeId = seatTypeId;
        this.unitPrice = unitPrice;
    }
}
