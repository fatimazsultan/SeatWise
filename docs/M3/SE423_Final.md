# SE423 — Milestone 3 Final System Report

**SeatWise** | Team Lead: Fatima Sultan (2023206)  
Repo: https://github.com/fatimazsultan/SeatWise

Evidence build: `mvn clean verify` → BUILD SUCCESS; **31 tests**, 0 failures; JaCoCo ≈ **89.9%**; Checkstyle 0; demo shows CONFIRMED / PAYMENT FAILED / EXPIRED / `RACE winners=1`.

## Completeness

All planned modules are integrated and reachable from `java -jar target/seatwise.jar` and `--demo`.

| Section 3.1 item | Evidence |
| --- | --- |
| 4+ modules | Catalog, booking, payment, notifications, checkout |
| SOLID and patterns | Same classes as M2; still in the running code |
| Concurrency | `--demo` prints `RACE winners=1` |
| Defensive exceptions | Console prints `[CODE] message` |
| Database | `schema.sql` + `data/seatwise.db` after a normal run |
| Tests and 60% | 31 tests; ≈89.9% lines; gate in `pom.xml` |
| CI | `.github/workflows/ci.yml` on JDK 17/21 + jar demo |
| Hosted Git | https://github.com/fatimazsultan/SeatWise |

## Three refactors

1. **Primitive obsession on money** → `Money` / `BigDecimal` scale 2  
2. **Status switch spread through service** → `BookingState` hierarchy  
3. **Booking calling notifications** → Observer (`BookingEvent` / `NotificationService`)

## Failure scenarios

Decline (`FAIL`/`0000`), gateway outage, hold expiry, eight-thread race, restart persistence.

## Owners for Q&A

| Person | Explain |
| --- | --- |
| Chaudhry Ahmed Ali Khan | Catalog / Event Builder |
| Fatima Sultan | Booking, inventory locks, checkout |
| Abdul Hakeem | Payments + notifications |
