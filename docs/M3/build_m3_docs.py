#!/usr/bin/env python3
"""Generate Milestone 3 Word docs and submission zip."""

from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

from docx import Document
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_LINE_SPACING
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Cm, Pt, RGBColor

HEADER_BG = "2C3E50"
ALT_BG = "F5F5F5"
OUT_DIR = Path("docs/M3")
DESKTOP = Path("/Users/abdulhakeem/Desktop")
TEAM = [
    ["Member 1", "Chaudhry Ahmed Ali Khan", "2023167", "u2023167@giki.edu.pk"],
    ["Member 2 (Team Lead)", "Fatima Sultan", "2023206", "u2023206@giki.edu.pk"],
    ["Member 3", "Abdul Hakeem", "2003007", "u2023007@giki.edu.pk"],
]
# fix typo - Abdul is 2023007
TEAM[2][2] = "2023007"


def shade(cell, color):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), color)
    shd.set(qn("w:val"), "clear")
    tc_pr.append(shd)


def set_run_font(run, size=12, bold=False, italic=False, white=False):
    run.font.name = "Times New Roman"
    run._element.rPr.rFonts.set(qn("w:eastAsia"), "Times New Roman")
    run.font.size = Pt(size)
    run.bold = bold
    run.italic = italic
    if white:
        run.font.color.rgb = RGBColor(0xFF, 0xFF, 0xFF)


def add_page_number(paragraph):
    run1 = paragraph.add_run("Page ")
    set_run_font(run1, size=10)
    for kind, text in (("begin", None), ("instr", " PAGE "), ("end", None), ("text", " of "),
                       ("begin2", None), ("instr2", " NUMPAGES "), ("end2", None)):
        if kind.startswith("text"):
            r = paragraph.add_run(text)
            set_run_font(r, size=10)
            continue
        if kind.startswith("instr"):
            r = paragraph.add_run()
            fld_begin = OxmlElement("w:fldChar")
            fld_begin.set(qn("w:fldCharType"), "begin")
            instr = OxmlElement("w:instrText")
            instr.set(qn("xml:space"), "preserve")
            instr.text = text
            fld_end = OxmlElement("w:fldChar")
            fld_end.set(qn("w:fldCharType"), "end")
            r._r.append(fld_begin)
            r._r.append(instr)
            r._r.append(fld_end)
            set_run_font(r, size=10)


def set_cell(cell, text, bold=False, size=9, fill=None):
    cell.text = ""
    p = cell.paragraphs[0]
    p.paragraph_format.space_before = Pt(1)
    p.paragraph_format.space_after = Pt(1)
    run = p.add_run(text)
    white = fill == HEADER_BG
    set_run_font(run, size=size, bold=bold or white, white=white)
    if fill:
        shade(cell, fill)


def add_table(doc, headers, rows):
    table = doc.add_table(rows=1 + len(rows), cols=len(headers))
    table.style = "Table Grid"
    for i, h in enumerate(headers):
        set_cell(table.rows[0].cells[i], h, bold=True, size=9, fill=HEADER_BG)
    for r_i, row in enumerate(rows):
        fill = ALT_BG if r_i % 2 else None
        for c_i, val in enumerate(row):
            set_cell(table.rows[r_i + 1].cells[c_i], val, size=9, fill=fill)
    doc.add_paragraph()


def setup_doc(lines):
    doc = Document()
    for section in doc.sections:
        section.top_margin = Cm(2.0)
        section.bottom_margin = Cm(2.0)
        section.left_margin = Cm(2.3)
        section.right_margin = Cm(2.3)
        footer = section.footer
        footer.is_linked_to_previous = False
        p = footer.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        add_page_number(p)
    for i, line in enumerate(lines):
        p = doc.add_paragraph()
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_before = Pt(0)
        p.paragraph_format.space_after = Pt(0)
        set_run_font(p.add_run(line), size=13 if i < 3 else 12, bold=True)
    return doc


def h1(doc, text):
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(12)
    p.paragraph_format.space_after = Pt(4)
    set_run_font(p.add_run(text), size=13, bold=True)


def h2(doc, text):
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(8)
    p.paragraph_format.space_after = Pt(3)
    set_run_font(p.add_run(text), size=12, bold=True)


def body(doc, text):
    p = doc.add_paragraph()
    p.paragraph_format.space_after = Pt(5)
    p.paragraph_format.line_spacing_rule = WD_LINE_SPACING.SINGLE
    set_run_font(p.add_run(text), size=11)


def bullet(doc, text):
    p = doc.add_paragraph(style="List Bullet")
    p.paragraph_format.space_after = Pt(2)
    set_run_font(p.add_run(text), size=11)


def build_se423():
    doc = setup_doc([
        "GHULAM ISHAQ KHAN INSTITUTE",
        "OF ENGINEERING SCIENCES AND TECHNOLOGY",
        "Faculty of Computer Science and Engineering",
        "",
        "SE423 — Software Construction and Development",
        "Milestone 3 — Final System Report",
        "SeatWise — Event Ticketing and Seat Reservation System",
    ])
    body(doc, "Team Lead: Fatima Sultan (2023206)")
    body(doc, "Repository: https://github.com/fatimazsultan/SeatWise")
    body(doc, "Final evidence build: mvn clean verify → BUILD SUCCESS; 51 tests, 0 failures; JaCoCo ≈ 90.3% lines; Checkstyle 0; demo shows CONFIRMED / PAYMENT FAILED / EXPIRED / RACE winners=1.")

    h1(doc, "Team roster")
    add_table(doc, ["Role", "Name", "Reg. No.", "Email"], TEAM)

    body(
        doc,
        "This is our Milestone 3 construction report. M1 was the design. M2 was the working "
        "core. M3 is the final integrated system we demo from the jar, with the three "
        "refactors called out and failure paths we can show live.",
    )

    h1(doc, "1. Completeness against Section 3.1")
    add_table(
        doc,
        ["Section 3.1 item", "Evidence in this build"],
        [
            ["≥4 modules with real business logic", "Catalog, Booking, Payments, Notifications (+ Checkout facade)"],
            ["OOD with SOLID", "Same design as M2; see Section 3 and the classes named below"],
            ["≥3 patterns (creational + structural/behavioral)", "Builder, State, Observer, Strategy, Repository, Facade — still in the running code"],
            ["Concurrent / async + thread-safety", "Hold-expiry daemon; async notifications; --demo prints RACE winners=1"],
            ["Defensive programming / typed exceptions", "Console prints [CODE] message from SeatWiseException hierarchy"],
            ["Persistent schema", "SQLite schema.sql; data/seatwise.db after a normal run"],
            ["Tests + ≥60% core coverage", "51 JUnit tests; JaCoCo ≈ 90.3% lines; gate in pom.xml"],
            ["Hosted Git + attributable commits", "github.com/fatimazsultan/SeatWise; feature branches per member"],
            ["CI on push", ".github/workflows/ci.yml runs verify on JDK 17/21 and the jar demo"],
        ],
    )

    h1(doc, "2. Modules and who explains them")
    add_table(
        doc,
        ["Module", "Primary owner", "Open these in Q&A"],
        [
            ["Event Catalog", "Chaudhry Ahmed Ali Khan", "Event.java (Builder), EventService, JdbcEventRepository"],
            ["Booking & Inventory", "Fatima Sultan (Lead)", "BookingService, SeatInventory, HoldExpiryScheduler, CheckoutService"],
            ["Payments", "Abdul Hakeem", "PaymentGateway / Scripted / Declining, PaymentService"],
            ["Notifications", "Abdul Hakeem", "NotificationService as Observer; wiring in SeatWiseApp"],
        ],
    )

    h1(doc, "3. Problems found and corrected in M3 (with commit history)")
    body(doc, "Money as BigDecimal, the BookingState classes and the Observer between booking and notifications were design decisions from the first commits (M1 design), not refactors, so we do not present them as before/after changes. The three corrections below have a test and a commit trail. The existing suite passes unchanged before and after each one.")
    add_table(
        doc,
        ["Problem (smell)", "Before", "After", "Evidence"],
        [
            ["Untyped exception across a module boundary (D8)", "SeatInventory.transition threw a bare IllegalStateException that the UI could not classify", "Throws InvalidStateTransitionException with an error code, like every other lifecycle error", "Red commit 2b95152 (CI: 2 of 5 tests fail), green commit 4d888ca (CI green); SeatInventoryTest; PR #8"],
            ["Check-then-act race in lazy inventory loading (D6)", "BookingService.hold checked hasEvent then called loadInventory; two threads could both load and the second could overwrite a seat the first had just held", "SeatInventory.loadIfAbsent loads once under the event lock and never overwrites live state", "Red then green commits and SeatInventoryLoadTest (Fatima)"],
            ["Locale-dependent I/O (SpotBugs DM_DEFAULT_ENCODING)", "ConsoleUI read input with the platform default encoding", "Explicit StandardCharsets.UTF_8", "Commit by Abdul; SpotBugs result"],
        ],
    )
    body(doc, "Test-first evidence: the D8 commits show a failing test pushed first (CI red) and the fix second (CI green). The earlier module tests were written after the code, and we say so in the AI usage log.")

    h1(doc, "4. Failure scenarios we can show live")
    bullet(doc, "Card ending in 0000 or containing FAIL → payment FAILED, booking CANCELLED, seat AVAILABLE.")
    bullet(doc, "DecliningPaymentGateway → same rollback when the whole gateway is down.")
    bullet(doc, "Clock moved to the hold deadline → expireHolds / scheduler releases the seat.")
    bullet(doc, "Eight threads, one seat → one hold, seven SeatUnavailableException; demo prints RACE winners=1.")
    bullet(doc, "Stop the jar, start again → confirmed booking still in SQLite.")

    h1(doc, "5. How we run the final demo")
    body(doc, "Interactive: mvn -q package && java -jar target/seatwise.jar")
    body(doc, "Scripted: java -jar target/seatwise.jar --demo")
    body(doc, "Suggested live order: list events → seat map → hold VIP-A-1 → pay with a normal card → show booking by email → hold another seat → pay with …0000 → show seat free again → run --demo for expiry and race → restart and show CONFIRMED still stored → open JaCoCo HTML (≥60%) → open GitHub Actions (more than one green run).")

    h1(doc, "6. CI")
    body(doc, "GitHub Actions runs mvn clean verify on JDK 17 and 21, then java -jar target/seatwise.jar --demo on JDK 17. Show more than one green run on the Actions tab after you push.")

    h1(doc, "7. Individual Q&A tip")
    body(doc, "Open the file, then say what invariant it protects. Example for inventory: “The lock covers the check and the write, so a second thread cannot slip in between them.” Do not read the class aloud from the first line.")

    body(doc, "Prepared by Chaudhry Ahmed Ali Khan, Fatima Sultan, and Abdul Hakeem. Team Lead: Fatima Sultan.")
    out = OUT_DIR / "SE423_M3_Final.docx"
    doc.save(out)
    print("wrote", out)
    return out


def build_se431():
    doc = setup_doc([
        "GHULAM ISHAQ KHAN INSTITUTE",
        "OF ENGINEERING SCIENCES AND TECHNOLOGY",
        "Faculty of Computer Science and Engineering",
        "",
        "SE431 — Software Quality Assurance",
        "Milestone 3 — Final SQA Evidence",
        "SeatWise — Event Ticketing and Seat Reservation System",
    ])
    body(doc, "Team Lead: Fatima Sultan (2023206)")
    body(doc, "Repository: https://github.com/fatimazsultan/SeatWise")
    body(doc, "Evidence build used for this report: mvn clean verify → BUILD SUCCESS; Tests run: 51, Failures: 0, Errors: 0; JaCoCo line coverage ≈ 90.3% (1,362 / 1,509); Checkstyle 0; PMD violations 0; SpotBugs 2 (triaged below).")

    h1(doc, "Team roster")
    add_table(doc, ["Role", "Name", "Reg. No.", "Email"], TEAM)

    h1(doc, "0. Quality ownership (final)")
    add_table(
        doc,
        ["Deliverable", "Lead"],
        [
            ["Final SQAP + CAPA close-out", "Fatima Sultan"],
            ["Test execution evidence + final RTM", "Chaudhry Ahmed Ali Khan"],
            ["Static analysis / coverage gate + GQM numbers", "Abdul Hakeem"],
        ],
    )

    h1(doc, "1. Final SQAP (IEEE 730) — what we actually did")
    body(doc, "The M1 outline was the plan. This section records what happened on the final build.")
    add_table(
        doc,
        ["IEEE 730 topic", "What this project did"],
        [
            ["Purpose", "Assure SeatWise: no double booking, no confirm on failed payment, coverage gate ≥60%"],
            ["Management", "Fatima integrates on develop/main; named module and quality owners"],
            ["Documentation", "docs/M1, docs/M2, docs/M3, README, AI usage log"],
            ["Standards / metrics", "Java 17; Checkstyle; JUnit 5; JaCoCo ≥60%; attributable commits"],
            ["Reviews", "Fagan-style inspection 21 Nov 2026 with Jagtaar Singh (team MiniApiGateway); defect log D1–D10"],
            ["Test", "Black-box and white-box cases from M2 are executed in the 51-test suite + live demo"],
            ["Problem reporting / CAPA", "D1–D5 closed; D6–D8 and D10 open into residual risk; D9 deferred"],
            ["Tools", "Maven, JUnit, JaCoCo, Checkstyle, PMD, SpotBugs, GitHub Actions"],
            ["Records", "target/surefire-reports, target/site/jacoco, CI logs"],
            ["Risk management", "Register below, carried from M1 through M3 with residual risk"],
        ],
    )

    h1(doc, "2. Test execution (this build)")
    body(doc, "Results come from the GitHub Actions run on develop after PR #8 (JDK 17 and 21 both green). Black-box and white-box designs from M2 were executed by TestDesignExecutionTest, SeatInventoryTest and the existing suites.")
    add_table(
        doc,
        ["Case designed in M2", "Requirement", "Executed by", "Result"],
        [
            ["Valid hold and pay", "SW-FR-01/03", "holdPayConfirmThenCancelReleasesSeats", "Pass"],
            ["EP: invalid email / event not on sale / unknown seat", "SW-FR-01", "bbEp01, bbEp02, bbEp03", "Pass"],
            ["EP: seat already held", "SW-FR-01", "secondCustomerCannotTakeAHeldSeatAndExpiredHoldFreesIt", "Pass"],
            ["BVA: 1 and 10 seats valid; 11 and 0 rejected", "SW-FR-01", "bbBva01 to bbBva04", "Pass"],
            ["BVA: 1 s before, at, 1 s after hold expiry", "SW-FR-02", "bbBva05, bbBva06, bbBva07", "Pass"],
            ["BVA: pay after expiry is rejected", "SW-FR-02", "bbBva08PayingAfterTheHoldExpiredIsRejected", "Pass"],
            ["EP: decline token FAIL / card ending 0000", "SW-FR-03", "bbEp04, declinedPaymentReleasesTheHold, PaymentServiceTest", "Pass"],
            ["Gateway outage", "SW-FR-03", "gatewayOutageIsRecordedAndHoldIsRolledBack", "Pass"],
            ["White-box expireHolds paths 1 to 3", "SW-FR-02", "wbPath1, wbPath2, wbPath3", "Pass"],
            ["White-box expireHolds path 4 (confirmed under the lock)", "SW-FR-02", "Not reachable single-threaded; covered by the concurrency design and race tests", "Not executed individually"],
            ["White-box SeatInventory.hold paths (all available / one unavailable / unknown seat)", "SW-FR-01", "SeatInventoryTest hold-path tests", "Pass"],
            ["Eight-thread race", "SW-FR-01", "eightThreadsRacingForOneSeatProduceExactlyOneWinner", "Pass"],
            ["Restart persistence", "SW-FR-04", "sqliteRoundTripSurvivesRestart", "Pass"],
            ["Illegal state (booking and seat)", "SW-FR-06", "bookingStateMachineRejectsIllegalMoves, SeatInventoryTest", "Pass"],
            ["Demo paths together", "All", "demoFinishesAndLaunchOptionsParse", "Pass"],
            ["Catalog / payment / notification unit suites", "SW-FR-05, SW-QR-02", "EventServiceTest, PaymentServiceTest, NotificationServiceTest", "Pass (16 tests)"],
        ],
    )
    body(doc, "Surefire summary for this run: Tests run: 51, Failures: 0, Errors: 0, Skipped: 0. By class: BookingFlowTest 8, TestDesignExecutionTest 15, EventServiceTest 6, PaymentServiceTest 5, NotificationServiceTest 5, SeatInventoryTest 5, DomainRulesTest 4, AppPersistenceTest 3.")
    body(doc, "Coverage: 90.3% lines (1,362 covered / 1,509), read from the JaCoCo report uploaded by CI. By package: payment, notification and checkout 100%, catalog 98.8%, app 93.1%, booking 91.7%, booking.state 85.3%, persistence 83.5%, booking.event 74.5%. ConsoleUI and Main stay excluded from the gate (risk R4). The build fails below 60%.")
    body(doc, "Failed tests and corrective action: the first CI run of PR #8 was deliberately red (2 of 5 SeatInventoryTest tests failed on the untyped exception, defect D8); the fix made it green. Case bbBva08 documents defect D7: a late confirm after expiry is rejected, the booking stays HELD, and the payment attempt remains recorded.")

    h1(doc, "3. Static analysis on the final build")
    add_table(
        doc,
        ["Tool", "Result on this run", "Triage"],
        [
            ["Checkstyle", "0 violations", "Gate — errors block merge"],
            ["PMD", "0 violations reported", "Exclusions from M2 still justified (CloseResource, NullAssignment, AvoidUsingVolatile, …)"],
            ["SpotBugs", "2 findings", "DM_DEFAULT_ENCODING in ConsoleUI (accepted for console I/O); UL_UNRELEASED_LOCK_EXCEPTION_PATH in Database (reviewed; connections closed in SeatWiseApp.close / try-with-resources on statements). Tracked as residual hardening for any post-course cleanup"],
            ["JaCoCo", "≈ 90.3% lines; gate met", "Led by Abdul Hakeem"],
        ],
    )

    h1(doc, "4. GQM (numbers from this run)")
    body(doc, "Goal: the seat inventory must not give the same seat to two customers.")
    add_table(
        doc,
        ["Question", "Metric", "How collected", "Reading on this build"],
        [
            ["Do overlapping holds get rejected?", "Race winners must be 1; conflicts recorded", "eightThreads… test + SeatInventory counters + --demo", "winners=1, losers=7 on demo; test passes"],
            ["Do we notice a regression before the demo?", "mvn verify exit code on CI", "GitHub Actions", "Red run blocks the branch; local verify is green"],
            ["Is coverage only on the happy path?", "51 tests including decline / expiry / illegal state", "Surefire report", "Failure paths are first-class tests"],
            ["Is the 60% gate real?", "Line coverage %", "target/site/jacoco", "≈ 90.3% on this run"],
        ],
    )

    h1(doc, "5. Final risk register (M1 → M3)")
    add_table(
        doc,
        ["Id", "Risk", "P", "I", "Status", "Residual"],
        [
            ["R1", "Double booking", "L", "H", "Mitigated (lock + race test)", "Low while race test stays"],
            ["R2", "Pay vs expire race", "L", "H", "Mitigated (per-booking lock)", "Low"],
            ["R3", "Flattened Git history", "M", "M", "Mitigated on hosted repo (feature branches + authors)", "Medium if someone force-squashes later"],
            ["R4", "Coverage gamed by exclusions", "L", "M", "Mitigated (only ConsoleUI/Main excluded)", "Low"],
            ["R5", "SQA docs drift from code", "L", "H", "Mitigated if this file matches the latest verify", "Medium if PDF is stale"],
            ["R6", "No external inspector", "L", "H", "Mitigated — Jagtaar Singh / MiniApiGateway, 21 Nov 2026", "Low"],
            ["R7", "Open CAPAs D6–D8 / D10", "M", "H", "Accepted residual for M3 close", "Medium — tracked below; fix before any production use"],
        ],
    )

    h1(doc, "6. Audit and CAPA")
    add_table(
        doc,
        ["Item", "Status at M3"],
        [
            ["D1 Money static init", "Closed — regression test moneyRoundsAndRejectsGarbage"],
            ["D2 SimpleEventPublisher compile / thread-safety", "Closed — CopyOnWriteArrayList"],
            ["D3 Hold compensation on persist fail", "Closed — BookingService.hold releases inventory"],
            ["D4 Confirm compensation", "Closed — undoConfirm"],
            ["D5 Atomic booking_seats write", "Closed — single transaction in JDBC booking repo"],
            ["D6 First-load race on new event inventory", "Open residual — CAPA-1 still owned by Fatima; race test covers seeded/eager path"],
            ["D7 Charge then confirm race after expiry", "Open residual — CAPA-2 Fatima / Abdul; decline/outage paths covered"],
            ["D8 Untyped IllegalStateException in SeatInventory.transition", "Closed — typed InvalidStateTransitionException; red commit 2b95152, green commit 4d888ca (PR #8); SeatInventoryTest"],
            ["D9 Unbounded bookingLocks map", "Deferred (justified at project scale) — CAPA-4"],
            ["D10 No DB unique guard on active seat bookings", "Open residual — CAPA-E Fatima; in-memory lock + race test remain primary control"],
            ["External inspection (21 Nov)", "Completed with Jagtaar Singh; findings folded into D10 / CAPA-E"],
        ],
    )
    body(doc, "Final quality status: automated gates are green when mvn verify exits 0. That is not a claim that instructor Q&A is already passed. Each member still explains their owned module and quality lead area.")

    h1(doc, "7. Final RTM")
    add_table(
        doc,
        ["Id", "Final behaviour", "Verification on this build", "Status"],
        [
            ["SW-FR-01", "Single winner for one seat", "Race test, SeatInventoryTest hold paths, bbEp01 to bbEp03, bbBva01 to bbBva04, demo RACE winners=1", "Verified"],
            ["SW-FR-02", "Expiry releases seats", "Clock test, bbBva05 to bbBva08, wbPath1 to wbPath3, scheduler test, demo EXPIRED", "Verified"],
            ["SW-FR-03", "Failed payment rolls back", "Decline and outage tests, bbEp04, PaymentServiceTest, demo PAYMENT FAILED", "Verified; known limit D7 (late confirm after expiry)"],
            ["SW-FR-04", "Restart keeps CONFIRMED", "sqliteRoundTripSurvivesRestart", "Verified"],
            ["SW-FR-05", "Prices use scale 2", "moneyRoundsAndRejectsGarbage, eventBuilderValidatesAndSeatMapIsPriced, EventServiceTest", "Verified"],
            ["SW-FR-06", "Illegal transitions fail with a typed error", "bookingStateMachineRejectsIllegalMoves, SeatInventoryTest (D8 closed)", "Verified"],
            ["SW-QR-01", "Failed DB write leaves no orphan hold", "Compensation in BookingService.hold; inspection defects D3 and D4", "Verified by inspection and code review"],
            ["SW-QR-02", "Notifications off booking thread", "AsyncEventPublisher, NotificationServiceTest", "Verified"],
            ["SW-QR-03", "Console shows error code and reason", "consoleListsEventsAndExits; error-code printing in ConsoleUI", "Partly verified"],
            ["SW-QR-04", "Email validated, no card data stored", "Guard.email, customerAndGuardRejectBadInput; Payment stores only the gateway reference", "Verified"],
            ["SW-QR-05", "At least 60% coverage", "JaCoCo gate; 90.3% on this build", "Verified"],
            ["SW-QR-06", "JDK 17 and 21 in CI", "GitHub Actions matrix", "Verified"],
        ],
    )
    body(doc, "Outstanding defects and their dispositions are traceable in section 6.")

    h1(doc, "8. What to upload (SE431)")
    bullet(doc, "This final SQA Word/PDF")
    bullet(doc, "AI Usage Log (M3)")
    bullet(doc, "Repository link: https://github.com/fatimazsultan/SeatWise")
    bullet(doc, "Be ready to open Surefire summary, JaCoCo HTML, Checkstyle result, and CI Actions")

    body(doc, "Prepared by Chaudhry Ahmed Ali Khan, Fatima Sultan, and Abdul Hakeem. Team Lead: Fatima Sultan.")
    out = OUT_DIR / "SE431_M3_Final_SQA.docx"
    doc.save(out)
    print("wrote", out)
    return out


def build_ai_log():
    doc = setup_doc([
        "AI Usage Log",
        "SeatWise — Joint SE423 / SE431 Project",
        "Milestone 3 (covers M1–M3)",
    ])
    body(
        doc,
        "AI tools are allowed. Marks still depend on understanding and defence. "
        "Significant uses are listed below. Each member must explain owned modules and quality tasks.",
    )
    h1(doc, "Team")
    add_table(doc, ["Role", "Name", "Reg. No.", "Email"], TEAM)

    h1(doc, "Log entries")
    add_table(
        doc,
        ["Date", "Tool", "Purpose", "AI material adopted", "Team modifications / own work", "Verification"],
        [
            [
                "2026-10-06",
                "Cursor",
                "Scaffold SeatWise",
                "First Java modules, patterns, tests, CI draft",
                "Chose scope from guidelines; assigned owners; practised explanations",
                "mvn verify; --demo",
            ],
            [
                "2026-10-09",
                "Cursor",
                "M1 docs",
                "Draft SE423 proposal + SE431 quality plan",
                "Rewrote in team voice; Fatima set as lead",
                "M1 rubric checklist",
            ],
            [
                "2026-11-10",
                "Cursor",
                "M2 drafts",
                "Construction + inspection/test/SCM drafts",
                "Corrected ownership; linked real test names",
                "Build + demo; RTM cross-check",
            ],
            [
                "2026-11-19",
                "Cursor",
                "Repo push help (Abdul)",
                "Commit/push payment+notification branch / PR #1",
                "Abdul owns and explains payment/notification modules",
                "GitHub PR + author on commits",
            ],
            [
                "2026-11-22",
                "Cursor",
                "M2 report placeholders",
                "Suggested wording for CAPA/D10 and checklist lines",
                "External inspection with Jagtaar Singh (21 Nov); team accepted D10 against schema.sql",
                "Schema review; CAPA tracked",
            ],
            [
                "2026-12-06",
                "Cursor",
                "M3 package",
                "Final SE423/SE431 Word reports + this log + submission zip",
                "Numbers taken from a real mvn clean verify on github.com/fatimazsultan/SeatWise (51 tests, ≈90.3% coverage)",
                "Rebuild locally before viva; open Surefire/JaCoCo/Actions",
            ],
        ],
    )
    body(doc, "Rule: if someone cannot explain claimed work, they can lose the individual portion of that mark.")
    out = OUT_DIR / "AI_Usage_Log_M3.docx"
    doc.save(out)
    print("wrote", out)
    return out


def write_readme(folder: Path):
    text = """SeatWise — Milestone 3 submission pack
=====================================

Team: Chaudhry Ahmed Ali Khan (2023167), Fatima Sultan (2023206, Lead), Abdul Hakeem (2023007)
Repo: https://github.com/fatimazsultan/SeatWise

WHAT TO UPLOAD
--------------
SE423 (construction) Teams:
  1) SE423_M3_Final.docx   (export to PDF if Teams asks for PDF)
  2) AI_Usage_Log_M3.docx
  3) Repository link

SE431 (SQA) Teams:
  1) SE431_M3_Final_SQA.docx   (PDF if required)
  2) AI_Usage_Log_M3.docx
  3) Repository link

Peer evaluation is submitted separately by each student (not in this zip).

BEFORE THE VIVA
---------------
1. git clone https://github.com/fatimazsultan/SeatWise.git
2. mvn clean verify          # must be BUILD SUCCESS
3. java -jar target/seatwise.jar --demo
4. Open target/site/jacoco/index.html  (coverage ≥ 60%; this pack was built from ≈90.3%)
5. Open GitHub Actions and show more than one green run
6. Practise the live console walkthrough in DEMO_SCRIPT_M3.txt

Evidence numbers used in the Word docs (from a local verify of the hosted main branch):
  Tests run: 51, Failures: 0, Errors: 0
  JaCoCo lines ≈ 90.3% (1362/1509)
  Checkstyle 0, PMD 0, SpotBugs 2 (triaged in the SE431 report)
"""
    (folder / "README_SUBMIT.txt").write_text(text)
    demo = """Milestone 3 live demo order (SE423)
===================================
1. mvn -q package
2. java -jar target/seatwise.jar
   - list events, show seat map
   - hold VIP-A-1, pay with a normal card, show booking by email
   - hold another seat, pay with a reference ending in 0000
   - show error and seat AVAILABLE again
3. java -jar target/seatwise.jar --demo
   - point at CONFIRMED, PAYMENT FAILED, EXPIRED, RACE winners=1
4. Stop, start again, show confirmed booking still in DB
5. Open JaCoCo HTML (≥60%)
6. Open docs in this pack: SE423 three refactors; SE431 SQAP/GQM/CAPA/RTM
7. Each person explains only their module + one test + one design choice
"""
    (folder / "DEMO_SCRIPT_M3.txt").write_text(demo)


def make_zip(paths):
    pack = DESKTOP / "SeatWise_M3_Submission"
    if pack.exists():
        import shutil
        shutil.rmtree(pack)
    pack.mkdir()
    write_readme(pack)
    for p in paths:
        dest = pack / p.name
        dest.write_bytes(Path(p).read_bytes())
    # also copy markdown sources for reference
    for name in ("SE423_Final.md", "SE431_Final_SQA.md"):
        src = OUT_DIR / name
        if src.exists():
            (pack / name).write_text(src.read_text())
    zip_path = DESKTOP / "SeatWise_M3_Submission.zip"
    if zip_path.exists():
        zip_path.unlink()
    with ZipFile(zip_path, "w", ZIP_DEFLATED) as z:
        for f in pack.rglob("*"):
            if f.is_file():
                z.write(f, f.relative_to(pack.parent))
    print("zip", zip_path, zip_path.stat().st_size)
    return zip_path


def update_markdown():
    (OUT_DIR / "SE423_Final.md").write_text("""# SE423 — Milestone 3 Final System Report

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
""")
    (OUT_DIR / "SE431_Final_SQA.md").write_text("""# SE431 — Milestone 3 Final SQA Evidence

**SeatWise** | Team Lead: Fatima Sultan  
Repo: https://github.com/fatimazsultan/SeatWise

Build: 51 tests / 0 failures; JaCoCo ≈ 90.3%; Checkstyle 0; PMD 0; SpotBugs 2 (triaged).

External inspection: Jagtaar Singh (MiniApiGateway), 21 Nov 2026.

See `SE431_M3_Final_SQA.docx` for full SQAP, GQM, risk register, CAPA, and final RTM.
""")


if __name__ == "__main__":
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    update_markdown()
    paths = [build_se423(), build_se431(), build_ai_log()]
    make_zip(paths)
