# CrickBro — Phase 10 Release Gate Revalidation (Phase 8 Fixes & Boundaries)

**Date:** `2026-12-30`  
**Branch / HEAD (Unchanged):** `release/v1.0.0-rc1` @ `71d01c39bab4bbd4636ae6e00d243cd0f5f232d8` (`main` @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`)  
**Companion Report:** [PHASE10_ML_CANDIDATE_CI_REPORT.md](PHASE10_ML_CANDIDATE_CI_REPORT.md)  
**Evidence Directory:** `D:\CrickBro-data\phase10-ml-candidate-ci\`

---

## 1. Phase 8 Backend Fix Revalidation — **PASS LOCALLY (HOSTED STAGE 2 NOT YET RE-RUN)**

| Check | Exact Command / Artifact | Result | Exit Code |
|---|---|---|---|
| **Random Order `SEED=1`** *(previously failed `$.hasHistoricalData`)* | `mvnw.cmd -B -Dtest=PlayerMatchupAndTacticalIntegrationTest -Djunit.jupiter.testmethod.order.default=org.junit.jupiter.api.MethodOrderer$Random -Djunit.jupiter.execution.order.random.seed=1 test` | **`3/3 PASS`** (`24.39 s`) | **`0`** |
| **Random Order `SEED=2`** | Same (`seed=2`) | **`3/3 PASS`** (`21.10 s`) | **`0`** |
| **Random Order `SEED=3`** | Same (`seed=3`) | **`3/3 PASS`** (`46.98 s`) | **`0`** |
| **Random Order `SEED=4`** | Same (`seed=4`) | **`3/3 PASS`** (`27.20 s`) | **`0`** |
| **Random Order `SEED=5`** | Same (`seed=5`) | **`3/3 PASS`** (`28.83 s`) | **`0`** |
| **Full Backend `clean verify`** | `mvnw.cmd -B clean verify` (`backend_clean_verify.log`) | **`249/249 PASS`** (`0` fail, `0` err, `0` skip, `01:59 min`, **`BUILD SUCCESS`**) | **`0`** |
| **Runtime JAR Integrity** | `jar tf` + `Get-FileHash` | `424a600477103ab9a66d6ad84a58a93d3caeea8e90b530eabd943f7dba18a2cd` (`68,454,668` B), **`JAR_LEAK_FOUND=NO`** | **`0`** |
| **Hosted Stage 2 CI Re-run** | Requires separately authorized commit/push | **`NOT EXECUTED`** (`revalidate-phase8-backend` job prepared in `.github/workflows/ml-candidate-assessment.yml`) | — |

---

## 2. Phase 8 Frontend `nginx 1.30.9` Fix Revalidation — **SOURCE & DIGEST VERIFIED; BUILD/TRIVY NOT EXECUTED**

| Check | Result |
|---|---|
| **`frontend/Dockerfile:56` pin** | `nginx/nginx-unprivileged:1.30.9-alpine3.24-slim@sha256:724b24441f3c0fd23b91bfcdb046038729a8662826745c1ef6e450fea87573c9` |
| **Live Docker Hub Registry API Check (`2026-12-30`)** | Exact digest **`sha256:724b24441f3c0fd23b91bfcdb046038729a8662826745c1ef6e450fea87573c9`**, pushed `2026-12-28T01:46:58.712043Z`, `7` unique Linux arch families (`8` variants incl. `amd64`/`arm64`) |
| **`frontend/nginx.conf` review** | `listen 8080`, `server_tokens off`, security headers, `/healthz` (`200 "ok\n"`), SPA `try_files`, compatible with `nginx-unprivileged` `USER 101` |
| **Docker build + `/healthz` runtime smoke** | **`NOT EXECUTED`** (`docker` absent locally; prepared in `revalidate-phase8-web`) |
| **Trivy scan & 6 prior `nginx` CVEs check** | **`NOT EXECUTED`** (`trivy` absent locally; `revalidate-phase8-web` asserts `CVE-2026-113425`, `CVE-2026-121810`, `CVE-2026-123007`, `CVE-2026-123633`, `CVE-2026-118899`, `CVE-2026-123634` are all absent from Trivy JSON) |

---

## 3. ML, Workflow Integrity & Secret-Scan Revalidation (Local)

| Check | Command / Evidence | Result | Exit Code |
|---|---|---|---|
| **ML `pytest` (`CRICKBRO_REQUIRE_PG_TESTS=true`, PG `17.12`)** | `ml_pytest_output.txt`, `ml_pytest_junit.xml` (Python `3.14.7`) | **`88/88 PASS`** (`207` warnings, `47.22 s`; all `4/4` real PG `17.12` SCRAM integration tests executed) | **`0`** |
| **Existing CI workflows (`ci.yml`, `release-build.yml`)** | `python scripts/test_ci_workflow_integrity.py` | **`12/12 PASS`**, `0` errors, `0` warnings | **`0`** |
| **New isolated workflow (`ml-candidate-assessment.yml`)** | `python validate_candidate_workflow.py` | **`PASS`** (`4` jobs, `6` pinned Trivy steps, `3` fail-closed `exit-code: '1'` gates, `3` JSON exports, `0` waivers/suppressions) | **`0`** |
| **Secret-scan regression tests** | `python scripts/test_local_secret_scan.py` | **`9/9 PASS`** | **`0`** |
| **Full repository secret scan** | `python scripts/run_local_secret_scan.py` (`secret_scan.json`) | **`3,324` files**, **`0` real secrets**, **`6` allowlisted FPs** | **`0`** |

---

## 4. Protected Boundaries & Hard-Stop Verification

- `MatchEngine.java`: `2268fa13edeb3100955f358e546ec257a61829d9419a1a1dda815f6367265a14` — **`0` diff vs `main`**
- `WinProbabilityService.java`: `bf5bb369d4e571b9096afa73d3f83a83f891bb81bf13fcd330ceb3c9656d4172` — **`0` diff vs `main`**
- `V1`–`V10` migrations: **`0` diff vs `main`**
- `V11`: `bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176` — **unchanged**
- `V12`: `1756a2e47e44ae35f44a602c71932f3ceffd95ef0c4c349d977807ad65a1f08d` — **unchanged**
- `ml/Dockerfile`, `.trivyignore`, `.github/workflows/ci.yml`, `.github/workflows/release-build.yml`: **unchanged**
- `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`: **default-off preserved**
- Operations NOT performed: no commit, push, PR #2 update, hosted CI dispatch, merge, deploy, live Supabase access/migration, credential rotation, CVE waiver, or ML/simulation enablement.
- Standing release blockers unchanged: `crickbro-ml` Trivy (`53` unfixed Debian `13.8` HIGH rows), `crickbro-web` CI Trivy rescan pending, `Stage 2` CI re-run pending, Phase 24 archive eligibility `89.7282% < 99.5%`, staging (`mmvsqckeoklyopzjsedi`) backup/PITR/lock/collision/V11–V12/RLS/Auth E2E, production **`NO-GO`**.

---

## 5. Exact Files Added / Modified in Phase 10 (Unstaged, Uncommitted)

| Status | Path | Purpose |
|---|---|---|
| **NEW (untracked)** | `.github/workflows/ml-candidate-assessment.yml` | Manual-only (`workflow_dispatch`) isolated 4-job candidate & Phase 8 CI assessment workflow (`SHA-256: 47222a43...`) |
| **NEW (untracked)** | `docs/release/PHASE10_ML_CANDIDATE_CI_REPORT.md` | Candidate assessment, Chainguard tag/3.15 audit, design & blocker report |
| **NEW (untracked)** | `docs/release/PHASE10_RELEASE_GATE_REVALIDATION.md` | This Phase 8 & boundary revalidation report |
| **PRESERVED (modified tracked)** | `frontend/Dockerfile` *(Phase 8)*, `PlayerMatchupAndTacticalIntegrationTest.java` *(Phase 8)*, `docs/release/CRICKBRO_RELEASE_CANDIDATE.md` *(Phase 5)* | Untouched in Phase 10 |

*(Evidence artifacts stored outside repo under `D:\CrickBro-data\phase10-ml-candidate-ci\`.)*

---

## 6. Final Verdict
**`INSUFFICIENT EVIDENCE — REQUIRED CI BUILD/SCAN FAILED OR NOT COMPLETED`**

*(Local backend `249/249`, random seeds `1..5`, ML `88/88` with PG `17.12`, CI validator `12/12`, isolated workflow check, and secret scan `9/9` + `3,324` files all **PASS**, but **hosted CI Docker builds and Trivy scans for Chainguard, Distroless Debian 13, and Web `nginx 1.30.9` have NOT executed** because Docker/Trivy are unavailable locally and commit/push/dispatch requires separate explicit owner authorization. Production remains **`NO-GO`**.)*
