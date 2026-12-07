# AI Usage Log — SeatWise Joint Project

Required with every milestone. Assessment is based on whether the team understands, verifies, and can defend the work.

| Date | Tool (name / model) | Purpose | Prompt / activity summary | AI material adopted | Modifications by team | Verification performed |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-10-06 | Cursor | Scaffold SeatWise Java system against joint guidelines | Implement full Java ticketing system meeting SE423/SE431 minimums | Module structure, patterns, tests, CI, draft docs | Assigned real owners; practised demo explanations | `mvn clean verify`; `java -jar target/seatwise.jar --demo` |
| 2026-10-09 | Cursor | Milestone 1 SE423 + SE431 artifacts | Align documents to M1 rubric; separate course Word files | Refined SE423 proposal, SE431 quality plan | Rewrote wording; Fatima Sultan as Team Lead | Rubric checklist; peer review before Teams upload |
| 2026-11-10 | Cursor | Milestone 2 construction + SQA package | Produce M2 SE423 construction report and SE431 inspection/test/SCM docs | M2 evidence tables tied to real tests and demo | Real roster filled; external inspector left blank for paired team | `mvn clean verify` (15/15, ~89.7% coverage); `--demo` shows CONFIRMED, PAYMENT FAILED, EXPIRED, `RACE winners=1` |

**Team rule:** Any member who cannot explain a section they claim ownership of may lose the individual portion of that mark, regardless of team score.
| 2026-12-06 | Cursor | Milestone 3 package | Final SE423/SE431 Word reports + AI log | Numbers from real `mvn clean verify` on hosted main (31 tests, ≈89.9% coverage) | Rebuild before viva; open Surefire/JaCoCo/Actions |
