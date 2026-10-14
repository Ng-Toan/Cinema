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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import static org.assertj.core.api.Assertions.*;

@Transactional
class SchemaContractTests extends SqlServerIntegrationSupport {
    @Autowired JdbcTemplate jdbc;
    @PersistenceContext EntityManager em;
    int count(String query) { return jdbc.queryForObject(query, Integer.class); }

    @Test
    void exactObjectsAndColumnMetadataMatchReferenceWithTrustedEnabledConstraints() throws Exception {
        String schema = Files.readString(Path.of("../database/reference/cinema_schema_reference.sql"), StandardCharsets.UTF_16);
        var tableMatcher = Pattern.compile("CREATE TABLE \\[dbo\\]\\.\\[(\\w+)\\]").matcher(schema);
        var tables = new TreeSet<String>();
        while (tableMatcher.find()) tables.add(tableMatcher.group(1));
        assertThat(tables).hasSize(27);
        assertThat(new TreeSet<>(jdbc.queryForList("SELECT name FROM sys.tables WHERE schema_id=SCHEMA_ID('dbo') AND name<>'flyway_schema_history'", String.class))).isEqualTo(tables);
        assertThat(count("SELECT COUNT(*) FROM sys.key_constraints WHERE type='PK' AND parent_object_id<>OBJECT_ID('dbo.flyway_schema_history')")).isEqualTo(27);
        // Reference has 31 UQ constraints + 4 standalone unique filtered indexes.
        assertThat(count("SELECT COUNT(*) FROM sys.key_constraints WHERE type='UQ'")).isEqualTo(31);
        assertThat(count("SELECT COUNT(*) FROM sys.indexes WHERE is_unique=1 AND is_primary_key=0 AND object_id IN (SELECT object_id FROM sys.tables WHERE name<>'flyway_schema_history')")).isEqualTo(35);
        assertThat(count("SELECT COUNT(*) FROM sys.indexes WHERE is_primary_key=0 AND is_unique_constraint=0 AND index_id>0 AND object_id IN (SELECT object_id FROM sys.tables WHERE name<>'flyway_schema_history')")).isEqualTo(19);
        assertThat(count("SELECT COUNT(*) FROM sys.foreign_keys")).isEqualTo(34);
        assertThat(count("SELECT COUNT(*) FROM sys.check_constraints")).isEqualTo(60);
        assertThat(count("SELECT COUNT(*) FROM sys.triggers WHERE parent_class=1")).isEqualTo(27);
        assertThat(count("SELECT COUNT(*) FROM sys.foreign_keys WHERE is_disabled=1 OR is_not_trusted=1")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys.check_constraints WHERE is_disabled=1 OR is_not_trusted=1")).isZero();
        assertThat(count("SELECT COUNT(*) FROM sys.triggers WHERE is_disabled=1")).isZero();
        for (String kind : List.of("PK", "UQ", "FK", "CK", "TR")) {
            var matcher = Pattern.compile("(?:CONSTRAINT|CREATE TRIGGER \\[dbo\\]\\.) \\[(" + kind + "_[^\\]]+)\\]").matcher(schema);
            var expected = new TreeSet<String>();
            while (matcher.find()) expected.add(matcher.group(1));
            // Trigger syntax has no space between dot and '['.
            if (kind.equals("TR")) {
                matcher = Pattern.compile("CREATE TRIGGER \\[dbo\\]\\.\\[(TR_[^\\]]+)\\]").matcher(schema);
                while (matcher.find()) expected.add(matcher.group(1));
            }
            var actual = new TreeSet<>(jdbc.queryForList("SELECT name FROM sys.objects WHERE name LIKE ?", String.class, kind + "[_]%"));
            assertThat(actual).as(kind + " object names").isEqualTo(expected);
        }
        var bodies = Pattern.compile("CREATE TABLE \\[dbo\\]\\.\\[(\\w+)\\]\\((.*?)\\n CONSTRAINT", Pattern.DOTALL).matcher(schema);
        int columnCount = 0;
        while (bodies.find()) {
            String table = bodies.group(1);
            var columns = Pattern.compile("\\[(\\w+)\\] \\[(\\w+)\\](?:\\(([^)]+)\\))? (IDENTITY\\(1,1\\) )?(NOT NULL|NULL)").matcher(bodies.group(2));
            int expectedColumns = 0;
            while (columns.find()) {
                expectedColumns++; columnCount++;
                var actual = jdbc.queryForMap("SELECT TYPE_NAME(user_type_id) AS type, max_length AS len, precision AS p, scale AS s, is_nullable AS nullable, is_identity AS [identity] FROM sys.columns WHERE object_id=OBJECT_ID(?) AND name=?", "dbo." + table, columns.group(1));
                assertThat(actual.get("type")).isEqualTo(columns.group(2));
                assertThat(actual.get("nullable")).isEqualTo(columns.group(5).equals("NULL"));
                assertThat(actual.get("identity")).isEqualTo(columns.group(4) != null);
                String size = columns.group(3);
                if (size != null) {
                    String type = columns.group(2);
                    if (type.equals("decimal")) {
                        String[] pair = size.split(",");
                        assertThat(((Number) actual.get("p")).intValue()).isEqualTo(Integer.parseInt(pair[0].trim()));
                        assertThat(((Number) actual.get("s")).intValue()).isEqualTo(Integer.parseInt(pair[1].trim()));
                    } else if (type.equals("datetime2")) {
                        assertThat(((Number) actual.get("s")).intValue()).isEqualTo(Integer.parseInt(size));
                    } else {
                        int length = size.equals("max") ? -1 : Integer.parseInt(size) * (type.equals("nvarchar") ? 2 : 1);
                        assertThat(((Number) actual.get("len")).intValue()).isEqualTo(length);
                    }
                }
            }
            var computed = Pattern.compile("\\[\\w+\\]  AS ").matcher(bodies.group(2));
            while (computed.find()) expectedColumns++;
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys.columns WHERE object_id=OBJECT_ID(?)", Integer.class, "dbo." + table)).isEqualTo(expectedColumns);
        }
        assertThat(columnCount).isGreaterThan(200);
        assertThat(count("SELECT compatibility_level FROM sys.databases WHERE name=DB_NAME()")).isEqualTo(170);
        for (String option : List.of("ANSI_NULLS", "ANSI_PADDING", "ANSI_WARNINGS", "ARITHABORT", "CONCAT_NULL_YIELDS_NULL", "QUOTED_IDENTIFIER")) {
            assertThat(count("SELECT CONVERT(int, SESSIONPROPERTY('" + option + "'))")).as(option).isEqualTo(1);
        }
        assertThat(count("SELECT CONVERT(int, SESSIONPROPERTY('NUMERIC_ROUNDABORT'))")).isZero();
        assertThat(count("SELECT HAS_PERMS_BY_NAME('dbo', 'SCHEMA', 'ALTER')")).isZero();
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
