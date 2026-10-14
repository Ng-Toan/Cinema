package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.OutboxEventStatus;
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
@Table(name = "OutboxEvent", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class OutboxEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "OutboxEventID", nullable = false, columnDefinition = "bigint")
    private Long outboxEventId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "EventID", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID eventId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "EventType", nullable = false, columnDefinition = "varchar(100)", length = 100)
    private String eventType;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "AggregateType", nullable = false, columnDefinition = "varchar(50)", length = 50)
    private String aggregateType;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "AggregateReference", nullable = false, columnDefinition = "nvarchar(150)", length = 150)
    private String aggregateReference;

    @Setter
    @JdbcTypeCode(SqlTypes.LONG32NVARCHAR)
    @Column(name = "Payload", nullable = false, columnDefinition = "nvarchar(max)", length = 2147483647)
    private String payload;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private OutboxEventStatus status;

    @Setter
    @Column(name = "AttemptCount", nullable = false, columnDefinition = "int")
    private Integer attemptCount;

    @Setter
    @Column(name = "AvailableAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime availableAt;

    @Setter
    @Column(name = "LeaseUntil", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime leaseUntil;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "LeaseToken", nullable = true, columnDefinition = "uniqueidentifier")
    private UUID leaseToken;

    @Setter
    @Column(name = "PublishedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime publishedAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public OutboxEvent(UUID eventId, String eventType, String aggregateType, String aggregateReference, String payload, OutboxEventStatus status, Integer attemptCount, LocalDateTime availableAt, LocalDateTime leaseUntil, UUID leaseToken, LocalDateTime publishedAt) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.aggregateType = aggregateType;
        this.aggregateReference = aggregateReference;
        this.payload = payload;
        this.status = status;
        this.attemptCount = attemptCount;
        this.availableAt = availableAt;
        this.leaseUntil = leaseUntil;
        this.leaseToken = leaseToken;
        this.publishedAt = publishedAt;
    }
}
