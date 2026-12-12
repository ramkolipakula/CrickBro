# Requirements: CrickBro

**Core Value:** Every cricket match score, analytical statistic, tactical insight, and prediction surfaced to users must be backed by verified domain rules, honest error states, strict user-level security boundaries, and reproducible empirical data.

---

## Completed Baseline: Stage 1.5 (`BASE`, `BFIX`, `SEC`, `RLS`, `FLUT`, `TEST`) & Stage 2 (`DATA`, `ML`)

- **Stage 1.5 (Phases 1–5):** Complete (`17/17` requirements implemented and verified).
- **Stage 2 (Phases 6–9):** **CONDITIONAL PASS** (`stage2_audit_report.md`, `daeae4b`). Code, schema (`V6`–`V8`), RLS, Python ML leakage/contract tests (`10/10`), Spring Boot (`91/91`), and Flutter (`30/30` + web build) verified locally.
- **Stage 2 External Operational Prerequisites (Remain Pending):**
  - Live remote Supabase verification (`crickbro_app`, `crickbro_ml_ro`, JWKS `ES256`/`RS256`, pooling mode).
  - Real Cricsheet archive bulk ingestion.
  - Real Win Probability ML model training & promotion (`crickbro.ml.enabled` remains `false`).

---

## Stage 3 Requirements — Complete Cricket Analytics Product (`v3.0`)

**Defined:** 2026-12-12
**Priority Legend:**
- **P0:** Essential for core Stage 3 product (MVP)
- **P1:** Important Stage 3 product capabilities
- **P2:** Advanced capabilities (gated on prerequisites / optional config)
- **P3:** Future enhancements (deferred beyond Stage 3)

### Match Centre & Interactive Scoring (`MC`)

- [x] **MC-01 (P0):** Authenticated Flutter flow to create local matches (`POST /api/matches` for `T20`, `ODI`, `TEST`), score deliveries ball-by-ball with idempotency keys (`POST /api/matches/{id}/events`), and execute Test match controls (`declare`, `follow-on`, `draw`) with loading/validation/error states.
- [x] **MC-02 (P0):** Authenticated Flutter replay control bar on local/imported matches wired to `/api/replays/**` (step ball, jump to over, reset/pause) without altering Stage 1 `MatchEngine` deterministic state.
- [x] **MC-03 (P0):** `InsightsTab` in `MatchCentreScreen` wires `/api/live-matches/{id}/tactical-precedents` and `/api/matches/{id}/tactical-precedents`, displaying historical precedent outcomes alongside honest `INSUFFICIENT_DATA` / error states.
- [x] **MC-04 (P0):** `MatchPreviewScreen` replaces hardcoded `'W W L W W'`, `'58% / 42%'`, and local-only `_reminderSet` with a real backend preview endpoint (`GET /api/matches/{id}/preview` / `GET /api/live-matches/{id}/preview`) returning recent team form, venue summary, H2H record, and honest `INSUFFICIENT_DATA` when archive matches are absent.
- [x] **MC-05 (P1):** `WagonWheelPainter` and scoring-zone displays clearly label illustrative trajectories when spatial coordinates are absent and compute real run-distribution zones from `ball_events` where available.

### Historical Cricket Explorer & Ingestion (`HIST`)

- [ ] **HIST-01 (P0):** Backend paginated historical match search endpoint (`GET /api/historical/matches`) supporting filters for `format`, `team`, `venue`, `competition`, `season`, `fromDate`, `toDate`, `superOverOnly`, and `resultType` backed by indexed SQL queries on `V6` tables (`matches`, `teams`, `venues`, `competitions`, `seasons`) with `PUBLIC`/`canonical_archive` visibility enforcement.
- [ ] **HIST-02 (P0):** Flutter `ArchiveExplorerScreen` evolves into a two-mode Historical Cricket Explorer: (1) Match Browser with filter chips and pagination opening directly into `MatchCentreScreen`, and (2) existing Scenario Similarity search.
- [ ] **HIST-03 (P1):** Backend `GET /api/historical/datasets` exposes `dataset_versions` and `ingestion_jobs` coverage summaries (respecting `V8` authenticated `ingestion_jobs` RLS), and Flutter provides an authenticated Cricsheet `.json`/`.zip` batch import & dataset status view wired to `POST /api/historical/import/batch`.

### Player, Team & Series Intelligence (`INTEL`)

- [ ] **INTEL-01 (P0):** Fix `PlayerProfileScreen` to remove silent offline sample fallback on `catch (_)` and render honest loading/empty/error+retry states matching `TeamProfileScreen`.
- [ ] **INTEL-02 (P0):** Backend & Flutter format-segmented (`T20`, `ODI`, `TEST`) and season-segmented batting & bowling statistics on `PlayerProfileDto` and `TeamProfileDto`, with explicit `dataSource` and `matchCount` provenance.
- [ ] **INTEL-03 (P0):** Flutter **Batter vs Bowler Matchup Explorer** wired to existing `GET /api/historical/matchups` with format/competition/season/date filters and honest sample-size indicators.
- [ ] **INTEL-04 (P1):** Backend & Flutter **Player Comparison** (2 batters or 2 bowlers side-by-side) and **Team Head-to-Head Comparison** (`GET /api/discovery/compare/players`, `GET /api/discovery/compare/teams`).
- [ ] **INTEL-05 (P1):** Backend `GET /api/discovery/series` & `GET /api/discovery/series/{id}/standings` aggregating `V6` `competitions`, `seasons`, and `matches` (computed W/L/T/NR/NRR/Pts), replacing 100% hardcoded `SeriesHubScreen` and `PointsTableScreen` with real data + honest empty state when no series matches exist.

### Advanced Cricket Analytics (`ADV`)

- [ ] **ADV-01 (P1):** Backend & Flutter **Phase-Wise Analytics** (`POWERPLAY`, `MIDDLE`, `DEATH`) for matches, teams, and players (run rate, wicket rate, boundary %, dot-ball %, bowling economy) computed from canonical `ball_events`.
- [ ] **ADV-02 (P1):** Backend & Flutter **Venue Intelligence** (`GET /api/historical/venues`, `GET /api/historical/venues/{id}/analytics`) using `V6` `venues` (average 1st-innings score, chase win %, format breakdown, pace vs spin wicket/economy splits where bowler style/archive data exists).
- [ ] **ADV-03 (P1):** Backend & Flutter **Partnership & Scoring Pattern Breakdown** per innings (partnership runs/balls/run-rate contributions, boundary/dot/single distribution).
- [ ] **ADV-04 (P1):** Flutter **Model Calibration & Evaluation Dashboard** wired to existing `GET /api/intelligence/win-probability/evaluation` and `GET /api/intelligence/ml/evaluations` displaying Brier score, log loss, ECE, sample/match counts, and `crickbro.ml.enabled` status honestly.

### AI Cricket Assistant (`AI`)

- [ ] **AI-01 (P1):** Expand `AiCompanionService` (`GROUNDED_ENGINE`) deterministic query routing to support player profiles, team profiles, venue analytics, and historical match lookups with structured source citations (`dataSource`, `sampleSize`) and explicit error/unavailable reporting (removing silent exception swallows).
- [ ] **AI-02 (P1):** Remove or honestly gate non-functional mocked voice STT/TTS buttons (`_VoicePhase.listening`, `'Use sample voice'`, no-op `onToggleSpeak`) in Flutter `AiChatScreen` / `ChatConversationScreen`.

### User Experience & Personalization (`UX`)

- [ ] **UX-01 (P1):** Additive Flyway `V9` migration adding `saved_matches`, `saved_players`, and `user_notifications` tables with `owner_user_id = current_app_user_id()`, `NOBYPASSRLS` grants to `crickbro_app`, and `ENABLE` + `FORCE ROW LEVEL SECURITY`.
- [ ] **UX-02 (P1):** Backend & Flutter persisted **Saved Matches**, **Follow/Save Players** (fixing local-only `_following` in `PlayerProfileScreen`), and **Persistent Notifications** (`Mark all read` persisted in DB).
- [ ] **UX-03 (P1):** Personalized Home dashboard section driven by `UserPreferenceDto` (`favoriteTeams`, `favoritePlayers`, `preferredFormats`) and `SettingsScreen` overhaul (fix dead profile-card chevron, replace hardcoded 5–6 favorite chips with searchable canonical teams/players).

### Production Readiness & Operational Hardening (`PROD`)

- [ ] **PROD-01 (P0):** API rate limiting / abuse protection on public search, matchup, AI chat, and batch-import endpoints, plus SQL statement/query timeout guardrails.
- [ ] **PROD-02 (P0):** Cross-stack health, readiness, and observability contract: Spring Boot Actuator + Python ML `/health` readiness probe, structured MDC `correlationId` propagation across Spring Boot ↔ Python ML calls, and deployment/backup-recovery runbooks (`docker-compose.yml` + cloud runbook).
- [ ] **PROD-03 (P0):** Automated **Live Supabase Preflight Verification** script/checklist validating `crickbro_app` (`NOBYPASSRLS`), `crickbro_ml_ro` (read-only), JWKS `ES256`/`RS256`, and pooling mode (`5432` vs `6543` `prepareThreshold=0`) without weakening `V1`–`V9` RLS.
- [ ] **PROD-04 (P0):** Stage 3 cross-stack exit gate (`mvnw clean verify`, `pytest`, `flutter analyze`, `flutter test --coverage`, `flutter build web`, `V1`–`V9` RLS isolation tests) with `crickbro.ml.enabled` remaining `false` until Stage 2 operational ML promotion is executed.

---

## Future / Deferred Requirements (`P2`–`P3` — Not in Stage 3 MVP)

- **ML-02 (P2):** Bowling Allocation ML model training & promotion (explicitly gated on Stage 2 Win Probability model promotion against real Cricsheet archive).
- **AI-03 (P2):** Optional external LLM synthesis layer strictly grounded in CrickBro backend tool outputs (never fabricated stats; disabled when no LLM key is configured).
- **UX-04 (P3):** Push notifications (FCM/APNs) and multi-step user onboarding wizard.
- **MEDIA-02 (P3):** Real Reels video object-storage CDN playback and LiveKit/WebRTC Fan Connect media transport.

---

## Stage 3 Traceability

| Requirement | Priority | Phase | Status |
|---|---|---|---|
| MC-01, MC-02, MC-03, MC-04 | P0 | Phase 10 (`Stage 3.0`) | Complete |
| MC-05 | P1 | Phase 10 (`Stage 3.0`) | Complete |
| HIST-01, HIST-02 | P0 | Phase 11 (`Stage 3.1`) | Planned |
| HIST-03 | P1 | Phase 11 (`Stage 3.1`) | Planned |
| INTEL-01, INTEL-02, INTEL-03 | P0 | Phase 12 (`Stage 3.2`) | Planned |
| INTEL-04, INTEL-05 | P1 | Phase 12 (`Stage 3.2`) | Planned |
| ADV-01, ADV-02, ADV-03, ADV-04 | P1 | Phase 13 (`Stage 3.3`) | Planned |
| AI-01, AI-02, UX-01, UX-02, UX-03 | P1 | Phase 14 (`Stage 3.4`) | Planned |
| PROD-01, PROD-02, PROD-03, PROD-04 | P0 | Phase 15 (`Stage 3.5`) | Planned |

**Coverage:**
- Stage 3 requirements: 24 total (`P0`: 12, `P1`: 12)
- Mapped to phases (10–15): 24
- Unmapped: 0
- Deferred (`P2`–`P3`): 4 (`ML-02`, `AI-03`, `UX-04`, `MEDIA-02`)

---
*Last updated: 2026-12-12 after Stage 3 Master Planning & Product Architecture*
