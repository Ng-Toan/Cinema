package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.FoodProductStatus;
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
@Table(name = "FoodProduct", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class FoodProduct {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "FoodProductID", nullable = false, columnDefinition = "bigint")
    private Long foodProductId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Name", nullable = false, columnDefinition = "nvarchar(150)", length = 150)
    private String name;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Description", nullable = true, columnDefinition = "nvarchar(1000)", length = 1000)
    private String description;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "ImageUrl", nullable = true, columnDefinition = "nvarchar(1000)", length = 1000)
    private String imageUrl;

    @Setter
    @Column(name = "CurrentPrice", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal currentPrice;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private FoodProductStatus status;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public FoodProduct(String name, String description, String imageUrl, BigDecimal currentPrice, FoodProductStatus status) {
        this.name = name;
        this.description = description;
        this.imageUrl = imageUrl;
        this.currentPrice = currentPrice;
        this.status = status;
    }
}
