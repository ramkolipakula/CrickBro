# CrickBro — Phase 14 Chainguard ML Adoption & Python 3.15 Parity Report

**Date:** `2026-12-31`  
**Repository / Branch:** `ramkolipakula/CrickBro` / `release/v1.0.0-rc1`  
**Implementation Commit SHA:** `f111e7b9bd148dcf903c490f9daf7a9ff5cd688b` *(parent `4b2509deffa922fcfc7a1ebe1a2822da7b36a4de`; `main` unchanged @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`)*  
**Draft PR:** [`#2`](https://github.com/ramkolipakula/CrickBro/pull/2) (`open`, `draft: true`, `base: main`, `merged: false`)  
**Hosted Stage 5 Run:** [`52891810593`](https://github.com/ramkolipakula/CrickBro/actions/runs/52891810593) — **`completed / success` (`5/5` jobs GREEN)**  
**Hosted Stage 2 Run:** [`52891774062`](https://github.com/ramkolipakula/CrickBro/actions/runs/52891774062) — **`completed / success` (`9/9` jobs GREEN)**  
**Evidence Directory:** `D:\CrickBro-data\phase14-chainguard-adoption\`

---

## 1. Executive Summary

CrickBro **`Stage 5 Release Build & Security Gate`** passed **`100%` GREEN (`5/5` jobs, all `3` fail-closed Trivy scans `0` CRITICAL / `0` HIGH, `GITLEAKS_SARIF_COUNT=0`, `0` `.trivyignore` waivers, `ignore-unfixed: false` intact)** for the first time, with **full `Python 3.12.16` + `Python 3.15.3` × `PostgreSQL 16.16` + `PostgreSQL 17.12` integration parity** and **live read-only smoke tests for BOTH `crickbro-ml` (`/health`) and `crickbro-web` (`/healthz`)**.

> **Governance Reminder:** A `Stage 5` pass does **NOT** clear Phase 24 archive eligibility (`89.7282% < 99.5%`), staging (`mmvsqckeoklyopzjsedi`) gates, or production deployment approval. **Production remains `NO-GO`. `ML=OFF`, `TOURNAMENT_SIM=OFF`.**

---

## 2. Authoritative Chainguard Digest Verification & Rolling-Tag Risk (`2026-12-31`)

Direct anonymous registry manifest check (`registry_and_setup_python_check.json`):

| Reference | HTTP Status | Full Immutable Digest | Platforms | Notes |
|---|---:|---|---|---|
| **Adopted Runtime (`p13_runtime_digest`)** | **`200`** | `sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86` | `linux/amd64`, `linux/arm64` | Phase 13 validated `Python 3.15.3` / `wolfi 20230201` / `glibc 2.44` |
| **Adopted Builder (`p13_builder_digest`)** | **`200`** | `sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb` | `linux/amd64`, `linux/arm64` | Phase 13 validated `latest-dev` |
| Moving `:latest` on `2026-12-31` | `200` | `sha256:eab23edc9a9c42351600f625c2270b784dd114dc90af8f0ae3ec37436f9f6af9` | `linux/amd64`, `linux/arm64` | **Rotated overnight** — NOT adopted without fresh validation |
| Moving `:latest-dev` on `2026-12-31` | `200` | `sha256:b9cabe396188a17d474a24306eef77ae8301e4364fa4f6104eec458ffb99eb10` | `linux/amd64`, `linux/arm64` | **Rotated overnight** — NOT adopted without fresh validation |
| `cgr.dev/chainguard/python:3.12` | **`404`** | *(unavailable)* | — | Paid tier required for pinned `:3.12` tags |

- **Rolling-tag risk explicitly documented:** Chainguard's free public tier serves rolling `:latest`/`:latest-dev` tags only, and those tags **already rotated within 48 hours**. Pinning full `@sha256:...` digests freezes builds reproducibly today, **but** any future digest bump must update builder + runtime digests together, re-validate the Python minor version, and pass Trivy + `PG 16/17` CI.

---

## 3. Exact Code / CI Changes (`f111e7b9bd148dcf903c490f9daf7a9ff5cd688b`)

1. **`ml/Dockerfile`:** Switched from `python:3.12-slim@sha256:df5f432e...` (`53` unfixed Debian `13.8` HIGH CVEs) to the exact Phase 13 validated Chainguard digests above; `USER 10001:10001`, `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false`, `--workers 1`, exec-form `RUN` (full native stack + `LogisticRegression` & `HistGradientBoostingClassifier` fit/predict smoke), exec-form `HEALTHCHECK`, `ENTRYPOINT []`, exec-form `CMD`, zero shell/pkg-mgr/tests in runtime, zero build secrets.
2. **`.github/workflows/ci.yml`:** Expanded `ml` job to `matrix: python-version: ['3.12', '3.15']` (artifacts `ml-pytest-report-py3.12` / `py3.15`); expanded `postgres-matrix` to `pg-version: ['16', '17'] × python-version: ['3.12', '3.15']` (`4` fail-closed SCRAM cells).
3. **`.github/workflows/release-build.yml`:** Retained `Python 3.12` ML checks and added `Python 3.15` ML checks; expanded `postgres-matrix` to `pg-version: ['16', '17'] × python-version: ['3.12', '3.15']`; upgraded ML smoke to `--read-only --tmpfs /tmp:64m --network --internal` asserting BOTH `ml_enabled: false` and `tournament_sim_enabled: false`; added proven live `--read-only` Web `nginx` HTTP `/healthz` smoke test (`USER 101`, `"ok"`); added `trivy-ml.json` + `image-inspect-*.json` archival export right before the unchanged fail-closed `exit-code: '1'` `trivy-ml` gate.

- **Unmodified boundaries:** `ml/pyproject.toml` (`requires-python = ">=3.11"` discrepancy with `numpy`/`scipy`/`scikit-learn` `>=3.12` documented, NOT blindly bumped to `3.15`), `ml/.dockerignore`, `ml-candidate-assessment.yml` (untouched; won't fire unless modified — remove temp `push` trigger in a separate cleanup PR), `frontend/Dockerfile` (`nginx 1.30.9` digest intact), `.trivyignore` (`0` active entries), `MatchEngine.java`, `WinProbabilityService.java`, `V1`–`V12`.

---

## 4. Complete Local & Hosted Test & Integration Results

### 4.1 Local Verification (Before Commit)
| Check | Result | Exit Code |
|---|---|---:|
| `scripts/test_ci_workflow_integrity.py` | **`12/12 PASS`**, `0` errors, `0` warnings | `0` |
| `scripts/test_local_secret_scan.py` | **`9/9 PASS`** | `0` |
| `scripts/run_local_secret_scan.py` | **`3,330` files, `0` real secrets, `6` allowlisted FPs** | `0` |
| ML `pytest` (`CRICKBRO_REQUIRE_PG_TESTS=true`, PG `17.12`, Python `3.14.7`) | **`88/88 PASS`** (`207` warnings, `46.17 s`) | `0` |
| Local `docker` / `trivy` / `gitleaks` / `flutter` | Unavailable locally — **verified on hosted CI below** | — |

### 4.2 Hosted Stage 5 (`52891810593`) — **`completed / success` (`5/5` jobs)**
| Check / Job | Exact Result |
|---|---|
| `Secret scan repository (Gitleaks v2.3.9)` | **`success`**, **`GITLEAKS_SARIF_COUNT=0`** |
| `Protected engine & V1-V10 SHA-256 baseline` | **`success`** |
| `Backend (./mvnw clean verify + JAR leak check)` | **`249` run, `0` fail, `0` err, `7` skipped** (`Tier2HistoricalIngestionTest`), `BUILD SUCCESS` (`01:30 min`), `embedded-postgres\|zonky` absent **`PASS`** |
| `Python 3.12.16 ML bytecode & tests` | **`84 passed, 4 skipped, 206 warnings` (`18.80 s`)** *(4 PG tests run in `postgres-matrix`)* |
| `Python 3.15.3 ML bytecode & tests` | **`84 passed, 4 skipped, 206 warnings` (`17.98 s`)** *(4 PG tests run in `postgres-matrix`)* |
| `Flutter (3.50.4)` | **`116 tests passed`**, `84` info analyze issues, HTTPS `build/web` `PASS`, loopback check **`PASS`** |
| `ML / simulation / polling default-off` | **`success`** |
| `Smoke-test ML /health (read-only, internal net, 10001:10001)` | **`success`** — `"status":"ok", "ml_enabled":false, "tournament_sim_enabled":false` |
| `Smoke-test Web /healthz (read-only, tmpfs, USER 101)` | **`success`** — `http://127.0.0.1:8080/healthz` returned `"ok"` |
| `postgres-matrix (16, 3.12)` (`PG 16.16`, `SCRAM`, `V1–V12`, `BAD_GRANTS=0`) | **`4 passed in 1.36 s`** |
| `postgres-matrix (16, 3.15)` (`PG 16.16`, `SCRAM`, `V1–V12`, `BAD_GRANTS=0`) | **`4 passed in 1.00 s`** |
| `postgres-matrix (17, 3.12)` (`PG 17.12`, `SCRAM`, `V1–V12`, `BAD_GRANTS=0`) | **`4 passed in 1.19 s`** |
| `postgres-matrix (17, 3.15)` (`PG 17.12`, `SCRAM`, `V1–V12`, `BAD_GRANTS=0`) | **`4 passed in 1.11 s`** |

### 4.3 Hosted Stage 2 (`52891774062`) — **`completed / success` (`9/9` jobs)**
- `integrity`, `backend`, `frontend`, `ml (3.12)` (`88` total: `84` pass / `4` skip, `18.735 s`), `ml (3.15)` (`88` total: `84` pass / `4` skip, `16.046 s`), `postgres-matrix (16, 3.12)` (`4 passed, 1.28 s`), `postgres-matrix (16, 3.15)` (`4 passed, 1.94 s`), `postgres-matrix (17, 3.12)` (`4 passed, 1.58 s`), `postgres-matrix (17, 3.15)` (`4 passed, 1.50 s`) — **ALL `success`**.

---

## 5. Built Image Digests & Trivy `0.70.0` Results (`ignore-unfixed: false`, `CRITICAL,HIGH`, `0` Waivers)

*(MEDIUM/LOW severities are not emitted under the unchanged `CRITICAL,HIGH` policy.)*

| Image (`:sha-f111e7b9...`) | Built Image ID (`amd64`) | Size | User | OS & Scanned Pkgs | CRIT | HIGH | Secrets | Gate |
|---|---|---:|---|---|---:|---:|---|---|
| **`crickbro-backend`** | `sha256:917d7b410eee117d24fc6ecf5112eb17e2162b7382b3ea680d1a9f63cce6ba3f` | `146.8 MB` | `10001:10001` | `alpine 3.24.4` (`pkg_num=73`) + `app/app.jar` | **`0`** | **`0`** | `'-'` | **`PASS`** |
| **`crickbro-ml`** | `sha256:8444feb9eca5a879e39935def3801091916eecf931b509e93b2e1e5ba95fa87d` | `129.0 MB` | `10001:10001` | **`wolfi 20230201` (`pkg_num=35`)** + `python-pkg` | **`0`** | **`0`** | **`0`** | **`PASS`** |
| **`crickbro-web`** | `sha256:f9bfab6a0a9b7d946037f404a3b07e1b652517a5391638ebebbc4f7b5938f582` | `29.3 MB` | `101` | `alpine 3.24.4` (`pkg_num=21`) | **`0`** | **`0`** | `'-'` | **`PASS`** |

### Uploaded Release Artifact Checksums (`crickbro-release-sha-f111e7b9bd148dcf903c490f9daf7a9ff5cd688b`, `61.5 MB`)
```text
24600d074353778c94a09334790f7f35e5d017c0741a05b7469e64f6d12d1d16  backend/target/crickbro-backend-1.0.0-SNAPSHOT.jar
b0a22e7d11c28abed53b5d1abdc24d63dbf8d1ec1c3e9329ef8505bd35d3b14f  frontend/build/web/main.dart.js
e873aefbc4ef2feea171d561d5cadb13f354203f71fc8863196025313f3a0c88  scripts/supabase_bootstrap_roles.sql
bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176  backend/src/main/resources/db/migration/V11__tier1_identity_tiebreaker_provenance.sql
1756a2e47e44ae35f44a602c71932f3ceffd95ef0c4c349d977807ad65a1f08d  backend/src/main/resources/db/migration/V12__tier2_replacements_revised_balls_outcome_method.sql
```

*(Also uploaded: `gitleaks-results.sarif` [`0` findings] and `crickbro-security-evidence-sha-f111e7b9...` [`image-inspect-backend-ml.json`, `image-inspect-web.json`, `trivy-ml.json`].)*

---

## 6. Known Limitations & Remaining Blockers
1. **Chainguard free-tier rolling tag:** Digest pinning prevents silent drift; future updates require deliberate dual-digest bumps + CI/Trivy revalidation (or paid Chainguard `:3.12` tags).
2. **`ml/` dependency lockfile absent** and `ml/pyproject.toml:9` still says `requires-python = ">=3.11"` (while resolved `numpy`/`scipy`/`scikit-learn` require `>=3.12`; `8/31` packages omit `3.15` trove classifier, though all pass full `3.15.3` tests + PG `16`/`17` SCRAM).
3. **`Tier2HistoricalIngestionTest` (`7` skipped in Linux CI)** because external Cricsheet archive `.zip` fixtures are not committed to GitHub.
4. **Upstream SQLite `CVE-2026-154739`/`-154740`:** Trivy `wolfi` reports `0` findings on `sqlite-libs 3.55.0-r0` (and `crickbro_ml` never uses SQLite at runtime).
5. **Cleanup debt (separate PR/commit):** Remove the temporary `push` trigger from `.github/workflows/ml-candidate-assessment.yml` (untouched in Phase 14 per scope).
6. **Unresolved non-CI release gates:** Phase 24 archive eligibility **`89.7282% < 99.5%`**, staging Supabase (`mmvsqckeoklyopzjsedi`) backup/PITR/live locks/collisions/V11–V12/RLS/Auth E2E, `ML=OFF`, `TOURNAMENT_SIM=OFF`, **Production: `NO-GO`**.
