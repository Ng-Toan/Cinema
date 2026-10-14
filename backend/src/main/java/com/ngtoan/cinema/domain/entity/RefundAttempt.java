package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.RefundAttemptResult;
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
@Table(name = "RefundAttempt", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class RefundAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "RefundAttemptID", nullable = false, columnDefinition = "bigint")
    private Long refundAttemptId;

    @Setter
    @Column(name = "RefundID", nullable = false, columnDefinition = "bigint")
    private Long refundId;

    @Setter
    @Column(name = "AttemptNumber", nullable = false, columnDefinition = "int")
    private Integer attemptNumber;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ProviderReference", nullable = true, columnDefinition = "varchar(150)", length = 150)
    private String providerReference;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Result", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private RefundAttemptResult result;

    @Setter
    @Column(name = "RequestedAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime requestedAt;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ResponseCode", nullable = true, columnDefinition = "varchar(100)", length = 100)
    private String responseCode;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public RefundAttempt(Long refundId, Integer attemptNumber, String providerReference, RefundAttemptResult result, LocalDateTime requestedAt, String responseCode) {
        this.refundId = refundId;
        this.attemptNumber = attemptNumber;
        this.providerReference = providerReference;
        this.result = result;
        this.requestedAt = requestedAt;
        this.responseCode = responseCode;
    }
}
