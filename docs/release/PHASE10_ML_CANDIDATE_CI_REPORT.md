# CrickBro — Phase 10 Isolated ML Candidate CI Assessment Report

**Date:** `2026-12-30`  
**Branch / HEAD (Unchanged):** `release/v1.0.0-rc1` @ `71d01c39bab4bbd4636ae6e00d243cd0f5f232d8` (`main` @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`)  
**Isolated Workflow Prepared (NOT Committed / NOT Pushed / NOT Dispatched):** `.github/workflows/ml-candidate-assessment.yml` (`SHA-256: 47222a431d95be7671eb8f01ff41a61cfddf10784af1cc08b0b95bce158177a7`)  
**Companion Revalidation Report:** [PHASE10_RELEASE_GATE_REVALIDATION.md](PHASE10_RELEASE_GATE_REVALIDATION.md)  
**Evidence Directory:** `D:\CrickBro-data\phase10-ml-candidate-ci\`

---

## 1. Execution Scope & Authorization Status

- **Local tool availability:** `docker` **ABSENT**, `trivy` **ABSENT**, `gitleaks` **ABSENT**, `gh` **ABSENT**, `actionlint` **ABSENT**, `yamllint` **ABSENT**, `shellcheck` **ABSENT**; `python` (`3.14.7`), `psql` (`17.12`), `java` (`17.0.21`), `mvnw.cmd` **PRESENT**.
- **Authorization boundary:** This phase explicitly authorizes **preparation and isolated candidate assessment only** — **no** commit, push, PR #2 update, or hosted GitHub Actions dispatch is authorized.
- **Consequence:** Because Docker/Trivy are absent locally **and** running an isolated GitHub Actions workflow requires a separately authorized commit/push/dispatch, **neither candidate image has been built or Trivy-scanned yet.** Every locally executable check (anonymous registry policy check, full 31-package PyPI `cp315`/`cp313` compatibility matrix, runtime source audit, isolated workflow authoring + structural validation, ML `pytest` `88/88` with PG `17.12`, backend `clean verify` `249/249`, random seeds `1..5`, CI validator, secret scan) was executed and recorded below.

---

## 2. Isolated CI-Only Workflow Design (Zero Impact on Production Gate)

Created standalone, **manual-only** (`on: workflow_dispatch`) workflow `.github/workflows/ml-candidate-assessment.yml` (`permissions: contents: read`):

- **Zero edits** to `ml/Dockerfile`, `.github/workflows/ci.yml`, `.github/workflows/release-build.yml`, `.trivyignore`, `MatchEngine.java`, `WinProbabilityService.java`, or `V1`–`V12`.
- **Zero** `continue-on-error: true`, `|| true`, `set +e`, `.trivyignore` waivers, or `ignore-unfixed: true`.
- **Exact pinned scanner parity:** `aquasecurity/trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25 # v0.36.0`, `severity: 'CRITICAL,HIGH'`, `vuln-type: 'os,library'`, `scanners: 'vuln,secret'`, `ignore-unfixed: false`, `exit-code: '1'` (preceded by an `exit-code: '0'` JSON export step purely to preserve full machine-readable Trivy output even when the fail-closed gate rejects the image).
- **4 isolated jobs:**
  1. `candidate-chainguard` (`cgr.dev/chainguard/python:latest-dev@sha256:c6925a0e...` → `cgr.dev/chainguard/python:latest@sha256:07604424...`)
  2. `candidate-distroless-debian13` (`python:3.13-slim-trixie@sha256:8ecf205d...` → `gcr.io/distroless/python3-debian13:nonroot@sha256:ea9e3457...`)
  3. `revalidate-phase8-web` (`frontend/Dockerfile`, asserts all 6 prior `nginx` CVEs absent from Trivy JSON)
  4. `revalidate-phase8-backend` (`./mvnw -B clean verify` + `PlayerMatchupAndTacticalIntegrationTest` seeds `1..5`)
- **Runtime security assertions in both ML candidate jobs:** `USER 10001:10001`, `--read-only --tmpfs /tmp:size=64m,mode=1777`, `--network <internal>` (`docker network create --internal`, zero published ports), `/health` asserts `"ml_enabled": false` and `"tournament_sim_enabled": false`, full import check (`crickbro_ml.app`, `crickbro_ml.db`, `uvicorn`, `fastapi`, `pydantic`, `numpy`, `scipy`, `sklearn.ensemble`, `sklearn.linear_model`, `sklearn.calibration`, `joblib`, `psycopg2`), native library metadata dump (`scikit_learn.libs/*`), shell/pkg-mgr absence flags, `psycopg2` SCRAM connection test against disposable `postgres:17` service container (`SHOW password_encryption == 'scram-sha-256'`), and `pytest` inside candidate `test-stage`.
  - *Test-harness limitation documented transparently:* `ml/tests/test_postgres_integration.py` invokes local `initdb`/`pg_ctl` binaries, which are intentionally **absent** from minimal/distroless container images; therefore candidate `test-stage` runs `-k "not test_postgres_integration"` while direct `psycopg2` SCRAM verification runs against the `postgres:17` service container (and the full `4/4` `test_postgres_integration.py` remains fail-closed in `ci.yml` / `release-build.yml` `postgres-matrix` on PG `16` and `17`).
- **Structural validation (`validate_candidate_workflow.py`):** `WORKFLOW_YAML_CHECK=PASS` — `4` jobs, `6` pinned Trivy steps (`3` JSON exports + `3` fail-closed `exit-code: '1'` gates), balanced `${{ }}`, `0` tabs, `0` swallowed errors. *(Not a substitute for `actionlint` or hosted GitHub Actions execution — `actionlint` is absent locally.)*

---

## 3. Candidate Provenance, Reproducibility & Compatibility Matrix

| Property | **Chainguard Wolfi (`latest`)** | **Google Distroless (`python3-debian13:nonroot`)** | **Current Baseline (`python:3.12-slim`)** |
|---|---|---|---|
| **Runtime Digest (Verified `2026-12-30`)** | `sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86` | `sha256:ea9e345788506e3b546f48ac256f461ab4c98bd08360878ae27fb1ec500304f0` | `sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76` |
| **Builder Digest** | `latest-dev`: `sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb` | `python:3.13-slim-trixie`: `sha256:8ecf205d1da0963036b80808e1d91b2a92c6eb305ecf9e663b5b4934e33d0f1f` | Same as runtime |
| **OS / libc / Packages** | Wolfi rolling, `glibc 2.44-r41`, `35` APK pkgs (`27.0 MB`), built `2026-12-29T20:21:10Z` | Debian `13.8` (`trixie`), `glibc 2.41-12+deb13u6`, `38` dpkg pkgs (`21.5 MB`) | Debian `13.8` (`trixie`), `glibc 2.41-12+deb13u6` (`41.3 MB`) |
| **Python Minor Version** | **`3.15.3`** (`3.15.3_git20261225-r0`) | **`3.13.5`** (`3.13.5-2+deb13u5`) | `3.12` (matches CI) |
| **Architectures** | `linux/amd64`, `linux/arm64` | `linux/amd64`, `linux/arm64` (multi-arch index) | `8` Linux archs |
| **Runtime Shell / Pkg Mgr** | **None** | **None** | Yes (`sh`, `apt`, `dpkg`, `perl`) |
| **OpenMP / C++ Libs** | `libstdc++`/`libgcc 16.2.0-r5`; **no `libgomp` APK** (relies on wheel `scikit_learn.libs`) | **`libgomp1`, `libstdc++6`, `libgcc-s1` (`14.2.0-19`) included** | Included |
| **Trivy Scan Status** | **`NOT EXECUTED`** (`UNVERIFIED`; check `sqlite-libs 3.55.0-r0` vs `CVE-2026-154739`/`-154740`) | **`NOT EXECUTED`** (`UNVERIFIED`; expected `>=14` unfixed HIGH rows retained) | **FAIL (`53` HIGH, `0` CRIT, `0` Python, Run `52700685169`)** |
| **Container Build / `/health` / Import / PG17 SCRAM Smoke** | **`NOT EXECUTED`** (awaiting authorized CI run) | **`NOT EXECUTED`** (awaiting authorized CI run) | `PASS` in Run `52700685169` |
| **Reproducibility / Tag Policy** | **BLOCKED (free tier):** rolling `:latest` only (`3.12`–`3.15` all return `HTTP 404`) | High (follows Debian `13` regular support to `2028-08-09`, LTS `2030-06-30`) | High (official `3.12-slim-trixie`, Debian `13` to `2028-08-09`) |

---

## 4. Deep Chainguard Assessment (Task 6)

### 4.1 Free-Tier Reproducible Python `3.12` Availability — **BLOCKED**
Direct anonymous registry manifest probes (`D:\CrickBro-data\phase10-ml-candidate-ci\chainguard_tag_and_pypi_matrix.json`, `2026-12-30`):

| Reference | HTTP Status | Result |
|---|---:|---|
| `cgr.dev/chainguard/python:3.12` | **`404`** | `MANIFEST_UNKNOWN` |
| `cgr.dev/chainguard/python:3.12-dev` | **`404`** | `MANIFEST_UNKNOWN` |
| `cgr.dev/chainguard/python:3.13` | **`404`** | `MANIFEST_UNKNOWN` |
| `cgr.dev/chainguard/python:3.14` | **`404`** | `MANIFEST_UNKNOWN` |
| `cgr.dev/chainguard/python:3.15` | **`404`** | `MANIFEST_UNKNOWN` |
| `cgr.dev/chainguard/python:latest` | **`200`** | `sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86` (`Python 3.15.3`) |
| `cgr.dev/chainguard/python:latest-dev` | **`200`** | `sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb` |

- **Finding:** **No reproducible, maintained Python `3.12` Chainguard tag exists on the free public tier.** Obtaining pinned `:3.12` tags requires a **paid Chainguard subscription**. Pinning `:latest` by immutable digest locks the current `3.15.3` build (`2026-12-29`), but future security rebuilds will force minor-version upgrades (e.g., `3.15 → 3.16`) without staying on `3.12`.

### 4.2 Python `3.15.3` Full 31-Package Compatibility Audit (PyPI Metadata)
Probed all `29` third-party runtime deps from Run `52700685169` plus `pytest 9.1.1` and `httpx 0.29.0` (`chainguard_tag_and_pypi_matrix.json`):

- **`31/31` packages have `cp315` `manylinux` `x86_64` AND `aarch64` wheels** (or `py3-none-any`/`abi3`) — `0` wheel gaps.
- **`23/31` explicitly declare `Python :: 3.15` trove classifier.**
- **`8/31` do NOT declare a `3.15` classifier** *(runtime behavior MUST be verified by tests, NOT assumed from wheel presence!)*:
  - Native compiled (`3`): **`httptools 0.9.0`**, **`pydantic-core 2.50.5`**, **`uvloop 0.24.0`**
  - Pure Python (`5`): `click 8.5.1`, `cloudpickle 3.1.3`, `h11 0.16.0`, `joblib 1.6.0`, `httpx 0.29.0`
- **Bonus metadata finding (`ml/pyproject.toml:9`):** `numpy 2.6.0`, `scikit-learn 1.10.0`, and `scipy 1.18.1` declare **`Requires-Python: >=3.12`**, whereas `ml/pyproject.toml:9` still says `requires-python = ">=3.11"`. *(Further confirms `distroless/python3-debian12` `Python 3.11.2` is incompatible with current resolved versions.)*
- **Wheel availability ≠ compatibility:** Neither `Python 3.15.3` nor `Python 3.13.5` has executed `ml/tests` (`88/88`), `uvicorn`/`uvloop`/`httptools` live serving, or `scikit-learn` bundled `libgomp` loading inside a container yet.

### 4.3 Runtime Source Assumptions Audit (`ml/src/crickbro_ml/*.py`)
Searched all `.py` modules under `ml/src/crickbro_ml/` for `subprocess`, `os.system`, `os.popen`, `shutil.which`, `sqlite3`, `apt-get`, `dpkg`, `apk `, `/bin/sh`, `/bin/bash`, `pip install`, `pkg_resources`, `distutils`, `imp`, `ctypes`: **`0` matches.** Runtime Python code has **zero** shell, package-manager, or SQLite dependencies.

---

## 5. Exact Trivy & Build Findings Summary

| Candidate | Resolved Build / Scan Result |
|---|---|
| `cgr.dev/chainguard/python:latest` | **`NOT EXECUTED — Docker/Trivy unavailable locally; hosted CI dispatch not authorized`** |
| `gcr.io/distroless/python3-debian13:nonroot` | **`NOT EXECUTED — Docker/Trivy unavailable locally; hosted CI dispatch not authorized`** |
| `python:3.12-slim` (baseline, Run `52700685169`) | **FAIL — `53` HIGH (`16` unique, `52` `affected`, `1` `fix_deferred`, `0` fixed, `0` CRIT, `0` Python CVEs)** |

---

## 6. Final Phase 10 Verdict & Next Authorized Action

### Verdict
**`INSUFFICIENT EVIDENCE — REQUIRED CI BUILD/SCAN FAILED OR NOT COMPLETED`**

### Recommended Next Owner Decision
1. Authorize **commit + push of the isolated workflow `.github/workflows/ml-candidate-assessment.yml`** (plus Phase 8's 2 already-verified fixes in `frontend/Dockerfile` and `PlayerMatchupAndTacticalIntegrationTest.java`, if desired) and **manual `workflow_dispatch`** on `release/v1.0.0-rc1` (no merge, no `main` push, no `ml/Dockerfile` change, no Trivy waiver).
2. Inspect the resulting uploaded Trivy JSON/table artifacts and `pytest` / `/health` / `SCRAM` logs across all 4 isolated jobs:
   - If **`chainguard/python:latest`** reports `0` HIGH/CRITICAL and passes `pytest` + `/health` + `libgomp` + `SCRAM`, weigh the Python `3.15.3` / free-tier rolling-tag trade-off (or purchasing pinned `:3.12` Chainguard tags) before authorizing any edit to `ml/Dockerfile`.
   - If **`chainguard/python:latest`** fails on `sqlite-libs 3.55.0-r0` (`CVE-2026-154739`/`-154740`) and **`distroless/python3-debian13`** retains `14` unfixed Debian `13.8` rows, remain on `python:3.12-slim` (or harden to `distroless/python3-debian13` once upstream patches land) while keeping production **`NO-GO`** and `Stage 5` fail-closed.
