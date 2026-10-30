package com.ngtoan.cinema.domain.entity;

import com.ngtoan.cinema.domain.enums.AccountRole;
import com.ngtoan.cinema.domain.enums.AccountStatus;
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
import java.time.LocalDate;

/** Persistence model. FK scalars own writes; database owns timestamps/computed values.
 * Refresh after flush to observe database defaults and AFTER UPDATE triggers. */
@Entity
@Table(name = "Account", schema = "dbo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@DynamicInsert
@org.hibernate.annotations.DynamicUpdate
public class Account {
    @Setter
    @Column(name = "SecurityVersion", nullable = false, columnDefinition = "bigint")
    private long securityVersion;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "AvatarUrl", columnDefinition = "varchar(512)", length = 512)
    private String avatarUrl;
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "AccountID", nullable = false, columnDefinition = "bigint")
    private Long accountId;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "FullName", nullable = false, columnDefinition = "nvarchar(100)", length = 100)
    private String fullName;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "Email", nullable = false, columnDefinition = "nvarchar(254)", length = 254)
    private String email;

    @Setter
    @JdbcTypeCode(SqlTypes.NVARCHAR)
    @Column(name = "NormalizedEmail", nullable = false, columnDefinition = "nvarchar(254)", length = 254)
    private String normalizedEmail;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Phone", nullable = true, columnDefinition = "varchar(20)", length = 20)
    private String phone;

    @Setter
    @Column(name = "DateOfBirth", columnDefinition = "date")
    private LocalDate dateOfBirth;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Role", nullable = false, columnDefinition = "varchar(12)", length = 12)
    private AccountRole role;

    @Setter
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "Status", nullable = false, columnDefinition = "varchar(24)", length = 24)
    private AccountStatus status;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "PasswordHash", nullable = true, columnDefinition = "varchar(255)", length = 255)
    private String passwordHash;

    @Setter
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "GoogleSubject", nullable = true, columnDefinition = "varchar(255)", length = 255)
    private String googleSubject;

    @Setter
    @Column(name = "EmailVerified", nullable = false, columnDefinition = "bit")
    private boolean emailVerified;

    @Column(name = "CreatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "UpdatedAt", nullable = false, columnDefinition = "datetime2(3)", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    @Builder
    public Account(String fullName, String email, String normalizedEmail, String phone, AccountRole role, AccountStatus status, String passwordHash, String googleSubject, boolean emailVerified) {
        this.fullName = fullName;
        this.email = email;
        this.normalizedEmail = normalizedEmail;
        this.phone = phone;
        this.role = role;
        this.status = status;
        this.passwordHash = passwordHash;
        this.googleSubject = googleSubject;
        this.emailVerified = emailVerified;
    }
}
