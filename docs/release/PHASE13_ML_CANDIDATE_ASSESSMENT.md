# CrickBro — Phase 13 Hosted ML Base Image Candidate Assessment

**Date:** `2026-12-30`  
**Repository / Branch:** `ramkolipakula/CrickBro` / `release/v1.0.0-rc1`  
**Starting Baseline HEAD:** `fa3234de7c129611167c7c7dad3dea092ca667a7` *(`main` unchanged @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`)*  
**Draft PR:** [`#2`](https://github.com/ramkolipakula/CrickBro/pull/2) (`open`, `draft: true`, `base: main`, `merged: false`)  
**Companion Gate Report:** [PHASE13_RELEASE_GATE_STATUS.md](PHASE13_RELEASE_GATE_STATUS.md)  
**Evidence Directory:** `D:\CrickBro-data\phase13-hosted-ml-candidates\`

---

## 1. Preflight State & Hosted CI Iteration History

- **Preflight verified:** `origin/release/v1.0.0-rc1` == `HEAD` == `fa3234de7c129611167c7c7dad3dea092ca667a7`; `origin/main` == `main` == `7349a304d4693e99bc584ef293ff5cec8b7f20c5`; `STAGED=0`, `MOD_TRACKED=1` (`CRICKBRO_RELEASE_CANDIDATE.md` untouched), `UNTRACKED=96`; PR `#2` `open`/`draft`/`merged=false`.
- **Workflow changes strictly confined to `.github/workflows/ml-candidate-assessment.yml`** (`permissions: contents: read`, temporary `push` trigger restricted to `branches: [release/v1.0.0-rc1]` and `paths: ['.github/workflows/ml-candidate-assessment.yml']`, `workflow_dispatch` retained; zero edits to `ci.yml`, `release-build.yml`, `ml/Dockerfile`, `ml/.dockerignore`, `.trivyignore`, `MatchEngine.java`, `WinProbabilityService.java`, or `V1`–`V12`).

| Commit SHA | Change | Candidate Workflow Run | Key Outcome |
|---|---|---|---|
| `dd8a36de150891294b273309bd76bd9d1cf98377` | Add restricted `push` trigger + native `pydantic_core`/`uvloop`/`httptools`/`LogisticRegression`/`HistGradientBoostingClassifier` smoke check | [`52716825746`](https://github.com/ramkolipakula/CrickBro/actions/runs/52716825746) | `web` `PASS`, `backend` `PASS`; both ML `runtime` builds passed `SMOKE_OK`; `test-stage` failed on `COPY tests/ tests/` (`ml/.dockerignore` excludes `tests/`) |
| `241fd53b0fe66cc550b34dd6a1c44bd89a387d5d` | Mount `ml/tests:/build/tests:ro` instead of `COPY` (preserves `ml/.dockerignore`) | [`52717788958`](https://github.com/ramkolipakula/CrickBro/actions/runs/52717788958) | `distroless13`: `84 passed` + Trivy **`51 HIGH` / `25` unique CVEs `FAIL`**; `chainguard`: hit `ENTRYPOINT ["/usr/bin/python"]` (`ModuleNotFoundError: '_pytest'`); `web`/`backend` `PASS` |
| **`dfa941c7ffbbc53b12842058a27739540e901d3d`** | Add `--entrypoint /opt/test-venv/bin/python` + `-m pytest` for Chainguard `test-stage` | **[`52718705445`](https://github.com/ramkolipakula/CrickBro/actions/runs/52718705445)** | **`candidate-chainguard`: `success` (`0` CRIT, `0` HIGH, `84 passed`)**; **`candidate-distroless-debian13`: `failure` (`51` HIGH / `25` unique)**; **`revalidate-phase8-web`: `success`**; **`revalidate-phase8-backend`: `success`** |

*(Auto-triggered `CrickBro Stage 2 CI` [`52718716192`](https://github.com/ramkolipakula/CrickBro/actions/runs/52718716192) on `dfa941c` also completed **`success`**.)*

---

## 2. Candidate Comparison Matrix (Run `52718705445` vs Phase 12 Baseline `52711044837`)

All Trivy scans ran `aquasecurity/trivy-action@ed142fd0673e97e23eac54620cfb913e5ce36c25` (`v0.36.0`, Trivy `0.70.0`), **`ignore-unfixed: false`**, **`severity: CRITICAL,HIGH`**, **`vuln-type: os,library`**, **`scanners: vuln,secret`**, **`exit-code: '1'`**, **`0` `.trivyignore` entries, `0` waivers**. *(MEDIUM/LOW are not emitted under the unchanged `CRITICAL,HIGH` policy.)*

| Dimension | **Baseline `crickbro-ml`** *(Run `52711044837`)* | **Candidate A — Chainguard Wolfi** *(Run `52718705445`)* | **Candidate B — Distroless Debian `13`** *(Run `52718705445`)* |
|---|---|---|---|
| **Base Runtime Ref & Digest** | `python:3.12-slim@sha256:df5f432ededef71dda688441d1e57f631b2427541ac6cce5cf65da41745d3f76` | `cgr.dev/chainguard/python:latest@sha256:07604424bf6426df2ad2f71f054ffa896a2a3a5a030a90cbcb6e79d1ae787b86` | `gcr.io/distroless/python3-debian13:nonroot@sha256:ea9e345788506e3b546f48ac256f461ab4c98bd08360878ae27fb1ec500304f0` |
| **Builder Ref & Digest** | Same as runtime | `cgr.dev/chainguard/python:latest-dev@sha256:c6925a0e006d1af22d2aef250d0dc6720b0d58c183860c2f34ab67c5887e24fb` | `python:3.13-slim-trixie@sha256:8ecf205d1da0963036b80808e1d91b2a92c6eb305ecf9e663b5b4934e33d0f1f` |
| **Built Image ID (`amd64`)** | `sha256:a352c93ebb016a316ec8bc18fbaadbd52055ffc1e1e1b6d10add28ff3bd7461e` | **`sha256:9da26e740b7e98fac0b470c497679f0ee8aba99fd1bee83d0bb8bae0f7ebf0d5`** (`129.0 MB`) | **`sha256:7e58705f83ea77ddc0635058e35e8ca8bfa3b3a51921dc7507e708e174354777`** |
| **OS / libc / Scanned OS Pkgs** | `debian 13.8`, `glibc 2.41`, `pkg_num=87` | **`wolfi 20230201`**, `glibc 2.44`, **`pkg_num=35`** | `debian 13.8`, `glibc 2.41`, `pkg_num=38` |
| **Exact Python Version** | `3.12.x` (CI `3.12.16`) | **`3.15.3`** (`heads/3.15-dirty:39507d158ad`, Dec 25 2026, GCC `16.2.0`) | **`3.13.5`** (`main`, Aug 10 2026) |
| **Native Imports + Fit/Predict Smoke** | Import check `PASS` | **`SMOKE_OK`** (`LogisticRegression`, `HistGradientBoostingClassifier`, `pydantic_core`, `uvloop`, `httptools`, `websockets`, `yaml`, `click`, `anyio`, `numpy`, `scipy`, `sklearn`, `joblib`, `psycopg2`) | **`SMOKE_OK`** *(bit-identical probabilities to Chainguard!)* |
| **OpenMP / `libgomp`** | System + wheel | Bundled `/opt/venv/lib/python3.15/site-packages/scikit_learn.libs/libgomp-6a29c32d.so.1.0.0` (verified working) | System `libgomp1` + wheel |
| **Shell / Pkg Mgr Absent** | No (has `sh`/`apt`/`dpkg`) | **`sh=false, apt=false, dpkg=false, apk=false`** | **`sh=false, apt=false, dpkg=false`** |
| **Non-Root / Read-Only / Internal Net** | `10001:10001` `PASS` | **`10001:10001`, `--read-only`, `--tmpfs /tmp:64m`, `--network --internal` `PASS`** | **`10001:10001`, `--read-only`, `--tmpfs /tmp:64m`, `--network --internal` `PASS`** |
| **`/health` Contract** | `"ml_enabled": false` | **`{"status":"ok","ml_enabled":false,"tournament_sim_enabled":false,...}` `PASS`** | **`{"status":"ok","ml_enabled":false,"tournament_sim_enabled":false,...}` `PASS`** |
| **`psycopg2` PG17 SCRAM Check** | N/A | **`password_encryption=scram-sha-256` `PASS`** | **`password_encryption=scram-sha-256` `PASS`** |
| **Container `pytest` (Non-PG)** | `84 passed, 4 skipped` *(host CI)* | **`84 passed, 0 failed, 0 errors, 4 deselected, 206 warnings` (`14.07 s`)** | **`84 passed, 0 failed, 0 errors, 4 deselected, 206 warnings` (`12.60 s`)** |
| **Container `test_postgres_integration.py`** | `4/4 PASS` in `postgres-matrix` (`16`/`17`) | **NOT RUN inside container (`4` deselected — `initdb`/`pg_ctl` absent)** | **NOT RUN inside container (`4` deselected — `initdb`/`pg_ctl` absent)** |
| **Trivy Scan Timestamp (UTC)** | `2026-12-30T08:32:09Z` | `2026-12-30T09:14:38Z` | `2026-12-30T09:14:44Z` |
| **Trivy OS CRITICAL / HIGH** | `0` / **`53`** (`16` unique, `0` fixed) | **`0` / `0`** | `0` / **`51`** (**`25` unique**, `0` fixed) |
| **Trivy `python-pkg` CRITICAL / HIGH** | `0` / `0` (`31` `METADATA` files) | **`0` / `0`** (`/opt/venv/lib/python3.15/site-packages/*` scanned) | `0` / `0` |
| **Trivy Secrets / Gate Exit** | `'-'` / **`FAIL`** | **`0` / `PASS`** | `'-'` / **`FAIL`** |
| **Free-Tier Tag Reproducibility** | High (official `3.12-slim-trixie`, regular support to `2028-08-09`) | **Caveat:** free tier serves rolling `:latest`/`:latest-dev` only (`:3.12`–`:3.15` return `HTTP 404`; digest pin locks current build) | High (Debian `13` to `2028-08-09`, but fails Trivy!) |
| **Candidate Verdict** | Baseline (blocked) | **`CANDIDATE PASS — SECURITY AND RUNTIME VALIDATED`** *(see Section 3 caveats)* | **`CANDIDATE FAIL — SECURITY BLOCKER`** |

---

## 3. Candidate A (`Chainguard Wolfi`) — Detailed Caveats Before Any Production Adoption

Even though **Candidate A passed every executed security and runtime gate in Run `52718705445`**, owner review must explicitly weigh 4 trade-offs before authorizing any change to `ml/Dockerfile`:

1. **Free-tier rolling-tag reproducibility risk:** `cgr.dev/chainguard/python` returns `HTTP 404` for `:3.12`, `:3.12-dev`, `:3.13`, `:3.14`, and `:3.15`. Immutable digest pinning (`@sha256:07604424...`) guarantees reproducible builds for the current `Python 3.15.3` snapshot (`2026-12-29`), **but** subsequent OS security rebuilds on the free tier will roll forward (potentially `3.15 → 3.16`). Pinned `:3.12` Wolfi tags require a paid Chainguard subscription.
2. **Python `3.15.3` vs CI `3.12` parity & deselected PG cluster tests:** `ci.yml` and `release-build.yml` still test `Python 3.12`, and `8/31` resolved PyPI packages (incl. native `httptools 0.9.0`, `pydantic-core 2.50.5`, `uvloop 0.24.0`) omit a `3.15` trove classifier — though **all `8` imported cleanly and passed `84/84` unit/API tests**. The **`4` `test_postgres_integration.py` cluster tests were deselected** inside minimal containers (not counted as passed on `3.15.3`); only direct `psycopg2` SCRAM connectivity (`scram-sha-256`) was executed on `3.15.3`.
3. **Trivy `wolfi` feed nuance & unscanned severities:** Trivy `0.70.0` explicitly scanned `[wolfi] pkg_num=35` and `/opt/venv/lib/python3.15/site-packages/*` (`0` CRIT, `0` HIGH). Upstream NVD lists `CVE-2026-154739`/`-154740` for SQLite `<=3.55.0` with FTS5, and Wolfi `sqlite-libs 3.55.0-r0` returned `0` Trivy findings (unmatched/backported in Wolfi SecDB; `crickbro_ml` does not use SQLite at runtime). `MEDIUM`/`LOW` severities were not emitted under the unchanged `CRITICAL,HIGH` policy.
4. **Operational shell absence:** No `/bin/sh`, `apt`, `dpkg`, or `apk` exists in runtime — debugging requires ephemeral debug containers or `docker exec` with `/usr/bin/python` (and exec-form `HEALTHCHECK`/`CMD`/`ENTRYPOINT`).

---

## 4. Candidate B (`Distroless Debian 13`) — Complete `51`-Row Trivy Summary

**Why Candidate B is strictly rejected (`CANDIDATE FAIL — SECURITY BLOCKER`):** Although it dropped `util-linux` CLI/`dpkg`/`perl-base`/`systemd`/`udev`/`libacl1`, **real Trivy `0.70.0` reported `51` HIGH (`0` CRIT, `0` fixed) across `25` UNIQUE CVEs** — **MORE unique CVEs than baseline `python:3.12-slim` (`16`)**:

- **`libpython3.13-minimal`, `libpython3.13-stdlib`, `python3.13-minimal`, `python3.13-venv` (`20` rows):** `CVE-2026-15308`, `-19445`, `-19553`, `-7210`, `-82049`
- **`libgssapi-krb5-2`, `libk5crypto3`, `libkrb5-3`, `libkrb5support0` (`12` rows):** `CVE-2026-137717`, `-144713`, `-144715`
- **`libsqlite3-0` (`6` rows):** `CVE-2026-119373`, `-119374`, `-119379`, `-119586`, `-154739`, `-154740`
- **`libexpat1` (`5` rows):** `CVE-2026-113351`, `-115506`, `-117610`, `-118370`, `-137992`
- **`libuuid1` (`4` rows):** `CVE-2026-76642`, `-78408`, `-78409`, `-78410`
- **`libc-bin`, `libc6` (`2` rows):** `CVE-2026-146838`
- **`libncursesw6`, `libtinfo6` (`2` rows):** `CVE-2025-69720`

*(Exact full `51`-row JSON preserved at `D:\CrickBro-data\phase13-hosted-ml-candidates\artifacts_52718705445\phase10-candidate-distroless13-dfa941c7ffbbc53b12842058a27739540e901d3d\trivy-distroless13.json`.)*

---

## 5. Phase 8 Web & Backend Revalidation (Run `52718705445`)

- **`revalidate-phase8-web` (`success`):** Built `crickbro-web-p10:sha-dfa941c` (`sha256:60e4bd3b...`), `USER 101`, `nginx version: nginx/1.30.9`, **`--read-only` live HTTP `http://127.0.0.1:8080/healthz` returned `"ok"`**, Trivy **`0` vulns** (`alpine 3.24.4`), **`Prior 6 nginx CVEs found: []`**.
- **`revalidate-phase8-backend` (`success`):** Full `./mvnw -B clean verify` **`249` run, `0` fail, `0` err, `7` skipped** (`Tier2HistoricalIngestionTest`), `BUILD SUCCESS`; `PlayerMatchupAndTacticalIntegrationTest` **`3/3 PASS` on ALL 5 random seeds `SEED=1..5`**.

---

## 6. Web `/healthz` Smoke-Test Recommendation for `release-build.yml` (NOT Modified Here)

Add right after `Smoke-test ML uvicorn /health & non-root UIDs` in `.github/workflows/release-build.yml` (proven green in `revalidate-phase8-web`, Run `52718705445`; binds runner loopback `127.0.0.1:8080`, distinct from ML smoke on `8000`, matches `docker-compose.prod.yml` `--read-only` + `tmpfs` mounts):

```yaml
      - name: Smoke-test non-root Web nginx /healthz
        if: ${{ !cancelled() && steps.build-web-image.outcome == 'success' }}
        run: |
          test "$(docker inspect -f '{{.Config.User}}' "crickbro-web:${IMAGE_TAG}")" = "101"
          docker run -d --name web-smoke -p 127.0.0.1:8080:8080 \
            --read-only \
            --tmpfs /tmp:size=16m,mode=1777 \
            --tmpfs /var/cache/nginx:size=32m,mode=1777 \
            --tmpfs /var/run:size=4m,mode=1777 \
            "crickbro-web:${IMAGE_TAG}"
          trap 'docker rm -f web-smoke' EXIT
          sleep 2
          curl -fsS http://127.0.0.1:8080/healthz | grep -qx "ok"
```
