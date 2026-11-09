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
import java.time.LocalDateTime;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "AuditRecord", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class AuditRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "AuditRecordID", nullable = false, columnDefinition = "bigint")
    private Long auditRecordId;

    @Setter
    @Column(name = "ActorAccountID", nullable = true, columnDefinition = "bigint")
    private Long actorAccountId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Action", nullable = false, columnDefinition = "varchar(100)", length = 100)
    private String action;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "TargetType", nullable = false, columnDefinition = "varchar(50)", length = 50)
    private String targetType;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "TargetReference", nullable = false, columnDefinition = "nvarchar(150)", length = 150)
    private String targetReference;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Reason", nullable = true, columnDefinition = "nvarchar(1000)", length = 1000)
    private String reason;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "TraceCode", nullable = true, columnDefinition = "varchar(100)", length = 100)
    private String traceCode;

    @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="ActorNameSnapshot",columnDefinition="nvarchar(200)",length=200)
    private String actorNameSnapshot;
    @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name="ActorKind",columnDefinition="varchar(16)",length=16)
    private String actorKind;
    @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="TargetNameSnapshot",columnDefinition="nvarchar(200)",length=200)
    private String targetNameSnapshot;
    @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name="FunctionGroup",columnDefinition="varchar(32)",length=32)
    private String functionGroup;
    @JdbcTypeCode(SqlTypes.VARCHAR) @Column(name="Outcome",columnDefinition="varchar(16)",length=16)
    private String outcome;
    @JdbcTypeCode(SqlTypes.NVARCHAR) @Column(name="Changes",columnDefinition="nvarchar(max)",length=2147483647)
    private String changes;

    @Setter
    @Column(name = "OccurredAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime occurredAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public AuditRecord(Long actorAccountId, String action, String targetType, String targetReference, String reason, String traceCode, LocalDateTime occurredAt) {
        this.actorAccountId = actorAccountId;
        this.action = action;
        this.targetType = targetType;
        this.targetReference = targetReference;
        this.reason = reason;
        this.traceCode = traceCode;
        this.occurredAt = occurredAt;
    }
}
