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
import java.util.UUID;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "Notification", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "NotificationID", nullable = false, columnDefinition = "bigint")
    private Long notificationId;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @Column(name = "BookingID", nullable = true, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "SourceEventID", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID sourceEventId;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Kind", nullable = false, columnDefinition = "varchar(40)", length = 40)
    private String kind;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Content", nullable = false, columnDefinition = "nvarchar(2000)", length = 2000)
    private String content;

    @Setter
    @Column(name = "ReadAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime readAt;

    @Setter @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name="Title",nullable=false,columnDefinition="nvarchar(160)",length=160)
    private String title;
    @Setter @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="TargetType",columnDefinition="varchar(16)",length=16)
    private String targetType;
    @Setter @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="TargetReference",columnDefinition="varchar(64)",length=64)
    private String targetReference;
    @Setter @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name="Category",nullable=false,columnDefinition="varchar(16)",length=16)
    private String category;
    @Setter @Column(name="NeedsAction",nullable=false,columnDefinition="bit")
    private boolean needsAction;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Notification(Long accountId, Long bookingId, UUID sourceEventId, String kind, String content, LocalDateTime readAt) {
        this.accountId = accountId;
        this.bookingId = bookingId;
        this.sourceEventId = sourceEventId;
        this.kind = kind;
        this.content = content;
        this.readAt = readAt;
    }
}
