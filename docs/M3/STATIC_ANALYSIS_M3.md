# Static analysis results (Milestone 3) — Abdul Hakeem

Commands run on `feature/abdul-console-utf8` (develop + SA-1 UTF-8 fix), 2026-12-07:

```bash
mvn clean verify
mvn spotbugs:spotbugs spotbugs:check
```

## Build gates (`mvn clean verify`)

| Check | Result |
| --- | --- |
| Tests | 51 run, 0 failures, 0 errors |
| Checkstyle | 0 violations |
| PMD (`pmd-check`) | 0 violations |
| JaCoCo | ≈ 90.3% lines (1,362 / 1,509); 60% gate met |
| Overall | BUILD SUCCESS |

## SpotBugs

| Finding | Class / location | Severity | Disposition | Why |
| --- | --- | --- | --- | --- |
| `DM_DEFAULT_ENCODING` | `ConsoleUI` (Scanner on `InputStream`) | Medium (was present before SA-1) | **Fixed** (SA-1) | `new Scanner(input, StandardCharsets.UTF_8)` in PR #10 / `feature/abdul-console-utf8` |
| `UL_UNRELEASED_LOCK_EXCEPTION_PATH` | `Database.inTransaction` line 87 | Medium | **Justified / deferred** | Connection / lock lifecycle is owned by `SeatWiseApp.close()` and JDBC work uses try-with-resources on statements. Full lock release on every exotic exception path is residual hardening, not a demo blocker |

**After SA-1:** SpotBugs reports **1** bug (`UL_UNRELEASED_LOCK_EXCEPTION_PATH` only).  
**Before SA-1:** the draft “2 findings” claim matches `DM_DEFAULT_ENCODING` + `UL_UNRELEASED_LOCK_EXCEPTION_PATH`. Fatima should update any M3 SQA text that still says “2 findings” without noting SA-1, to: “1 remaining after SA-1 (UTF-8 fix); DM_DEFAULT_ENCODING closed.”

## PMD

`target/pmd.xml`: **0** `<violation>` entries on this run. Existing rule exclusions in `config/pmd/ruleset.xml` remain as justified in M2 (CloseResource, NullAssignment, AvoidUsingVolatile, etc.).
