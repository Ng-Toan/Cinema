package com.ngtoan.cinema;

import com.ngtoan.cinema.domain.entity.*;
import com.ngtoan.cinema.domain.enums.*;

import jakarta.persistence.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@Transactional
class PersistenceMappingTests extends SqlServerIntegrationSupport {
    @PersistenceContext EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired Flyway flyway;

    EntityFixture fixtures() { var fixture = new EntityFixture(em); fixture.createAll(); return fixture; }

    @Test
    void allFixtureEntitiesRoundTripEveryMappedColumnAndDatabaseTimestamps() throws Exception {
        var fixture = fixtures();
        assertThat(fixture.entities).isNotEmpty();
        assertThat(em.getMetamodel().getEntities().stream().map(type -> type.getName()).toList())
                .containsExactlyInAnyOrderElementsOf(fixture.entities.keySet().stream().map(Class::getSimpleName).toList());
        var snapshots = new LinkedHashMap<Class<?>, Map<Field, Object>>();
        for (var entry : fixture.entities.entrySet()) {
            var values = new LinkedHashMap<Field, Object>();
            for (Field field : entry.getKey().getDeclaredFields()) {
                if (field.isAnnotationPresent(Column.class)) {
                    field.setAccessible(true);
                    values.put(field, field.get(entry.getValue()));
                }
            }
            snapshots.put(entry.getKey(), values);
        }
        em.flush();
        em.clear();
        for (var entry : snapshots.entrySet()) {
            Field idField = entry.getValue().keySet().stream().filter(f -> f.isAnnotationPresent(Id.class)).findFirst().orElseThrow();
            Object id = entry.getValue().get(idField);
            if (id instanceof Long number) assertThat(number).as(entry.getKey().getSimpleName() + " identity").isPositive();
            else if (entry.getKey()==MovieAsset.class) assertThat(id).isInstanceOf(String.class);
            else assertThat(id).isInstanceOf(UUID.class);
            Object loaded = em.find(entry.getKey(), id);
            assertThat(loaded).isNotNull();
            for (var value : entry.getValue().entrySet()) {
                Object actual = value.getKey().get(loaded);
                assertThat(actual).as(entry.getKey().getSimpleName() + "." + value.getKey().getName()).isEqualTo(value.getValue());
            }
            if (loaded instanceof MovieAsset asset) {assertThat(asset.getCreatedAt()).isNotNull();continue;}
            Field created = entry.getKey().getDeclaredField("createdAt");
            Field updated = entry.getKey().getDeclaredField("updatedAt");
            created.setAccessible(true); updated.setAccessible(true);
            var beforeCreated = (LocalDateTime) created.get(loaded);
            var beforeUpdated = (LocalDateTime) updated.get(loaded);
            assertThat(beforeCreated).isNotNull(); assertThat(beforeUpdated).isNotNull();
            if (loaded instanceof RegistrationChallenge registration) {
                registration.transition("INVALIDATED",beforeUpdated.plusSeconds(1));em.flush();em.refresh(registration);
                assertThat(registration.getCreatedAt()).isEqualTo(beforeCreated);
                assertThat(registration.getUpdatedAt()).isEqualTo(beforeUpdated.plusSeconds(1));
                continue;
            }
            String table = entry.getKey().getAnnotation(Table.class).name();
            String idColumn = idField.getAnnotation(Column.class).name();
            // A SQL update forces the real trigger on each table, without changing fixture state.
            jdbc.execute("WAITFOR DELAY '00:00:00.005'");
            jdbc.update("UPDATE [dbo].[" + table + "] SET [UpdatedAt]=[UpdatedAt] WHERE [" + idColumn + "]=?", id);
            em.refresh(loaded);
            assertThat(created.get(loaded)).isEqualTo(beforeCreated);
            assertThat((LocalDateTime) updated.get(loaded)).isAfter(beforeUpdated);
        }
        assertThat(fixture.get(BookingFood.class).getLineAmount()).isEqualByComparingTo("10000.50");
        assertThat(fixture.get(Showtime.class).getSalesCloseAt())
                .isEqualTo(fixture.get(Showtime.class).getStartAt().minusMinutes(15));
        var metadata = jdbc.queryForMap("SELECT precision AS p, scale AS s FROM sys.columns WHERE object_id=OBJECT_ID('dbo.BookingFood') AND name='LineAmount'");
        assertThat(((Number) metadata.get("p")).intValue()).isEqualTo(29);
        assertThat(((Number) metadata.get("s")).intValue()).isEqualTo(2);
    }

    @Test
    void ormUpdatesAndComputedFieldsCoexistWithAllTriggers() {
        var fixture = fixtures();
        var account = fixture.get(Account.class);
        var created = account.getCreatedAt();
        var updated = account.getUpdatedAt();
        jdbc.execute("WAITFOR DELAY '00:00:00.005'");
        account.setFullName("Nguyễn Ánh cập nhật");
        var food = fixture.get(BookingFood.class);
        food.setQuantity(3);
        var showtime = fixture.get(Showtime.class);
        showtime.setStartAt(showtime.getStartAt().plusMinutes(1));
        em.flush(); em.refresh(account); em.refresh(food); em.refresh(showtime);
        assertThat(account.getCreatedAt()).isEqualTo(created);
        assertThat(account.getUpdatedAt()).isAfter(updated);
        assertThat(account.getFullName()).isEqualTo("Nguyễn Ánh cập nhật");
        assertThat(food.getLineAmount()).isEqualByComparingTo("15000.75");
        assertThat(showtime.getSalesCloseAt()).isEqualTo(showtime.getStartAt().minusMinutes(15));
    }

    @Test
    void availableHeldSoldSupportsCircularCompositeForeignKeys() {
        var fixture = fixtures();
        var seat = fixture.get(ShowtimeSeat.class);
        var booking = fixture.get(Booking.class);
        var bookingSeat = fixture.get(BookingSeat.class);
        assertThat(seat.getStatus()).isEqualTo(ShowtimeSeatStatus.AVAILABLE);
        seat.setStatus(ShowtimeSeatStatus.HELD);
        seat.setCurrentHoldBookingId(booking.getBookingId());
        seat.setCurrentHoldGeneration(booking.getHoldGeneration());
        seat.setHoldExpiresAt(booking.getHoldExpiresAt());
        em.flush(); em.refresh(seat);
        assertThat(seat.getStatus()).isEqualTo(ShowtimeSeatStatus.HELD);
        seat.setStatus(ShowtimeSeatStatus.SOLD);
        seat.setCurrentHoldBookingId(null); seat.setCurrentHoldGeneration(null); seat.setHoldExpiresAt(null);
        seat.setCurrentBookingSeatId(bookingSeat.getBookingSeatId());
        em.flush(); em.clear();
        var sold = em.find(ShowtimeSeat.class, seat.getShowtimeSeatId());
        assertThat(sold.getStatus()).isEqualTo(ShowtimeSeatStatus.SOLD);
        assertThat(sold.getCurrentBookingSeatId()).isEqualTo(bookingSeat.getBookingSeatId());
    }

    @Test
    void authSessionRotationKeepsParentFamilyAccountAndBinaryHash() {
        var fixture = fixtures();
        var parent = fixture.get(AuthSession.class);
        parent.setStatus(AuthSessionStatus.USED);
        parent.setUsedAt(fixture.now.plusMinutes(1));
        em.flush();
        byte[] nextHash = new byte[32]; Arrays.fill(nextHash, (byte) 0xFE);
        var child = AuthSession.builder().accountId(parent.getAccountId()).tokenFamilyId(parent.getTokenFamilyId())
                .refreshTokenHash(nextHash).parentAuthSessionId(parent.getAuthSessionId())
                .status(AuthSessionStatus.ACTIVE).expiresAt(fixture.now.plusDays(1)).build();
        em.persist(child); em.flush(); em.clear();
        var loaded = em.find(AuthSession.class, child.getAuthSessionId());
        assertThat(loaded.getAuthSessionId()).isGreaterThan(parent.getAuthSessionId());
        assertThat(loaded.getParentAuthSessionId()).isEqualTo(parent.getAuthSessionId());
        assertThat(loaded.getTokenFamilyId()).isEqualTo(parent.getTokenFamilyId());
        assertThat(loaded.getRefreshTokenHash()).containsExactly(nextHash);
    }

    @Test
    void flywayRepeatIsNoOpAndChecksumsValidate() {
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM dbo.flyway_schema_history WHERE success=1 AND version='1'", Integer.class)).isEqualTo(1);
    }
}
