# CrickBro Release Candidate Report (`crickbro-v1.0.0+1-rc1`)

## A. Release Summary
- **Application Version:** `v1.0.0+1` (`frontend/pubspec.yaml`, `backend` `1.0.0-SNAPSHOT`)
- **Base Source Commit:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5` (branch `main`, uncommitted RC working tree preserved; zero staged files, commits, pushes, merges, tags, resets, or deploys)
- **Date:** `2026-12-28` (Phase 3 — `V11` + `V12` Owner Approval Recorded, Real Flyway `10.20.1` + PG `17.12` Package Validation)
- **Verdicts (Strictly Separated):**
  - **`V11` + `V12` OWNER APPROVAL:** **`APPROVED — OPTION A (2026-12-28)`** ([V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md); NO live migration/push/deploy auth)
  - **LOCAL RC & `V11`/`V12` PACKAGE VALIDATION:** **`PASS`** ([PHASE3_RELEASE_READINESS_REPORT.md](PHASE3_RELEASE_READINESS_REPORT.md))
  - **HOSTED CI:** **`READY TO TRIGGER / NOT RUN`** ([HOSTED_CI_EXECUTION_RUNBOOK.md](HOSTED_CI_EXECUTION_RUNBOOK.md))
  - **STAGING ACCEPTANCE (`mmvsqckeoklyopzjsedi`):** **`BLOCKED / NO-GO`**
  - **PRODUCTION:** **`NO-GO`** *(not deployed)*
  - **ML ENABLEMENT:** **`BLOCKED / OFF`** (`89.7282% < 99.5%`; ML & sim flags `false` everywhere)

---

## B. Phase 3 Completed Work (`D:\CrickBro-data\phase3-v11-v12-package\`)
- **Owner Approval Recorded:** **`OPTION A — V11 + V12 APPROVED TOGETHER (2026-12-28)`** (see [V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md), [V11_V12_GOVERNANCE_AND_RATIFICATION.md](V11_V12_GOVERNANCE_AND_RATIFICATION.md)).
- **Independent Validation & Disposable PG `17.12` + Real Flyway `10.20.1`:** **`14/14 PASS`** (`A1–A6`, `B1–B6` incl. `15/15` neg constraints, `C1` collision abort `0` partial DDL, `D1` `pg_restore` `RTO=0.466s`), **`9/9`** PG `17.12` SCRAM drill (`RTO=0.626s`), **`40/40`** targeted BE (`V11`/`V12`/Tier2/Phase24), **`88/88`** ML (`CRICKBRO_REQUIRE_PG_TESTS=true`), **`73/73`** across 7 PS suites, **`12/12`** CI validator (`0` warn), **`8/8`** secret-scan tests + `3,301` files `exit 0`. See [V11_V12_COMBINED_MIGRATION_VALIDATION.md](V11_V12_COMBINED_MIGRATION_VALIDATION.md) & [V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md).

## B2. RC Phase 2 Completed Work (`D:\CrickBro-data\rc-phase2\`)
- **Independent `V11`/`V12` Technical Review:** [V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md](V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md) (no option selected on owner's behalf).
- **Gitleaks Supply-Chain Pin:** Verified official `gitleaks/gitleaks-action` **`v2.3.9`** commit **`ff98106e4c7b2bc287b24eaf42907196329070c7`** via GitHub API and pinned in `release-build.yml`.
- **Secret Scan v2 & Regression Tests:** [SECRET_SCAN_FALSE_POSITIVE_REVIEW.md](../evidence/SECRET_SCAN_FALSE_POSITIVE_REVIEW.md), `test_local_secret_scan.py` (**`8/8 PASS`**), repo scan **`3,299` files, `0` real secrets, `5` allowlisted FPs, `exit 0`**.
- **CI Artifact Retention & Validator:** Added `if: ${{ always() }}` uploads in `ci.yml`; `test_ci_workflow_integrity.py` **`12/12 PASS, 0 errors, 0 warnings`**. See [HOSTED_CI_READINESS_AUDIT.md](HOSTED_CI_READINESS_AUDIT.md).
- **Latest Fresh Artifacts (`D:\CrickBro-data\rc-phase2\`, `58/58` checksums OK):** JAR `5fa1d107652098255d6f2dea459eac620bfa6983b9cb1d28b7aa39742ea84a12` (`68,454,668` B, `0` `embedded-postgres`/`zonky`), release `main.dart.js` `6a84d2bbf381e1792f789059405a2127e4eb62c95f4f68d548881a766d3ec086` (`0` loopback), E2E `main.dart.js` `9f27f94f8cc3e741a546be969327ab0035d408d981b7cf06751c0d079fe9491e`. Fresh suites: `248/248` BE, `88/88` ML, `9/9` PG `17.12` (`RTO=1.599s`), `116/116` Flutter, `59/59` Selenium (`24/24`, `4/4`), `9/9` M13 (`0` leaks), `6` PS suites + `9/9` exit-code suite, `ALL_EQ=True` Phase 24 (`89.7282%`).

---

## C. Prior Verification Summary (`D:\CrickBro-data\verification-integrity-hardening\`)
| Suite | Result | Evidence |
|---|---|---|
| Backend `clean verify` (Embedded PG `14.15`, incl. Tier 2 `7/7`) | **`248/248 PASS`**, `0` `embedded-postgres`/`zonky` | `backend_clean_verify.log` |
| Python ML `pytest` (`CRICKBRO_REQUIRE_PG_TESTS=true`, PG `17.12`) | **`88/88 PASS`** (`2m00s`) | `ml_pytest.log`, `ml_pytest_junit.xml` |
| PG `17.12` SCRAM 9-check drill | **`9/9 PASS`** (`RTO=1.883s`, race `1 OK / 7 23505 / 0 deadlock`) | `pg17_m7_m13.log`, `pg17_m7_m13_report.json` |
| Flutter `test` / `analyze` / HTTPS release / E2E builds | **`116/116 PASS`**, `0` err / `0` warn (`84` info), release `0` loopback | `flutter_*.log` |
| 6 PowerShell test suites + `9/9` exit-code regression suite | **ALL PASS**, `$?=True, $LASTEXITCODE=0` | `ps_exit_code_after_all.log`, `preflight_exit_code_report.json` |
| CI workflow validator (`test_ci_workflow_integrity.py`) | **`10/10 PASS, 0 errors, 2 warnings`** | `ci_workflow_integrity_report.json` |
| Selenium 4-Journey Chrome E2E (`9cb1cd38...` + `9f27f94f...`) | **`59/59` (`0` blank), `24/24` actions, `4/4` journeys, `0` auth/demo errors** | `selenium_e2e_report.json` |
| M13 Benchmarks & Fault Injection | **`9/9 PASS`**, `0` log secret leaks (`BE 865.47 MB`, `ML 150.61 MB`) | `m13_perf_and_fault_injection_report.json` |
| Phase 24 double-run (`7,600` files, 6 runs) | **`ALL_EQ=True`**, **`89.7282% < 99.5%` (`REVIEW_REQUIRED`)** | `phase24_integrity_double_run.log` |
| Local secret scan (`3,290` files) | **`0` real secrets** (`.env` untracked; `5` test/ephemeral false positives; honest exit `1`) | `local_secret_scan.log` |
| Strict Checksums | **`56/56 OK, 0 mismatch`** | [ARTIFACT_CHECKSUMS.txt](ARTIFACT_CHECKSUMS.txt) |
| Protected 12 files + `V11`/`V12` | **`0` diff / byte-identical** | Verified via `git diff` + SHA-256 |

---

## D. Exact Final Artifact SHA-256 Hashes (`rc-phase2` Binaries, Unchanged in Phase 3)
- `backend/target/crickbro-backend-1.0.0-SNAPSHOT.jar`: `5fa1d107652098255d6f2dea459eac620bfa6983b9cb1d28b7aa39742ea84a12` (`68,454,668` B)
- `frontend/build/web/main.dart.js`: `6a84d2bbf381e1792f789059405a2127e4eb62c95f4f68d548881a766d3ec086` (`3,692,754` B, `0` loopback)
- `D:\CrickBro-data\e2e-web-build\main.dart.js`: `9f27f94f8cc3e741a546be969327ab0035d408d981b7cf06751c0d079fe9491e` (`11,771,738` B)
- `V11__tier1_identity_tiebreaker_provenance.sql`: `bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176` (`10,535` B, CRC32 `637418543`)
- `V12__tier2_replacements_revised_balls_outcome_method.sql`: `1756a2e47e44ae35f44a602c71932f3ceffd95ef0c4c349d977807ad65a1f08d` (`7,797` B, CRC32 `-1138832539`)

---

## E. M13 Benchmarks (JAR `9cb1cd38...`)
- `/actuator/health`: p50/p95/p99 `6.98 / 15.96 / 16.12 ms` (conc p95 `21.00 ms`)
- `/api/matches`: p50/p95/p99 `116.54 / 169.98 / 324.40 ms` (conc p95 `355.04 ms`)
- `/api/historical/matches`: p50/p95/p99 `36.90 / 58.95 / 70.25 ms` (conc p95 `63.69 ms`)
- `/api/matches/{id}/intelligence` (`ML=false`): p50/p95/p99 `49.06 / 95.22 / 113.36 ms` (conc p95 `121.79 ms`)
- `/api/analytics/phases`: p50/p95/p99 `21.53 / 30.56 / 37.41 ms` (conc p95 `30.11 ms`)
- `/api/intelligence/calibration`: p50/p95/p99 `7.72 / 14.38 / 19.59 ms` (conc p95 `20.09 ms`)
