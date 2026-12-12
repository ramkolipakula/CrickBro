# Phase 10 Verification — Interactive Match Centre & Scoring

**Date:** 2026-12-12
**Plans Executed:** `10-01-PLAN.md`, `10-02-PLAN.md` + Phase 10 Review Remediation

## Review Remediation Summary (Medium & Targeted Low Findings)

1. **Ball-Event Idempotency Persistence (`ScoringConsoleSheet`):**
   - Persists `_pendingIdempotencyKey` and `_pendingDeliverySignature` in `_ScoringConsoleSheetState`; reuses the exact UUID across timeout/network/`5xx` retries of the same delivery, invalidates on any delivery input change, and clears only after confirmed `2xx` (fresh or `duplicate: true`) response.
   - Verified by timeout-after-server-commit retry widget test in `frontend/test/match_scoring_widget_test.dart`.
2. **Lifecycle-Safe Replay Polling (`MatchCentreScreen`):**
   - Polls `fetchReplayStatus` every 500ms while replay status is `RUNNING`, prevents overlapping requests (`_replayPollInFlight` / `_loadInFlight`), stops on `PAUSED`, `COMPLETED`, `READY`, `FAILED`, error, or `dispose()`, and syncs score/deliveries from authoritative backend responses.
3. **Initial Replay Error Visibility (`MatchCentreScreen`):**
   - Renders `replay_error_card` with actionable `Retry` (`replay_status_retry_btn`) when initial replay status fails (`401`/`403`/`503`) and `_replayStatus` is `null`, while preserving `404` as "no replay session".
4. **Targeted Low Fixes Applied:**
   - Added `@Validated` and `@Size` bounds (`matchId <= 120`, `teamA <= 120`, `teamB <= 120`, `format <= 24`, `venue <= 200`) on `GET /api/live-matches/{matchId}/preview` in `DiscoveryController.java`.
   - Replaced ambiguous `LIKE '%venue%'` in `MatchRepository.findRecentPublicByVenue` with exact / comma-delimited venue prefix matching (`= :venueLower OR = :venuePrimary OR LIKE :venuePrimary || ',%'`).
   - Added server-computed `canModify` to `MatchDtos.MatchDetailResponse` (`MatchService`) and gated the `Score` button in `MatchCentreScreen` on `centre.canModify`.
   - Removed the trailing blank line in `.planning/ROADMAP.md` (`git diff --check` clean).

## Remaining Deferred Low Findings

- None (all 3 Medium and all 4 Low review findings were remediated and verified).

## Automated Verification Results

| Suite | Command | Passed | Failed | Skipped | Exit Code |
|---|---|---:|---:|---:|---|
| Spring Boot Full Verify | `cd backend; .\mvnw.cmd clean verify` | 94 | 0 | 0 | 0 |
| Python ML Regression | `cd ml; py -m pytest -v` | 10 | 0 | 0 | 0 |
| Flutter Analyze | `cd frontend; C:\src\flutter\bin\flutter.bat analyze --no-fatal-infos --no-fatal-warnings --no-pub` | - | 0 | - | 0 |
| Flutter Unit & Widget Tests | `cd frontend; C:\src\flutter\bin\flutter.bat test --coverage --no-pub` | 41 | 0 | 0 | 0 |
| Flutter Web Build | `cd frontend; C:\src\flutter\bin\flutter.bat build web --no-pub` | - | 0 | - | 0 |
| Git Diff Hygiene | `git diff --check` | - | 0 | - | 0 |

## Invariant & Boundary Checks

- `MatchEngine` (`backend/src/main/java/com/crickbro/domain/`): **0 modifications**
- Flyway migrations (`V1`–`V8`): **0 modifications, 0 unplanned migrations**
- `application.yml` & `crickbro.ml.enabled`: **0 modifications (remains `false`)**
- Phases 11–15: **Not started / untouched**
