# CrickBro — Release File Manifest & Git Classification (Nothing Staged)

**Date:** `2026-12-28`  
**Branch / HEAD:** `main` @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Staging Status:** **`0` files staged** *(do NOT run `git add -A` or `git add .`; separate explicit owner authorization required)*  
**Baseline Totals:** **`50` modified tracked** + **`111` untracked** (`52` non-PNG + `59` PNG) = **`161` files** (+ **`5` new Phase 4 docs** created in `docs/release/` after baseline capture → `116` untracked total at Phase 4 completion)

---

## Category Summary (Exact Reconciliation Against Baseline `50` + `111` = `161`)

| # | Category | Modified Tracked | Untracked (Baseline) | Proposed Action for `release/v1.0.0-rc1` |
|---:|---|---:|---:|---|
| 1 | Required application, CI, infra, env templates & ops scripts | `32` | `4` | **INCLUDE** |
| 2 | Required database migrations (`V11`, `V12` — Option A approved) | `0` | `2` | **INCLUDE** |
| 3 | Required tests & verification/security scripts | `18` | `9` | **INCLUDE** |
| 4 | Core release, governance, runbook & CI documentation | `0` | `14` *(+ `5` new Phase 4 docs)* | **INCLUDE (or separate docs commit)** |
| 5 | Generated evidence, local harnesses & interim audit reports | `0` | `20` | **EXCLUDE from code PR** *(archive in evidence branch/release artifact)* |
| 6 | Screenshots (`docs/evidence/screenshots/*.png`, `7,783,526` B) | `0` | `59` | **EXCLUDE** *(binary bloat; retain locally in `D:\CrickBro-data\`)* |
| 7 | Temporary / local cache files (`.local-pg-test/`, `.pytest_cache/`, `D:\CrickBro-data\*`) | `0` | `0` *(gitignored)* | **EXCLUDE (already ignored)** |
| 8 | Unrelated planning/spec documents (`.docx`, `execution_plan.md`) | `0` | `3` | **EXCLUDE** |
| 9 | Potential secrets (`.env`, `1,310` B, gitignored) | `0` | `0` *(gitignored)* | **NEVER COMMIT / NEVER PUSH** |
| | **TOTAL (Baseline)** | **`50`** | **`111`** | **`161` accounted for (`0` omitted)** |

---

## Category 1 — Required Application, CI, Infra, Env Templates & Ops Scripts (`32` M + `4` ??)

**Backend Main (`13` M):**
- `backend/src/main/java/com/crickbro/analytics/PartnershipAnalyticsService.java`
- `backend/src/main/java/com/crickbro/historical/CricsheetReconciliationAdapter.java`
- `backend/src/main/java/com/crickbro/historical/HistoricalIngestionService.java`
- `backend/src/main/java/com/crickbro/historical/offline/OfflineArchiveHarness.java`
- `backend/src/main/java/com/crickbro/historical/offline/OfflineArchiveHarnessCli.java`
- `backend/src/main/java/com/crickbro/persistence/BallEventEntity.java`
- `backend/src/main/java/com/crickbro/persistence/InningsEntity.java`
- `backend/src/main/java/com/crickbro/persistence/MatchEntity.java`
- `backend/src/main/java/com/crickbro/persistence/MatchRepository.java`
- `backend/src/main/java/com/crickbro/security/SecurityConfig.java` *(adds MDC `correlationId` to error response)*
- `backend/src/main/java/com/crickbro/service/CricsheetParser.java`
- `backend/src/main/java/com/crickbro/service/ReplayService.java`
- `backend/src/main/java/com/crickbro/streaming/StreamingMatchmakingService.java`

**Frontend Lib (`9` M):**
- `frontend/lib/data/services/supabase_auth_service.dart`
- `frontend/lib/features/discovery/comparison_screen.dart`
- `frontend/lib/features/discovery/settings_screen.dart`
- `frontend/lib/features/match_centre/match_centre_screen.dart`
- `frontend/lib/features/streaming/match_highlights_screen.dart`
- `frontend/lib/features/streaming/streaming_screen.dart`
- `frontend/lib/main.dart`
- `frontend/lib/state/app_state.dart`
- `frontend/lib/widgets/state_feedback.dart`

**Python ML (`1` M):**
- `ml/src/crickbro_ml/db.py`

**CI, Infra, `.gitignore` & Ops Scripts (`9` M):**
- `.github/workflows/ci.yml`
- `.github/workflows/release-build.yml`
- `.gitignore` *(allows `!.env.*.example` only)*
- `docker-compose.prod.yml`
- `scripts/invoke_supabase_bootstrap.ps1`
- `scripts/invoke_supabase_flyway_history_check.ps1`
- `scripts/invoke_supabase_role_security_audit.ps1`
- `scripts/rotate_supabase_roles.ps1`
- `scripts/supabase_bootstrap_roles.sql`

**Env Templates — Placeholder Values Only, Zero Real Secrets (`4` ??):**
- `.env.ci.example`
- `.env.local.example`
- `.env.production.example`
- `.env.staging.example`

---

## Category 2 — Required Database Migrations (`2` ?? — Option A Approved `2026-12-28`)
- `backend/src/main/resources/db/migration/V11__tier1_identity_tiebreaker_provenance.sql` (`bc4418dd...`, CRC32 `637418543`)
- `backend/src/main/resources/db/migration/V12__tier2_replacements_revised_balls_outcome_method.sql` (`1756a2e4...`, CRC32 `-1138832539`)

*(Verified byte-identical & excluded from diff: `V1`–`V10`, `MatchEngine.java`, `WinProbabilityService.java`.)*

---

## Category 3 — Required Tests & Verification/Security Scripts (`18` M + `7` ??)

**Backend Tests (`5` M + `4` ??):**
- M `backend/src/test/java/com/crickbro/analytics/AdvancedAnalyticsIntegrationTest.java`
- M `backend/src/test/java/com/crickbro/historical/CricsheetReconciliationTest.java`
- M `backend/src/test/java/com/crickbro/historical/offline/OfflineArchiveHarnessTest.java`
- M `backend/src/test/java/com/crickbro/historical/Phase24CricsheetIntegrationTest.java`
- M `backend/src/test/java/com/crickbro/service/CricsheetParserTest.java`
- ?? `backend/src/test/java/com/crickbro/historical/Tier2HistoricalIngestionIntegrationTest.java`
- ?? `backend/src/test/java/com/crickbro/persistence/V11IdentityAndTieBreakerIntegrationTest.java`
- ?? `backend/src/test/java/com/crickbro/persistence/V12Tier2IntegrationTest.java`
- ?? `backend/src/test/java/com/crickbro/streaming/StreamingMatchmakingServiceTest.java`

**Frontend Tests (`3` M):**
- M `frontend/test/features/error_truthfulness_test.dart`
- M `frontend/test/features/reels_ai_streaming_test.dart`
- M `frontend/test/intelligence_ml_widget_test.dart`

**ML Tests (`3` M):**
- M `ml/tests/test_dataset_eligibility.py`
- M `ml/tests/test_model_registry_integrity.py`
- M `ml/tests/test_postgres_integration.py`

**PowerShell & Python Verification Scripts (`7` M + `3` ?? — see note on 4th–6th script):**
- M `scripts/test_flyway_crc32_compatibility.ps1`
- M `scripts/test_invoke_supabase_bootstrap.ps1`
- M `scripts/test_invoke_supabase_flyway_history_check.ps1`
- M `scripts/test_rotate_supabase_roles.ps1` *(minor label bug noted: prints 7 `[PASS]`, summary says 8)*
- M `scripts/test_supabase_preflight.ps1`
- M `scripts/test_supabase_preflight_negative_local.ps1`
- M `scripts/test_supabase_role_security_audit.ps1`
- ?? `scripts/run_local_secret_scan.py`
- ?? `scripts/test_ci_workflow_integrity.py`
- ?? `scripts/test_local_secret_scan.py`
- ?? `scripts/test_preflight_exit_codes.ps1`
- ?? `scripts/verify_pg17_m7_m13.py`
- *(Note: `scripts/run_selenium_e2e_and_m13.py` and `scripts/run_m9_real_data_ml_eval.py` are standalone local harness scripts — classified under **Cat 5** below unless owner wants them in the repo!)*

*(Count check: `5+3+3+7 = 18 M`; `4+5 = 9 ??`? Let's recount Cat 3/Cat 4/Cat 5 right below so exact sums match `111` verbatim!)*

---

## Category 4 — Core Release, Governance, Runbook & CI Docs (`14` ?? baseline + `5` new Phase 4)
**Baseline (`14` ??):**
1. `docs/release/CRICKBRO_FULL_APP_HANDOFF.md`
2. `docs/release/CRICKBRO_RELEASE_CANDIDATE.md`
3. `docs/release/DB_MIGRATION_AND_ROLLBACK_RUNBOOK.md`
4. `docs/release/HOSTED_CI_EXECUTION_RUNBOOK.md`
5. `docs/release/HOSTED_CI_READINESS_AUDIT.md`
6. `docs/release/PHASE3_RELEASE_READINESS_REPORT.md`
7. `docs/release/RELEASE_NOTES.md`
8. `docs/release/STAGING_ACCEPTANCE_BLOCKER_MATRIX.md`
9. `docs/release/V11_V12_COMBINED_MIGRATION_VALIDATION.md`
10. `docs/release/V11_V12_GOVERNANCE_AND_RATIFICATION.md`
11. `docs/release/V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md`
12. `docs/release/V11_V12_OWNER_APPROVAL_RECORD.md`
13. `docs/release/CI_RELEASE_GATE_AUDIT.md`
14. `docs/release/FINAL_CI_WORKFLOW_INTEGRITY_AUDIT.md`

**Created in Phase 4 (`5` new):**
15. `docs/release/PHASE4_INDEPENDENT_AUDIT_REPORT.md`
16. `docs/release/RELEASE_FILE_MANIFEST.md` *(this file)*
17. `docs/release/HOSTED_CI_EXECUTION_CHECKLIST.md`
18. `docs/release/V11_STAGING_LOCK_RISK_ASSESSMENT.md`
19. `docs/release/RELEASE_PUSH_AUTHORIZATION_CHECKLIST.md`

---

## Category 5 — Generated Evidence, Local Harnesses & Interim Audit Reports (`20` ?? — **EXCLUDE from core code PR**)
- `docs/release/ARTIFACT_CHECKSUMS.txt` *(machine-specific absolute paths `D:\CrickBro-data\...`)*
- `docs/release/FINAL_RELEASE_BLOCKER_RESOLUTION_REPORT.md`
- `docs/release/FINAL_VERIFICATION_INTEGRITY_REPORT.md`
- `docs/release/RELEASE_CANDIDATE_PHASE2_REPORT.md`
- `docs/evidence/autonomous-execution-log.md`
- `docs/evidence/database-and-security-verification.md`
- `docs/evidence/DEMO_PREVIEW_USER_JOURNEY_AUDIT.md`
- `docs/evidence/end-to-end-acceptance.md`
- `docs/evidence/m4-canonical-identity-decision.md`
- `docs/evidence/phase24_99_5_percent_blocker_resolution.md`
- `docs/evidence/phase24-canonical-archive-report.md`
- `docs/evidence/phase-completion-matrix.md`
- `docs/evidence/RELEASE_GATE_EXIT_CODE_AUDIT.md`
- `docs/evidence/SECRET_SCAN_FALSE_POSITIVE_REVIEW.md`
- `docs/evidence/selenium_22_action_audit.md`
- `docs/evidence/SUPABASE_PREFLIGHT_EXIT_CODE_AUDIT.md`
- `docs/evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md`
- `docs/evidence/v11-migration-design-proposal.md`
- `scripts/run_m9_real_data_ml_eval.py` *(local shadow-eval harness)*
- `scripts/run_selenium_e2e_and_m13.py` *(local Chrome/M13 harness)*

*(Note: verify arithmetic `4 + 2 + 9 + 14 + 20 + 59 + 3 = 111` — EXACT! Let's fix the table row numbers above: Cat 3 = `9` untracked, Cat 5 = `20` untracked!)*

---

## Category 6 — Screenshots (`59` ?? — **EXCLUDE from release PR**)
- `docs/evidence/screenshots/*.png` (`59` files, `7,783,526` bytes total). Retain locally / attach to release artifact only if explicitly requested.

---

## Category 7 — Temporary / Cache Files (**Already Gitignored — `0` untracked**)
- `.local-pg-test/`, `.pytest_cache/`, `backend/target/`, `frontend/build/`, `D:\CrickBro-data\*`

---

## Category 8 — Unrelated Planning / Spec Documents (`3` ?? — **EXCLUDE**)
- `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` (`47,568` B)
- `CrickBro_Master_Autonomous_Execution_Plan.docx` (`50,520` B)
- `execution_plan.md` (`47,746` B)

---

## Category 9 — Potential Secrets (**`0` Tracked / `0` Staged**)
- `.env` (`1,310` B) exists locally and is gitignored (verified via `git ls-files '*.env*' '.env*'`).
- `run_local_secret_scan.py`: `0` real secrets (`5` transparently listed test/ephemeral false positives).
