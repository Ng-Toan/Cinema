package com.ngtoan.cinema.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.UUID;

/** Pre-account registration only. Application owns UTC timestamps on every transition. */
@Entity
@Table(name="RegistrationChallenge", schema="dbo")
@Getter @Setter
public class RegistrationChallenge {
    @Id @Column(name="ChallengeID", nullable=false, columnDefinition="uniqueidentifier")
    private UUID challengeId;
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name="NormalizedEmail", nullable=false, columnDefinition="nvarchar(254)", length=254)
    private String normalizedEmail;
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="ClientIP", nullable=false, columnDefinition="varchar(45)", length=45)
    private String clientIp;
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="Purpose", nullable=false, columnDefinition="varchar(12)", length=12)
    private String purpose = "REGISTER";
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="Status", nullable=false, columnDefinition="varchar(12)", length=12)
    private String status;
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name="CodeHash", nullable=false, columnDefinition="varbinary(32)", length=32)
    private byte[] codeHash;
    @Column(name="FailedAttempts", nullable=false, columnDefinition="int")
    private int failedAttempts;
    @Column(name="ExpiresAt", nullable=false, columnDefinition="datetime2(3)")
    private LocalDateTime expiresAt;
    @Column(name="ResendAt", nullable=false, columnDefinition="datetime2(3)")
    private LocalDateTime resendAt;
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name="TokenHash", columnDefinition="varbinary(32)", length=32)
    private byte[] tokenHash;
    @Column(name="VerificationExpiresAt", columnDefinition="datetime2(3)")
    private LocalDateTime verificationExpiresAt;
    @Column(name="CreatedAt", nullable=false, columnDefinition="datetime2(3)", updatable=false)
    private LocalDateTime createdAt;
    @Column(name="UpdatedAt", nullable=false, columnDefinition="datetime2(3)")
    private LocalDateTime updatedAt;
    public void transition(String value, LocalDateTime now) { status=value; updatedAt=now; }
}
