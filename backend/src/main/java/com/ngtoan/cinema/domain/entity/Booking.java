package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.BookingStatus;
import com.ngtoan.cinema.domain.enums.Currency;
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
@Table(name = "Booking", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "BookingID", nullable = false, columnDefinition = "bigint")
    private Long bookingId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "BookingCode", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID bookingCode;

    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "MovieTitleSnapshot", columnDefinition = "nvarchar(255)", length = 255, insertable = false, updatable = false)
    private String movieTitleSnapshot;

    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "RoomNameSnapshot", columnDefinition = "nvarchar(100)", length = 100, insertable = false, updatable = false)
    private String roomNameSnapshot;

    @Setter
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @Column(name = "ShowtimeID", nullable = false, columnDefinition = "bigint")
    private Long showtimeId;

    @Setter
    @Column(name = "TotalAmount", nullable = false, columnDefinition = "decimal(18,2)", precision = 18, scale = 2)
    private BigDecimal totalAmount;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "Currency", nullable = false, columnDefinition = "char(3)", length = 3)
    private Currency currency;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(24)", length = 24)
    private BookingStatus status;

    @Setter
    @Column(name = "ConfirmedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime confirmedAt;

    @Setter
    @Column(name = "CancelledAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime cancelledAt;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "CancelReason", nullable = true, columnDefinition = "nvarchar(500)", length = 500)
    private String cancelReason;

    @Setter
    @Column(name = "HoldExpiresAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime holdExpiresAt;

    @Setter
    @Column(name = "HoldGeneration", nullable = false, columnDefinition = "int")
    private Integer holdGeneration;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Booking(UUID bookingCode, Long accountId, Long showtimeId, BigDecimal totalAmount, Currency currency, BookingStatus status, LocalDateTime confirmedAt, LocalDateTime cancelledAt, String cancelReason, LocalDateTime holdExpiresAt, Integer holdGeneration) {
        this.bookingCode = bookingCode;
        this.accountId = accountId;
        this.showtimeId = showtimeId;
        this.totalAmount = totalAmount;
        this.currency = currency;
        this.status = status;
        this.confirmedAt = confirmedAt;
        this.cancelledAt = cancelledAt;
        this.cancelReason = cancelReason;
        this.holdExpiresAt = holdExpiresAt;
        this.holdGeneration = holdGeneration;
    }
}
