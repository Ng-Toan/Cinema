package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.OtpChallengePurpose;
import com.ngtoan.cinema.domain.enums.OtpChallengeStatus;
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
@Table(name = "OtpChallenge", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class OtpChallenge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "OtpChallengeID", nullable = false, columnDefinition = "bigint")
    private Long otpChallengeId;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Purpose", nullable = false, columnDefinition = "varchar(24)", length = 24)
    private OtpChallengePurpose purpose;

    @Setter
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "CodeHash", nullable = false, columnDefinition = "varbinary(64)", length = 64)
    private byte[] codeHash;

    @Setter
    @Column(name = "ExpiresAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime expiresAt;

    @Setter
    @Column(name = "FailedAttempts", nullable = false, columnDefinition = "int")
    private Integer failedAttempts;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private OtpChallengeStatus status;

    @Setter
    @Column(name = "UsedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime usedAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public OtpChallenge(Long accountId, OtpChallengePurpose purpose, byte[] codeHash, LocalDateTime expiresAt, Integer failedAttempts, OtpChallengeStatus status, LocalDateTime usedAt) {
        this.accountId = accountId;
        this.purpose = purpose;
        this.codeHash = codeHash;
        this.expiresAt = expiresAt;
        this.failedAttempts = failedAttempts;
        this.status = status;
        this.usedAt = usedAt;
    }
}
