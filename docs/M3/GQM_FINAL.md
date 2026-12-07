# SeatWise: GQM measurement program (final)

**Owner:** Abdul Hakeem (2023007)  
**Goal:** Assure that SeatWise never gives the same seat to two customers and never confirms a booking that was not paid, with a test suite and build that would catch a regression before the demo.

**Build used for numbers:** `feature/abdul-console-utf8` (develop + SA-1), 2026-12-07.  
Commands: `mvn clean verify`, then `python scripts/collect_metrics.py`. Demo: `java -jar target/seatwise.jar --demo --db /tmp/fresh.db`.

| # | Question | Metric | How it is collected | Result on the final build | Reading |
|---|---|---|---|---|---|
| Q1 | Are competing holds on one seat rejected? | Winners per contested seat; hold conflicts recorded | `eightThreadsRacingForOneSeatProduceExactlyOneWinner`, `SeatInventoryTest.holdPathOneUnavailableChangesNothingAndCountsConflict`, jar `--demo` | Race: **winners = 1, losers = 7** (fresh `--demo` run). Conflicts counted by `SeatInventory.holdConflicts()`; conflict-path unit test passes | One winner under contention matches the inventory lock story. That does **not** by itself close D6/D7 (those are still residual races on other paths). |
| Q2 | Do failure paths have tests as first-class cases? | Failure-path tests as a share of all tests | Count `@Test` methods whose names mark rejection/rollback (decline, fail, outage, expir, illegal, invalid, reject, unavail, mismatch, rollback, cannot) in `src/test` | **33 / 51 = 64.7%** failure-oriented tests; total suite **51 / 0 failures** (`collect_metrics.py`) | Most of the suite is about bad payment, expiry, illegal transitions and invalid input, not only the happy path. Name-based counting can over-include a few edge cases, so treat 64.7% as an upper bound, not a claim that every test is a negative case. |
| Q3 | Is the code well covered, and where is it weakest? | Line coverage by package; overall vs 60% gate | `scripts/collect_metrics.py` on JaCoCo CSV | Overall **90.3%** (1,362 / 1,509). Lowest package: **`booking.event` at 74.5%** (41 / 55). Payments and notifications are 100% | We are well above the 60% gate. The weakest area is the async/event publisher path, which is thinner than booking/payment core. High coverage still does not prove every race is impossible. |

## Supporting data from the same run

| Item | Value |
| --- | --- |
| Surefire | 51 tests, 0 failures, 0 errors, 0 skipped |
| Checkstyle | 0 |
| PMD violations | 0 |
| SpotBugs after SA-1 | 1 (`UL_UNRELEASED_LOCK_EXCEPTION_PATH` in `Database`) |
| M2 close → this M3 measurement tree | 31 tests at M2 baseline → **51** tests on develop (+ SA-1) |
| Inspection defects (from M2/M3 CAPA docs) | D1–D10 logged; closed vs open/deferred as in CAPA audit (D1–D5 closed; D8 addressed in M3 work; D6/D7/D10 residual; D9 deferred) |

## Package coverage (from `collect_metrics.py`)

| Package | Lines covered | Lines total | Coverage |
|---|---|---|---|
| app | 228 | 245 | 93.1% |
| booking | 264 | 288 | 91.7% |
| booking.event | 41 | 55 | 74.5% |
| booking.state | 29 | 34 | 85.3% |
| catalog | 159 | 161 | 98.8% |
| checkout | 36 | 36 | 100.0% |
| common | 85 | 100 | 85.0% |
| notification | 57 | 57 | 100.0% |
| payment | 82 | 82 | 100.0% |
| persistence | 314 | 376 | 83.5% |
| persistence.memory | 67 | 75 | 89.3% |
| **All packages** | **1362** | **1509** | **90.3%** |

Interpretation rule used: each reading says what the number shows and what it does not show.
