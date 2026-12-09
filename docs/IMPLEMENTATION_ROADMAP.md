# CrickBro — Implementation Roadmap

This roadmap sequences delivery into five strictly verified phases so each foundational layer is tested end-to-end before building higher-level real-time and AI capabilities.

---

## Phase 1 — Cricket Intelligence Completion *(Active Phase)*

**Objective:** Make Module A (Cricket Intelligence) and Module E/F (Historical Exploration & Match Simulation) mathematically accurate, format-complete (T20, ODI, Test), data-backed (zero fabricated stats), and evaluated against historical outcomes.

### Workstreams
1. **Database & Player Identity (`V2__cricket_intelligence_phase1.sql`)**
   - Add `players` and `player_aliases` tables (with Cricsheet `info.registry.people` ID support).
   - Extend `matches` with `format`, `competition`, `season`, `outcome_type`, `winner_team`, `result_summary`, `cricsheet_match_id`, `payload_sha256`, `canonical_archive`, `days_scheduled`, and nullable `overs_per_innings` for Test matches.
   - Extend `innings` to support innings 1–4, `declared`, `forfeited`, `follow_on`, `target_runs`.
   - Extend `ball_events` with innings 1–4, player FK references, extras component columns (`wides_runs`, `noballs_runs`, `byes_runs`, `legbyes_runs`, `penalty_runs`), `fielder_names`, and `(batter, bowler)` / `(batter_player_id, bowler_player_id)` indexes.
   - Add `player_matchup_stats` (per-match rollup) and `historical_tactical_events` tables.
2. **Format-Correct Match Engine & Cricsheet Ingestion (`A7`, `E`, `F`)**
   - Upgrade `MatchEngine` / `MatchState` / `InningsState` for Test cricket: 1–4 innings, declarations, follow-on eligibility & enforcement, innings victory, draw, tie, no-result, while preserving all T20/ODI invariants.
   - Upgrade `CricsheetParser` for `T20`, `IT20`, `ODI`, `ODM`, `TEST`, `MDM`, full dismissal kinds (`retired hurt` vs `retired out`, `obstructing the field`, etc.), penalty extras, fielders, and registry IDs.
   - Add canonical SHA-256 duplicate detection and batch/ZIP Cricsheet archive import (`POST /api/historical/import/batch`).
   - Fix `CricketDataOrgProvider` Test/ODI target & multi-innings handling and fix `BowlingQuotaCalculator` Test `maxOvers = null` bug.
3. **Batter-vs-Bowler Historical Analysis (`A2`)**
   - Build `PlayerMatchupService` + `PlayerDirectoryService` supporting filters (`format`, `competition`, `season`, `fromDate`, `toDate`), dismissal-type breakdowns, dot-ball %, runs/dismissal, format breakdown, sample size, and dataset coverage.
   - Strictly distinguish zero dismissals in observed balls vs no historical data available.
4. **Historical Captaincy & Tactical Decision Engine (`A3`)**
   - Build `TacticalEventExtractor` & `HistoricalTacticalService` extracting factual over-level tactical events (death bowler reservation, bowler rotation, part-timer usage, batting acceleration, post-wicket consolidation) with pre/post outcomes, available bowlers, matchup context, missing-data disclosures, and non-speculative phrasing.
5. **Bowling Allocation & Key-Over Improvements (`A4`, `A5`)**
   - Fix unbowled XI quality-score ranking bug (`-1.2` conservative prior instead of `0.0`).
   - Incorporate format-aware phase baselines (T20 vs ODI vs Test), batter-vs-bowler historical matchups, and empirical historical allocation tendencies.
6. **Win Probability Evaluation & Test Model (`A6`, `A7`)**
   - Implement format-specific Test win/draw/loss estimation (lead, wickets, overs/days remaining, 4th-innings chase vs draw).
   - Build `WinProbabilityEvaluator` generating historical match-state snapshots and computing Brier score, log loss, 10-bin calibration / ECE, and breakdowns by format & match phase.
7. **Frontend Intelligence & Truthfulness Upgrade (`Section 9`, `Section 12`)**
   - Remove silent fake-score fallback in `HomePage` and `LiveMatchCentrePage`; clearly distinguish offline fallback vs unconfigured provider vs demo preview.
   - Replace hardcoded fake stats in `HeadToHeadFightCard` with real `PlayerMatchupPanel` connected to `/api/historical/matchups`.
   - Add `HistoricalTacticalPanel`, `WinProbabilityCalibrationPanel`, Test multi-innings UI + declaration/draw controls, batch Cricsheet `.zip`/JSON uploader, and beginner plain-language tooltips + Result/Explanation/Evidence/Confidence/Limitations on every prediction.
8. **Verification & Documentation**
   - Unit, property, integration, frontend Vitest, and live Chrome DevTools inspection.

---

## Phase 2 — AI Cricket Companion ("Bro")

**Scope:**
- Persistent `ai_conversations` and `ai_messages` tables (Flyway V3).
- Backend LLM orchestrator (server-side API key via OpenAI / Anthropic / Gemini) with strict tool-calling against CrickBro's real backend services:
  - `get_current_match_state`
  - `get_player_matchup_stats`
  - `get_win_probability`
  - `get_bowling_allocation`
  - `get_key_over_analysis`
  - `search_historical_scenarios`
  - `get_historical_tactical_events`
- Grounded response validation: citations/tool-trace displayed in UI; refuses to fabricate unavailable statistics.
- Voice loop: browser mic capture, speech-to-text, streaming text response, text-to-speech, interruption/stop-speaking controls.

---

## Phase 3 — Live Creator Streaming (Module B)

**Scope:**
- Managed WebRTC/LL-HLS provider integration (recommended: **LiveKit Cloud / LiveKit Server SDK** — see `EXTERNAL_SERVICES.md`), keeping API key/secret strictly server-side.
- Flyway V4 tables: `creator_profiles`, `live_streams`, `stream_participants`, `stream_chat_messages`, `stream_moderation_actions`, `content_reports`.
- Creator Studio & Viewer Experience replacing the SVG-only `ReelsPage` demo with real creator commentary/reaction streams (title, description, match link, start/end lifecycle, live viewer presence, chat, reactions, kick/mute/ban moderation, report stream, follow creator).

---

## Phase 4 — Random Cricket Fan Connections (Module C)

**Scope:**
- Spring WebSocket + STOMP / JSON signaling + Redis distributed presence & atomic matchmaking queue (`waiting` -> `matched` -> `connecting` -> `connected` -> `skipped`/`disconnected`/`reported`).
- Peer-to-peer WebRTC audio/video with configurable STUN/TURN (`coturn` / managed TURN), self-match prevention, heartbeat/disconnect cleanup.
- Mandatory safety gates: explicit age confirmation + camera/mic consent modal before media capture, persistent `user_blocks` & `abuse_reports`, rate limiting, and moderation audit trail, replacing simulated local state in `BroZonePage`.

---

## Phase 5 — Platform Polish, Auth & Production Readiness

**Scope:**
- JWT / OAuth2 user authentication & persistent profiles (unifying creator profiles, saved matchups, moderation identity).
- Responsive mobile UX audit, bundle optimization (splitting `three.js` / `recharts` further), Prometheus/Actuator observability metrics, production Docker Compose + Nginx TLS deployment guide, and full security review.
