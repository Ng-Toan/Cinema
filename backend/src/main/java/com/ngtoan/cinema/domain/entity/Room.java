package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.RoomStatus;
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
@Table(name = "Room", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
public class Room {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "RoomID", nullable = false, columnDefinition = "bigint")
    private Long roomId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Name", nullable = false, columnDefinition = "nvarchar(100)", length = 100)
    private String name;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private RoomStatus status;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Room(String name, RoomStatus status) {
        this.name = name;
        this.status = status;
    }
}
