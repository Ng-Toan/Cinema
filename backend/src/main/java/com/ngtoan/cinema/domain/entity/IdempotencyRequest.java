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
@Table(name = "IdempotencyRequest", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class IdempotencyRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "IdempotencyRequestID", nullable = false, columnDefinition = "bigint")
    private Long idempotencyRequestId;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Operation", nullable = false, columnDefinition = "varchar(50)", length = 50)
    private String operation;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "RequestKey", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID requestKey;

    @Setter
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "RequestHash", nullable = false, columnDefinition = "varbinary(32)", length = 32)
    private byte[] requestHash;

    @Setter
    @Column(name = "BookingID", nullable = true, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @JdbcTypeCode(SqlTypes.LONG32NVARCHAR)
    @Column(name = "ResponseJson", nullable = true, columnDefinition = "nvarchar(max)", length = 2147483647)
    private String responseJson;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public IdempotencyRequest(Long accountId, String operation, UUID requestKey, byte[] requestHash, Long bookingId, String responseJson) {
        this.accountId = accountId;
        this.operation = operation;
        this.requestKey = requestKey;
        this.requestHash = requestHash;
        this.bookingId = bookingId;
        this.responseJson = responseJson;
    }
}
