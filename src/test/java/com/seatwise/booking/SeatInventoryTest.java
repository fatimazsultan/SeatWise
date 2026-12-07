package com.seatwise.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.seatwise.catalog.SeatStatus;
import com.seatwise.common.EntityNotFoundException;
import com.seatwise.common.InvalidStateTransitionException;
import com.seatwise.common.SeatUnavailableException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Direct tests of the seat inventory: white-box paths of hold and typed transition errors (CAPA-3 / D8). */
class SeatInventoryTest {

    private static final String EVENT = "EV-1";

    private SeatInventory inventory;

    @BeforeEach
    void setUp() {
        inventory = new SeatInventory();
        inventory.load(EVENT, Map.of("S1", SeatStatus.AVAILABLE, "S2", SeatStatus.AVAILABLE,
                "S3", SeatStatus.AVAILABLE));
    }

    @Test
    void illegalSeatTransitionFailsWithTypedException() {
        InvalidStateTransitionException error = assertThrows(InvalidStateTransitionException.class,
                () -> inventory.release(EVENT, List.of("S1")));
        assertEquals(InvalidStateTransitionException.CODE, error.errorCode());
        assertEquals(SeatStatus.AVAILABLE, inventory.statusOf(EVENT, "S1"));
    }

    @Test
    void failedTransitionChangesNoSeatAtAll() {
        inventory.hold(EVENT, List.of("S1"));
        assertThrows(InvalidStateTransitionException.class, () -> inventory.confirm(EVENT, List.of("S1", "S2")));
        assertEquals(SeatStatus.HELD, inventory.statusOf(EVENT, "S1"));
        assertEquals(SeatStatus.AVAILABLE, inventory.statusOf(EVENT, "S2"));
    }

    @Test
    void holdPathAllAvailableMarksEverySeatHeld() {
        inventory.hold(EVENT, List.of("S1", "S2"));
        assertEquals(SeatStatus.HELD, inventory.statusOf(EVENT, "S1"));
        assertEquals(SeatStatus.HELD, inventory.statusOf(EVENT, "S2"));
        assertEquals(SeatStatus.AVAILABLE, inventory.statusOf(EVENT, "S3"));
    }

    @Test
    void holdPathOneUnavailableChangesNothingAndCountsConflict() {
        inventory.hold(EVENT, List.of("S2"));
        assertThrows(SeatUnavailableException.class, () -> inventory.hold(EVENT, List.of("S1", "S2")));
        assertEquals(SeatStatus.AVAILABLE, inventory.statusOf(EVENT, "S1"));
        assertEquals(2, inventory.holdAttempts());
        assertEquals(1, inventory.holdConflicts());
    }

    @Test
    void holdPathUnknownSeatOrEventIsReportedAsNotFound() {
        assertThrows(EntityNotFoundException.class, () -> inventory.hold(EVENT, List.of("S404")));
        assertThrows(EntityNotFoundException.class, () -> inventory.hold("EV-none", List.of("S1")));
    }
}
