#!/usr/bin/env python3
"""Build the final M3 draft documents (SE423 report, SE431 SQA document, AI usage log).

Uses the helpers in build_m3_docs.py. Items marked [[FATIMA: ...]] or [[ABDUL: ...]] are highlighted in
yellow in the Word files: those people complete or confirm them before submission, then delete the marker text.

Run from the repository root:   python docs/M3/build_m3_final_docs.py
"""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import build_m3_docs as b  # noqa: E402
from docx.enum.text import WD_COLOR_INDEX  # noqa: E402

OUT = b.OUT_DIR
TESTS = "54"
COVER = "90.9% (1,384 / 1,523 lines)"
EVIDENCE = ("mvn clean verify -> BUILD SUCCESS; 54 tests, 0 failures; JaCoCo 90.9% lines (1,384 / 1,523); "
            "Checkstyle 0; PMD 0; SpotBugs 0; demo prints CONFIRMED / PAYMENT FAILED / EXPIRED / RACE winners=1 losers=7.")


def highlight(doc):
    """Highlight every run that contains a [[...]] marker."""
    def paragraphs():
        for p in doc.paragraphs:
            yield p
        for t in doc.tables:
            for row in t.rows:
                for cell in row.cells:
                    for p in cell.paragraphs:
                        yield p
    for p in paragraphs():
        for run in p.runs:
            if "[[" in run.text:
                run.font.highlight_color = WD_COLOR_INDEX.YELLOW


def draft_note(doc, who):
    b.body(doc, "[[DRAFT FOR " + who + ": every yellow item must be completed or confirmed by the named person. "
           "Delete the yellow text (and this note) before the final submission.]]")


# --------------------------------------------------------------------------------------------- SE423
def build_se423():
    doc = b.setup_doc([
        "GHULAM ISHAQ KHAN INSTITUTE", "OF ENGINEERING SCIENCES AND TECHNOLOGY",
        "Faculty of Computer Science and Engineering", "",
        "SE423 - Software Construction and Development", "Milestone 3 - Final System Report",
        "SeatWise - Event Ticketing and Seat Reservation System"])
    b.body(doc, "Team Lead: Fatima Sultan (2023206)")
    b.body(doc, "Repository: https://github.com/fatimazsultan/SeatWise")
    b.body(doc, "Final evidence build: " + EVIDENCE)
    draft_note(doc, "FATIMA AND ABDUL")
    b.h1(doc, "Team roster")
    b.add_table(doc, ["Role", "Name", "Reg. No.", "Email"], b.TEAM)
    b.body(doc, "M1 was the design. M2 was the working core. M3 is the final integrated system: the open defects from the "
           "M2 inspection are closed test-first, and every failure path can be shown live from the jar.")

    b.h1(doc, "1. Completeness against Section 3.1")
    b.add_table(doc, ["Section 3.1 item", "Evidence in this build"], [
        ["At least 4 modules with real business logic", "Catalog, Booking and Inventory, Payments, Notifications (+ Checkout facade)"],
        ["OOD with SOLID", "Unchanged M1/M2 design; see section 5"],
        ["At least 3 patterns (creational + structural/behavioral)", "Builder, State, Observer, Strategy, Repository, Facade, all in the running code"],
        ["Concurrent / async operation + thread-safety strategy", "Hold-expiry daemon, async notifications, per-event and per-booking locks; demo prints RACE winners=1 losers=7"],
        ["Defensive programming / typed exceptions", "Guard at service edges; SeatWiseException hierarchy; console prints [CODE] message"],
        ["Persistent schema", "SQLite schema.sql, now with a database-level seat guard (trigger)"],
        ["Test suite, 60% or more core coverage", TESTS + " JUnit tests; JaCoCo " + COVER + "; gate in pom.xml"],
        ["Hosted Git, attributable commits", "github.com/fatimazsultan/SeatWise; one branch per piece of work; merge commits, no squash"],
        ["CI on push", ".github/workflows/ci.yml: mvn clean verify on JDK 17 and 21, then the jar demo"],
    ])

    b.h1(doc, "2. Modules and who explains them")
    b.add_table(doc, ["Module", "Primary owner", "Open these in Q&A"], [
        ["Event Catalog", "Chaudhry Ahmed Ali Khan", "Event.java (Builder), EventService, JdbcEventRepository"],
        ["Booking and Inventory", "Fatima Sultan (Lead)", "BookingService, SeatInventory, HoldExpiryScheduler, CheckoutService"],
        ["Payments", "Abdul Hakeem", "PaymentGateway / Scripted / Declining, PaymentService"],
        ["Notifications", "Abdul Hakeem", "NotificationService as Observer; wiring in SeatWiseApp"],
    ])

    b.h1(doc, "3. Problems found and corrected in M3 (before / after, each with a failing test first)")
    b.body(doc, "Money as BigDecimal, the BookingState classes and the Observer between booking and notifications were design "
           "decisions from the first commits, not refactors, so we do not present them as before/after changes. "
           "The six items below were found by the M2 inspection and static analysis. Items 1 to 4 were fixed test-first: "
           "the failing test was pushed first (CI red), then the fix (CI green). The full suite passed unchanged after each fix.")
    b.add_table(doc, ["#", "Problem (smell)", "Before", "After", "Evidence"], [
        ["1", "Untyped exception across a module boundary (D8)", "SeatInventory.transition threw a bare IllegalStateException the UI could not classify", "Throws InvalidStateTransitionException with an error code", "Red 2b95152, green 4d888ca; SeatInventoryTest"],
        ["2", "Check-then-act race in lazy loading (D6)", "BookingService.hold called hasEvent then loadInventory; two threads could both load and overwrite a seat the first had just held", "SeatInventory.loadIfAbsent loads once under the event lock and never overwrites live state", "Red 7ea4d36, green f7d8a46; SeatInventoryLoadTest"],
        ["3", "Money taken before the hold was checked (D7)", "CheckoutService charged first; a late confirm then failed, leaving a payment recorded for an expired hold", "payAndConfirm rejects any booking that is not an active, unexpired hold before charging", "Red 129d6c1 (CI: no money may be taken for an expired hold), green ba24902; bbBva08"],
        ["4", "Business rule enforced only in memory (D10)", "Nothing in the database stopped two active bookings holding one seat", "SQLite trigger refuses a second active booking on a seat; SchemaInitializer understands trigger bodies", "Red c855611 (CI: expected PersistenceException, nothing thrown), green d953739; BookingSeatGuardTest"],
        ["5", "Locale-dependent I/O (SpotBugs DM_DEFAULT_ENCODING, SA-1)", "ConsoleUI read input with the platform default encoding", "Explicit StandardCharsets.UTF_8", "Commit 823c490 (Abdul)"],
        ["6", "Lock not released on every exception path (SpotBugs UL_UNRELEASED_LOCK_EXCEPTION_PATH, SA-2)", "Database.inTransaction released its lock after a call that could in theory throw", "Nested try/finally always releases the lock", "Commit 36f80a2; SpotBugs 2 findings -> 0 (91 classes analysed)"],
    ])
    b.body(doc, "Honest limits: items 5 and 6 came from a static-analysis tool and have no failing test (a tool finding is the evidence). "
           "The earlier module tests (catalog, payments, notifications) were written after the code, and the AI usage log says so. "
           "One of our own commits (6c542e6) fixed a newline typo we introduced in the trigger work, which is why that fix has its own commit.")

    b.h1(doc, "4. Concurrency correctness and failure scenarios")
    b.add_table(doc, ["Scenario", "How it is shown", "Test / evidence"], [
        ["Eight threads, one seat", "One hold, seven SeatUnavailableException", "eightThreadsRacingForOneSeatProduceExactlyOneWinner; demo RACE winners=1 losers=7"],
        ["Eight threads, first load of a new event", "Loader runs exactly once", "SeatInventoryLoadTest.loaderRunsExactlyOnceUnderContention"],
        ["Card ending 0000 or containing FAIL", "Payment FAILED, booking CANCELLED, seat AVAILABLE", "declinedPaymentReleasesTheHold, bbEp04"],
        ["Whole gateway down", "Same rollback", "gatewayOutageIsRecordedAndHoldIsRolledBack"],
        ["Hold deadline reached", "Seat released by expireHolds and the scheduler", "bbBva05 to bbBva07, schedulerExpiresAHoldWithoutThrowing"],
        ["Pay after the hold expired", "Rejected before any charge", "bbBva08PayingAfterTheHoldExpiredIsRejectedBeforeAnyCharge"],
        ["Two active bookings on one seat reach the database", "Database refuses the second", "BookingSeatGuardTest"],
        ["Stop the jar and start again", "Confirmed booking still in SQLite", "sqliteRoundTripSurvivesRestart"],
    ])

    b.h1(doc, "5. Architecture, SOLID and patterns")
    b.add_table(doc, ["Pattern", "Where", "Still integrated at M3"], [
        ["Builder (creational)", "Event.Builder", "Yes; validated by eventBuilderValidatesAndSeatMapIsPriced"],
        ["State (behavioral)", "BookingState classes", "Yes; illegal moves throw InvalidStateTransitionException"],
        ["Observer (behavioral)", "BookingEventPublisher, NotificationService", "Yes; the booking package does not import notification"],
        ["Strategy (behavioral)", "PaymentGateway: Scripted and Declining", "Yes; tests inject both"],
        ["Repository", "*Repository interfaces, JDBC and in-memory adapters", "Yes"],
        ["Facade (structural)", "CheckoutService", "Yes; now also guards the payment precondition"],
    ])
    b.body(doc, "Design deviations since M2 and why: SeatInventory gained loadIfAbsent (fixes D6); CheckoutService gained a payment "
           "precondition (fixes D7); schema.sql gained a trigger and SchemaInitializer learned to read trigger bodies (fixes D10). "
           "No module boundary changed. SOLID: SRP (PriceCalculator prices, PaymentService charges), OCP (new status = new state class), "
           "LSP (both gateways return GatewayReceipt), ISP (small repository interfaces), DIP (services depend on repository interfaces).")

    b.h1(doc, "6. Known limits and open items")
    for line in [
        "D9 (bookingLocks map grows by one small lock per booking) is deferred with a justification: negligible at project scale.",
        "D7 residual: if a hold expires in the few milliseconds between the precondition check and the charge, the late confirm is still rejected but the payment stays recorded. A refund step is out of scope.",
        "The D10 trigger is SQLite-specific. A different database would need an equivalent constraint.",
        "Weakest coverage: booking.event at 74.5% (async publisher paths). Overall coverage is " + COVER + ".",
    ]:
        b.bullet(doc, line)

    b.h1(doc, "7. How we run the final demo")
    b.body(doc, "Interactive: mvn -q package && java -jar target/seatwise.jar    Scripted: java -jar target/seatwise.jar --demo")
    b.body(doc, "Suggested order: list events, seat map, hold VIP-A-1, pay with a normal card, show the booking by email, hold another "
           "seat, pay with a card ending 0000, show the seat free again, run --demo for expiry and race, restart and show CONFIRMED still "
           "stored, open the JaCoCo HTML, open GitHub Actions (several green runs, plus the deliberate red-then-green pairs).")

    b.h1(doc, "8. CI")
    b.body(doc, "GitHub Actions runs mvn clean verify on JDK 17 and 21, then the packaged jar with --demo. The Actions tab shows 44 runs: "
           "28 green and 16 red. The red runs are the deliberate red commits of the test-first pairs above plus build problems fixed during M2.")

    b.h1(doc, "9. Individual Q&A")
    b.body(doc, "Say what invariant the file protects instead of reading it aloud. Example for inventory: the lock covers the check and the "
           "write, so a second thread cannot slip in between them.")
    b.add_table(doc, ["Person", "Be ready to explain", "To complete"], [
        ["Chaudhry Ahmed Ali Khan", "Event.Builder checks, EventService create and publish, JdbcEventRepository, the red-green pair for D8 and the D10 trigger", "Done"],
        ["Fatima Sultan", "BookingService, SeatInventory.loadIfAbsent (D6), HoldExpiryScheduler, CheckoutService (D7)", "[[FATIMA: add one sentence per class on the invariant it protects, in your own words]]"],
        ["Abdul Hakeem", "PaymentService, the gateway Strategy, NotificationService as Observer, the SA-1 fix", "[[ABDUL: add one sentence each for the gateway Strategy and the Observer in your own words]]"],
    ])
    b.h1(doc, "10. Submission steps")
    b.bullet(doc, "[[FATIMA: merge the open PRs into develop, merge develop into main with a merge commit (no squash), tag the final commit m3-final, confirm Actions is green on main.]]")
    b.bullet(doc, "[[FATIMA: re-read the test count and coverage above once after the last merge. If they changed, say so to Ahmed.]]")
    b.body(doc, "Prepared by Chaudhry Ahmed Ali Khan, Fatima Sultan, and Abdul Hakeem. Team Lead: Fatima Sultan.")
    highlight(doc)
    out = OUT / "SE423_M3_Final.docx"
    doc.save(out)
    print("wrote", out)


# --------------------------------------------------------------------------------------------- SE431
def build_se431():
    doc = b.setup_doc([
        "GHULAM ISHAQ KHAN INSTITUTE", "OF ENGINEERING SCIENCES AND TECHNOLOGY",
        "Faculty of Computer Science and Engineering", "",
        "SE431 - Software Quality Assurance", "Milestone 3 - Final SQAP and Quality Evidence",
        "SeatWise - Event Ticketing and Seat Reservation System"])
    b.body(doc, "Team Lead: Fatima Sultan (2023206)")
    b.body(doc, "Repository: https://github.com/fatimazsultan/SeatWise")
    b.body(doc, "Evidence build: " + EVIDENCE + " Numbers come from the GitHub Actions run of the final tree (Surefire, JaCoCo and Checkstyle reports uploaded by CI) and from a SpotBugs run in CI.")
    draft_note(doc, "FATIMA AND ABDUL")
    b.h1(doc, "Team roster")
    b.add_table(doc, ["Role", "Name", "Reg. No.", "Email"], b.TEAM)
    b.h1(doc, "0. Quality ownership (final)")
    b.add_table(doc, ["Deliverable", "Lead", "Status"], [
        ["Final SQAP, CAPA close-out, integration and submission", "Fatima Sultan", "Drafted; [[FATIMA: review, confirm the yellow items, submit]]"],
        ["Test execution evidence, final RTM, defect fixes", "Chaudhry Ahmed Ali Khan", "Done"],
        ["Static analysis, coverage gate, GQM numbers, AI log", "Abdul Hakeem", "Done; [[ABDUL: confirm the numbers below against your own run after the last merge]]"],
    ])

    b.h1(doc, "1. Final IEEE 730 Software Quality Assurance Plan")
    b.h2(doc, "1.1 Purpose and scope")
    b.body(doc, "SeatWise lets customers browse published events, hold seats for ten minutes, pay through a pluggable gateway and receive "
           "notifications. This plan covers the whole delivered system: Event Catalog, Booking and Inventory, Payments, Notifications, "
           "the Checkout facade, the SQLite persistence layer and the console application.")
    b.add_table(doc, ["Id", "Quality goal (ISO/IEC 25010)", "Verified by"], [
        ["SW-FR-01", "A seat is never held by two bookings at once", "Race tests, SeatInventoryTest, BookingSeatGuardTest, demo"],
        ["SW-FR-02", "An unpaid hold expires and the seat becomes available", "bbBva05 to bbBva08, wbPath1 to wbPath3"],
        ["SW-FR-03", "A declined payment never confirms; seats are released; no money is taken for an expired hold", "Decline and outage tests, bbEp04, bbBva08"],
        ["SW-FR-04", "A confirmed booking survives a restart", "sqliteRoundTripSurvivesRestart"],
        ["SW-FR-05", "Prices are exact to 2 decimal places", "Money and EventService tests"],
        ["SW-FR-06", "Illegal lifecycle transitions are rejected with a typed error", "State machine test, SeatInventoryTest"],
        ["SW-QR-02", "Reservation never waits for notification delivery", "AsyncEventPublisher, NotificationServiceTest"],
        ["SW-QR-05", "Line coverage of core logic at least 60%", "JaCoCo gate; " + COVER],
        ["SW-QR-06", "Build and tests run on JDK 17 and 21 in CI", "GitHub Actions matrix"],
    ])
    b.h2(doc, "1.2 Reference documents")
    b.body(doc, "IEEE 730 (SQA plans); IEEE 1012 (V&V); ISO/IEC 25010 (quality model); ISO/IEC/IEEE 12207 and ISO/IEC 29110 (process standards, "
           "applied at small-team scale); the joint SE423/SE431 project guidelines; our M1, M2 and M3 documents.")
    b.h2(doc, "1.3 Management, organization and responsibilities")
    b.add_table(doc, ["Role", "Person", "Responsibility"], [
        ["Team lead / integrator", "Fatima", "Merges to develop and main, final SQAP, CAPA close-out"],
        ["Catalog owner, test evidence", "Ahmed", "catalog module, black-box and white-box execution, final RTM, defect fixes"],
        ["Payments and notifications owner, measurement", "Abdul", "payment and notification modules, static analysis, GQM data"],
    ])
    b.h2(doc, "1.4 Documentation")
    b.body(doc, "M1 proposal and quality plan; M2 construction and inspection/test/SCM reports; M3 final reports; README; docs/DEMO_SCRIPT.md; "
           "AI usage log kept at every milestone. All of it is under docs/ in the repository.")
    b.h2(doc, "1.5 Standards, practices, conventions and metrics")
    b.body(doc, "Java 17 and Maven; Checkstyle (build fails on error); PMD and SpotBugs (justified exclusions in config/); JUnit 5; JaCoCo with a "
           "60% line gate; conventional commit messages (feat, fix, test, docs). Metrics are defined in the GQM section (section 4).")
    b.h2(doc, "1.6 Reviews and inspections")
    b.body(doc, "Formal Fagan-style inspection of BookingService, SeatInventory and schema.sql. Roles: moderator Fatima, author Fatima, reader Ahmed, "
           "recorder Abdul. Defect log D1 to D10 (section 6). Every merge into develop and main since PR #5 went through a pull request.")
    b.add_table(doc, ["Inspection item", "Value"], [
        ["External inspector (different team)", "[[FATIMA: confirm full name; the team documents say Jagtaar Singh]]"],
        ["Inspector's team", "[[FATIMA: confirm; the team documents say MiniApiGateway]]"],
        ["Date held", "[[FATIMA: confirm; the team documents say 21 Nov 2026]]"],
        ["Signed or recorded inspection log", "[[FATIMA: confirm the log exists and attach or reference it; the guidelines require an inspector from another team]]"],
    ])
    b.h2(doc, "1.7 Test strategy")
    b.add_table(doc, ["Level", "What", "Evidence"], [
        ["Unit", "Money, Guard, Event builder, state machine, services, gateways, inventory", "DomainRulesTest, EventServiceTest, PaymentServiceTest, NotificationServiceTest, SeatInventoryTest, SeatInventoryLoadTest"],
        ["Integration", "Hold, pay, confirm, cancel, expire, decline, outage across modules", "BookingFlowTest"],
        ["Persistence", "SQLite round trip, restart, database seat guard", "AppPersistenceTest, BookingSeatGuardTest"],
        ["Black-box", "Equivalence partitions and boundary values from M2", "TestDesignExecutionTest (15 cases)"],
        ["White-box", "Basis paths of expireHolds and SeatInventory.hold", "TestDesignExecutionTest, SeatInventoryTest"],
        ["Concurrency", "8 threads for one seat; 8 threads on first load", "BookingFlowTest, SeatInventoryLoadTest, demo"],
    ])
    b.h2(doc, "1.8 Problem reporting and corrective action")
    b.body(doc, "Defects found by inspection, static analysis or testing get an id, a severity, an owner and a CAPA entry. A defect is closed only "
           "when a regression test exists and CI is green (section 6).")
    b.h2(doc, "1.9 Tools, techniques and methods")
    b.body(doc, "Maven, JUnit 5, JaCoCo, Checkstyle, PMD, SpotBugs, GitHub Actions (mvn clean verify on JDK 17 and 21, then the jar --demo), Git and GitHub.")
    b.h2(doc, "1.10 Code, media and supplier control (SCM)")
    b.add_table(doc, ["Practice", "Evidence"], [
        ["Branching: main (release), develop (integration), feature/<owner>-<topic>", "Branch list in the repository"],
        ["Merge commits, never squash, so each author's history and the red-then-green pairs stay visible", "PRs #5 to #12; commit list"],
        ["Quality gate: mvn clean verify passes in CI before merge", "Actions runs on every PR"],
        ["Baselines", "Tag m2-baseline (commit f7290c9). Tag m3-final: [[FATIMA: create after the last merge: git tag m3-final && git push origin m3-final]]"],
        ["Attributable contributions", "All three members have commits under their own names"],
    ])
    b.h2(doc, "1.11 Records, training, risk management")
    b.body(doc, "Records: Surefire reports, JaCoCo HTML, Checkstyle result, Actions logs (reports uploaded as CI artifacts), the defect log, the AI usage log. "
           "Training: the team prepared to explain its own modules and quality work. AI-assisted work is logged and was reviewed by the owner. "
           "Risk management: section 5.")

    b.h1(doc, "2. Test execution on the final build")
    b.body(doc, "Black-box and white-box designs from M2 were executed against the final build. Results are from the GitHub Actions run of the final tree "
           "(JDK 17 and 21 both green).")
    b.add_table(doc, ["Case designed in M2", "Requirement", "Executed by", "Result"], [
        ["EP: invalid email / event not on sale / unknown seat", "SW-FR-01", "bbEp01, bbEp02, bbEp03", "Pass"],
        ["EP: seat already held", "SW-FR-01", "secondCustomerCannotTakeAHeldSeatAndExpiredHoldFreesIt", "Pass"],
        ["BVA: 1 and 10 seats valid; 11 and 0 rejected", "SW-FR-01", "bbBva01 to bbBva04", "Pass"],
        ["BVA: 1 s before, at, 1 s after hold expiry", "SW-FR-02", "bbBva05, bbBva06, bbBva07", "Pass"],
        ["BVA: pay after expiry rejected, no charge taken", "SW-FR-02/03", "bbBva08PayingAfterTheHoldExpiredIsRejectedBeforeAnyCharge", "Pass"],
        ["EP: decline token FAIL / card ending 0000 / amount mismatch", "SW-FR-03", "bbEp04, declinedPaymentReleasesTheHold, PaymentServiceTest", "Pass"],
        ["Gateway outage", "SW-FR-03", "gatewayOutageIsRecordedAndHoldIsRolledBack", "Pass"],
        ["White-box expireHolds paths 1 to 3", "SW-FR-02", "wbPath1, wbPath2, wbPath3", "Pass"],
        ["White-box expireHolds path 4 (confirmed under the lock)", "SW-FR-02", "Not reachable single-threaded; covered by the concurrency design and race tests", "Not executed individually"],
        ["White-box SeatInventory.hold: all available / one unavailable / unknown seat", "SW-FR-01", "SeatInventoryTest hold-path tests", "Pass"],
        ["First load of an event under contention", "SW-FR-01", "SeatInventoryLoadTest", "Pass"],
        ["Database refuses a second active booking on one seat", "SW-FR-01", "BookingSeatGuardTest", "Pass"],
        ["Eight-thread race", "SW-FR-01", "eightThreadsRacingForOneSeatProduceExactlyOneWinner; demo winners=1 losers=7", "Pass"],
        ["Restart persistence", "SW-FR-04", "sqliteRoundTripSurvivesRestart", "Pass"],
        ["Illegal state (booking and seat)", "SW-FR-06", "bookingStateMachineRejectsIllegalMoves, SeatInventoryTest", "Pass"],
        ["Catalog / payment / notification unit suites", "SW-FR-05, SW-QR-02", "EventServiceTest, PaymentServiceTest, NotificationServiceTest (16 tests)", "Pass"],
    ])
    b.body(doc, "Surefire: Tests run: 54, Failures: 0, Errors: 0, Skipped: 0. By class: BookingFlowTest 8, TestDesignExecutionTest 15, EventServiceTest 6, "
           "PaymentServiceTest 5, NotificationServiceTest 5, SeatInventoryTest 5, DomainRulesTest 4, AppPersistenceTest 3, SeatInventoryLoadTest 2, "
           "BookingSeatGuardTest 1.")
    b.add_table(doc, ["Package", "Lines covered", "Lines total", "Coverage"], [
        ["app", "228", "245", "93.1%"], ["booking", "273", "297", "91.9%"], ["booking.event", "41", "55", "74.5%"],
        ["booking.state", "29", "34", "85.3%"], ["catalog", "159", "161", "98.8%"], ["checkout", "38", "38", "100.0%"],
        ["common", "87", "100", "87.0%"], ["notification", "57", "57", "100.0%"], ["payment", "82", "82", "100.0%"],
        ["persistence", "323", "379", "85.2%"], ["persistence.memory", "67", "75", "89.3%"], ["All packages", "1384", "1523", "90.9%"],
    ])
    b.body(doc, "ConsoleUI and Main are excluded from the gate (risk R4). The build fails below 60%.")
    b.body(doc, "Failed tests and corrective action. Four test-first pairs were deliberately red before their fix (D8, D6, D7, D10): CI failed with the "
           "defect visible, then passed after the fix. Two earlier failures were ours: a test that used a seat row that did not exist (fixed in the next "
           "commit), and a newline typo in the trigger-aware statement splitter (fixed in commit 6c542e6). Defect dispositions are in section 6.")

    b.h1(doc, "3. Static analysis on the final build")
    b.add_table(doc, ["Tool", "Result", "Triage"], [
        ["Checkstyle", "0 violations", "Gate: errors block the merge"],
        ["PMD", "0 violations", "M2 exclusions still justified (CloseResource, NullAssignment, AvoidUsingVolatile)"],
        ["SpotBugs", "2 findings at the start of M3, 0 now (91 classes analysed)", "DM_DEFAULT_ENCODING fixed by SA-1 (commit 823c490, Abdul). UL_UNRELEASED_LOCK_EXCEPTION_PATH fixed by SA-2 (commit 36f80a2). Run in CI with spotbugs:spotbugs on the final tree"],
        ["JaCoCo", COVER + "; gate met", "Weakest package: booking.event 74.5%"],
    ])
    b.body(doc, "[[ABDUL: confirm with mvn spotbugs:check on your machine after the last merge, and tell Ahmed if the result differs.]]")

    b.h1(doc, "4. GQM measurement program (real data from this build)")
    b.body(doc, "Goal: assure that SeatWise never gives the same seat to two customers and never confirms a booking that was not paid, with a test "
           "suite and build that would catch a regression before the demo.")
    b.add_table(doc, ["#", "Question", "Metric", "Result on the final build", "Reading"], [
        ["Q1", "Are competing holds on one seat rejected?", "Winners per contested seat; hold conflicts recorded", "Demo: winners = 1, losers = 7; race test and conflict-path test pass; first-load race test passes", "One winner under contention matches the lock design. It does not prove no race can exist, which is why D6 and D7 were tracked and fixed test-first"],
        ["Q2", "Do failure paths have tests as first-class cases?", "Failure-oriented tests as a share of all tests (test names with decline, fail, outage, expir, illegal, invalid, reject, unavail, mismatch, rollback, cannot)", "34 of 54 = 63.0%", "Most of the suite targets bad payment, expiry, illegal transitions and invalid input. Name-based counting can over-include, so treat 63.0% as an upper bound"],
        ["Q3", "Is the code well covered, and where is it weakest?", "Line coverage by package against the 60% gate", "90.9% overall; lowest package booking.event at 74.5%; payment, notification and checkout 100%", "Well above the gate. The thinnest area is the async publisher path. High coverage does not prove every race is impossible"],
    ])
    b.body(doc, "Supporting data: tests grew from 31 at the M2 baseline to 54; inspection defects D1 to D10 logged (D1 to D8 and D10 closed, D9 deferred); "
           "GitHub Actions: 44 runs, 28 green, 16 red (the red runs are the deliberate test-first reds and build problems fixed during M2).")
    b.body(doc, "[[ABDUL: re-run python scripts/collect_metrics.py after the last merge and update Q2 and Q3 if the counts or percentages changed.]]")

    b.h1(doc, "5. Final risk register (M1 to M3)")
    b.add_table(doc, ["Id", "Risk", "P", "I", "Mitigation and evidence it worked", "Owner", "Status", "Residual"], [
        ["R1", "Double booking of one seat", "L", "H", "Per-event lock, atomic first load (D6), database trigger (D10). Race tests pass; demo winners=1", "Fatima", "Mitigated", "Low"],
        ["R2", "Pay and expire race on one booking", "L", "H", "Per-booking lock; payment precondition (D7); bbBva05 to bbBva08", "Fatima", "Mitigated", "Low: a sub-millisecond window remains (section 6, D7)"],
        ["R3", "History flattened by squash merges", "M", "M", "Merge commits only; red-then-green pairs visible in the log", "Fatima", "Mitigated", "Medium if someone squashes later"],
        ["R4", "Coverage gamed by exclusions", "L", "M", "Only ConsoleUI and Main excluded; 60% gate; 90.9% achieved", "Abdul", "Mitigated", "Low"],
        ["R5", "SQA documents drift from the code", "M", "H", "Numbers taken from CI artifacts of the final tree; claims re-checked against the repo", "Ahmed", "Mitigated", "Medium until submission: re-read after the last merge"],
        ["R6", "No independent inspector", "L", "H", "Inspector from another team (see section 1.6)", "Fatima", "[[FATIMA: confirm mitigated, with the inspector and date]]", "Low"],
        ["R7", "Open CAPAs reach the demo unfixed", "M", "H", "D6, D7, D8, D10 closed test-first; D9 justified", "Fatima", "Mitigated", "Low"],
        ["R8", "Late changes break the build before submission", "M", "H", "Every change through a PR with CI green; no direct pushes", "Ahmed", "Active", "Low"],
    ])
    b.body(doc, "History: R1 to R6 raised at M1; updated at M2 with inspection and test evidence; R7 added at M2 close; R8 added at M3. "
           "[[FATIMA: confirm the owner of each risk with the team.]]")

    b.h1(doc, "6. Final audit and CAPA closure")
    b.add_table(doc, ["Id", "Finding", "Severity", "Owner", "Status at M3", "Evidence"], [
        ["D1", "Money static init order", "Major", "Fatima", "Closed", "moneyRoundsAndRejectsGarbage"],
        ["D2", "SimpleEventPublisher compile and thread-safety", "Major", "Fatima", "Closed", "CopyOnWriteArrayList"],
        ["D3", "Hold then persist failure left seats held", "Major", "Fatima", "Closed", "BookingService.hold releases inventory"],
        ["D4", "Confirm then persist failure left seats booked", "Major", "Fatima", "Closed", "undoConfirm"],
        ["D5", "Booking and seat rows committed separately", "Minor", "Fatima", "Closed", "Single transaction in the JDBC repository"],
        ["D6", "First-load race on a new event's inventory", "Major", "Ahmed (CAPA-1)", "Closed", "Red 7ea4d36, green f7d8a46; SeatInventoryLoadTest"],
        ["D7", "Charge succeeds, confirm fails after the hold expired", "Major", "Ahmed (CAPA-2)", "Closed for the reported case; sub-millisecond residual window accepted (a refund step is out of scope)", "Red 129d6c1, green ba24902; bbBva08"],
        ["D8", "Untyped IllegalStateException in SeatInventory.transition", "Minor", "Ahmed (CAPA-3)", "Closed", "Red 2b95152, green 4d888ca"],
        ["D9", "bookingLocks map grows without bound", "Minor", "CAPA-4", "Deferred, justified: one small lock per booking is negligible at this scale", "None needed"],
        ["D10", "No database guard against two active bookings on one seat", "Major", "Ahmed (CAPA-E)", "Closed", "Red c855611, green d953739; BookingSeatGuardTest"],
        ["SA-1", "SpotBugs DM_DEFAULT_ENCODING in ConsoleUI", "Low", "Abdul", "Closed", "Commit 823c490"],
        ["SA-2", "SpotBugs UL_UNRELEASED_LOCK_EXCEPTION_PATH in Database", "Low", "Ahmed", "Closed", "Commit 36f80a2; SpotBugs 0 bugs"],
    ])
    b.body(doc, "Summary: of 10 inspection defects and 2 static-analysis findings, 11 are closed and 1 (D9) is deferred with a justification. "
           "External inspection findings were folded into D10. [[FATIMA: confirm that the CAPA owners and the D7 wording match what the team agreed.]]")

    b.h1(doc, "7. Final RTM")
    b.add_table(doc, ["Id", "Final behaviour", "Verification on this build", "Status"], [
        ["SW-FR-01", "Single winner for one seat", "Race test, SeatInventoryTest hold paths, SeatInventoryLoadTest, BookingSeatGuardTest, bbEp01 to bbEp03, bbBva01 to bbBva04, demo", "Verified"],
        ["SW-FR-02", "Expiry releases seats", "Clock test, bbBva05 to bbBva08, wbPath1 to wbPath3, scheduler test, demo EXPIRED", "Verified"],
        ["SW-FR-03", "Failed payment rolls back; no charge for an expired hold", "Decline and outage tests, bbEp04, bbBva08, PaymentServiceTest, demo PAYMENT FAILED", "Verified"],
        ["SW-FR-04", "Restart keeps CONFIRMED", "sqliteRoundTripSurvivesRestart", "Verified"],
        ["SW-FR-05", "Prices use scale 2", "moneyRoundsAndRejectsGarbage, eventBuilderValidatesAndSeatMapIsPriced, EventServiceTest", "Verified"],
        ["SW-FR-06", "Illegal transitions fail with a typed error", "bookingStateMachineRejectsIllegalMoves, SeatInventoryTest", "Verified"],
        ["SW-QR-01", "Failed DB write leaves no orphan hold", "Compensation in BookingService.hold; defects D3, D4", "Verified by inspection and code review"],
        ["SW-QR-02", "Notifications off the booking thread", "AsyncEventPublisher, NotificationServiceTest", "Verified"],
        ["SW-QR-03", "Console shows error code and reason", "consoleListsEventsAndExits; error-code printing in ConsoleUI", "Partly verified"],
        ["SW-QR-04", "Email validated, no card data stored", "Guard.email, customerAndGuardRejectBadInput; Payment stores only the gateway reference", "Verified"],
        ["SW-QR-05", "At least 60% coverage", "JaCoCo gate; " + COVER, "Verified"],
        ["SW-QR-06", "JDK 17 and 21 in CI", "GitHub Actions matrix", "Verified"],
    ])

    b.h1(doc, "8. What to upload (SE431)")
    for line in ["This final SQA Word/PDF", "AI Usage Log (M3)", "Repository link: https://github.com/fatimazsultan/SeatWise",
                 "Be ready to open the Surefire summary, JaCoCo HTML, Checkstyle result and the Actions tab",
                 "[[FATIMA: final read-through, replace the yellow items, remove the draft note, export to PDF if Teams asks, upload.]]"]:
        b.bullet(doc, line)
    b.body(doc, "Prepared by Chaudhry Ahmed Ali Khan, Fatima Sultan, and Abdul Hakeem. Team Lead: Fatima Sultan.")
    highlight(doc)
    out = OUT / "SE431_M3_Final_SQA.docx"
    doc.save(out)
    print("wrote", out)


# --------------------------------------------------------------------------------------------- AI log
def build_ai_log():
    doc = b.setup_doc(["AI Usage Log", "SeatWise - Joint SE423 / SE431 Project", "Milestone 3 (covers M1 to M3)"])
    b.body(doc, "AI tools are allowed. Marks still depend on understanding and defence. Significant uses are listed below. "
           "Each member must explain owned modules and quality tasks.")
    draft_note(doc, "ABDUL AND FATIMA")
    b.h1(doc, "Team")
    b.add_table(doc, ["Role", "Name", "Reg. No.", "Email"], b.TEAM)
    b.h1(doc, "Log entries")
    b.add_table(doc, ["Date", "Tool", "Purpose", "AI material adopted", "Team modifications / own work", "Verification"], [
        ["2026-10-06", "Cursor", "Scaffold SeatWise", "First Java modules, patterns, tests, CI draft", "Chose scope from guidelines; assigned owners; practised explanations", "mvn verify; --demo"],
        ["2026-10-09", "Cursor", "M1 docs", "Draft SE423 proposal + SE431 quality plan", "Rewrote in team voice; Fatima set as lead", "M1 rubric checklist"],
        ["2026-11-10", "Cursor", "M2 drafts", "Construction + inspection/test/SCM drafts", "Corrected ownership; linked real test names", "Build + demo; RTM cross-check"],
        ["2026-11-18", "Cursor", "Abdul payment/notification branch", "Implement and open PR #1 for payments + notifications", "Abdul owns and explains those modules", "PR merged; modules present on develop/main"],
        ["2026-11-19", "Claude Code", "Integrate branches (M2)", "Merged catalog, payments/notifications and foundation/booking into develop and main with merge commits; moved the m2-baseline tag", "Branches used as the owners pushed them; no code changed", "Merged tree compiled; CI green on develop and main"],
        ["2026-11-19", "Claude Code", "Module tests (M2)", "EventServiceTest, PaymentServiceTest, NotificationServiceTest (16 tests); PRs #5 and #6", "One test fixed after the first CI failure (missing seat row)", "CI green on JDK 17 and 21 (31 tests). Tests written after the code"],
        ["2026-12-06", "Cursor", "M3 document package", "Draft final SE423/SE431 Word reports + AI log", "Numbers replaced from real CI builds", "Rebuilt from the final tree"],
        ["2026-12-07", "Claude Code", "M3 defects and evidence", "Typed seat-transition errors (D8), first-load fix (D6), payment precondition (D7), database seat guard (D10), lock release (SA-2); SeatInventoryTest, SeatInventoryLoadTest, BookingSeatGuardTest, TestDesignExecutionTest; drafts of the final reports", "Each fix was test-first (red CI run, then green); owners review and explain the code; numbers come from CI artifacts", "CI red then green on PRs #8 and #12 (54 tests); SpotBugs 0; Checkstyle 0"],
        ["2026-12-07", "Cursor", "Abdul M3 measurement package", "SA-1 UTF-8 fix PR; SpotBugs/PMD run; GQM from scripts/collect_metrics.py; static-analysis note", "Abdul ran verify and the demo and checked the figures", "mvn clean verify; SpotBugs and PMD results"],
    ])
    b.body(doc, "Rule: if someone cannot explain claimed work, they can lose the individual portion of that mark.")
    b.body(doc, "[[ABDUL: check that your own rows are accurate (dates, tool, what you adopted and changed). Fix anything that is not true for you.]]")
    b.body(doc, "[[FATIMA: add a row for any AI help you used on the booking module or the documents, and check the rows that mention you.]]")
    highlight(doc)
    out = OUT / "AI_Usage_Log_M3.docx"
    doc.save(out)
    print("wrote", out)


if __name__ == "__main__":
    build_se423()
    build_se431()
    build_ai_log()
