# CrickBro — `V11` + `V12` Owner Approval Record

**Record Type:** Governance Decision Record (Owner Option Selection)  
**Decision ID:** `GOV-V11-V12-OPT-A-2026-12-28`  
**Decision Date:** `2026-12-28`  
**Repository:** `ramkolipakula/CrickBro` | **Branch:** `main` | **Base HEAD:** `7349a304d4693e99bc584ef293ff5cec8b7f20c5`  
**Decision Status:** **`OWNER DECISION RECEIVED — RECORDED LOCALLY`**

---

## 1. Explicit Owner Decision

- **Selected Option:** **`OPTION A — APPROVE V11 AND V12 TOGETHER`**
- **Nature of Decision:** Explicit owner instruction received on `2026-12-28` (NOT inferred from prior autonomous execution or technical recommendations).
- **Resolves Conflict Between:**
  - `CrickBro_Full_App_Completion_and_Release_Plan (1).docx` (required explicit owner authorization prior to creating/keeping `V11`/`V12`)
  - `execution_plan.md` (authorized gated local creation after M4 design review)
- **Prior Technical Basis:**
  - [V11_V12_GOVERNANCE_AND_RATIFICATION.md](V11_V12_GOVERNANCE_AND_RATIFICATION.md)
  - [V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md](V11_V12_INDEPENDENT_TECHNICAL_REVIEW.md)

---

## 2. Exact Approved Migration Package

Both files remain byte-identical to their reviewed Phase 2 state (zero SQL edits):

| Version | File | Size (Bytes) | SHA-256 | Flyway `10.20.1` CRC32 | Scope |
|---|---|---:|---|---:|---|
| **`V11`** | `backend/src/main/resources/db/migration/V11__tier1_identity_tiebreaker_provenance.sql` | `10,535` | `bc4418dd3f894f54d41ac1d488c809810e52134fe8ad84a9edd5890c27023176` | `637418543` | Tier 1: canonical match identity, suffix-alias normalization (`canonical_match_key`), tie-breaker columns preserving legacy winner-only `TIE`, `dataset_versions.coverage_json` preserved as `TEXT` |
| **`V12`** | `backend/src/main/resources/db/migration/V12__tier2_replacements_revised_balls_outcome_method.sql` | `7,797` | `1756a2e47e44ae35f44a602c71932f3ceffd95ef0c4c349d977807ad65a1f08d` | `-1138832539` | Tier 2: `match_replacements` table (with forced visibility-first `V9` RLS & least-privilege grants), `innings.revised_max_legal_balls` (integer legal balls), `matches.outcome_method` (`'D/L'`, `'Awarded'` only), `ball_events.non_boundary` (`DEFAULT FALSE`) |

**Coordinated Package Rule:** `V11` and `V12` are approved together as a single ordered migration package (`V1..V10 → V11 → V12`). Immutable baseline migrations `V1`–`V10`, `MatchEngine.java`, and `WinProbabilityService.java` remain untouched and byte-identical.

---

## 3. Explicit Approval Limitations (What Is NOT Authorized)

Approving **Option A** approves the **migration design and coordinated local package only**. It does **NOT** authorize any of the following operations — each requires separate, explicit owner authorization:

- ❌ **NO live migration execution** (staging `mmvsqckeoklyopzjsedi` or production)
- ❌ **NO staging migration execution**
- ❌ **NO production migration execution**
- ❌ **NO live Supabase write operations** or role bootstrap/rotation
- ❌ **NO Git commit, push, merge, tag, branch creation, or pull request creation**
- ❌ **NO hosted GitHub Actions CI trigger**
- ❌ **NO backend, frontend, or ML deployment**
- ❌ **NO credential rotation**
- ❌ **NO ML enablement** (`CRICKBRO_ML_ENABLED` stays `false`; Phase 24 gate `89.7282% < 99.5%` is NOT waived)
- ❌ **NO tournament simulation enablement** (`CRICKBRO_TOURNAMENT_SIM_ENABLED` stays `false`)

---

## 4. Stage Separation (Zero Conflation / Zero Fabricated Records)

| Stage | Status | Evidence / Note |
|---|---|---|
| Owner decision received | **`RECEIVED (2026-12-28)`** | Explicit Option A instruction in Phase 3 task prompt |
| Governance record updated | **`DONE (2026-12-28)`** | Recorded across this file, governance doc, independent review, RC report, handoff, execution log |
| External signature / GitHub approval URL | **`NONE (NOT RECORDED)`** | No cryptographic signature, ticket ID, or GitHub PR approval exists; none fabricated |
| Migration technical validation | **`PASS (local)`** | [V11_V12_COMBINED_MIGRATION_VALIDATION.md](V11_V12_COMBINED_MIGRATION_VALIDATION.md) |
| Local disposable-DB validation (PG `17.12` + Flyway `10.20.1`) | **`PASS (14/14)`** + PG `17.12` SCRAM drill **`9/9`** | [V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md](../evidence/V11_V12_DISPOSABLE_POSTGRES_VALIDATION.md) |
| Local PostgreSQL `16` validation | **`BLOCKED (PG 16 not installed locally)`** | Deferred to hosted CI `postgres-matrix` after separate push authorization |
| Hosted CI execution | **`NOT RUN`** | Requires separate push / branch authorization |
| Live staging migration (`mmvsqckeoklyopzjsedi`) | **`NOT AUTHORIZED / NOT EXECUTED`** | Also blocked on backup/PITR, read-only preflight, collision SQL, and hosted CI |
| Live production migration | **`NOT AUTHORIZED / NOT EXECUTED`** | Production verdict remains `NO-GO` |

---

## 5. Next Separate Owner Authorizations Required (In Order)

1. Authorize creating a commit and pushing a review branch (e.g., `release/v1.0.0-rc1`) to trigger hosted CI (`ci.yml` + `release-build.yml`, incl. PostgreSQL `16` & `17`, Docker, Trivy, Gitleaks).
2. Confirm staging backup, isolated restore, and PITR window on `mmvsqckeoklyopzjsedi`, and authorize read-only live preflight (`supabase_preflight.ps1`, `invoke_supabase_flyway_history_check.ps1`, pre-`V11` collision SQL).
3. Separately authorize staging bootstrap + Flyway `V1`–`V12` migration execution on direct port `5432` (never `6543`).
4. Keep `CRICKBRO_ML_ENABLED=false` until the `99.5%` Phase 24 gate is legitimately resolved or a separate ML policy decision is formally issued.
