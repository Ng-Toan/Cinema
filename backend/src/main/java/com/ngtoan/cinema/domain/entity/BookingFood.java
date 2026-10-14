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
@Table(name = "BookingFood", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class BookingFood {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "BookingFoodID", nullable = false, columnDefinition = "bigint")
    private Long bookingFoodId;

    @Setter
    @Column(name = "BookingID", nullable = false, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @Column(name = "FoodProductID", nullable = false, columnDefinition = "bigint")
    private Long foodProductId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "ProductNameSnapshot", nullable = false, columnDefinition = "nvarchar(150)", length = 150)
    private String productNameSnapshot;

    @Setter
    @Column(name = "Quantity", nullable = false, columnDefinition = "int")
    private Integer quantity;

    @Setter
    @Column(name = "UnitPriceSnapshot", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal unitPriceSnapshot;

    @Column(name = "LineAmount", columnDefinition = "decimal(29,2)", precision = 29, scale = 2, insertable = false, updatable = false)
    private BigDecimal lineAmount;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public BookingFood(Long bookingId, Long foodProductId, String productNameSnapshot, Integer quantity, BigDecimal unitPriceSnapshot) {
        this.bookingId = bookingId;
        this.foodProductId = foodProductId;
        this.productNameSnapshot = productNameSnapshot;
        this.quantity = quantity;
        this.unitPriceSnapshot = unitPriceSnapshot;
    }
}
