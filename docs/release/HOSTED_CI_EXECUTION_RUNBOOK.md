# CrickBro — Hosted CI Execution Runbook (Owner Authorization Required — NOT Executed)

**Date:** `2026-12-28`  
**Remote:** `origin` → `https://github.com/ramkolipakula/CrickBro.git`  
**Current Local Branch / HEAD:** `main` @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5` *(uncommitted RC working tree; zero branches created, zero pushes executed)*  
**Branch Protection / Required Status Checks:** **`NOT INSPECTABLE LOCALLY`** (`gh` CLI unavailable; verify in GitHub repo `Settings → Branches` before enabling merges).

---

## 1. Branch & Commit to Test
1. **First complete owner governance decision** in [V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md](V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md) (Option A / B / C).
   - If Option B or C is chosen, revert the corresponding migration/code/CI assertions **before** creating the branch.
2. **Release review branch name:** `release/v1.0.0-rc1` (never push directly to `main`).
3. **Commit scope:** Commit ONLY reviewed application code, tests, workflows, scripts, approved migrations (`V11`/`V12` if Option A), and release docs. **NEVER stage `.env` or `D:\CrickBro-data\`.**
4. **Exact commit tested:** Record the new commit SHA produced on `release/v1.0.0-rc1` (child of `7349a304d4693e99bc584ef293ff5cec8b7f20c5`).

---

## 2. Workflows & Triggers
| Workflow | File | Triggers | Jobs Expected |
|---|---|---|---|
| **CrickBro Stage 2 CI** | `.github/workflows/ci.yml` | `pull_request` → `main`, `push` → `main`, `workflow_dispatch` | `integrity`, `ml`, `backend`, `postgres-matrix (16)`, `postgres-matrix (17)`, `frontend` |
| **CrickBro Stage 5 Release Build & Security Gate** | `.github/workflows/release-build.yml` | `workflow_dispatch`, `push` → `main`, `tags: ["v*"]` | `verify-and-scan`, `postgres-matrix (16)`, `postgres-matrix (17)` |

*Note: Open a **draft Pull Request** from `release/v1.0.0-rc1` → `main` to trigger `ci.yml`, and trigger `release-build.yml` manually via **`workflow_dispatch`** targeting `release/v1.0.0-rc1`.*

---

## 3. Required Repository Secrets (NAMES ONLY) & Permissions
- **Secrets needed for hosted CI:**
  - `GITHUB_TOKEN` (automatically provisioned by GitHub Actions; **no custom Supabase/prod secrets required for CI!**)
  - Optional: `GITLEAKS_LICENSE` (only if repo becomes a commercial/org repo requiring a Gitleaks license).
- **Do NOT add production or live Supabase credentials to `ci.yml` or `release-build.yml`.**
- **Workflow permissions:**
  - `ci.yml`: default read-only `contents: read`.
  - `release-build.yml`: `verify-and-scan` declares `contents: read`, `security-events: write`.

---

## 4. Required Green Status Checks (Acceptance Gate)
- `ci.yml`:
  1. `integrity` (12 protected SHA-256 hashes, default-off flags, contiguous `V1..V12`)
  2. `ml` (`pytest -v --junitxml=pytest-junit.xml`)
  3. `backend` (`./mvnw clean verify`)
  4. `postgres-matrix (16)` (PG `16`, SCRAM, pre/post bootstrap, `V1`–`V12`, `search_path`, `BAD_GRANTS=0`, `CRICKBRO_REQUIRE_PG_TESTS=true`, `test_postgres_integration.py`)
  5. `postgres-matrix (17)` (same on PG `17`)
  6. `frontend` (`flutter pub get`, `analyze`, `test --coverage`, HTTPS `--release` build, `0` loopback grep)
- `release-build.yml` (`workflow_dispatch` on `release/v1.0.0-rc1`):
  1. `verify-and-scan` (`gitleaks`, protected 12 SHA-256, backend `clean verify`, `embedded-postgres|zonky` absent, ML tests, Flutter HTTPS release + `0` loopback, 3 Docker builds, UID `10001` & ML `/health` smoke, 3× `trivy-*` HIGH/CRITICAL fail + `always()` guard, `release-artifacts.sha256` upload)
  2. `postgres-matrix (16)` & `postgres-matrix (17)`

---

## 5. How to Inspect Failures, Artifacts & Action Pins
1. **Failed jobs:** In GitHub UI → `Actions` → select run → expand failed job & step. Re-verify `postgres-matrix` apt/PGDG logs if Ubuntu runner repos shifted. Download `ml-pytest-report`, `backend-test-reports`, or `frontend-coverage-report` even on failed runs (`if: ${{ always() }}`).
2. **Uploaded artifacts & retention:**
   - `ci.yml` (`14` days): `ml-pytest-report`, `backend-test-reports`, `frontend-coverage-report`.
   - `release-build.yml` (`30` days): `crickbro-release-sha-<commit>` (`release-artifacts.sha256` + `crickbro-backend-1.0.0-SNAPSHOT.jar`). Verify SHA-256 of the downloaded JAR matches `release-artifacts.sha256` locally (`sha256sum -c`).
3. **Immutable action references check:**
   - `gitleaks/gitleaks-action@ff98106e4c7b2bc287b24eaf42907196329070c7 # v2.3.9` (verified via GitHub API `2025-04-17`)
   - `aquasecurity/trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25 # v0.36.0`
   - *(Note: `actions/checkout@v4`, `setup-java@v4`, `setup-python@v5`, `upload-artifact@v4`, `cache@v4`, `subosito/flutter-action@v2` remain major-tag refs — optional future pinning pass.)*

---

## 6. Hosted-CI Acceptance Criteria
Hosted CI is **ACCEPTED** only when: (a) every check listed in Section 4 concludes `success` on the exact release-candidate commit SHA, (b) `0` HIGH/CRITICAL Trivy vulnerabilities and `0` Gitleaks secrets remain, (c) uploaded `release-artifacts.sha256` matches the downloaded JAR, and (d) ML/tournament sim/polling remain `false`. Passing hosted CI **still does not authorize staging or production deployment** (`BLK-002` remains separate).
