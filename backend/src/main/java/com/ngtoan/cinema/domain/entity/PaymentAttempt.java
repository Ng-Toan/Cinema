package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.Currency;
import com.ngtoan.cinema.domain.enums.PaymentStatus;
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
@Table(name = "PaymentAttempt", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class PaymentAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "PaymentAttemptID", nullable = false, columnDefinition = "bigint")
    private Long paymentAttemptId;

    @Setter
    @Column(name = "BookingID", nullable = false, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Provider", nullable = false, columnDefinition = "varchar(30)", length = 30)
    private String provider;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "MerchantReference", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID merchantReference;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "ProviderReference", nullable = true, columnDefinition = "varchar(150)", length = 150)
    private String providerReference;

    @Column(name="PayTxnRef",length=100,columnDefinition="varchar(100)")
    private String payTxnRef;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name="PayCreateDate",length=14,columnDefinition="char(14)")
    private String payCreateDate;

    @Column(name="PayTmnCode",length=8,columnDefinition="varchar(8)")
    private String payTmnCode;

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
    private PaymentStatus status;

    @Setter
    @Column(name = "SucceededAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime succeededAt;

    @Setter
    @Column(name = "LastCheckedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime lastCheckedAt;

    @Setter
    @Column(name = "NextCheckAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime nextCheckAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public PaymentAttempt(Long bookingId, String provider, UUID merchantReference, String providerReference, BigDecimal amount, Currency currency, PaymentStatus status, LocalDateTime succeededAt, LocalDateTime lastCheckedAt, LocalDateTime nextCheckAt) {
        this.bookingId = bookingId;
        this.provider = provider;
        this.merchantReference = merchantReference;
        this.providerReference = providerReference;
        this.amount = amount;
        this.currency = currency;
        this.status = status;
        this.succeededAt = succeededAt;
        this.lastCheckedAt = lastCheckedAt;
        this.nextCheckAt = nextCheckAt;
    }
}
