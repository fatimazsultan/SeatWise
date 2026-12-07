package com.seatwise.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.seatwise.catalog.SeatStatus;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/** CAPA-1 / D6: the first load of an event's inventory must be atomic and must never overwrite live state. */
class SeatInventoryLoadTest {

    private static final String EVENT = "EV-1";

    @Test
    void secondLoadDoesNotOverwriteAHeldSeat() {
        SeatInventory inventory = new SeatInventory();
        inventory.loadIfAbsent(EVENT, () -> Map.of("S1", SeatStatus.AVAILABLE));
        inventory.hold(EVENT, List.of("S1"));
        inventory.loadIfAbsent(EVENT, () -> Map.of("S1", SeatStatus.AVAILABLE));
        assertEquals(SeatStatus.HELD, inventory.statusOf(EVENT, "S1"));
    }

    @Test
    void loaderRunsExactlyOnceUnderContention() throws Exception {
        SeatInventory inventory = new SeatInventory();
        AtomicInteger loads = new AtomicInteger();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        for (int i = 0; i < threads; i++) {
            pool.submit(() -> {
                start.await();
                inventory.loadIfAbsent(EVENT, () -> {
                    loads.incrementAndGet();
                    return Map.of("S1", SeatStatus.AVAILABLE);
                });
                return null;
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        assertEquals(1, loads.get());
    }
}
