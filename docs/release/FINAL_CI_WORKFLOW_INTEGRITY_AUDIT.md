# CrickBro — Final CI Workflow Integrity Audit

**Date:** `2026-12-28`  
**Workflows Inspected:** [.github/workflows/ci.yml](file:///d:/CrickBro/.github/workflows/ci.yml), [.github/workflows/release-build.yml](file:///d:/CrickBro/.github/workflows/release-build.yml)  
**Automated Validator:** [scripts/test_ci_workflow_integrity.py](file:///d:/CrickBro/scripts/test_ci_workflow_integrity.py)  
**Validator Output:** `D:\CrickBro-data\verification-integrity-hardening\ci_workflow_integrity_report.json` (**`10/10` checks PASS, `0` errors, `2` warnings, `CI_VALIDATOR_EXIT=0`**)  
**Hosted GitHub Actions Status:** **`NOT RUN / BLOCKED`** (unpushed working tree; no push authorized; `gh` CLI unavailable locally).  
**External Linters:** **`actionlint` = MISSING**, **`yamllint` = MISSING**, **`shellcheck` = MISSING** locally (documented limitation — PyYAML + custom structural validator is NOT a full substitute for `actionlint` or real GitHub Actions execution!).

---

## 1. Automated Validator Checks (`test_ci_workflow_integrity.py`)

| Check | Result | Detail |
|---|---|---|
| `ci.yml` YAML & top-level structure | **`PASS`** | 5 jobs: `integrity`, `ml`, `backend`, `postgres-matrix`, `frontend` |
| `release-build.yml` YAML & top-level structure | **`PASS`** | 2 jobs: `verify-and-scan`, `postgres-matrix` |
| Balanced `${{ ... }}` expressions & valid `steps.<id>.outcome` refs | **`PASS`** | `0` unclosed expressions, `0` dangling step IDs |
| Job `needs` graph validity | **`PASS`** | `postgres-matrix` depends on `[integrity, ml, backend]` in `ci.yml` |
| No swallowed errors (`continue-on-error: true`, `set +e`, `\|\| true`) | **`PASS`** | `0` forbidden error-suppression tokens in either workflow |
| Protected 12 SHA-256 entries match disk verbatim | **`PASS`** | Both `ci.yml` and `release-build.yml` match `MatchEngine.java`, `WinProbabilityService.java`, `V1`–`V10` byte-for-byte |
| PostgreSQL `16`/`17` SCRAM fail-closed matrix | **`PASS`** | Both workflows include `scram-sha-256`, `CRICKBRO_REQUIRE_PG_TESTS: 'true'`, `ON_ERROR_STOP=1`, PGDG `apt.postgresql.org.sh`, `policy-rc.d` port-5432 clash guard, pre/post `supabase_bootstrap_roles.sql`, `SHOW search_path`, `BAD_GRANTS=0`, `test_postgres_integration.py` |
| Default-off ML / tournament sim / polling assertions | **`PASS`** | Present in both workflows |
| `ci.yml` backend/ML/Flutter release/loopback/`V1..V12` contiguous check | **`PASS`** | `./mvnw clean verify`, `pytest -v`, `flutter test`, `flutter analyze`, `flutter build web --release`, loopback grep, `1 2 3 4 5 6 7 8 9 10 11 12` |
| `release-build.yml` security, Docker, checksum & artifact retention | **`PASS`** | `gitleaks/gitleaks-action`, 3× pinned `trivy-action@ed142fd0...` + `always()` guard, `docker build`, `embedded-postgres\|zonky` check, loopback grep, `release-artifacts.sha256`, `actions/upload-artifact@v4` |

---

## 2. Honest Warnings & Remaining Gaps (Unresolved Until Hosted CI / Online Review)

1. **`release-build.yml` — `gitleaks/gitleaks-action@v2` is unpinned:** Uses major tag `@v2` rather than a verified commit SHA (unlike `trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25`). Cannot pin offline without inventing a SHA.
2. **`ci.yml` — No test-report artifact upload:** `ci.yml` does not upload JaCoCo/Surefire/pytest/Flutter coverage artifacts via `actions/upload-artifact@v4` (optional enhancement; `release-build.yml` DOES upload `release-artifacts.sha256` + backend JAR for 30 days).
3. **PowerShell preflight scripts not wired into Linux `pwsh` CI yet:** Verified locally on Windows PowerShell `5.1` only (`pwsh` absent locally).
4. **No `actionlint` / `shellcheck` / hosted runner execution:** Actual Ubuntu runner behavior (PGDG apt script, Docker service health, Trivy DB download, Gitleaks auth token) is **unverified until pushed to a review branch** with owner authorization.
5. **Governance dependency:** Both workflows assume `V11` and `V12` exist on the pushed branch (contiguous `1..12` check in `ci.yml`, checksum list in `release-build.yml`). If owner chooses Governance Option B or C, update workflows before pushing.

---

## 3. Environment Separation
- **Locally verified:** PyYAML + `test_ci_workflow_integrity.py` (`10/10`, `0` errors).
- **Hosted CI verified:** **`NO — NOT RUN`**.
- **Environment unavailable:** `actionlint`, `yamllint`, `shellcheck`, `docker`, `trivy`, `gitleaks`, `gh`, `pwsh`, PostgreSQL `16`.
