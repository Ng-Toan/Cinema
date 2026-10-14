package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.TicketStatus;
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
@Table(name = "Ticket", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Ticket {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "TicketID", nullable = false, columnDefinition = "bigint")
    private Long ticketId;

    @Setter
    @Column(name = "BookingSeatID", nullable = false, columnDefinition = "bigint")
    private Long bookingSeatId;

    @Setter
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "TicketCode", nullable = false, columnDefinition = "uniqueidentifier")
    private UUID ticketCode;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(10)", length = 10)
    private TicketStatus status;

    @Setter
    @Column(name = "IssuedAt", nullable = false, columnDefinition = "datetime2(3)")
    private LocalDateTime issuedAt;

    @Setter
    @Column(name = "VoidedAt", nullable = true, columnDefinition = "datetime2(3)")
    private LocalDateTime voidedAt;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Ticket(Long bookingSeatId, UUID ticketCode, TicketStatus status, LocalDateTime issuedAt, LocalDateTime voidedAt) {
        this.bookingSeatId = bookingSeatId;
        this.ticketCode = ticketCode;
        this.status = status;
        this.issuedAt = issuedAt;
        this.voidedAt = voidedAt;
    }
}
