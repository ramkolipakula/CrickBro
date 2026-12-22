# Phase 19 Architecture & Risk Register: Player Performance Forecasting & Tournament Intelligence

**Phase:** 19 (`Stage 4.3`)
**Status:** Planning Remediated — Awaiting Approval (No implementation started)
**Dependencies:** Phase 16 (Curated Cricsheet Ingestion & Data Quality Gate); Independent of Phases 17 & 18
**Guardrails:** `MatchEngine.java` untouched, `V1`–`V10` immutable (no `V11`), `crickbro.ml.enabled=false`, Stage 1 deterministic fallbacks remain authoritative.

---

## 1. Existing Capabilities Discovered

1. **Stage 3 Descriptive Analytics (No Duplication):**
   - `DiscoveryService.java` & `DiscoveryComparisonService.java` compute historical player career stats, format splits, and head-to-head comparisons.
   - `SeriesIntelligenceService.java` & `SeriesStandingsCalculator.java` compute current tournament/series standings and NRR from `V6` `competitions` and `seasons`.
   - `PhaseAnalyticsService.java` & `PartnershipAnalyticsService.java` compute historical phase-by-phase and partnership aggregates.
2. **Player Role Metadata Investigation (`V2`–`V10`):**
   - `players` table (`V2`) contains only `id`, `cricsheet_person_id`, `canonical_name`, `display_name`, `normalized_name`, `country`, `created_at`, `updated_at`.
   - **Finding:** Trustworthy explicit player role metadata does **not** exist in the schema.
   - **Resolution:** `BATTING` and `BOWLING` are treated strictly as **prediction tasks**, never fabricated static player-role classifications. Eligibility is derived independently per format and task from observed ball-by-ball participation.

---

## 2. Mandatory Player Eligibility & Forecast Target Definitions

### 2.1 Independent Task & Format Eligibility
- **Format Separation:** `T20` (IPL + T20I), `ODI`, and `TEST` are trained, evaluated, and served as strictly separate methodologies/models.
- **Independent Task Eligibility:**
  - **`BATTING` Task:** Requires `>= 10` eligible batting innings AND `>= 60` balls faced in that format.
  - **`BOWLING` Task:** Requires `>= 10` eligible bowling innings AND `>= 60` legal balls bowled in that format.
  - **Cross-Task Isolation:** Batting eligibility never qualifies a player for bowling forecasts, and bowling eligibility never qualifies a player for batting forecasts.
  - **Below Threshold:** Must explicitly return `status: "INSUFFICIENT_DATA"` with `innings_count` and `balls_count` metadata. Never manufacture noisy point estimates.

### 2.2 Exact Forecast Target Definitions
- **Batting Targets:**
  - **Primary:** Runs scored per eligible batting innings.
  - **Secondary (only if adequately supported):** Batting strike rate ($\frac{\text{runs}}{\text{balls\_faced}} \times 100$).
  - **Edge-Case Rules:**
    - *Not-outs:* Included as valid eligible batting innings if the player batted; runs and balls faced are counted.
    - *Did-not-bat (DNB):* Excluded from eligible batting innings count and target.
    - *Abandoned / No-result innings:* Excluded from eligible batting innings count and target.
- **Bowling Targets:**
  - **Primary:** Wickets taken per eligible bowling innings; runs conceded per eligible bowling innings.
  - **Secondary:** Economy rate ($\frac{\text{runs\_conceded}}{\text{legal\_balls\_bowled} / 6.0}$) defined **only** with `legal_balls_bowled > 0` as the denominator.
  - **Edge-Case Rules:**
    - *Did-not-bowl:* Innings where the player bowled `0` legal balls are excluded from eligible bowling innings count and target.
    - *Abandoned / No-result innings:* Excluded from eligible bowling innings count and target.
- **Horizon Definitions (Strict Point-in-Time):**
  - `NEXT_1_MATCH`: Target value in the next eligible innings $m_{t+1}$ after prediction timestamp $t$.
  - `ROLLING_5_MATCH`: Mean target value $\frac{1}{5}\sum_{k=1}^{5} y_{p, m_{t+k}}$ across the next 5 eligible innings after $t$.
  - **Leakage Prevention & Rolling-Window Purge Algorithm:** All features for prediction at sample $(p, m_t)$ must be computed strictly from observations with `match_date < date(m_t)`. Samples are assigned to splits by prediction-origin date `date(m_t)`: `train` (`date(m_t) < t_train_end`), `validation` (`t_train_end <= date(m_t) < t_val_end`), `test` (`date(m_t) >= t_val_end`). For `ROLLING_5_MATCH`:
    1. Each sample $(p, m_t)$ requires a complete 5-appearance target window $W(p, m_t)$ = player $p$'s next 5 eligible appearances after $m_t$ (`|W(p, m_t)| == 5`; incomplete windows are excluded).
    2. **Purge rule:** Any `train` sample whose $W(p, m_t)$ contains any match with `match_date >= t_train_end` is purged from `train`; any `validation` sample whose $W(p, m_t)$ contains any match with `match_date >= t_val_end` is purged from `validation`.
    3. Thus no target match appears in target windows of samples assigned to different splits.

---

## 3. Evaluation, Calibration & Promotion Gates

- **Identical Holdout:** ML models and Stage 1 deterministic baselines (expanding/rolling historical player average) must be evaluated on **identical** chronological, match-grouped test observations.
- **Stratified Reporting:** Metrics reported separately per `(format, task, horizon)`.
- **Minimum Evaluation Coverage (All Simultaneous):** `>= 30` eligible test matches AND `>= 15` unique test players AND `>= 50` eligible player-innings per `(format, task, horizon)` cell.
- **Metrics & Simultaneous Promotion Gates (No OR-Based Paths):**
  - **Primary Metric:** `MAE` (Mean Absolute Error).
  - **Secondary Metrics:** `RMSE`, `R^2` (or skill score $1 - \text{MSE}_{\text{ML}} / \text{MSE}_{\text{baseline}}$).
  - **Two-Way Match/Player Dependency-Aware Bootstrap (`B = 1,000`):**
    1. Let $M$ be unique test matches and $P$ be unique test players. If $|M| < 30$, $|P| < 15$, or eligible observations $< 50$, return `INSUFFICIENT_DATA`.
    2. For each seeded resample $b = 1 \dots 1000$: sample $|M|$ matches with replacement (multiplicities $w_m^{(b)}$) and $|P|$ players with replacement (multiplicities $w_p^{(b)}$).
    3. Assign each paired observation $i$ (preserving paired $\hat{y}_i^{\text{ML}}$ and $\hat{y}_i^{\text{base}}$) combined weight $w_i^{(b)} = w_{m(i)}^{(b)} \cdot w_{p(i)}^{(b)}$. If $\sum_i w_i^{(b)} = 0$, discard the resample and deterministically redraw from the same seeded `Generator` stream until $\sum_i w_i^{(b)} > 0$ (bounded by `max_attempts = 10000`). Compute weighted $\Delta\text{MAE}^{(b)} = \frac{\sum_i w_i^{(b)} (|y_i - \hat{y}_i^{\text{base}}| - |y_i - \hat{y}_i^{\text{ML}}|)}{\sum_i w_i^{(b)}}$.
    4. Compute the 95% percentile CI $[q_{0.025}, q_{0.975}]$; require $q_{0.025} > 0$ AND $\text{MAE}_{\text{ML}} \le 0.95 \cdot \text{MAE}_{\text{baseline}}$.
- **Uncertainty Calibration:** 80% prediction intervals (`[interval_low, interval_high]`) calibrated on `validation` residuals only, and verified on untouched `test` data with empirical coverage in `[0.72, 0.88]`.
- **Promotion:** Requires complete evaluation report, SHA-256 artifact checksums, all mandatory gates passing, and explicit human approval. **No automatic promotion.**

---

## 4. Tournament Intelligence (`tournament_sim.py`)

- **Explicit Data Requirements:** Standings and current NRR alone are **never** sufficient to estimate future qualification probabilities. Simulation requires:
  1. Competition rules (points per win/tie/no-result, qualification cutoff, tie-break order: points → wins → NRR).
  2. Validated remaining fixture list (teams, format).
  3. Match outcome probabilities (from calibrated priors or Stage 1 win-prob) and official competition-rule-driven NRR simulation:
     - **All-out innings:** Use full allotted overs as the denominator, not actual overs bowled.
     - **Reduced-overs / DLS-adjusted matches:** Use revised target and allotted overs per official competition rules.
     - **Abandoned / No-result / Ties:** Abandoned and no-result matches are excluded from NRR denominators and split points per competition rules; ties follow competition-specific super-over or points-split rules.
     - **Never** substitute a simplified generic run-rate calculation for official competition rules.
- **Insufficient-Data Behavior:** If competition rules or remaining fixtures are incomplete/missing, return `status: "INSUFFICIENT_DATA"`.
- **Reproducibility & Uncertainty:** Seeded Monte Carlo (`seed`, `N=1000` default) returning qualification probabilities with binomial 95% uncertainty intervals.
- **Player Leader Projections:** Aggregate eligible player forecasts to project expected tournament totals with uncertainty intervals, explicitly distinguishing **expected totals** from **guaranteed rankings**.

---

## 5. Spring Boot Fallback & Flutter Presentation

- **Spring Boot (`crickbro.ml.enabled=false`):**
  - Player endpoints may return eligible deterministic historical averages (`source: "STAGE1_DETERMINISTIC_FALLBACK"`).
  - Tournament endpoints may return current deterministic standings and NRR (`source: "STAGE1_DETERMINISTIC_STANDINGS"`), and **never** return deterministic qualification probabilities.
  - Probabilistic qualification projections must return explicit `UNAVAILABLE` or `INSUFFICIENT_DATA` unless `crickbro.ml.enabled=true` and all required competition rules, remaining fixtures, and validated outcome inputs are available.
  - Stage 1 `MatchEngine` and deterministic calculators remain authoritative.
- **Flutter:**
  - Honest presentation of `INSUFFICIENT_DATA` states, `[interval_low, interval_high]` uncertainty bands, deterministic fallback labels, and non-causal probabilistic disclaimers.
