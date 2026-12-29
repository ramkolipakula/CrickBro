# CrickBro — Release Push Authorization Checklist

> **MANDATORY GOVERNANCE NOTICE:**  
> **A separate, explicit owner authorization is REQUIRED before creating a commit, creating or pushing a branch, opening a pull request, tagging, merging into `main`, triggering hosted CI, applying any live database migration, or deploying to any environment.**  
> **Option A (`V11` + `V12` approval, `2026-12-28`) does NOT authorize a Git commit or push.**

**Date:** `2026-12-28`  
**Repository:** `ramkolipakula/CrickBro` (`origin`: `https://github.com/ramkolipakula/CrickBro.git`)  
**Current Branch / HEAD:** `main` @ `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Staged Files:** `0` *(nothing staged by agent)*

---

## 1. Pre-Push Verification Gates (Check Before Authorizing Push)

| # | Gate | Current Status | Owner Action |
|---:|---|---|---|
| 1 | `V11` + `V12` package approval | **`APPROVED (Option A, 2026-12-28)`** | Confirmed ([V11_V12_OWNER_APPROVAL_RECORD.md](V11_V12_OWNER_APPROVAL_RECORD.md)) |
| 2 | `V1`–`V10`, `MatchEngine.java`, `WinProbabilityService.java` unchanged | **`PASS` (`0` diff, SHA-256 matched)** | Verify SHA-256 again after staging |
| 3 | Release file scope reviewed ([RELEASE_FILE_MANIFEST.md](RELEASE_FILE_MANIFEST.md)) | **`READY FOR REVIEW`** | Confirm exact staged subset; **exclude** `.env`, `.docx`, `execution_plan.md`, `docs/evidence/screenshots/*.png` (7.78 MB), and local-only data dirs |
| 4 | Secret scan & `.env` tracking | **`PASS` (`0` real secrets; `.env` untracked)** | Confirm `git diff --cached` contains zero credentials before committing |
| 5 | ML & tournament simulation default-off | **`PASS` (`false` across all 8 configs)** | Do not toggle until Phase 24 `99.5%` gate is resolved |
| 6 | Branch protection / target branch | **NOT `main` directly** | Use review branch **`release/v1.0.0-rc1`** + Draft PR to `main` |
| 7 | CI workflow least-privilege & masking | **`PASS` (Phase 4 patched `permissions:` + `::add-mask::`)** | Decide whether to pin remaining `actions/*@v4` tags & narrow `security-events: write` before or after first CI run |
| 8 | `actionlint` / `yamllint` / `shellcheck` | **`NOT RUN` (absent locally)** | Run after checkout on Linux/CI or install locally if desired |

---

## 2. Explicit Scope of Authorization Request (Copy-Paste Decision Block)

When ready, the owner must explicitly approve **each** tier independently:

- [ ] **Authorization Tier 1 — Commit & Push Review Branch:** Authorize staging the approved subset from [RELEASE_FILE_MANIFEST.md](RELEASE_FILE_MANIFEST.md), committing to new branch `release/v1.0.0-rc1` (NOT `main`), pushing to `origin`, and opening a Draft PR to `main` to trigger hosted CI (`ci.yml` + `workflow_dispatch` on `release-build.yml`).
- [ ] **Authorization Tier 2 — Live Staging Read-Only Preflight:** *Separate authorization after Tier 1 CI passes.* Read-only SQL only on `mmvsqckeoklyopzjsedi` (backup/PITR check, `flyway_schema_history`, `V11` row-count/lock/collision preflight).
- [ ] **Authorization Tier 3 — Live Staging Migration & Deployment:** *Separate authorization after Tier 2 passes.* Bootstrap + Flyway `V1`–`V12` on direct port `5432`, deploy ML (OFF) / BE / Web, run real Supabase Auth + RLS + PostgREST + `PV-003` CSP acceptance.
- [ ] **Authorization Tier 4 — Production / Merge / Tag / ML:** **`NOT REQUESTED — CURRENTLY NO-GO / OFF`.**

---

## 3. Hard Red Lines Before Pushing
- **NEVER** force-push or rewrite Git history.
- **NEVER** run `git add -A` or `git add .` — stage only explicit approved paths from [RELEASE_FILE_MANIFEST.md](RELEASE_FILE_MANIFEST.md).
- **NEVER** push `.env`, `D:\CrickBro-data\*`, Cricsheet ZIPs, or unredacted live logs.
- **NEVER** treat a green hosted CI run as authorization to migrate staging or enable ML.
