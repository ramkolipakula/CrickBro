# CrickBro — Hosted CI Readiness Audit (RC Phase 2)

**Date:** `2026-12-28`  
**Workflows Audited:** [.github/workflows/ci.yml](file:///d:/CrickBro/.github/workflows/ci.yml), [.github/workflows/release-build.yml](file:///d:/CrickBro/.github/workflows/release-build.yml)  
**Validator:** [scripts/test_ci_workflow_integrity.py](file:///d:/CrickBro/scripts/test_ci_workflow_integrity.py) → **`12/12 PASS, 0 errors, 0 warnings`** (`D:\CrickBro-data\rc-phase2\ci_workflow_integrity_report.json`)  
**Hosted GitHub Actions Status:** **`NOT RUN / BLOCKED`** *(unpushed working tree; no push authorized)*  
**Local Linter Availability:** `actionlint`: **`MISSING`** | `yamllint`: **`MISSING`** | `shellcheck`: **`MISSING`** | `pwsh`: **`MISSING`** *(PyYAML + structural validator are NOT substitutes for `actionlint` or real hosted execution!)*

---

## 1. Supply-Chain Pinning & Artifact Retention Hardening Applied (RC Phase 2)

| Item | Previous State | Hardened State | Verification |
|---|---|---|---|
| `gitleaks/gitleaks-action` in `release-build.yml` | Unpinned major tag `@v2` | **Pinned to immutable commit SHA `ff98106e4c7b2bc287b24eaf42907196329070c7 # v2.3.9`** *(commit date `2025-04-17T01:54:17Z`, PR #181 `bump-cache-version`)* | Verified live against official `api.github.com/repos/gitleaks/gitleaks-action` tags/commits and `raw.githubusercontent.com/.../action.yml` (`runs: node20`, reads `GITHUB_TOKEN` from `env:`, zero breaking input changes). Stayed on `v2.3.9` rather than jumping unverified to `v3.0.0` (`e0c47f4f...`). |
| `aquasecurity/trivy-action` in `release-build.yml` | Pinned `ed142fd0673e97e23eac54620cfb913e5ce36c25 # v0.36.0` | Retained | `always()` gate verifies all 3 scans (`trivy-backend`, `trivy-ml`, `trivy-web`) concluded `success` |
| `ci.yml` diagnostic report uploads | None (warning #2) | Added `if: ${{ always() }}` `actions/upload-artifact@v4` (`14` days) for `ml/pytest-junit.xml`, `backend/target/{surefire-reports,site/jacoco}/**`, and `frontend/coverage/lcov.info` | Preserves failure diagnostics **without masking failed exit codes** (`pytest -v --junitxml=pytest-junit.xml`) |
| `release-build.yml` release artifact upload | `release-artifacts.sha256` + backend JAR (`30` days) | Retained | Verified by `test_ci_workflow_integrity.py` |

---

## 2. Full Checklist Verification

| Requirement | `ci.yml` | `release-build.yml` | Local Validator | Hosted CI |
|---|---|---|---|---|
| Backend tests cannot skip silently (`./mvnw clean verify`) | `PASS` | `PASS` (+ `embedded-postgres\|zonky` absent) | `PASS` | `NOT RUN` |
| ML tests require PG integration (`CRICKBRO_REQUIRE_PG_TESTS: 'true'`) | `PASS` (`postgres-matrix`) | `PASS` (`postgres-matrix`) | `PASS` | `NOT RUN` |
| PostgreSQL `16` & `17` SCRAM matrix + PGDG + `policy-rc.d` | `PASS` | `PASS` | `PASS` | `NOT RUN` |
| Flyway `V1`–`V12` applied in order + pre/post bootstrap + `search_path` + `BAD_GRANTS=0` | `PASS` | `PASS` | `PASS` | `NOT RUN` |
| Flutter `analyze`, `test --coverage`, HTTPS `--release` + `0` loopback grep | `PASS` | `PASS` | `PASS` | `NOT RUN` |
| Docker builds (`backend`, `ml`, `web`, non-root UID `10001`, ML `/health`) | N/A | `PASS` | `PASS` | `NOT RUN` |
| Trivy HIGH/CRITICAL fail-closed (zero silent skip) | N/A | `PASS` | `PASS` | `NOT RUN` |
| Gitleaks fail-closed, immutably SHA-pinned | N/A | `PASS` (`ff98106e...`) | `PASS` | `NOT RUN` |
| Artifact checksum generation & retention | Test reports (`14d`) | `release-artifacts.sha256` + JAR (`30d`) | `PASS` | `NOT RUN` |
| Protected 12 SHA-256 baseline check | `PASS` (`integrity` job) | `PASS` (`verify-and-scan`) | `PASS` | `NOT RUN` |
| Default-off ML / tournament sim / polling checks | `PASS` (`integrity` job) | `PASS` (`verify-and-scan`) | `PASS` | `NOT RUN` |
| Correct job dependencies (`needs: [integrity, ml, backend]`) | `PASS` | Parallel jobs (`verify-and-scan`, `postgres-matrix`) | `PASS` | `NOT RUN` |
| Zero `continue-on-error: true`, `set +e`, or `\|\| true` | `PASS` | `PASS` | `PASS` | `NOT RUN` |

---

## 3. Remaining Optional / External Items
- **Unpinned standard actions:** `actions/checkout@v4`, `setup-java@v4`, `setup-python@v5`, `upload-artifact@v4`, `cache@v4`, `subosito/flutter-action@v2` remain major-tag references (optional future SHA-pinning pass; both third-party security scanners Gitleaks & Trivy ARE SHA-pinned!).
- **Missing local linters:** `actionlint`, `yamllint`, and `shellcheck` are not installed on this workstation — run them on a host with those tools or verify directly on the first hosted GitHub Actions run.
- **Linux `pwsh` preflight execution:** PowerShell scripts verified locally on Windows PS `5.1` only (`pwsh` absent locally).
- **Governance dependency:** Both workflows expect `V11`/`V12` on the pushed branch (if owner selects Option B or C in `V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md`, adjust contiguous check / checksums before pushing).
