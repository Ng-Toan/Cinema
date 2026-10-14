package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.AuthSessionStatus;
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
@Table(name = "AuthSession", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class AuthSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "AuthSessionID", nullable = false, columnDefinition = "bigint")
    private Long authSessionId;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "TokenFamilyID", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID tokenFamilyId;

    @Setter
    @JdbcTypeCode(SqlTypes.BINARY)
    @Column(name = "RefreshTokenHash", nullable = false, columnDefinition = "binary(32)", length = 32)
    private byte[] refreshTokenHash;

    @Setter
    @Column(name = "ParentAuthSessionID", nullable = true, columnDefinition = "bigint")
    private Long parentAuthSessionId;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(10)", length = 10)
    private AuthSessionStatus status;

    @Setter
    @Column(name = "ExpiresAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime expiresAt;

    @Setter
    @Column(name = "UsedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime usedAt;

    @Setter
    @Column(name = "RevokedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime revokedAt;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "RevokeReason", nullable = true, columnDefinition = "nvarchar(200)", length = 200)
    private String revokeReason;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public AuthSession(Long accountId, UUID tokenFamilyId, byte[] refreshTokenHash, Long parentAuthSessionId, AuthSessionStatus status, LocalDateTime expiresAt, LocalDateTime usedAt, LocalDateTime revokedAt, String revokeReason) {
        this.accountId = accountId;
        this.tokenFamilyId = tokenFamilyId;
        this.refreshTokenHash = refreshTokenHash;
        this.parentAuthSessionId = parentAuthSessionId;
        this.status = status;
        this.expiresAt = expiresAt;
        this.usedAt = usedAt;
        this.revokedAt = revokedAt;
        this.revokeReason = revokeReason;
    }
}
