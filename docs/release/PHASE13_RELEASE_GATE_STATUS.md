# CrickBro — Phase 13 Release Gate Status

**Date:** `2026-12-30`  
**Branch / HEAD (After Workflow Fix):** `release/v1.0.0-rc1` @ `dfa941c7ffbbc53b12842058a27739540e901d3d` *(`main` unchanged @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`)*  
**Draft PR:** [`#2`](https://github.com/ramkolipakula/CrickBro/pull/2) (`open`, `draft: true`, `base: main`, `merged: false`)  
**Companion Technical Report:** [PHASE13_ML_CANDIDATE_ASSESSMENT.md](PHASE13_ML_CANDIDATE_ASSESSMENT.md)

---

## 1. Is Stage 5 (`release-build.yml`) Still Blocked?

**YES — `Stage 5` (`release-build.yml`) IS STILL BLOCKED**, because `ml/Dockerfile` was intentionally **NOT modified** in Phase 13 and still builds on `python:3.12-slim@sha256:df5f432e...` (`debian 13.8`, **`53` HIGH / `16` unique unfixed OS CVEs**).

## 2. Is a Production `ml/Dockerfile` Change Justified Now?

**YES — conditionally, ONLY after explicit owner acceptance of the Chainguard trade-offs:**
- **Candidate B (`gcr.io/distroless/python3-debian13:nonroot`):** **NO — REJECT** (`51` HIGH / **`25` unique CVEs**, worse unique-CVE surface than baseline `16`).
- **Candidate A (`cgr.dev/chainguard/python:latest@sha256:07604424...`, builder `latest-dev@sha256:c6925a0e...`):** **Technically justified** (`0` CRIT, `0` HIGH, `0` Secrets across `35` Wolfi OS pkgs + `/opt/venv` `python-pkg`, `SMOKE_OK` bit-identical probs, `libgomp` bundled, `USER 10001:10001`, `--read-only`, `--internal`, `/health` `ml_enabled: false`, `SCRAM`, **`84/84` non-PG `pytest` PASS**), **subject to owner sign-off on:**
  1. Free-tier rolling-tag policy (digest-pinned `Python 3.15.3`, no free `:3.12` tag — or purchase Chainguard `:3.12`).
  2. Upgrading CI Python test parity (`3.12 → 3.15` matrix entry or keeping `3.12` + `3.15`) so `test_postgres_integration.py` (`4` PG tests) also executes on `Python 3.15`.
  3. Adding a `ml/` lockfile for full build reproducibility.
  4. Removing the temporary `push` trigger from `.github/workflows/ml-candidate-assessment.yml` (and adding the proven live HTTP `/healthz` smoke test to `release-build.yml` for `crickbro-web`).

## 3. Complete Current Release Gate Matrix

| Gate | Status | Latest Verified Evidence |
|---|---|---|
| **Gitleaks (`v2.3.9`)** | **`PASS`** | Run `52711044837`: `GITLEAKS_SARIF_COUNT=0` |
| **Protected 12 Files (`MatchEngine`, `WinProb`, `V1–V10`)** | **`PASS`** | `0` diff vs `main` |
| **Backend (`mvnw clean verify` + Random Seeds `1..5`)** | **`PASS`** | Run `52718705445`: `249` run / `0` fail / `7` skipped; `SEED=1..5` `3/3 PASS` |
| **PostgreSQL `16.16` & `17.12` SCRAM + `V1–V12`** | **`PASS`** | Run `52711044837`: `4/4 PASS` each (`BAD_GRANTS=0`) |
| **Flutter (`116` tests + HTTPS web build + loopback)** | **`PASS`** | Run `52711044837` & `52718716192` |
| **Trivy Backend (`crickbro-backend`)** | **`PASS`** | Run `52711044837`: `0` CRIT, `0` HIGH |
| **Trivy Web (`crickbro-web`, `nginx 1.30.9`) + live `/healthz`** | **`PASS`** | Run `52718705445`: `0` CRIT, `0` HIGH, `0` of 6 prior CVEs, `/healthz` `"ok"` |
| **Trivy ML (`crickbro-ml`, current `ml/Dockerfile`)** | **`FAIL (BLOCKED)`** | Run `52711044837`: `53` HIGH / `16` unique unfixed Debian `13.8` OS CVEs |
| **Candidate A (`Chainguard Wolfi`, isolated)** | **`CANDIDATE PASS`** | Run `52718705445`: `0` CRIT / `0` HIGH / `84 passed` (`4` PG tests deselected; digest-pin caveats) |
| **Candidate B (`Distroless Debian 13`, isolated)** | **`FAIL (REJECTED)`** | Run `52718705445`: `51` HIGH / `25` unique CVEs |
| **Phase 24 Archive Eligibility** | **`BLOCKED`** | `5,844 / 6,513 = 89.7282% < 99.5%` |
| **Staging Supabase (`mmvsqckeoklyopzjsedi`)** | **`BLOCKED`** | Backup/PITR, live lock/collision SQL, live `V11`/`V12`, RLS/PostgREST, real Auth E2E unverified |
| **ML / Tournament Simulation Flags** | **`OFF`** | `CRICKBRO_ML_ENABLED=false`, `CRICKBRO_TOURNAMENT_SIM_ENABLED=false` |
| **Production Deployment** | **`NO-GO`** | Requires all mandatory gates + separate owner authorization |

## 4. Candidate Verdicts
- **Candidate A (`cgr.dev/chainguard/python:latest@sha256:07604424...`):** **`CANDIDATE PASS — SECURITY AND RUNTIME VALIDATED`** *(with explicit rolling-tag, `Python 3.15.3`, and `4`-deselected-PG-tests caveats)*
- **Candidate B (`gcr.io/distroless/python3-debian13:nonroot@sha256:ea9e3457...`):** **`CANDIDATE FAIL — SECURITY BLOCKER`**

## 5. Exact Next Owner Decision Required
Authorize **one** next step (no deployment, no `main` push, no waivers):
1. **Option 1 (Recommended — clears Stage 5 cleanly with zero waivers):** Adopt `cgr.dev/chainguard/python:latest@sha256:07604424...` (with `latest-dev@sha256:c6925a0e...`) in `ml/Dockerfile`, add a `Python 3.15` CI test job (including `test_postgres_integration.py` on PG `16`/`17`), add the proven Web `/healthz` smoke test to `release-build.yml`, remove the temporary `push` trigger from `ml-candidate-assessment.yml`, and re-run `Stage 5`!
2. **Option 2 (Zero rolling-tag risk, higher cost):** Acquire a paid Chainguard `:3.12` tag, or stay on `python:3.12-slim` (Debian `13.8`) until `trixie-security` patches the `16` upstream CVEs.
