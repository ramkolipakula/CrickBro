# CrickBro — Phase 16 Release Gate Hardening Report

**Date:** `2026-12-31`
**Branch / Base HEAD:** `release/v1.0.0-rc1` @ `4933d83aaf6d0488c3507b4ac33751c8743228e5` *(uncommitted local Phase 16 edits only — zero commits, zero pushes, zero hosted CI runs dispatched)*
**`main`:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5` *(unchanged)*
**Draft PR:** [`#2`](https://github.com/ramkolipakula/CrickBro/pull/2) (`open`, `draft: true`, `merged: false`)

---

## 1. Release Workflow Parity Hardening (`.github/workflows/release-build.yml`)

| Phase 15 Gap | Phase 16 Change | Security / Gate Preservation |
|---|---|---|
| Omitted `application-supabase.yml` ML-off check | Added `grep -q 'CRICKBRO_ML_ENABLED:false' backend/src/main/resources/application-supabase.yml` (parity with `ci.yml:37`) | Fails closed if Supabase profile defaults ML on |
| Omitted `V1..V12` migration continuity check | Added contiguous `1 2 3 4 5 6 7 8 9 10 11 12` check (parity with `ci.yml:42–46`); zero SQL files modified | Detects missing/reordered/unexpected migrations |
| Missing archived Backend & Web Trivy JSON | Added `Export Trivy JSON report (Backend image)` (`trivy-backend.json`) and `Export Trivy JSON report (Web image)` (`trivy-web.json`) right before each unchanged fail-closed `exit-code: '1'` gate; added both to `Upload image inspect & Trivy JSON evidence` | `ignore-unfixed: false`, `severity: 'CRITICAL,HIGH'`, `scanners: 'vuln,secret'`, `vuln-type: 'os,library'`, `0` waivers, and `always()` step-outcome guard on `trivy-{backend,ml,web}` all intact |
| Fixed `sleep 3` / `sleep 2` in container smokes | Replaced with bounded `1..15` `1s` readiness retry loops checking ML `/health` (`ml_enabled: false`, `tournament_sim_enabled: false`) and Web `/healthz` (`"ok"`), failing closed (`test "$ready" = "1"`) | Eliminates timing flakes without hiding startup failures |
| No aggregate gate binding `verify-and-scan` + `postgres-matrix` | Added `release-gate` job (`needs: [verify-and-scan, postgres-matrix]`, `if: ${{ always() }}`, `permissions: contents: read`) asserting BOTH `result == 'success'` | Prevents a failed/cancelled `postgres-matrix` from being overlooked when `verify-and-scan` emits artifacts |
| Non-fatal `flutter analyze` warnings | Removed `--no-fatal-warnings` (`ci.yml` & `release-build.yml`), keeping `--no-fatal-infos` for the `84` verified info notices (`0` warnings, `0` errors) | Any new warning or error fails CI |
| Floating `pip install -e ".[dev]"` | Replaced with `pip install --require-hashes --no-deps -r requirements-dev.lock && pip install --no-deps -e .` (`ci.yml`, `release-build.yml`, and runtime lock in `ml/Dockerfile`) | Eliminates silent PyPI drift |
| Unpinned third-party `subosito/flutter-action@v2` | Pinned to `65e5822761c45b7f5db6a348c78e39e77e3ff2dc # v2.24.0` (`ci.yml` & `release-build.yml`) | Eliminates tag-mutation supply-chain risk |

> **Note on Trivy JSON `exit-code: '0'` & `MEDIUM`/`LOW`:** Each JSON export step uses `exit-code: '0'` solely to write the file before the immediately following `exit-code: '1'` blocking scan and the `always()` outcome guard asserting `trivy-backend`, `trivy-ml`, and `trivy-web` all returned `success`. `MEDIUM`/`LOW` severities remain excluded by the unchanged `CRITICAL,HIGH` policy (no policy loosening or waivers introduced).

---

## 2. Read-Only Investigation: All `17` Unflagged `RECONCILED && !mlEligible` Records

Direct ZIP inspection (`D:\CrickBro-data\phase16-hardening\inspect_17_records.py` → `seventeen_records.json`) cross-checked against `CricsheetReconciliationAdapter.isMlEligibleWin` (`backend/src/main/java/com/crickbro/historical/CricsheetReconciliationAdapter.java:405–421`):

- **Predicate:** `isMlEligibleWin` requires `status == RECONCILED`, `matchDate != null`, **`outcomeType == MatchOutcomeType.WIN`**, bucket/format compatibility, and a non-empty `winnerTeam` matching `teamA` or `teamB`.
- **Exact Classification of ALL `17` Records:** **`100%` legitimate eligibility exclusions (`0` bugs, `0` missing predicates, `0` data-quality defects, `0` code changes):**
  - **`1` T20I (`287862.json`, `2007-09-14`, India vs Pakistan):** `outcome={'bowl_out': 'India', 'result': 'tie'}`, `super_over=[False, False]` — classic bowl-out tie, no `WIN` outcome type.
  - **`16` ODIs (all `super_over=[False, False]`, `outcome={'result': 'tie'}`):** `1059712.json`, `1133017.json`, `1157755.json`, `1299588.json`, `1312806.json`, `1331365.json`, `1442990.json`, `212452.json`, `247461.json`, `300440.json`, `433568.json`, `540170.json`, `645639.json`, `64924.json`, `667645.json`, `913623.json` — classic tied ODIs with no Super Over.
- **Conclusion:** Excluding non-`WIN` ties/bowl-outs from the binary win-probability training target (`wp-features-v1`) is exact, intentional design. Neither `MatchEngine.java`, `WinProbabilityService.java`, archive eligibility rules, nor the `99.5%` threshold were modified.

---

## 3. Protected Invariants & Local Tests Executed

### 3.1 Protected Invariants (Re-Verified Post-Edit)
- `MatchEngine.java`, `WinProbabilityService.java`, `V1`–`V10`: **`12/12`** exact SHA-256 baseline match (`0` edits).
- `V11` (`BC4418DD...`), `V12` (`1756A2E4...`): **byte-identical** (`0` edits; NOT applied live).
- `OfflineArchiveHarness.java:75`: `PHASE_24D_MIN_RECONCILIATION_RATE = 0.995d` (**unchanged**).
- `CRICKBRO_ML_ENABLED=false` (`application.yml`, `application-supabase.yml`, `.env.staging.example`, `backend/Dockerfile`, `ml/Dockerfile`); `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` (`.env.staging.example`, `ml/Dockerfile`).
- `CRICKET_API_POLLING_ENABLED=false` in `application-supabase.yml`, `backend/Dockerfile`, `.env.staging.example` *(local profile `application.yml:86` remains `true`)*.

### 3.2 Tests Executed in Phase 16
| Test | Exact Command | Exit Code | Result | Environment / Limitation |
|---|---|---:|---|---|
| Upgraded CI workflow integrity validator | `python D:\CrickBro\scripts\test_ci_workflow_integrity.py` | `0` | **`15/15 PASS`**, `0` err, `0` warn | Local Python `3.14.7`; complement to `actionlint` |
| Action-pin & trigger verifier | `python D:\CrickBro-data\phase16-hardening\verify_all_action_pins.py` | `0` | **`0` errors** (`ci 1/1`, `rel 8/8`, `cand 6/6` third-party pinned; no `push` trigger) | Local PyYAML |
| Secret-scan regression suite | `python D:\CrickBro\scripts\test_local_secret_scan.py` | `0` | **`9/9 PASS`** | Complement to Gitleaks |
| Full local secret scan | `python D:\CrickBro\scripts\run_local_secret_scan.py` | `0` | **`3,337` files, `0` real findings, `6` allowlisted FPs** | `.env` not tracked |
| ML bytecode compile | `python -m compileall -q D:\CrickBro\ml\src D:\CrickBro\ml\tests` | `0` | **`PASS`** | Local Python `3.14.7` |
| ML `pytest` (pre-existing env) | `CRICKBRO_REQUIRE_PG_TESTS=true pytest -v` | `0` | **`88 passed, 207 warnings in 30.49s`** | Windows Python `3.14.7`, PG `17.12` SCRAM |
| ML locked install + native smoke + `pytest` (`Py 3.12.14`) | `python D:\CrickBro-data\phase16-hardening\install_and_test_312_315.py` | `0` | `SMOKE_OK 3.12.14`; **`88 passed, 206 warnings in 34.10s`** | Windows `uv`, PG `17.12` SCRAM |
| ML locked install + native smoke + `pytest` (`Py 3.15.0rc2`) | `python D:\CrickBro-data\phase16-hardening\install_and_test_312_315.py` | `0` | `SMOKE_OK 3.15.0rc2`; **`88 passed, 206 warnings in 28.22s`** | Windows `uv`, PG `17.12` SCRAM |
| Docker / Trivy / Gitleaks CLI / `actionlint` / hosted CI | Unavailable / unauthorized in Phase 16 | — | **NOT RUN** *(must verify via hosted CI after separate commit/push authorization)* | Never claim hosted CI passed for uncommitted Phase 16 edits |

---

## 4. Exact Phase 16 File Inventory

**Modified tracked files (`6` Phase 16 edits + `1` pre-existing preserved):**
1. `.github/workflows/ci.yml`
2. `.github/workflows/release-build.yml`
3. `.github/workflows/ml-candidate-assessment.yml`
4. `ml/Dockerfile`
5. `ml/pyproject.toml`
6. `scripts/test_ci_workflow_integrity.py`
- *Pre-existing preserved untouched:* `docs/release/CRICKBRO_RELEASE_CANDIDATE.md`

**New untracked files in repo (`5` Phase 16 files):**
1. `ml/requirements-runtime.lock`
2. `ml/requirements-dev.lock`
3. `docs/release/PHASE16_CI_HYGIENE_REPORT.md`
4. `docs/release/PHASE16_DEPENDENCY_REPRODUCIBILITY_REPORT.md`
5. `docs/release/PHASE16_RELEASE_GATE_HARDENING_REPORT.md`

*(Zero commits, zero pushes, zero staged files.)*

---

## 5. Remaining Blockers & Verdict

- **Unverified until authorized commit/push + hosted CI:** Hosted Linux `pip install --require-hashes --no-deps`, Chainguard Docker rebuild (`crickbro-ml`), Backend/Web Trivy JSON upload verification, `release-gate` job execution, `flutter analyze --no-fatal-infos` on CI, and `actionlint` / Gitleaks on the Phase 16 diff.
- **Unchanged staging blockers (`mmvsqckeoklyopzjsedi`):** Backup/PITR verification, live `V1`–`V10` history check, live `matches` size/disk/`ACCESS EXCLUSIVE` lock & collision preflight, `V11`/`V12` apply (port `5432`, separate owner auth), RLS/PostgREST check, real `ES256`/`RS256` Supabase Auth E2E, `PV-003` nginx CSP check, observability/incident response.
- **Unchanged Phase 24 / ML blocker (`BLK-001`):** `5,844 / 6,513 = 89.7282% < 99.5%` mandatory threshold (`ML=OFF`, `TOURNAMENT_SIM=OFF`).
- **Recommendation:** **`READY FOR SEPARATE STAGING REVIEW`** *(with recommended prerequisite: separately authorize committing/pushing the Phase 16 CI/lockfile hardening diff and running hosted Stage 2 + Stage 5 CI to verify the new Linux `pip --require-hashes`, Trivy JSON exports, and `release-gate` job before staging promotion. **Live staging execution: `NOT AUTHORIZED / BLOCKED`. Production deployment: `NO-GO`.**)*
