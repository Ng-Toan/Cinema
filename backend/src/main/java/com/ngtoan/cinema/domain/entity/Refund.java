package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.Currency;
import com.ngtoan.cinema.domain.enums.RefundReason;
import com.ngtoan.cinema.domain.enums.RefundStatus;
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
@Table(name = "Refund", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Refund {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "RefundID", nullable = false, columnDefinition = "bigint")
    private Long refundId;

    @Setter
    @Column(name = "PaymentAttemptID", nullable = false, columnDefinition = "bigint")
    private Long paymentAttemptId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "RefundCode", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID refundCode;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Reason", nullable = false, columnDefinition = "varchar(24)", length = 24)
    private RefundReason reason;

    @Setter
    @Column(name = "Amount", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal amount;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "Currency", nullable = false, columnDefinition = "char(3)", length = 3)
    private Currency currency;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private RefundStatus status;

    @Setter
    @Column(name = "SucceededAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime succeededAt;

    @Setter
    @Column(name = "NextCheckAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime nextCheckAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Refund(Long paymentAttemptId, UUID refundCode, RefundReason reason, BigDecimal amount, Currency currency, RefundStatus status, LocalDateTime succeededAt, LocalDateTime nextCheckAt) {
        this.paymentAttemptId = paymentAttemptId;
        this.refundCode = refundCode;
        this.reason = reason;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.succeededAt = succeededAt;
        this.nextCheckAt = nextCheckAt;
    }
}
