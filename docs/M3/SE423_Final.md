# SE423 — Milestone 3 Final System Report

**SeatWise** | Team Lead: Fatima Sultan (2023206)  
Repo: https://github.com/fatimazsultan/SeatWise

Evidence build: `mvn clean verify` → BUILD SUCCESS; **51 tests**, 0 failures; JaCoCo ≈ **90.3%**; Checkstyle 0; demo shows CONFIRMED / PAYMENT FAILED / EXPIRED / `RACE winners=1`.

## Completeness

All planned modules are integrated and reachable from `java -jar target/seatwise.jar` and `--demo`.

| Section 3.1 item | Evidence |
| --- | --- |
| 4+ modules | Catalog, booking, payment, notifications, checkout |
| SOLID and patterns | Same classes as M2; still in the running code |
| Concurrency | `--demo` prints `RACE winners=1` |
| Defensive exceptions | Console prints `[CODE] message` |
| Database | `schema.sql` + `data/seatwise.db` after a normal run |
| Tests and 60% | 51 tests; ≈90.3% lines; gate in `pom.xml` |
| CI | `.github/workflows/ci.yml` on JDK 17/21 + jar demo |
| Hosted Git | https://github.com/fatimazsultan/SeatWise |

## Problems corrected in M3 (with commit history)

Money as `BigDecimal`, the `BookingState` hierarchy and the Observer between booking and notifications were design decisions from the first commits, not refactors.

1. **Untyped exception across a module boundary (D8)** → `InvalidStateTransitionException` (red commit `2b95152`, green commit `4d888ca`, PR #8)
2. **Check-then-act race in lazy inventory loading (D6)** → `SeatInventory.loadIfAbsent` (Fatima, `SeatInventoryLoadTest`)
3. **Locale-dependent I/O (SpotBugs `DM_DEFAULT_ENCODING`)** → explicit UTF-8 in `ConsoleUI` (Abdul)

## Failure scenarios

Decline (`FAIL`/`0000`), gateway outage, hold expiry, eight-thread race, restart persistence.

## Owners for Q&A

| Person | Explain |
| --- | --- |
| Chaudhry Ahmed Ali Khan | Catalog / Event Builder |
| Fatima Sultan | Booking, inventory locks, checkout |
| Abdul Hakeem | Payments + notifications |
