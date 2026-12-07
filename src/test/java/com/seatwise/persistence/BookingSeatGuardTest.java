package com.seatwise.persistence;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.seatwise.app.AppConfig;
import com.seatwise.app.SeatWiseApp;
import com.seatwise.booking.Booking;
import com.seatwise.booking.Customer;
import com.seatwise.catalog.Event;
import com.seatwise.catalog.Seat;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.common.Money;
import com.seatwise.common.MutableClock;
import com.seatwise.common.PersistenceException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** CAPA-E / D10: the database itself must refuse a second active booking on the same seat. */
class BookingSeatGuardTest {

    private static Booking held(String id, String eventId, String seatId, Instant now) {
        Booking booking = new Booking(id, eventId, new Customer("Aisha", "aisha@example.com"),
                List.of(seatId), Money.of("500"), now);
        booking.markHeld(now.plus(Duration.ofMinutes(10)), now);
        return booking;
    }

    @Test
    void databaseRejectsASecondActiveBookingOnTheSameSeatButAllowsItAfterCancellation() throws Exception {
        Path db = Files.createTempDirectory("seatwise-guard").resolve("guard.db");
        MutableClock clock = MutableClock.epoch();
        try (SeatWiseApp app = SeatWiseApp.open(AppConfig.demo(db, clock, Duration.ofMinutes(10)));
                Database second = new Database("jdbc:sqlite:" + db.toAbsolutePath())) {
            Event event = app.events().listUpcoming().get(0);
            String seatId = Seat.idOf(event.id(), "VIP", "A", 1);
            JdbcBookingRepository repo = new JdbcBookingRepository(second);
            Instant now = clock.instant();

            Booking first = held("BK-guard-1", event.id(), seatId, now);
            repo.saveHold(first);

            assertThrows(PersistenceException.class,
                    () -> repo.saveHold(held("BK-guard-2", event.id(), seatId, now)));

            first.cancel(now);
            repo.update(first, SeatStatus.AVAILABLE);
            assertDoesNotThrow(() -> repo.saveHold(held("BK-guard-3", event.id(), seatId, now)));
        }
    }
}
