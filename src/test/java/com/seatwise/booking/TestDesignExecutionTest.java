package com.seatwise.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seatwise.catalog.Event;
import com.seatwise.catalog.SeatStatus;
import com.seatwise.common.EntityNotFoundException;
import com.seatwise.common.PaymentFailedException;
import com.seatwise.common.ValidationException;
import com.seatwise.payment.PaymentMethod;
import com.seatwise.support.Fixtures;
import com.seatwise.support.InMemoryHarness;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Executes the SE431 M2 black-box (equivalence partitions, boundary values) and white-box (basis path)
 * test designs against the final build. Test names carry the case id used in the SQA report.
 * Hold duration in the harness is 10 minutes.
 */
class TestDesignExecutionTest {

    private static final Customer CUSTOMER = new Customer("Aisha", "aisha@example.com");

    private static List<String> seats(int count) {
        List<String> ids = new ArrayList<>();
        for (int row = 0; row < 2; row++) {
            for (int number = 1; number <= 4; number++) {
                ids.add(Fixtures.seat("VIP", String.valueOf((char) ('A' + row)), number));
                ids.add(Fixtures.seat("Std", String.valueOf((char) ('A' + row)), number));
            }
        }
        return ids.subList(0, count);
    }

    // ---- Black-box, SW-FR-01 seat hold: equivalence partitions ------------------------------------

    @Test
    void bbEp01InvalidEmailIsRejected() {
        assertThrows(ValidationException.class, () -> new Customer("Aisha", "not-an-email"));
    }

    @Test
    void bbEp02EventNotOnSaleIsRejected() {
        InMemoryHarness app = InMemoryHarness.create();
        Event draft = Fixtures.unpublishedConcert(app.clock);
        app.events.create(draft);
        assertThrows(ValidationException.class,
                () -> app.checkout.hold(draft.id(), CUSTOMER, List.of(Fixtures.seat("VIP", "A", 1))));
    }

    @Test
    void bbEp03UnknownSeatIsRejected() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        assertThrows(EntityNotFoundException.class,
                () -> app.checkout.hold(event.id(), CUSTOMER, List.of("EV-test:Nope-Z-9")));
    }

    // ---- Black-box, SW-FR-01 seat count: boundary values (limit is 10) ---------------------------

    @Test
    void bbBva01OneSeatIsTheSmallestValidHold() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        assertEquals(BookingStatus.HELD, app.checkout.hold(event.id(), CUSTOMER, seats(1)).status());
    }

    @Test
    void bbBva02TenSeatsIsTheLargestValidHold() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        assertEquals(BookingStatus.HELD, app.checkout.hold(event.id(), CUSTOMER, seats(10)).status());
    }

    @Test
    void bbBva03ElevenSeatsIsRejectedAndNothingIsHeld() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        List<String> eleven = seats(11);
        assertThrows(ValidationException.class, () -> app.checkout.hold(event.id(), CUSTOMER, eleven));
        assertEquals(SeatStatus.AVAILABLE, app.inventory.statusOf(event.id(), eleven.get(0)));
    }

    @Test
    void bbBva04ZeroSeatsIsRejected() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        assertThrows(ValidationException.class, () -> app.checkout.hold(event.id(), CUSTOMER, List.of()));
    }

    // ---- Black-box, SW-FR-02 hold duration: boundary values around expiresAt ----------------------

    @Test
    void bbBva05OneSecondBeforeExpiryTheHoldStillStands() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        Booking held = app.checkout.hold(event.id(), CUSTOMER, seats(1));
        app.clock.advance(app.bookings.holdDuration().minusSeconds(1));
        assertEquals(0, app.bookings.expireHolds());
        assertEquals(BookingStatus.HELD, app.bookings.getById(held.id()).status());
    }

    @Test
    void bbBva06ExactlyAtExpiryTheHoldExpires() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        Booking held = app.checkout.hold(event.id(), CUSTOMER, seats(1));
        app.clock.advance(app.bookings.holdDuration());
        assertEquals(1, app.bookings.expireHolds());
        assertEquals(BookingStatus.EXPIRED, app.bookings.getById(held.id()).status());
    }

    @Test
    void bbBva07OneSecondAfterExpiryTheHoldExpires() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        Booking held = app.checkout.hold(event.id(), CUSTOMER, seats(1));
        app.clock.advance(app.bookings.holdDuration().plusSeconds(1));
        assertEquals(1, app.bookings.expireHolds());
        assertEquals(SeatStatus.AVAILABLE, app.inventory.statusOf(event.id(), seats(1).get(0)));
    }

    @Test
    void bbBva08PayingAfterTheHoldExpiredIsRejectedBeforeAnyCharge() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        Booking held = app.checkout.hold(event.id(), CUSTOMER, seats(1));
        app.clock.advance(Duration.ofMinutes(11));
        assertThrows(RuntimeException.class,
                () -> app.checkout.payAndConfirm(held.id(), PaymentMethod.CARD, "4242424242424242"));
        assertEquals(BookingStatus.HELD, app.bookings.getById(held.id()).status());
        assertTrue(app.payments.historyOf(held.id()).isEmpty(), "no money may be taken for an expired hold");
    }

    // ---- Black-box, SW-FR-03 payment: equivalence partitions --------------------------------------

    @Test
    void bbEp04CardEndingInZerosIsDeclinedAndSeatReleased() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        Booking held = app.checkout.hold(event.id(), CUSTOMER, seats(1));
        assertThrows(PaymentFailedException.class,
                () -> app.checkout.payAndConfirm(held.id(), PaymentMethod.CARD, "4111111111110000"));
        assertEquals(BookingStatus.CANCELLED, app.bookings.getById(held.id()).status());
        assertEquals(SeatStatus.AVAILABLE, app.inventory.statusOf(event.id(), seats(1).get(0)));
    }

    // ---- White-box, BookingService.expireHolds: basis paths 1-3 (path 4 is the concurrent re-check) ----

    @Test
    void wbPath1NoHeldBookingsExpiresNothing() {
        InMemoryHarness app = InMemoryHarness.create();
        app.publishedConcert();
        assertEquals(0, app.bookings.expireHolds());
    }

    @Test
    void wbPath2HeldButNotExpiredExpiresNothing() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        app.checkout.hold(event.id(), CUSTOMER, seats(1));
        assertEquals(0, app.bookings.expireHolds());
    }

    @Test
    void wbPath3HeldAndExpiredIsExpiredOnce() {
        InMemoryHarness app = InMemoryHarness.create();
        Event event = app.publishedConcert();
        app.checkout.hold(event.id(), CUSTOMER, seats(1));
        app.clock.advance(Duration.ofMinutes(30));
        assertEquals(1, app.bookings.expireHolds());
        assertEquals(0, app.bookings.expireHolds());
    }
}
