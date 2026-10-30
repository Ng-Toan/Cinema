package com.ngtoan.cinema.domain.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name="PasswordResetChallenge",schema="dbo") @Getter @Setter
public class PasswordResetChallenge {
    @Id @Column(name="ChallengeID",nullable=false,columnDefinition="uniqueidentifier") private UUID challengeId;
    @Column(name="AccountID",columnDefinition="bigint") private Long accountId;
    @Column(name="SecurityVersion",nullable=false,columnDefinition="bigint") private long securityVersion;
    @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="NormalizedEmail",nullable=false,columnDefinition="nvarchar(254)",length=254) private String normalizedEmail;
    @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name="ClientIp",nullable=false,columnDefinition="varchar(64)",length=64) private String clientIp;
    @JdbcTypeCode(SqlTypes.VARBINARY) @Column(name="CodeHash",nullable=false,columnDefinition="varbinary(64)",length=64) private byte[] codeHash;
    @JdbcTypeCode(SqlTypes.VARBINARY) @Column(name="ProofHash",columnDefinition="varbinary(64)",length=64) private byte[] proofHash;
    @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name="Status",nullable=false,columnDefinition="varchar(12)",length=12) private String status;
    @Column(name="FailedAttempts",nullable=false,columnDefinition="int") private int failedAttempts;
    @Column(name="CreatedAt",nullable=false,columnDefinition="datetime2(3)") private LocalDateTime createdAt;
    @Column(name="UpdatedAt",nullable=false,columnDefinition="datetime2(3)",insertable=false,updatable=false) private LocalDateTime updatedAt;
    @Column(name="ExpiresAt",nullable=false,columnDefinition="datetime2(3)") private LocalDateTime expiresAt;
    @Column(name="ResendAt",nullable=false,columnDefinition="datetime2(3)") private LocalDateTime resendAt;
    @Column(name="ProofExpiresAt",columnDefinition="datetime2(3)") private LocalDateTime proofExpiresAt;
}
