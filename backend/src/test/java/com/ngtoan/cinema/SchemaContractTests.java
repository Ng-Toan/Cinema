package com.ngtoan.cinema;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import java.util.*;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.*;

@Transactional
class SchemaContractTests extends SqlServerIntegrationSupport {
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;
    int count(String query) { return jdbc.queryForObject(query, Integer.class); }

    @Autowired Flyway flyway;

    @Test
    void mappedColumnsAndDatabaseGuardsMatchCurrentModel() {
        assertMappedSchema(jdbc);
        assertThat(count("SELECT compatibility_level FROM sys.databases WHERE name=DB_NAME()")).isEqualTo(170);
        for (String option : List.of("ANSI_NULLS", "ANSI_PADDING", "ANSI_WARNINGS", "ARITHABORT", "CONCAT_NULL_YIELDS_NULL", "QUOTED_IDENTIFIER")) {
            assertThat(count("SELECT CONVERT(int, SESSIONPROPERTY('" + option + "'))")).as(option).isEqualTo(1);
        }
        assertThat(count("SELECT CONVERT(int, SESSIONPROPERTY('NUMERIC_ROUNDABORT'))")).isZero();
        assertThat(count("SELECT HAS_PERMS_BY_NAME('dbo', 'SCHEMA', 'ALTER')")).isZero();
    }

    @Test
    void additionalTableAndIndexDoNotBreakTheMappedSchemaContract() throws Exception {
        // Only the isolated test DB is configured by SqlServerIntegrationSupport.
        // Transactional DDL is rolled back even when an assertion fails; no migration is added.
        try (var connection = flyway.getConfiguration().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                var extended = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                String probe = "CinemaSchemaProbe_" + UUID.randomUUID().toString().replace("-", "");
                extended.execute("CREATE TABLE dbo.[" + probe + "] (ID bigint NOT NULL PRIMARY KEY, Extra nvarchar(40) NULL)");
                extended.execute("CREATE INDEX [IX_" + probe + "] ON dbo.[" + probe + "] (Extra)");
                assertMappedSchema(extended);
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void incompatibleMappedColumnChangesAreStillRejected() throws Exception {
        try (var connection = flyway.getConfiguration().getDataSource().getConnection()) {
            connection.setAutoCommit(false);
            try {
                var altered = new JdbcTemplate(new SingleConnectionDataSource(connection, true));
                altered.execute("ALTER TABLE dbo.Account ALTER COLUMN FullName nvarchar(101) NOT NULL");
                assertThatThrownBy(() -> assertMappedSchema(altered))
                        .isInstanceOf(AssertionError.class).hasMessageContaining("dbo.Account.FullName bytes");
            } finally {
                connection.rollback();
            }
        }
    }

    private void assertMappedSchema(JdbcTemplate metadata) {
        // Expected metadata comes from the Java mappings, not the historical V1 export
        // or the database being inspected. Additional tables/columns/indexes are allowed.
        var types = em.getMetamodel().getEntities();
        assertThat(types).isNotEmpty();
        for (var type : types) {
            Class<?> model = type.getJavaType();
            Table table = model.getAnnotation(Table.class);
            String qualified = table.schema() + "." + table.name();
            for (var field : model.getDeclaredFields()) {
                Column column = field.getAnnotation(Column.class);
                if (column == null) continue;
                var declared = Pattern.compile("(\\w+)(?:\\((max|\\d+)(?:,\\s*(\\d+))?\\))?")
                        .matcher(column.columnDefinition());
                assertThat(declared.matches()).as(model.getSimpleName() + "." + field.getName() + " SQL type").isTrue();
                var actual = metadata.queryForMap("SELECT TYPE_NAME(user_type_id) AS type, max_length AS len, precision AS p, scale AS s, is_nullable AS nullable, is_identity AS [identity], is_computed AS computed FROM sys.columns WHERE object_id=OBJECT_ID(?) AND name=?", qualified, column.name());
                String sqlType = declared.group(1);
                assertThat(actual.get("type")).as(qualified + "." + column.name()).isEqualTo(sqlType);
                assertThat(actual.get("nullable")).as(qualified + "." + column.name() + " nullable").isEqualTo(column.nullable());
                GeneratedValue generated = field.getAnnotation(GeneratedValue.class);
                assertThat(actual.get("identity")).isEqualTo(generated != null && generated.strategy() == GenerationType.IDENTITY);
                boolean computed = (model == BookingFood.class && column.name().equals("LineAmount"))
                        || (model == Showtime.class && column.name().equals("SalesCloseAt"));
                assertThat(actual.get("computed")).as(qualified + "." + column.name() + " computed").isEqualTo(computed);
                if (computed) {
                    assertThat(column.insertable() || column.updatable()).isFalse();
                    assertThat(metadata.queryForObject("SELECT is_persisted FROM sys.computed_columns WHERE object_id=OBJECT_ID(?) AND name=?", Boolean.class, qualified, column.name())).isTrue();
                }
                if (field.isAnnotationPresent(Id.class)) {
                    assertThat(metadata.queryForObject("SELECT COUNT(*) FROM sys.indexes i JOIN sys.index_columns ic ON i.object_id=ic.object_id AND i.index_id=ic.index_id JOIN sys.columns c ON c.object_id=ic.object_id AND c.column_id=ic.column_id WHERE i.is_primary_key=1 AND i.object_id=OBJECT_ID(?) AND c.name=?", Integer.class, qualified, column.name())).isEqualTo(1);
                }
                String size = declared.group(2);
                if (size != null) {
                    if (sqlType.equals("decimal")) {
                        assertThat(((Number) actual.get("p")).intValue()).isEqualTo(Integer.parseInt(size));
                        assertThat(((Number) actual.get("s")).intValue()).isEqualTo(Integer.parseInt(declared.group(3)));
                    } else if (sqlType.equals("datetime2")) {
                        assertThat(((Number) actual.get("s")).intValue()).isEqualTo(Integer.parseInt(size));
                    } else {
                        int bytes = size.equals("max") ? -1 : Integer.parseInt(size) * (sqlType.equals("nvarchar") ? 2 : 1);
                        assertThat(((Number) actual.get("len")).intValue()).as(qualified + "." + column.name() + " bytes").isEqualTo(bytes);
                    }
                }
            }
            for (String timestamp : model == MovieAsset.class ? List.of("CreatedAt") : List.of("CreatedAt", "UpdatedAt")) {
                // App login cannot view default SQL definitions; verify binding here.
                // Round-trip and trigger tests check the generated timestamp values.
                assertThat(metadata.queryForObject("SELECT default_object_id FROM sys.columns WHERE object_id=OBJECT_ID(?) AND name=?", Integer.class, qualified, timestamp)).isPositive();
            }
            if (model != RegistrationChallenge.class && model != MovieAsset.class) {
                assertThat(metadata.queryForObject("SELECT COUNT(*) FROM sys.triggers WHERE parent_id=OBJECT_ID(?) AND name=? AND is_disabled=0", Integer.class, qualified, "TR_" + table.name() + "_UpdatedAt")).isEqualTo(1);
            }
        }
        assertThat(metadata.queryForObject("SELECT COUNT(*) FROM sys.foreign_keys WHERE is_disabled=1 OR is_not_trusted=1", Integer.class)).isZero();
        assertThat(metadata.queryForObject("SELECT COUNT(*) FROM sys.check_constraints WHERE is_disabled=1 OR is_not_trusted=1", Integer.class)).isZero();
        assertThat(metadata.queryForObject("SELECT COUNT(*) FROM sys.triggers WHERE is_disabled=1", Integer.class)).isZero();
    }

    @Test
    void realDatabaseRejectsDuplicateTokensActiveFamiliesAndWrongCompositeParents() {
        var fixture = new EntityFixture(em); fixture.createAll();
        var parent = fixture.get(AuthSession.class);
        byte[] hash2 = new byte[32]; Arrays.fill(hash2, (byte) 0x22);
        String insert = "INSERT dbo.AuthSession(AccountID,TokenFamilyID,RefreshTokenHash,ParentAuthSessionID,Status,ExpiresAt) VALUES (?,?,?,?, 'ACTIVE',DATEADD(day,1,SYSUTCDATETIME()))";
        assertThatThrownBy(() -> jdbc.update(insert, parent.getAccountId(), UUID.randomUUID(), parent.getRefreshTokenHash(), null))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("UQ_AuthSession_RefreshTokenHash");
        assertThatThrownBy(() -> jdbc.update(insert, parent.getAccountId(), parent.getTokenFamilyId(), hash2, null))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("UX_AuthSession_ActiveFamily");
        assertThatThrownBy(() -> jdbc.update(insert, parent.getAccountId(), UUID.randomUUID(), hash2, parent.getAuthSessionId()))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("FK_AuthSession_Parent");
    }

    @Test
    void representativeChecksAndCompositeSeatReferencesAreEnforced() {
        var fixture = new EntityFixture(em); fixture.createAll();
        var booking = fixture.get(Booking.class);
        var seat = fixture.get(ShowtimeSeat.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE dbo.Booking SET TotalAmount=-1 WHERE BookingID=?", booking.getBookingId()))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("CK_Booking_1");
        assertThatThrownBy(() -> jdbc.update("UPDATE dbo.ShowtimeSeat SET Status='HELD', CurrentHoldBookingID=?, CurrentHoldGeneration=2, HoldExpiresAt=? WHERE ShowtimeSeatID=?", booking.getBookingId(), booking.getHoldExpiresAt(), seat.getShowtimeSeatId()))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("FK_ShowtimeSeat_");
        var bookingSeat = fixture.get(BookingSeat.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE dbo.BookingSeat SET ShowtimeID=? WHERE BookingSeatID=?", booking.getShowtimeId() + 100000, bookingSeat.getBookingSeatId()))
                .isInstanceOf(DataAccessException.class).hasMessageContaining("FK_BookingSeat_");
    }
}
