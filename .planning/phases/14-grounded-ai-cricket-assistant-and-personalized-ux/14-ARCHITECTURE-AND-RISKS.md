# Phase 14 Architecture & Risk Notes

## Architecture Overview
Phase 14 extends CrickBro's deterministic `GROUNDED_ENGINE` AI assistant and adds persistent user personalization under strict `V10` Row-Level Security:

1. **Grounded AI Cricket Assistant (`14-01`, `14-03`):**
   - `AiCompanionService` remains 100% deterministic (`GROUNDED_ENGINE`) — no external LLM is used as a source of cricket facts.
   - Expands routing to `DiscoveryService` (player/team profiles), `VenueAnalyticsService` (venue intelligence), `HistoricalMatchService` (archive search), `PlayerMatchupService`, and `MatchIntelligenceService`/`BallInsightService`.
   - Every response includes structured `AiCitationDto` (`dataSource`, `entityType`, `entityName`, `sampleSize`, `coverageNote`) and explicit `responseMode` (`GROUNDED_ENGINE`, `GROUNDED_DEGRADED`, `INSUFFICIENT_DATA`, `UNSUPPORTED_QUESTION`).
   - Flutter `AiChatScreen` & `ChatConversationScreen` remove all mocked voice STT/TTS controls and display citations + honest status banners.

2. **Personalized UX & `V10` RLS (`14-02`, `14-04`):**
   - Additive Flyway `V10__stage3_user_saved_and_notifications.sql` creates `saved_matches`, `saved_players`, and `user_notifications` with `owner_user_id = current_app_user_id()`, `NOBYPASSRLS` grants to `crickbro_app`, and `ENABLE` + `FORCE ROW LEVEL SECURITY`.
   - `V1`–`V9` remain completely untouched.
   - Flutter `PlayerProfileScreen`, `MatchCentreScreen`, `NotificationsScreen`, `HomeScreen`, and `SettingsScreen` persist user actions and render honest loading/empty/error states.

## Key Risks & Mitigations
| Risk | Mitigation |
|---|---|
| Private match leakage via AI retrieval | Enforce `CurrentUserContext.requireCurrentUserId()` and `PUBLIC` / owner-only checks before any telemetry or archive lookup. |
| Prompt injection via user input or DB strings | Sanitize user prompt, bound length (`2000` chars), and never execute dynamic queries or treat retrieved text as instructions. |
| Cross-user access to `V10` tables | `ENABLE` + `FORCE ROW LEVEL SECURITY` on `saved_matches`, `saved_players`, `user_notifications` verified by `V10RlsIsolationIntegrationTest`. |
| Stale async responses in Flutter AI chat | Request-sequence counter in `AiChatScreen` discards out-of-order responses. |
| Mocked voice UI misleading users | Complete removal of `_VoicePhase`, `'Use sample voice'`, and no-op `onToggleSpeak`. |

## Verification Strategy
- **Backend:** `./mvnw clean verify` (including `AiCompanionGroundingTest`, `AiCompanionIntegrationTest`, `V10RlsIsolationIntegrationTest`, `UserEngagementIntegrationTest`).
- **Flutter:** `flutter analyze`, `flutter test` (including `ai_chat_widget_test.dart`, `personalization_widget_test.dart`), `flutter build web`.
- **Invariants:** `MatchEngine` untouched, `V1`–`V9` untouched, `crickbro.ml.enabled=false`.
