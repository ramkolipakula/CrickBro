import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/ai_chat/ai_chat_screen.dart';
import 'package:crickbro/features/ai_chat/chat_conversation_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  AppState buildState(Future<http.Response> Function(http.Request) handler) {
    return AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: MockClient(handler),
        ),
      ),
    );
  }

  Widget wrap(AppState state, Widget child) {
    return ChangeNotifierProvider.value(
      value: state,
      child: MaterialApp(
        theme: CrickTheme.buildLightTheme(),
        home: Scaffold(body: child),
      ),
    );
  }

  testWidgets('GROUNDED_ENGINE renders structured citations, honestyNote, and zero mocked voice controls',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildState((req) async {
      if (req.url.path == '/api/ai/chat') {
        return http.Response(
          jsonEncode({
            'conversationId': 'conv-1',
            'title': 'Virat Kohli',
            'headline': 'Virat Kohli · Career summary',
            'answer': 'Virat Kohli: 120 matches, 4800 runs.',
            'keyFactor': 'Source: CRICSHEET_ARCHIVE (120 matches)',
            'evidenceBullets': ['Matches: 120 · Runs: 4800'],
            'citations': [
              {
                'dataSource': 'CRICSHEET_ARCHIVE',
                'entityType': 'PLAYER',
                'entityName': 'Virat Kohli',
                'sampleSize': 120,
                'coverageNote': 'Verified from 120 canonical matches',
              }
            ],
            'responseMode': 'GROUNDED_ENGINE',
            'honestyNote': 'Grounded in CrickBro match engine and Cricsheet archive.',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      if (req.url.path == '/api/ai/conversations') {
        return http.Response('[]', 200);
      }
      return http.Response('{}', 200);
    });

    await tester.pumpWidget(wrap(state, const AiChatScreen()));
    await tester.pumpAndSettle();

    expect(find.byTooltip('Voice input'), findsNothing);
    expect(find.text('Use sample voice'), findsNothing);
    expect(find.byTooltip('Read answer aloud'), findsNothing);

    await tester.enterText(find.byKey(const Key('ai_chat_input')), 'player Virat Kohli');
    await tester.tap(find.byKey(const Key('ai_chat_send')));
    await tester.pumpAndSettle();

    expect(find.text('Grounded Engine'), findsOneWidget);
    expect(find.text('Verified sources'), findsOneWidget);
    expect(find.textContaining('CRICSHEET_ARCHIVE · PLAYER: Virat Kohli · n=120'), findsOneWidget);
    expect(find.text('Verified from 120 canonical matches'), findsOneWidget);
    expect(find.text('Grounded in CrickBro match engine and Cricsheet archive.'), findsOneWidget);
  });

  testWidgets('INSUFFICIENT_DATA, UNSUPPORTED_QUESTION, and GROUNDED_DEGRADED render honest banners',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    var step = 0;
    final modes = ['INSUFFICIENT_DATA', 'UNSUPPORTED_QUESTION', 'GROUNDED_DEGRADED'];
    final state = buildState((req) async {
      if (req.url.path == '/api/ai/chat') {
        final mode = modes[step++];
        return http.Response(
          jsonEncode({
            'conversationId': 'conv-2',
            'title': 'Test',
            'headline': 'Mode $mode',
            'answer': 'Honest response for $mode',
            'keyFactor': '',
            'evidenceBullets': [],
            'citations': [],
            'responseMode': mode,
            'honestyNote': 'Grounded note',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('[]', 200);
    });

    await tester.pumpWidget(wrap(state, const AiChatScreen()));
    await tester.pumpAndSettle();

    for (final label in ['Insufficient Data', 'Unsupported Question', 'Degraded Mode']) {
      await tester.enterText(find.byKey(const Key('ai_chat_input')), 'query $label');
      await tester.tap(find.byKey(const Key('ai_chat_send')));
      await tester.pumpAndSettle();
      expect(find.text(label), findsOneWidget);
    }
  });

  testWidgets('Historical conversation messages with no retained citations display honest notice',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildState((req) async {
      if (req.url.path == '/api/ai/conversations/conv-hist') {
        return http.Response(
          jsonEncode({
            'id': 'conv-hist',
            'title': 'Old briefing',
            'messages': [
              {
                'id': 'm-1',
                'role': 'ASSISTANT',
                'headline': 'Saved read',
                'content': 'Historical summary',
                'keyFactor': null,
                'evidenceBullets': ['Bullet 1'],
                'citations': [],
                'responseMode': 'GROUNDED_ENGINE',
              }
            ],
            'honestyNote': 'Grounded note',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('[]', 200);
    });

    await state.openAiConversation('conv-hist');
    await tester.pumpWidget(
      wrap(state, const ChatConversationScreen(conversationId: 'conv-hist', title: 'Old briefing')),
    );
    await tester.pumpAndSettle();

    expect(
      find.text('Saved conversation message · Detailed citations are not retained in conversation history.'),
      findsOneWidget,
    );
    expect(find.byTooltip('Read answer aloud'), findsNothing);
  });

  testWidgets('Stale out-of-order response is discarded when newer request completes',
      (tester) async {
    final firstCompleter = Completer<http.Response>();
    var callCount = 0;

    final state = buildState((req) async {
      if (req.url.path == '/api/ai/chat') {
        callCount++;
        if (callCount == 1) {
          return firstCompleter.future;
        }
        return http.Response(
          jsonEncode({
            'conversationId': 'conv-new',
            'title': 'Second',
            'headline': 'Second Answer',
            'answer': 'Fresh response',
            'keyFactor': '',
            'evidenceBullets': [],
            'citations': [],
            'responseMode': 'GROUNDED_ENGINE',
            'honestyNote': 'Fresh note',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('[]', 200);
    });

    final f1 = state.sendAiMessage(prompt: 'First');
    final f2 = state.sendAiMessage(prompt: 'Second');
    await f2;

    firstCompleter.complete(
      http.Response(
        jsonEncode({
          'conversationId': 'conv-old',
          'title': 'First',
          'headline': 'Stale Answer',
          'answer': 'Stale response',
          'keyFactor': '',
          'evidenceBullets': [],
          'citations': [],
          'responseMode': 'GROUNDED_ENGINE',
          'honestyNote': 'Stale note',
        }),
        200,
      ),
    );
    await f1;

    expect(state.activeConversationId, 'conv-new');
    expect(state.activeChatMessages.any((m) => m.content == 'Stale response'), isFalse);
    expect(state.activeChatMessages.any((m) => m.content == 'Fresh response'), isTrue);
  });

  testWidgets('401, 429, and 500 errors show honest error banners and retry succeeds',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    var attempt = 0;
    final state = buildState((req) async {
      if (req.url.path == '/api/ai/chat') {
        attempt++;
        if (attempt == 1) return http.Response('{"message":"Unauthorized"}', 401);
        if (attempt == 2) return http.Response('{"message":"Too many requests"}', 429);
        if (attempt == 3) return http.Response('{"message":"Server error"}', 500);
        return http.Response(
          jsonEncode({
            'conversationId': 'conv-ok',
            'title': 'Recovered',
            'headline': 'Recovered',
            'answer': 'Recovered answer',
            'keyFactor': '',
            'evidenceBullets': [],
            'citations': [],
            'responseMode': 'GROUNDED_ENGINE',
            'honestyNote': 'Recovered note',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('[]', 200);
    });

    await tester.pumpWidget(wrap(state, const AiChatScreen()));
    await tester.pumpAndSettle();

    // 401
    await tester.enterText(find.byKey(const Key('ai_chat_input')), 'test');
    await tester.tap(find.byKey(const Key('ai_chat_send')));
    await tester.pumpAndSettle();
    expect(find.textContaining('Sign in required'), findsOneWidget);

    // Retry -> 429
    await tester.tap(find.byKey(const Key('ai_retry_button')));
    await tester.pumpAndSettle();
    expect(find.textContaining('Rate limit reached'), findsOneWidget);

    // Retry -> 500
    await tester.tap(find.byKey(const Key('ai_retry_button')));
    await tester.pumpAndSettle();
    expect(find.textContaining('HTTP 500'), findsOneWidget);

    // Retry -> 200
    await tester.tap(find.byKey(const Key('ai_retry_button')));
    await tester.pumpAndSettle();
    expect(find.byKey(const Key('ai_error_banner')), findsNothing);
    expect(find.text('Recovered answer'), findsOneWidget);
  });

  testWidgets('AiCitationTile renders optional modelSource, modelVersion, and confidenceNote provenance badges',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildState((req) async {
      if (req.url.path == '/api/ai/chat') {
        return http.Response(
          jsonEncode({
            'conversationId': 'conv-prov',
            'title': 'Forecast',
            'headline': 'Virat Kohli · Stage 1 Deterministic Baseline',
            'answer': 'Stage 1 historical average is 41.20 runs/innings (not an ML prediction).',
            'keyFactor': 'Stage 1 deterministic average',
            'evidenceBullets': ['Source: STAGE1_DETERMINISTIC_FALLBACK'],
            'citations': [
              {
                'dataSource': 'CRICSHEET_ARCHIVE',
                'entityType': 'PLAYER_FORECAST',
                'entityName': 'Virat Kohli',
                'sampleSize': 45,
                'coverageNote': 'Historical per-innings deterministic average',
                'modelSource': 'STAGE1_DETERMINISTIC_FALLBACK',
                'modelVersion': null,
                'confidenceNote': 'Non-ML Stage 1 fallback',
              },
              {
                'dataSource': 'CRICKBRO_ML_SERVICE',
                'entityType': 'MATCH',
                'entityName': 'Ind vs Aus',
                'sampleSize': null,
                'coverageNote': 'Calibrated telemetry',
                'modelSource': 'ML_MODEL',
                'modelVersion': 'wp-t20-v3',
                'confidenceNote': 'ECE 0.0310',
              },
            ],
            'responseMode': 'GROUNDED_ENGINE',
            'honestyNote': 'Grounded note',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('[]', 200);
    });

    await tester.pumpWidget(wrap(state, const AiChatScreen()));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const Key('ai_chat_input')), 'forecast Virat Kohli T20');
    await tester.tap(find.byKey(const Key('ai_chat_send')));
    await tester.pumpAndSettle();

    expect(find.text('Stage 1 Fallback (Non-ML)'), findsOneWidget);
    expect(find.text('Non-ML Stage 1 fallback'), findsOneWidget);
    expect(find.text('ML Model'), findsOneWidget);
    expect(find.text('v: wp-t20-v3'), findsOneWidget);
    expect(find.text('ECE 0.0310'), findsOneWidget);
  });
}
