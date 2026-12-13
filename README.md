# SeatWise

Event ticketing and seat reservation system for the joint SE423 (Software Construction) and SE431 (Software Quality Assurance) project.

A customer can browse a published event, hold seats for a limited time, pay, and receive a confirmation. If two people request the same seat, only one hold succeeds. If payment is declined or the hold expires, the seats go back on sale.

## Project status (Milestone 3)

All construction work is complete and merged into `develop`. Verified on the latest build:

| Check | Result |
| --- | --- |
| Tests | 71 run, 0 failures (the submitted `m3-final` tag had 54; the 17 extra cover the web UI) |
| Line coverage (JaCoCo) | 92.5% (1,783 / 1,927); gate is 60% (the `m3-final` tag had 90.9%, 1,384 / 1,523) |
| Checkstyle / PMD / SpotBugs | 0 / 0 / 0 |
| Inspection defects D1 to D10 | D1-D8 and D10 fixed (D6, D7, D8, D10 test-first with a red then green CI run); D9 deferred with justification |
| Static analysis items | SA-1 and SA-2 fixed |

Known limits are listed in the M3 report: a sub-millisecond window remains in D7 if a hold expires between the payment check and the charge, and the D10 database guard is an SQLite trigger.

## Modules

| Module | Package | What it does |
| --- | --- | --- |
| Event catalog | `com.seatwise.catalog` | Venues, events, sections, seat-map generation, pricing |
| Booking | `com.seatwise.booking` | Holds, confirmation, cancellation, expiry, thread-safe inventory |
| Payments | `com.seatwise.payment` | Charge a hold through a pluggable gateway and store the attempt |
| Notifications | `com.seatwise.notification` | Email, SMS and in-app messages when a booking changes |
| Checkout | `com.seatwise.checkout` | One purchase flow across catalog, booking and payment |
| Persistence | `com.seatwise.persistence` | SQLite schema and JDBC adapters |
| Application | `com.seatwise.app` | Wiring, console UI, and the non-interactive demo |
| Web UI | `com.seatwise.web` | Local browser front end: JSON API over the same services plus one page |

## Requirements

- JDK 17 or newer (`java -version`)
- Maven 3.9+ (`mvn -version`)

## Run the tests and quality gates

```bash
mvn clean verify
```

This compiles the code, runs JUnit, enforces at least 60% line coverage (JaCoCo), and runs Checkstyle. The HTML coverage report is written to `target/site/jacoco/index.html`.

## Run the program

Interactive menu (data is stored in `data/seatwise.db`):

```bash
mvn -q package
java -jar target/seatwise.jar
```

Non-interactive demo used in class and in CI:

```bash
java -jar target/seatwise.jar --demo
```

Web UI (a page in your browser, same services and database):

```bash
java -jar target/seatwise.jar --web
```

Then open http://localhost:8080 (or pass `--port 9090`). On Windows you can double-click `Run_SeatWise_Web.cmd`. The server listens on the loopback address only, so it is reachable from this computer and nothing else. Pick an event, click seats, hold them, then pay; a card or account reference containing `FAIL`, or ending in `0000`, is declined on purpose.

Use another database file:

```bash
java -jar target/seatwise.jar --db data/my-demo.db
java -jar target/seatwise.jar --demo --db data/my-demo.db
```

In the menu, seat labels look like `VIP-A-1,VIP-A-2`. A card or account reference that contains `FAIL` or ends with `0000` is declined on purpose, so you can show the failure path.

## Design patterns

| Pattern | Where | Problem it solves |
| --- | --- | --- |
| Builder (creational) | `Event.Builder` | An event has many fields and cross-field rules |
| State (behavioral) | `booking.state` | Legal booking transitions live in one class per status |
| Observer (behavioral) | `BookingEventPublisher`, `NotificationService` | Booking does not depend on notification code |
| Strategy (behavioral) | `PaymentGateway` | The charge algorithm can be swapped without editing checkout |
| Repository | `*Repository` interfaces | Business code does not depend on JDBC |
| Facade | `CheckoutService` | The UI calls one purchase flow instead of three modules |

## Concurrency

- `SeatInventory` locks one event at a time so a multi-seat hold is all-or-nothing.
- `BookingService` locks one booking at a time so confirm and expire cannot interleave.
- Lock order is booking lock, then inventory lock. Inventory never calls back into booking.
- `HoldExpiryScheduler` runs on its own daemon thread.
- Notifications are published on a background executor.
- `Money` is immutable, so it needs no lock.

## Repository layout

- `main` is the release branch.
- `develop` is the integration branch.
- Feature work goes on `feature/<short-name>` and is merged into `develop` after tests pass.
- Do not squash-merge if you need the red-green-refactor commit history to stay visible.

## Documents for the instructor

See `docs/DEMO_SCRIPT.md` for the order to present the work, and `docs/M1`, `docs/M2`, `docs/M3` for the milestone write-ups.

**Team:** Chaudhry Ahmed Ali Khan (2023167), Fatima Sultan (2023206, Team Lead), Abdul Hakeem (2023007).

**Milestone 3 documents:** the final SE423 report, SE431 SQA document and AI usage log are submitted as PDFs on Microsoft Teams together with this repository link. Supporting notes are in `docs/M3/` (`SE423_Final.md`, `SE431_Final_SQA.md`, `GQM_FINAL.md`, `STATIC_ANALYSIS_M3.md`), and `scripts/collect_metrics.py` reproduces the measurements after `mvn clean verify`. The final project state is tagged `m3-final`.

**Milestone 2 uploads:** `docs/M2/SE423_M2_Construction.docx`, `docs/M2/SE431_M2_Inspection_Tests_SCM.docx`, `docs/M2/AI_Usage_Log.docx`, plus hosted repo link. Fill the external Fagan inspector name before SE431 upload.
