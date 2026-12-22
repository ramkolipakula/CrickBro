---
phase: 20-model-registry-drift-monitoring-rollback-and-grounded-ai
plan: 02
subsystem: spring-boot-registry-sync-grounded-ai-and-flutter
tags: [registry-sync, cache-invalidation, rollback-orchestration, drift-monitoring, grounded-ai, provenance, flutter-ui]
requires:
  - Phase 20-01 Python ML Multi-Slot Registry, Drift & Rollback APIs
  - Phase 14 GROUNDED_ENGINE AiCompanionService & AiCitationDto
  - Phase 19-02 PlayerForecastService & TournamentIntelligenceService
provides:
  - MlInferenceClient registry health, refresh, rollback, drift endpoints & real X-Model-Version extraction
  - ModelRegistrySyncService atomic generation tracking, cache invalidation, < 5s multi-instance rollback orchestration, and fail-closed degraded fallback
  - ModelDriftMonitoringService paired with V1-V10 ModelCalibrationService NOT_VERIFIABLE timing caveats
  - Operator-gated POST /api/intelligence/ml/{refresh,rollback,drift} & public GET /api/intelligence/ml/drift
  - Expanded AiCompanionService & AiCitationDto routing Phase 17-19 insights with provenance and unsupported-claim rejection
  - Flutter AiCitationTile provenance tags and ModelCalibrationScreen on-demand PSI drift & multi-slot readiness view
affects:
  - Phase 21 Stage 4 Cross-Stack Verification & Exit Gate
tech-stack:
  added: []
  patterns:
    - Degraded fallback flag on integrity/rollback failure forces Stage 1 deterministic fallback and prevents stale cached ML claims
    - Backward-compatible 5-arg AiCitationDto & 11-arg AiCompanionService constructors alongside optional ML provenance fields
    - On-demand Flutter drift check preserving initial /api/intelligence/calibration fetch contract
key-files:
  created:
    - backend/src/main/java/com/crickbro/intelligence/ModelRegistrySyncService.java
    - backend/src/main/java/com/crickbro/intelligence/ModelDriftMonitoringService.java
    - backend/src/test/java/com/crickbro/intelligence/ModelRollbackIntegrationTest.java
    - backend/src/test/java/com/crickbro/intelligence/RollbackFailureTest.java
    - backend/src/test/java/com/crickbro/intelligence/MlHealthIndicatorTest.java
    - backend/src/test/java/com/crickbro/ai/AiGroundingMlTest.java
  modified:
    - backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java
    - backend/src/main/java/com/crickbro/intelligence/MlHealthIndicator.java
    - backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java
    - backend/src/main/java/com/crickbro/intelligence/MatchIntelligenceService.java
    - backend/src/main/java/com/crickbro/intelligence/PlayerForecastService.java
    - backend/src/main/java/com/crickbro/intelligence/TournamentIntelligenceService.java
    - backend/src/main/java/com/crickbro/ai/AiCitationDto.java
    - backend/src/main/java/com/crickbro/ai/AiCompanionService.java
    - backend/src/main/java/com/crickbro/security/SecurityConfig.java
    - backend/src/test/java/com/crickbro/intelligence/IntelligenceContractTest.java
    - frontend/lib/data/models/social_ai_models.dart
    - frontend/lib/data/models/intelligence_models.dart
    - frontend/lib/data/services/crickbro_api_service.dart
    - frontend/lib/features/ai_chat/chat_conversation_screen.dart
    - frontend/lib/features/discovery/model_calibration_screen.dart
    - frontend/test/ai_chat_widget_test.dart
    - frontend/test/calibration_dashboard_widget_test.dart
key-decisions:
  - "Removed hardcoded tournament-sim-v1 in IntelligenceController in favor of propagated report.modelVersion() or 'none'."
  - "Failed-closed degradedFallbackActive state clears caches and routes WinProbability/PlayerForecast/Tournament predictions to Stage 1 deterministic fallbacks."
  - "Protected /api/intelligence/ml/{refresh,rollback,drift} behind JWT + HistoricalIngestionAuthorizationService operator checks while keeping GET /api/intelligence/ml/drift read-only public."
  - "No V11 migration added; V1-V10 (including ai_messages and V7 ml_* tables) remain immutable."
duration: 1 session
completed: 2026-12-15
---

# Phase 20-02: Spring Boot Registry Sync, Drift Integration, Grounded AI & Flutter Provenance Summary

**Connected Spring Boot and Flutter cleanly to Phase 20-01's multi-slot registry, drift diagnostics, enriched `/actuator/health`, `< 5s` rollback orchestration, and `GROUNDED_ENGINE` provenance — passing `191/191` backend (`.\mvnw.cmd clean verify`), `76/76` Python ML, `103/103` Flutter widget/unit tests, `0` analyze errors/warnings, and `flutter build web`.**

## What Was Implemented

1. **Spring Boot ML Sync, Drift & Health ([MlInferenceClient.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/MlInferenceClient.java), [ModelRegistrySyncService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/ModelRegistrySyncService.java), [ModelDriftMonitoringService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/ModelDriftMonitoringService.java), [MlHealthIndicator.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/MlHealthIndicator.java)):**
   - Added timeout-bounded `fetchRegistryHealth`, `triggerRegistryRefresh`, `triggerRollback`, and `evaluateDrift` using `X-Correlation-Id` and separate `crickbro.ml.registry-admin-token` Bearer auth without exposing internal URLs, paths, or credentials.
   - `ModelRegistrySyncService` tracks `registry_generation` and per-slot active versions, clears caches (`evictModelCaches()`) on version/generation changes or rollback, orchestrates multi-instance rollback convergence under `< 5,000 ms`, and activates fail-closed Stage 1 fallback (`degradedFallbackActive=true`) on corrupt/unreachable rollback failures (integrated across `MatchIntelligenceService`, `PlayerForecastService`, `TournamentIntelligenceService`).
   - `MlHealthIndicator` preserves `UP (mlEnabled=false, mode=HEURISTIC_ONLY)` when disabled, delegates enabled health synchronization to `ModelRegistrySyncService.syncHealth()` in a single upstream `/health` request (updating generation, all active slots, and cache invalidation listeners, while `MatchIntelligenceService` also syncs bowling imitation/outcome versions and fails closed on degraded fallback), and reports `DOWN` on circuit-open, unreachable upstream, or `integrityStatus=FAILED`.
2. **Controllers & Security ([IntelligenceController.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/intelligence/IntelligenceController.java), [SecurityConfig.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/security/SecurityConfig.java)):**
   - Removed hardcoded `"tournament-sim-v1"` header values; propagates actual `modelVersion` or `"none"`.
   - Added public read-only `GET /api/intelligence/ml/drift` and operator-gated (`401`/`403` fail-closed via `HistoricalIngestionAuthorizationService`) `POST /api/intelligence/ml/{drift,refresh,rollback}`.
3. **Grounded AI Expansion (`20-D`) ([AiCitationDto.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/ai/AiCitationDto.java), [AiCompanionService.java](file:///d:/CrickBro/backend/src/main/java/com/crickbro/ai/AiCompanionService.java)):**
   - Extended `AiCitationDto` backward-compatibly with nullable `modelSource`, `modelVersion`, and `confidenceNote`.
   - Added deterministic AI routes for Phase 19 Player Forecast (`STAGE1_DETERMINISTIC_FALLBACK` vs `INSUFFICIENT_DATA` vs `ML_MODEL`), Tournament Intelligence (`STAGE1_DETERMINISTIC_STANDINGS` strictly separated from `UNAVAILABLE`/`INSUFFICIENT_DATA` projections), and match-context Phase 17/18 enrichment (including historical imitation-vs-optimality & observational selection-bias caveats).
   - Rejected causal guarantees, betting/fantasy wagering prompts, unreleased lineup/injury speculation, and prompt injections fail-closed (`UNSUPPORTED_QUESTION`), while re-throwing `AccessDeniedException` on private matches.
4. **Flutter Presentation (`frontend/`):**
   - Rendered optional `modelSource`, `modelVersion`, and `confidenceNote` tags in `AiCitationTile` (`chat_conversation_screen.dart` / `social_ai_models.dart`).
   - Added on-demand multi-slot readiness & PSI drift card to `ModelCalibrationScreen` (`intelligence_models.dart`, `crickbro_api_service.dart`, `model_calibration_screen.dart`).
