import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/match_centre/create_match_sheet.dart';
import 'package:crickbro/features/match_centre/widgets/scoring_console_sheet.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  MatchCentreModel _testMatchCentre({String format = 'TEST'}) {
    return MatchCentreModel.fromLocalDetailJson({
      'matchId': 'm-123',
      'teamA': 'India',
      'teamB': 'Australia',
      'battingFirstTeam': 'India',
      'format': format,
      'status': 'IN_PROGRESS',
      'outcomeType': 'IN_PROGRESS',
      'currentInningsNumber': 1,
      'source': 'MANUAL',
      'visibility': 'PRIVATE',
      'innings': [
        {
          'inningsNumber': 1,
          'battingTeam': 'India',
          'bowlingTeam': 'Australia',
          'totalRuns': 45,
          'wickets': 1,
          'legalBalls': 30,
          'overs': '5.0',
          'striker': 'Rohit',
          'nonStriker': 'Gill',
          'currentBowler': 'Starc',
          'batters': [
            {'name': 'Rohit', 'runs': 28, 'ballsFaced': 18, 'fours': 4, 'sixes': 1, 'out': false},
            {'name': 'Gill', 'runs': 15, 'ballsFaced': 12, 'fours': 2, 'sixes': 0, 'out': false},
          ],
          'bowlers': [
            {'name': 'Starc', 'legalBalls': 18, 'overs': '3.0', 'runsConceded': 22, 'wickets': 1},
          ],
        }
      ],
      'recentDeliveries': const [],
    });
  }

  Widget _wrapWithState(AppState state, Widget child) {
    return ChangeNotifierProvider<AppState>.value(
      value: state,
      child: MaterialApp(
        theme: ThemeData.light(),
        home: Scaffold(body: child),
      ),
    );
  }

  testWidgets('CreateMatchSheet submits POST /api/matches and pops created match', (tester) async {
    Map<String, dynamic>? capturedBody;
    final mockClient = MockClient((req) async {
      if (req.method == 'POST' && req.url.path == '/api/matches') {
        capturedBody = jsonDecode(req.body) as Map<String, dynamic>;
        return http.Response(
          jsonEncode({
            'matchId': 'created-1',
            'teamA': capturedBody!['teamA'],
            'teamB': capturedBody!['teamB'],
            'battingFirstTeam': capturedBody!['battingFirstTeam'],
            'format': capturedBody!['format'],
            'status': 'CREATED',
            'outcomeType': 'IN_PROGRESS',
            'currentInningsNumber': 1,
            'innings': [
              {
                'inningsNumber': 1,
                'battingTeam': 'India',
                'bowlingTeam': 'Australia',
                'totalRuns': 0,
                'wickets': 0,
                'legalBalls': 0,
                'overs': '0.0',
                'batters': const [],
                'bowlers': const [],
              }
            ],
            'recentDeliveries': const [],
          }),
          201,
        );
      }
      return http.Response('{}', 404);
    });

    final state = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );

    MatchCentreModel? popped;
    await tester.pumpWidget(
      _wrapWithState(
        state,
        Builder(
          builder: (ctx) => ElevatedButton(
            onPressed: () async {
              popped = await showCreateMatchSheet(ctx);
            },
            child: const Text('Open'),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Open'));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('create_match_submit')));
    await tester.pumpAndSettle();

    expect(capturedBody, isNotNull);
    expect(capturedBody!['teamA'], 'India');
    expect(capturedBody!['teamB'], 'Australia');
    expect(capturedBody!['format'], 'T20');
    expect(popped?.summary.matchId, 'created-1');
  });

  testWidgets('CreateMatchSheet displays honest 401 auth prompt when unauthenticated', (tester) async {
    final mockClient = MockClient((_) async {
      return http.Response(jsonEncode({'message': 'Authentication required'}), 401);
    });
    final state = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );

    await tester.pumpWidget(_wrapWithState(state, const CreateMatchSheet()));
    await tester.tap(find.byKey(const Key('create_match_submit')));
    await tester.pumpAndSettle();

    expect(find.text('Sign in required to create a local match.'), findsOneWidget);
    expect(find.text('Go to Sign In'), findsOneWidget);
  });

  testWidgets('ScoringConsoleSheet sends X-Idempotency-Key and supports Test controls', (tester) async {
    String? capturedIdempotencyKey;
    Map<String, dynamic>? capturedEventBody;
    final List<String> calledPaths = [];

    final mockClient = MockClient((req) async {
      calledPaths.add(req.url.path);
      if (req.url.path == '/api/matches/m-123/events') {
        capturedIdempotencyKey = req.headers['X-Idempotency-Key'];
        capturedEventBody = jsonDecode(req.body) as Map<String, dynamic>;
        return http.Response(jsonEncode({'duplicate': false}), 200);
      }
      if (req.url.path == '/api/matches/m-123/declare') {
        return http.Response(jsonEncode({'matchId': 'm-123'}), 200);
      }
      return http.Response('{}', 404);
    });

    final state = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );

    bool? scoredPop;
    await tester.pumpWidget(
      _wrapWithState(
        state,
        Builder(
          builder: (ctx) => ElevatedButton(
            onPressed: () async {
              scoredPop = await showScoringConsoleSheet(
                ctx,
                centre: _testMatchCentre(format: 'TEST'),
              );
            },
            child: const Text('Open Score'),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Open Score'));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('run_chip_4')));
    await tester.pump();
    await tester.ensureVisible(find.byKey(const Key('score_submit_ball_btn')));
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(scoredPop, isTrue);
    expect(capturedIdempotencyKey, isNotNull);
    expect(capturedIdempotencyKey!.length, greaterThanOrEqualTo(32));
    expect(capturedEventBody!['batterRuns'], 4);
    expect(capturedEventBody!['batter'], 'Rohit');
    expect(capturedEventBody!['bowler'], 'Starc');

    // Re-open to verify Test controls render and call declare endpoint
    await tester.tap(find.text('Open Score'));
    await tester.pumpAndSettle();
    await tester.ensureVisible(find.byKey(const Key('test_declare_btn')));
    await tester.tap(find.byKey(const Key('test_declare_btn')));
    await tester.pumpAndSettle();

    expect(calledPaths, contains('/api/matches/m-123/declare'));
  });

  testWidgets('ScoringConsoleSheet shows honest 403 owner-only error', (tester) async {
    final mockClient = MockClient((_) async {
      return http.Response(jsonEncode({'message': 'Only the match owner can modify this match'}), 403);
    });
    final state = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );

    await tester.pumpWidget(
      _wrapWithState(state, ScoringConsoleSheet(centre: _testMatchCentre(format: 'T20'))),
    );
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(find.text('Only the match owner can score or modify this match.'), findsOneWidget);
  });

  testWidgets(
      'ScoringConsoleSheet reuses pending idempotency key after timeout and generates a new key on input change or next delivery',
      (tester) async {
    final List<String> capturedKeys = [];
    int attempt = 0;

    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/matches/m-123/events') {
        attempt++;
        final key = req.headers['X-Idempotency-Key']!;
        capturedKeys.add(key);
        if (attempt == 1 || attempt == 3) {
          throw TimeoutException('Simulated client timeout after server commit');
        }
        return http.Response(
          jsonEncode({'duplicate': attempt == 2}),
          200,
        );
      }
      return http.Response('{}', 404);
    });

    final state = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );

    bool? popped;
    await tester.pumpWidget(
      _wrapWithState(
        state,
        Builder(
          builder: (ctx) => ElevatedButton(
            onPressed: () async {
              popped = await showScoringConsoleSheet(
                ctx,
                centre: _testMatchCentre(format: 'T20'),
              );
            },
            child: const Text('Open Score'),
          ),
        ),
      ),
    );
    await tester.tap(find.text('Open Score'));
    await tester.pumpAndSettle();

    // Attempt 1: 4 runs -> simulated timeout
    await tester.tap(find.byKey(const Key('run_chip_4')));
    await tester.pump();
    await tester.ensureVisible(find.byKey(const Key('score_submit_ball_btn')));
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(capturedKeys, hasLength(1));
    expect(popped, isNull);
    expect(find.text('Request timed out connecting to CrickBro server'), findsOneWidget);

    // Attempt 2: retry exact same ball -> MUST reuse exact same key & receive duplicate=true
    await tester.ensureVisible(find.byKey(const Key('score_submit_ball_btn')));
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(capturedKeys, hasLength(2));
    expect(capturedKeys[1], equals(capturedKeys[0]));
    expect(popped, isTrue);

    // Attempt 3 & 4: re-open for a genuinely new ball, timeout on 1 run, then change to 6 runs
    popped = null;
    await tester.tap(find.text('Open Score'));
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('run_chip_1')));
    await tester.pump();
    await tester.ensureVisible(find.byKey(const Key('score_submit_ball_btn')));
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(capturedKeys, hasLength(3));
    expect(capturedKeys[2], isNot(equals(capturedKeys[0])));

    // User changes delivery to 6 runs -> MUST NOT reuse attempt 3's key
    await tester.tap(find.byKey(const Key('run_chip_6')));
    await tester.pump();
    await tester.ensureVisible(find.byKey(const Key('score_submit_ball_btn')));
    await tester.tap(find.byKey(const Key('score_submit_ball_btn')));
    await tester.pumpAndSettle();

    expect(capturedKeys, hasLength(4));
    expect(capturedKeys[3], isNot(equals(capturedKeys[2])));
    expect(popped, isTrue);
  });
}
