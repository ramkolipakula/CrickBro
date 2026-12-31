# CrickBro — Hosted GitHub Actions CI Execution & Review Checklist

**Date:** `2026-12-28`  
**Workflows Audited:**
- `.github/workflows/ci.yml` (`CrickBro Stage 2 CI` — 5 jobs: `integrity`, `ml`, `backend`, `postgres-matrix` [PG `16`/`17`], `frontend`)
- `.github/workflows/release-build.yml` (`CrickBro Stage 5 Release Build & Security Gate` — 2 jobs: `verify-and-scan`, `postgres-matrix` [PG `16`/`17`])

**Hosted CI Status:** **`NOT RUN`** *(no push or branch creation authorized)*  
**Local Validator Status:** **`PASS`** (see `D:\CrickBro-data\phase4-independent-audit\ci_workflow_integrity_phase4.log`; **`actionlint`/`yamllint`/`shellcheck` NOT installed locally**)

---

## 1. Phase 4 Workflow Audit Matrix

| Review Dimension | `ci.yml` | `release-build.yml` | Finding / Action |
|---|---|---|---|
| **Triggers** | `workflow_dispatch`, `push: [main]`, `pull_request: [main]` | `workflow_dispatch`, `push: [main]` + `tags: ["v*"]` | **IMPORTANT:** Pushing `release/v1.0.0-rc1` alone will **NOT** auto-trigger either workflow — open a **draft PR to `main`** (triggers `ci.yml`) and run `workflow_dispatch` on `release-build.yml` (if enabled on the default branch or after merge/tag) |
| **Workflow permissions** | **Fixed in Phase 4:** added top-level `permissions: contents: read` | `verify-and-scan`: `contents: read`, `security-events: write`; **`postgres-matrix` fixed in Phase 4:** added `permissions: contents: read` | Note: `security-events: write` in `verify-and-scan` is broader than needed because Trivy uses `format: table` (no SARIF upload). Narrowing to `contents: read` recommended post-RC |
| **PostgreSQL `16` & `17` matrix** | `postgres:16`, `postgres:17`, SCRAM initdb, `CRICKBRO_REQUIRE_PG_TESTS: 'true'`, `fail-fast: false`, `needs: [integrity, ml, backend]` | Same matrix; **no `needs: [verify-and-scan]`** (runs in parallel) | **Caveat:** applies `V1`–`V12` via **`psql -f "$f"`** loop, **NOT** real Flyway `10.20.1` (`flyway_schema_history` verified locally in Phase 3 + backend Embedded PG `14.15` tests) |
| **Backend tests** | Temurin JDK `21`, `./mvnw clean verify` | Temurin JDK `21`, `./mvnw clean verify` + JAR `embedded-postgres`/`zonky` leak check | PASS (`exit` propagates directly) |
| **ML tests w/ required PG** | `ml` job runs full `pytest -v --junitxml=...` (no PG); `postgres-matrix` runs `pytest -v tests/test_postgres_integration.py` with `CRICKBRO_REQUIRE_PG_TESTS=true` | `verify-and-scan` runs `compileall` + `pytest -v`; `postgres-matrix` runs `tests/test_postgres_integration.py` fail-closed | PASS (fail-closed if PG unavailable) |
| **Flutter tests & build** | Flutter `3.50.4`, `pub get`, `analyze`, `test --coverage`, HTTPS release build + loopback regex gate | Same | **Caveat:** `flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub` does NOT fail on warnings (local baseline: `0` err, `0` warn, `84` info) |
| **Docker build** | N/A | Builds `crickbro-backend`, `crickbro-ml`, `crickbro-web` tagged `sha-${{ github.sha }}`; non-root `10001:10001` check + ML `/health` `"ml_enabled":false` check | Fails closed if any build fails |
| **Trivy scan** | N/A | 3× `aquasecurity/trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25 # v0.36.0`, `exit-code: '1'`, `severity: 'CRITICAL,HIGH'`, `scanners: 'vuln,secret'`, `ignore-unfixed: false` | Enforced fail-closed by `Require all 3 Trivy security scans to pass` (`if: ${{ always() }}`) |
| **Gitleaks** | N/A | `gitleaks/gitleaks-action@ff98106e4c7b2bc287b24eaf42907196329070c7 # v2.3.9`, `fetch-depth: 0` | Pinned immutable SHA |
| **Artifact uploads & `always()` check** | 3 uploads (`ml-pytest-report`, `backend-test-reports`, `frontend-coverage-report`) use `if: ${{ always() }}` + `if-no-files-found: warn` | `release-artifacts.sha256` + backend JAR uploaded sequentially **after** fail-closed Trivy gate | **`always()` does NOT conceal failures:** prior failed step still marks the GitHub Actions job `failure`. Minor note: `release-artifacts.sha256` hashes 5 files (`JAR`, `main.dart.js`, bootstrap, `V11`, `V12` — excludes `V1`–`V10`), and `frontend/build/web` is not uploaded as an artifact |
| **Failure propagation** | `set -euo pipefail` in `postgres-matrix`; `0` `continue-on-error`; `0` `\|\| true` | `set -euo pipefail` in `postgres-matrix`; `0` `continue-on-error`; `0` `\|\| true`; Trivy gate checks `outcome == 'success'` | PASS |
| **Secret masking** | **Fixed in Phase 4:** added `echo "::add-mask::$APP_PW"` and `echo "::add-mask::$ML_PW"` | **Fixed in Phase 4:** added `echo "::add-mask::$APP_PW"` and `echo "::add-mask::$ML_PW"` | Note: `ci_ephemeral_scram_password_only` is a non-secret ephemeral CI container password |
| **Immutable action SHAs** | `checkout@v4`, `setup-python@v5`, `setup-java@v4`, `upload-artifact@v4`, `flutter-action@v2` are **mutable major tags** | `gitleaks-action` & `trivy-action` **SHA-pinned**; `checkout@v4`, `setup-java@v4`, `cache@v4`, `setup-python@v5`, `flutter-action@v2`, `upload-artifact@v4` **mutable tags** | Post-RC hardening: pin remaining official GitHub/third-party actions to verified SHAs |

---

## 2. Hosted CI Execution Steps (OWNER-ONLY — After Separate Push Authorization)

1. Verify `RELEASE_FILE_MANIFEST.md` exclusions (do NOT stage `.env`, `.docx`, `execution_plan.md`, temp caches, or unintended screenshots).
2. Create review branch `release/v1.0.0-rc1`, commit ONLY approved release files, and push to `origin`.
3. Open a **Draft PR** targeting `main` (auto-triggers `CrickBro Stage 2 CI` — `ci.yml`).
4. Verify all **6 `ci.yml` check runs** pass:
   - `integrity` (12 protected SHA-256 hashes, ML/sim/polling OFF, contiguous `V1..V12`)
   - `ml` (`88` tests or current count; `0` failures)
   - `backend` (`248` tests; `0` failures; Embedded PG `14.15` clean verify on JDK `21`)
   - `frontend` (`116` tests; HTTPS release build; `0` loopback strings)
   - `postgres-matrix (16)` (SCRAM + `V1–V12` + bootstrap + `0` bad grants + `test_postgres_integration.py` `4/4`)
   - `postgres-matrix (17)` (SCRAM + `V1–V12` + bootstrap + `0` bad grants + `test_postgres_integration.py` `4/4`)
5. Trigger **`release-build.yml`** via `workflow_dispatch` (or after authorized merge/tag `v1.0.0-rc1`) and verify:
   - `gitleaks` passes with `0` real findings
   - 3 Docker images build, non-root `10001:10001`, ML `/health` returns `"ml_enabled":false`
   - All 3 Trivy scans (`backend`, `ml`, `web`) pass with `0` `CRITICAL`/`HIGH` vulnerabilities or secrets
   - `release-artifacts.sha256` & runtime JAR uploaded and downloaded for checksum comparison
   - `postgres-matrix (16)` and `(17)` both pass
6. Optionally run `actionlint` / `yamllint` / `shellcheck` on a Linux CI runner or workstation to complement `test_ci_workflow_integrity.py`.

## 3. Acceptance Rule
Hosted CI is **`READY` only when** every check in steps 4 and 5 shows actual GitHub Actions status **`success`** (with run URLs archived). Local validation is **not** a substitute for hosted CI.
