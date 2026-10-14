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
@Table(name = "ProcessedEvent", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class ProcessedEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "ProcessedEventID", nullable = false, columnDefinition = "bigint")
    private Long processedEventId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Provider", nullable = false, columnDefinition = "varchar(30)", length = 30)
    private String provider;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "EventID", nullable = false, columnDefinition = "varchar(150)", length = 150)
    private String eventId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "PayloadHash", nullable = false, columnDefinition = "varbinary(32)", length = 32)
    private byte[] payloadHash;

    @Setter
    @Column(name = "ProcessedAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime processedAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public ProcessedEvent(String provider, String eventId, byte[] payloadHash, LocalDateTime processedAt) {
        this.provider = provider;
        this.eventId = eventId;
        this.payloadHash = payloadHash;
        this.processedAt = processedAt;
    }
}
