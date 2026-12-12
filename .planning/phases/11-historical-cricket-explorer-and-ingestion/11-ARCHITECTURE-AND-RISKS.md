# Phase 11 Architecture, Dependencies, Risk Register & Approved Decisions

**Phase:** `11 — Historical Cricket Explorer & In-App Cricsheet Ingestion` (`Stage 3.1`)
**Baseline HEAD:** `a2f8ebe8157ed9523c83c1a6c17b48db51e7aa5e`
**Status:** Executing Plan 11-01 -> 11-02 -> 11-03 (Approved Decisions Incorporated)

---

## 1. Existing Infrastructure Reused (Verified in Source)

| Layer | Existing Asset | How Phase 11 Reuses It |
|---|---|---|
| **Database (`V1`–`V8`)** | `matches`, `innings`, `ball_events`, `teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, `ingestion_jobs`, `idx_matches_canonical_date_created`, `V8` `p_ingestion_jobs_read` RLS, `crickbro_app` (`NOBYPASSRLS`) | Zero new Flyway migrations required; all new endpoints read/write existing V6 tables under V5/V8 RLS. |
| **Domain Engine** | `MatchEngine` (`backend/src/main/java/com/crickbro/domain/`) | Remains 100% untouched; `HistoricalIngestionService` continues validating every regulation delivery via `ReplayService.dryRunParsedMatch` and `MatchEngine.apply`. |
| **Parsing & Ingestion** | `CricsheetParser`, `HistoricalIngestionService`, `ReplayService`, `MatchAnalyticsSyncService` | Reused directly; `HistoricalIngestionService` is hardened for zip security, lifecycle states (`RUNNING` -> `COMPLETED`/`COMPLETED_WITH_ERRORS`/`FAILED`), and rate limiting. |
| **API & Pagination** | `HistoricalController`, `PaginationHeaders`, `GlobalExceptionHandler`, `MatchService.getMatchDetail` | Extended with `/api/historical/matches`, `/api/historical/datasets`, `/api/historical/ingestion-jobs/**`, and read-only `superOvers` on `MatchDetailResponse`. |
| **Flutter Client** | `ArchiveExplorerScreen`, `MatchCentreScreen`, `ScorecardTab`, `CrickbroApiService`, `ApiClient`, `SupabaseAuthService` | Evolved cleanly with `ApiClient.postMultipart`, 3-tab `ArchiveExplorerScreen`, `HomeScreen` link, and Super Over scorecard rendering. |

---

## 2. API Contracts Added / Updated

1. **`GET /api/historical/matches`** *(Public — `canonical_archive = true AND source <> 'MANUAL' AND visibility = 'PUBLIC'`)*
   - Query params: `q` (`<=120`), `format` (`<=16`), `team` (`<=120`), `venue` (`<=200`), `competition` (`<=200`), `season` (`<=32`), `fromDate`, `toDate`, `superOverOnly` (`bool`), `outcomeType` (`<=32`), `page` (`>=0`), `size` (`1..100`).
   - Response: `List<HistoricalMatchItemDto>` with `X-Page`, `X-Size`, `X-Total-Elements`, `X-Total-Pages` headers; rate-limited (`429`).
2. **`GET /api/historical/datasets`** *(Public — V6 `p_dataset_versions_read`)*
   - Paginated `List<DatasetVersionDto>` (`id`, `versionTag`, `sourceName`, `manifestSha256`, `matchesCount`, `ballEventsCount`, `superOverInningsCount`, `coverage`, `createdAt`).
3. **`GET /api/historical/ingestion-jobs`** & **`GET /api/historical/ingestion-jobs/{jobId}`** *(Authenticated — `401` anonymous, V8 `p_ingestion_jobs_read`)*
   - Paginated `List<IngestionJobDto>` (`id`, `datasetVersionId`, `status`, `sourceName`, `filesProcessed`, `matchesIngested`, `matchesSkipped`, `errorMessage`, `startedAt`, `completedAt`).
4. **`POST /api/historical/import/batch`** *(Authenticated + Operator Authorization + Rate-Limited `429`)*
   - Existing multipart endpoint hardened with file-type whitelist, zip path traversal protection, entry/decompressed-size caps, and `RUNNING` -> terminal job status persistence.
5. **`GET /api/matches/{matchId}`** *(Existing Visibility RLS)*
   - Additive `superOvers` array (`List<SuperOverRoundDto>`) populated via read-only `JdbcTemplate` without altering `@SQLRestriction("is_super_over = false")` on JPA entities or Stage 1 `MatchEngine`.

---

## 3. Plan Dependency Map

```text
Phase 10 Complete (a2f8ebe)
  │
  ▼
Plan 11-01 (Wave 1): Ingestion Hardening, Datasets/Jobs APIs, Rate Limiter & Negative Tests
  │
  ▼
Plan 11-02 (Wave 2): Historical Match Browser, SQL Facets, Super Over Scorecard Read & Tests
  │
  ▼
Plan 11-03 (Wave 3): Flutter Multipart Client, 3-Tab ArchiveExplorerScreen, Super Over UI & Widget Tests
```

---

## 4. Security & Data-Integrity Controls

- **Zero Parallel Canonical Tables:** Reuses `V6` `matches`, `innings`, `ball_events`, `teams`, `venues`, `competitions`, `seasons`, `dataset_versions`, `ingestion_jobs`.
- **Idempotency & Safe Retries:** Per-match `TransactionTemplate` rollback on malformed matches + SHA-256 deduplication (`payload_sha256`) ensures retries skip valid persisted matches without duplicating rows.
- **Privacy Isolation:** `GET /api/historical/matches` and `getArchiveFacets()` filter strictly on `canonical_archive = true AND visibility = 'PUBLIC' AND UPPER(COALESCE(source, '')) <> 'MANUAL'`, ensuring private user matches never surface in public archive browsing or facets.
- **Archive/Zip Hardening:** Strict `.json`/`.zip` extension validation, canonical path normalization blocking `..` / absolute paths / drive prefixes / null bytes, `25MB` compressed upload limit, max inspected entries (`500`), max batch matches (`250`), max entry (`5MB`), cumulative decompressed cap (`50MB`), and compression-ratio bomb protection.
- **Auth & Rate Limiting:** JWT required (`401`) on import & job-status endpoints; production requires `app_metadata.role == 'admin'`, local dev uses explicit `crickbro.ingestion.allowed-user-ids` allowlist, fails closed (`403`) otherwise; bounded sliding-window rate limiter (`429`).

---

## 5. Risk Register

| ID | Risk | Impact | Mitigation |
|---|---|---|---|
| **R11-01** | Zip-bomb or oversized archive OOM during batch upload | High | `25MB` compressed limit, `50MB` cumulative decompressed cap, `5MB` per-entry cap, `500` inspected entries max, compression-ratio guard, and `250` match cap. |
| **R11-02** | Unauthorized or user-spoofed caller mutating shared `canonical_archive` pool | High | Fail-closed authorization: production enforces trusted `app_metadata.role == 'admin'` (never `user_metadata`), dev requires explicit `allowed-user-ids`. |
| **R11-03** | Private user matches leaking into Historical Browser or Facets | High | Explicit SQL predicate `canonical_archive = true AND visibility = 'PUBLIC' AND source <> 'MANUAL'` verified by integration tests. |
| **R11-04** | Super Over display breaking Stage 1 `MatchEngine` replay | Critical | Keep `@SQLRestriction("is_super_over = false")` on JPA entities and load `superOvers` solely via read-only SQL into `MatchDetailResponse`. |

---

## 6. Approved Architectural Decisions (2026-12-12)

1. **Authorization Policy (Fail-Closed):**
   - Production profiles (`supabase`, `prod`, `production`) require trusted Supabase JWT claim `app_metadata.role == 'admin'` (never trusting user-editable `user_metadata`).
   - Local development may use an explicit configured user-ID allowlist (`crickbro.ingestion.allowed-user-ids`) or `app_metadata.role == 'admin'`.
   - Fails closed (`403 Forbidden`) when neither mechanism is configured or matched.
2. **Upload & Archive Bounds:**
   - `25 MB` compressed upload limit (`spring.servlet.multipart.max-file-size: 25MB`, `max-request-size: 25MB`), `50 MB` cumulative decompressed limit, `5 MB` per archive entry, `500` inspected archive entries, `250` matches per batch, plus compression-ratio and path-traversal protections.
3. **Flutter File Picker:**
   - Add `file_picker` dependency in `frontend/pubspec.yaml`, supporting `.json` and `.zip` selection and multipart upload + validation.
