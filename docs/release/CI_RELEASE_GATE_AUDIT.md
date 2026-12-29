# CrickBro — CI Release Gate Audit (`BLK-003`)

**Date:** `2026-12-28`  
**Repository:** `ramkolipakula/CrickBro` | **Branch:** `main` | **HEAD:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Remote CI Status:** **`NOT EXECUTED / BLOCKED`** — working tree changes are uncommitted and unpushed (no push authorized), and `gh` CLI is **not installed** on this workstation to query historical hosted GitHub Actions runs.  
**Local Workflow Validation Status:** **YAML valid (PyYAML `safe_load` PASS)**; local equivalents executed where host tools exist.

---

## 1. Workflow Coverage Audit (`.github/workflows/ci.yml` & `release-build.yml`)

| Required Coverage Item | `ci.yml` Status | `release-build.yml` Status | Local Execution Equivalent | Hosted GitHub Actions Status |
|---|---|---|---|---|
| PostgreSQL `16` SCRAM integration | **Configured** (`postgres-matrix`, `pg-version: '16'`, PGDG + `policy-rc.d`) | **Added** (`postgres-matrix`, `pg-version: '16'`) | **BLOCKED** (PG `16` absent locally) | **NOT RUN** (push required) |
| PostgreSQL `17` SCRAM integration | **Configured** (`postgres-matrix`, `pg-version: '17'`, PGDG + `policy-rc.d`) | **Added** (`postgres-matrix`, `pg-version: '17'`) | **PASS** (PG `17.12` SCRAM drill + `test_postgres_integration.py`) | **NOT RUN** (push required) |
| Real DB integration tests (not unit-only) | **PASS (YAML)** (`CRICKBRO_REQUIRE_PG_TESTS: 'true'`, `pytest -v tests/test_postgres_integration.py`) | **Added** (same fail-closed env + command) | **PASS** (PG `17.12`) | **NOT RUN** |
| Flyway `V1`–`V12` applied in order on disposable DB | **PASS (YAML)** (`sort -V` + `ON_ERROR_STOP=1` + contiguous `1..12` check in `integrity`) | **Added** (`postgres-matrix`) | **PASS** (`18/18` CRC32 + Embedded PG `14.15` + PG `17.12`) | **NOT RUN** |
| Bootstrap role / `search_path` / `0` bad grants checks | **PASS (YAML)** (pre- and post-`V1`–`V12` bootstrap + `SHOW search_path` + `BAD_GRANTS=0`) | **Added** (`postgres-matrix`) | **PASS** (PG `17.12`) | **NOT RUN** |
| Backend `clean verify` (JDK `21`) | **PASS (YAML)** (`./mvnw clean verify`) | **PASS (YAML)** (`./mvnw clean verify` + `embedded-postgres`/`zonky` absence check) | **PASS** (JDK `17.0.21` — see `DEF-005`) | **NOT RUN** |
| ML `pytest` with required PG tests | Unit job runs `pytest -v`; `postgres-matrix` enforces `CRICKBRO_REQUIRE_PG_TESTS=true` | Unit step runs `compileall` + `pytest -v`; `postgres-matrix` enforces `CRICKBRO_REQUIRE_PG_TESTS=true` | **PASS** (`CRICKBRO_REQUIRE_PG_TESTS=true`, PG `17.12`) | **NOT RUN** |
| Flutter analyze, tests & HTTPS release build | **Upgraded** (`flutter build web --release` + `0` loopback grep; pinned `3.50.4`) | **Upgraded** (added `0` loopback grep; pinned `3.50.4`) | **PASS** (Flutter `3.50.2` — see `DEF-005`) | **NOT RUN** |
| Docker image builds (`backend`, `ml`, `web`) | N/A (release workflow) | **PASS (YAML)** (`sha-${{ github.sha }}` immutable tags + UID `10001` & `/health` smoke) | **BLOCKED** (Docker absent locally) | **NOT RUN** |
| Trivy image scans (`CRITICAL,HIGH`, no silent skip) | N/A (release workflow) | **PASS (YAML)** (pinned `aquasecurity/trivy-action@ed142fd0...`, `always()` assert) | **BLOCKED** (Trivy absent locally) | **NOT RUN** |
| Gitleaks secret scan | N/A (release workflow) | **Present (`gitleaks/gitleaks-action@v2`)** — **unpinned major tag** *(risk documented; do not invent SHA)* | **Local regex scan PASS** (Gitleaks CLI absent) | **NOT RUN** |
| Release artifact checksums & retention | N/A | **Added** (`release-artifacts.sha256` + `actions/upload-artifact@v4`, 30 days) | **PASS** (`ARTIFACT_CHECKSUMS.txt`) | **NOT RUN** |
| Protected-file SHA-256 baseline (`MatchEngine`, `WinProbabilityService`, `V1`–`V10`) | **Added** (`integrity` job + `postgres-matrix` depends on it) | **Added** (`sha256sum -c` step in `verify-and-scan`) | **PASS** (`12/12` byte-identical) | **NOT RUN** |
| Default-off ML / tournament sim / polling checks | **Added** (`integrity` job) | **Present** (`verify-and-scan`) | **PASS** | **NOT RUN** |
| Fail-closed when services unavailable | **PASS (YAML)** (`ON_ERROR_STOP=1`, `CRICKBRO_REQUIRE_PG_TESTS=true`, `set -euo pipefail`, `always()` Trivy check) | **PASS (YAML)** (same) | **PASS** | **NOT RUN** |

---

## 2. Specific CI Defects Found & Fixed Locally in This Run

1. **Missing PGDG APT repository & `policy-rc.d` guard (`ci.yml`):** Installing `postgresql-16` / `postgresql-17` on Ubuntu runners without PGDG can fail when the runner's default repo lacks that major version, and auto-starting a local PostgreSQL cluster can collide with the Docker service container on port `5432`. **Fixed** in both `ci.yml` and `release-build.yml` by adding PGDG fallback + temporary `/usr/sbin/policy-rc.d` (`exit 101`) removed right after install.
2. **Missing protected-file SHA-256 & contiguous `V1..V12` check:** Added to both `ci.yml` (`integrity` job) and `release-build.yml`.
3. **`ci.yml` `frontend` built non-release bundle without loopback leak check:** Upgraded to HTTPS `--release` build with exact `127.0.0.1|localhost` grep failure gate.
4. **`release-build.yml` lacked PG `16`/`17` SCRAM matrix, loopback check, and artifact checksum retention:** Added `postgres-matrix` job, loopback grep gate, `release-artifacts.sha256` generation, and `actions/upload-artifact@v4`.
5. **Added `workflow_dispatch:` to `ci.yml`** for manual re-runs on a review branch.

---

## 3. Remaining Open CI Gaps / Risks (Honest List)

- **Hosted execution not performed (`BLK-003` remains `BLOCKED`):** Requires owner authorization to ratify `V11`/`V12`, commit to a review branch (e.g. `release/v1.0.0-rc1`), push, and inspect actual GitHub Actions logs.
- **`gitleaks/gitleaks-action@v2` is not pinned to a commit SHA** (unlike `trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25`). Pinning requires verifying the official upstream SHA online (never guessed).
- **Local `gh` CLI unavailable:** Cannot read prior GitHub Actions run history from this workstation.
- **Note on `V11`/`V12`:** The new `ci.yml` contiguous `1..12` check and `release-build.yml` checksums expect `V11` and `V12` to be committed when the branch is pushed. If the owner selects Governance Option B or C, update that assertion accordingly before pushing.
- **Offline PowerShell scripts (`test_supabase_preflight.ps1`, `test_flyway_crc32_compatibility.ps1`):** Executed on Windows locally (`18/18` each), not yet wired into Linux `pwsh` CI steps (future enhancement).
- **Local host tool gaps:** Docker, Trivy, Gitleaks, and PostgreSQL `16` are NOT installed locally; those 4 checks can only execute in hosted CI or on a host with those tools installed.

---

## 4. Branch-Ready Command Sequence (Owner Authorization Required — NOT Executed)

```text
1. Ratify V11/V12 (docs/release/V11_V12_GOVERNANCE_AND_RATIFICATION.md Option A).
2. Create review branch: git checkout -b release/v1.0.0-rc1
3. Stage reviewed files (NEVER stage .env or D:\CrickBro-data\ archives) and commit.
4. Push ONLY release/v1.0.0-rc1 (do NOT push to main directly).
5. Open draft PR -> confirm ALL checks green:
   - ci.yml: integrity, ml, backend, postgres-matrix (16), postgres-matrix (17), frontend
   - release-build.yml (workflow_dispatch): verify-and-scan (gitleaks, trivy-backend, trivy-ml, trivy-web, upload-artifact), postgres-matrix (16), postgres-matrix (17)
6. Optionally pin gitleaks-action to its verified commit SHA.
```
