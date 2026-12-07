# AI Usage Log — SeatWise Joint Project

Required with every milestone. Assessment is based on whether the team understands, verifies, and can defend the work.

| Date | Tool (name / model) | Purpose | Prompt / activity summary | AI material adopted | Modifications by team | Verification performed |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-10-06 | Cursor | Scaffold SeatWise Java system against joint guidelines | Implement full Java ticketing system meeting SE423/SE431 minimums | Module structure, patterns, tests, CI, draft docs | Assigned real owners; practised demo explanations | `mvn clean verify`; `java -jar target/seatwise.jar --demo` |
| 2026-10-09 | Cursor | Milestone 1 SE423 + SE431 artifacts | Align documents to M1 rubric; separate course Word files | Refined SE423 proposal, SE431 quality plan | Rewrote wording; Fatima Sultan as Team Lead | Rubric checklist; peer review before Teams upload |
| 2026-11-10 | Cursor | Milestone 2 construction + SQA package | Produce M2 SE423 construction report and SE431 inspection/test/SCM docs | M2 evidence tables tied to real tests and demo | Real roster filled; external inspector arranged with paired team | Build + demo; RTM cross-check |
| 2026-11-18 | Cursor | Abdul payment/notification branch | Implement and open PR #1 for payments + notifications | Payment gateway strategy, PaymentService, NotificationService, JDBC/in-memory adapters | Abdul owns and explains those modules | PR merged; modules present on develop/main |
| 2026-11-19 | Claude Code | Integrate branches (M2) | Merge catalog, payments/notifications and foundation/booking into `develop`/`main` with merge commits; move `m2-baseline` tag | Integration merges only | Branches used as owners pushed them; no silent rewrite of owned logic | Merged tree compiled; CI green on develop/main |
| 2026-11-19 | Claude Code | Module tests (M2) | `EventServiceTest`, `PaymentServiceTest`, `NotificationServiceTest` (16 tests); PRs #5 and #6 | New module test classes | One test fixed after first CI failure (missing seat row) | CI green on JDK 17/21 (31 tests). Tests written after the code |
| 2026-12-06 | Cursor | Milestone 3 document package | Draft final SE423/SE431 Word reports + AI log | Report structure | Numbers replaced from real `mvn clean verify` on the hosted tree | Rebuild before viva; open Surefire/JaCoCo/Actions |
| 2026-12-07 | Claude Code | M3 gap review and code | Review of M3 docs vs repo; `SeatInventoryTest`; `TestDesignExecutionTest`; test-first fixes for D6, D7, D8 and D10 plus SA-2 (PR #12); draft SQAP/risk/CAPA/GQM and final M3 documents | Drafts and patches | Owners review and commit under own names; numbers from real builds | CI red then green on PR #8 and PR #12; `mvn clean verify` 54/0, 90.9% coverage; SpotBugs/PMD/Checkstyle 0 |
| 2026-12-07 | Cursor | Abdul M3 measurement package | Apply SA-1 UTF-8 patch PR; run SpotBugs/PMD; fill `docs/M3/GQM_FINAL.md` from `scripts/collect_metrics.py`; write static-analysis note | GQM/static-analysis markdown + metrics script | Abdul ran verify/demo and checked figures | `mvn clean verify` 51/0; SpotBugs 1 remaining after SA-1; PMD 0; demo `RACE winners=1` |

**Team rule:** Any member who cannot explain a section they claim ownership of may lose the individual portion of that mark, regardless of team score.
