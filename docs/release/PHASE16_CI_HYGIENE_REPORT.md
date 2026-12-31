# CrickBro — Phase 16 CI Hygiene Report

**Date:** `2026-12-31`
**Branch / Base HEAD:** `release/v1.0.0-rc1` @ `4933d83aaf6d0488c3507b4ac33751c8743228e5` *(uncommitted local Phase 16 edits only — zero commits, zero pushes)*
**`main` Branch:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5` *(unchanged)*
**Draft PR:** [`#2`](https://github.com/ramkolipakula/CrickBro/pull/2) (`open`, `draft: true`, `base: main`, `head: release/v1.0.0-rc1@4933d83...`, `merged: false`)
**Saved Tracked Diff:** `D:\CrickBro-data\phase16-hardening\phase16_tracked.diff` (`17,439 B`)
**Companion Reports:**
- [PHASE16_DEPENDENCY_REPRODUCIBILITY_REPORT.md](PHASE16_DEPENDENCY_REPRODUCIBILITY_REPORT.md)
- [PHASE16_RELEASE_GATE_HARDENING_REPORT.md](PHASE16_RELEASE_GATE_HARDENING_REPORT.md)

---

## 1. GitHub Actions Supply-Chain Verification & Pinning

Live upstream resolution via GitHub API (`D:\CrickBro-data\phase16-hardening\github_actions_resolution.json`, `2026-12-31`):

### 1.1 Third-Party Actions (ALL Pinned to Verified 40-Character Commit SHAs)
| Action | Previous Ref | Resolved Release Tag | Verified Full Commit SHA | Type / Date | Workflows Updated | Input Compatibility |
|---|---|---|---|---|---|---|
| `subosito/flutter-action` | `@v2` *(unpinned)* | **`v2.24.0`** | `65e5822761c45b7f5db6a348c78e39e77e3ff2dc` | Annotated (`tag obj: 835556bd...`, `2026-12-13`) | `ci.yml:189`, `release-build.yml:101` | **Verified** via `action.yaml` at pinned SHA (`flutter-version`, `channel`, `cache` present) |
| `gitleaks/gitleaks-action` | `ff98106e... # v2.3.9` | `v2.3.9` | `ff98106e4c7b2bc287b24eaf42907196329070c7` | Already pinned — **re-verified exact match** | `release-build.yml:26` | Unchanged |
| `aquasecurity/trivy-action` | `ed142fd0... # v0.36.0` | `v0.36.0` | `ed142fd0673e97e23eac54620cfb913e5ce36c25` | Already pinned — **re-verified exact match** | `release-build.yml` (`6×` incl. new Backend/Web JSON exports), `ml-candidate-assessment.yml` (`6×`) | Unchanged |

### 1.2 First-Party `actions/*` Actions (Untouched per Policy — Verified Current SHAs Recorded)
Per Phase 16 guidance (*"Do not modify first-party GitHub-provided actions unnecessarily"*), all `actions/*` references were **left untouched** (no major version bumps from `v4`/`v5` to `v6`/`v7`). Verified current SHAs are recorded below if the owner chooses optional defense-in-depth pinning in a future PR:

| First-Party Action Tag | Current Exact Tag | Verified Commit SHA | Latest Upstream Release (Info Only — NOT Bumped) |
|---|---|---|---|
| `actions/checkout@v4` | `v4.4.0` | `11d5960a326750d5838078e36cf38b85af677262` | `v7.0.1` (`2026-07-20`) |
| `actions/setup-java@v4` | `v4.9.1` | `cf277c60eb25467037889841efdb72551f06f6c3` | `v6.3.0` (`2026-11-14`) |
| `actions/setup-python@v5` | `v5.6.0` | `a26af69be951a213d495a4c3e4e4022e16d87065` | `v7.1.0` (`2026-10-22`) |
| `actions/cache@v4` | `v4.3.0` | `0057852bfaa89a56745cba8c7296529d2fc39830` | `v6.1.0` (`2026-06-26`) |
| `actions/upload-artifact@v4` | `v4.6.2` | `ea165f8d65b6e75b540449e92b4886f43607fa02` | `v7.0.2` (`2026-10-07`) |

---

## 2. Removal of Temporary `push` Trigger (`ml-candidate-assessment.yml`)

Confirmed Phase 15 finding: Phase 13 added a temporary `push` trigger scoped to `release/v1.0.0-rc1` + `.github/workflows/ml-candidate-assessment.yml` solely to dispatch candidate assessment before the file existed on `main`. Chainguard adoption completed in Phase 14 (`f111e7b9...`), so the `push` trigger is obsolete.

Exact applied diff:
```diff
--- a/.github/workflows/ml-candidate-assessment.yml
+++ b/.github/workflows/ml-candidate-assessment.yml
@@ -2,14 +2,8 @@

 # Isolated workflow to evaluate ML candidate base images and revalidate Phase 8 fixes
 # WITHOUT modifying ml/Dockerfile, ci.yml, release-build.yml, or .trivyignore.
-# Temporary push trigger strictly scoped to release/v1.0.0-rc1 and this workflow file only.
 on:
   workflow_dispatch:
-  push:
-    branches:
-      - release/v1.0.0-rc1
-    paths:
-      - '.github/workflows/ml-candidate-assessment.yml'
```
- `workflow_dispatch:` preserved.
- `permissions: contents: read` preserved.
- All `6×` pinned `aquasecurity/trivy-action@ed142fd0...` steps preserved.

---

## 3. `flutter analyze` Warning Policy Hardening

Direct inspection of Phase 14 logs (`stage5_logs_52891810593/verify-and-scan_163745384009.log` and `stage2_logs_52891774062/frontend_163745266469.log`) confirmed:
- **`84` `info` notices, `0` `warning`s, `0` `error`s** in BOTH Stage 2 and Stage 5.
- **Change applied:** Replaced `flutter analyze --no-fatal-infos --no-fatal-warnings --no-pub` with **`flutter analyze --no-fatal-infos --no-pub`** in both `.github/workflows/ci.yml` and `.github/workflows/release-build.yml`.
- **Policy justification:** Existing `84` info notices remain non-fatal (zero findings suppressed or ignored), while any **new analyzer warning or error** now fails CI immediately.

---

## 4. Workflow Pin & Syntax Verification Summary

`verify_all_action_pins.py` (`exit 0`, `0` errors) and upgraded `scripts/test_ci_workflow_integrity.py` (`15/15 PASS`, `exit 0`, `0` warnings, `0` errors):

| Workflow | Triggers | Jobs | Total `uses:` | Third-Party SHA-Pinned | First-Party `actions/*` |
|---|---|---|---:|---:|---:|
| `ci.yml` | `workflow_dispatch`, `push`, `pull_request` | `5` (`integrity`, `ml`, `backend`, `postgres-matrix`, `frontend`) | `12` | **`1/1`** | `11` *(untouched)* |
| `release-build.yml` | `workflow_dispatch`, `push` | `3` (`verify-and-scan`, `postgres-matrix`, `release-gate`) | `17` | **`8/8`** | `9` *(untouched)* |
| `ml-candidate-assessment.yml` | **`workflow_dispatch` only** | `4` | `15` | **`6/6`** | `9` *(untouched)* |

*(Note: `actionlint` and `yamllint` are not installed locally; hosted GitHub Actions execution remains pending separate commit/push authorization.)*
