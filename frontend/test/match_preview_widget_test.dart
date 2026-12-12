import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/match_centre/match_centre_screen.dart';
import 'package:crickbro/features/match_centre/match_preview_screen.dart';
import 'package:crickbro/features/match_centre/widgets/insights_tab.dart';
import 'package:crickbro/features/match_centre/widgets/replay_control_bar.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/wagon_wheel_painter.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  MatchSummaryModel _summary() {
    return MatchSummaryModel(
      matchId: 'match-99',
      name: 'India vs Australia',
      format: 'T20',
      seriesName: 'Bilateral Series',
      teams: const [
        TeamBadgeModel(name: 'India', shortName: 'IND'),
        TeamBadgeModel(name: 'Australia', shortName: 'AUS'),
      ],
      venue: 'Wankhede Stadium',
      statusText: 'Starts at 19:30',
      category: 'UPCOMING',
      scores: const [],
      matchStarted: false,
      matchEnded: false,
      dataSource: 'LOCAL_ARCHIVE',
      isLocal: true,
    );
  }

  Widget _wrap(AppState state, Widget child) {
    return ChangeNotifierProvider<AppState>.value(
      value: state,
      child: MaterialApp(
        theme: ThemeData.light(),
        home: child,
      ),
    );
  }

  testWidgets('MatchPreviewScreen renders empirical data without hardcoded 58/42 or W W L W W',
      (tester) async {
    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/matches/match-99/preview') {
        return http.Response(
          jsonEncode({
            'matchId': 'match-99',
            'matchSource': 'LOCAL',
            'teamA': 'India',
            'teamB': 'Australia',
            'format': 'T20',
            'venue': 'Wankhede Stadium',
            'hasArchiveData': true,
            'status': 'READY',
            'statusMessage': 'Pre-match outlook derived from public archived results.',
            'teamAForm': {
              'teamName': 'India',
              'recentForm': ['W', 'W', 'L'],
              'wins': 2,
              'losses': 1,
              'drawsOrNoResult': 0,
              'matchesEvaluated': 3,
            },
            'teamBForm': {
              'teamName': 'Australia',
              'recentForm': ['L', 'W', 'L'],
              'wins': 1,
              'losses': 2,
              'drawsOrNoResult': 0,
              'matchesEvaluated': 3,
            },
            'headToHead': {
              'totalMatches': 3,
              'teamAWins': 2,
              'teamBWins': 1,
              'drawsOrNoResult': 0,
              'summary': 'India 2 – 1 Australia',
            },
            'venueSummary': {
              'venueName': 'Wankhede Stadium',
              'archivedMatches': 3,
              'battingFirstWins': 1,
              'chasingWins': 2,
              'summary': '3 archived matches · Batting first won 1, chasing won 2',
            },
            'teamAWinOutlookPercent': 66.7,
            'teamBWinOutlookPercent': 33.3,
            'outlookBasis': 'Empirical archive H2H (3 matches) & recent form',
            'dataSource': 'PUBLIC_ARCHIVE',
          }),
          200,
          headers: {'content-type': 'application/json; charset=utf-8'},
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

    await tester.pumpWidget(
      _wrap(state, MatchPreviewScreen(match: _summary(), onOpenMatchCentre: () {})),
    );
    await tester.pumpAndSettle();

    expect(find.text('W W L'), findsOneWidget);
    await tester.scrollUntilVisible(find.text('India 2 – 1 Australia'), 200);
    expect(find.text('India 2 – 1 Australia'), findsOneWidget);
    await tester.scrollUntilVisible(find.text('India 66.7%'), 200);
    expect(find.text('India 66.7%'), findsOneWidget);
    expect(find.text('Australia 33.3%'), findsOneWidget);
    expect(find.text('W W L W W'), findsNothing);
    expect(find.textContaining('58%'), findsNothing);
  });

  testWidgets('MatchPreviewScreen renders INSUFFICIENT_DATA and 503 error+retry honestly',
      (tester) async {
    int calls = 0;
    final mockClient = MockClient((req) async {
      calls++;
      if (calls == 1) {
        return http.Response(jsonEncode({'message': 'Backend unavailable'}), 503);
      }
      return http.Response(
        jsonEncode({
          'matchId': 'match-99',
          'matchSource': 'LOCAL',
          'teamA': 'India',
          'teamB': 'Australia',
          'format': 'T20',
          'hasArchiveData': false,
          'status': 'INSUFFICIENT_DATA',
          'statusMessage': 'No archived public matches recorded for these teams yet.',
          'teamAForm': {'teamName': 'India', 'recentForm': [], 'wins': 0, 'losses': 0, 'drawsOrNoResult': 0, 'matchesEvaluated': 0},
          'teamBForm': {'teamName': 'Australia', 'recentForm': [], 'wins': 0, 'losses': 0, 'drawsOrNoResult': 0, 'matchesEvaluated': 0},
          'headToHead': {'totalMatches': 0, 'teamAWins': 0, 'teamBWins': 0, 'drawsOrNoResult': 0, 'summary': 'No archived head-to-head matches recorded yet.'},
          'outlookBasis': 'Insufficient archived matches',
          'dataSource': 'NO_ARCHIVE_DATA',
        }),
        200,
      );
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
      _wrap(state, MatchPreviewScreen(match: _summary(), onOpenMatchCentre: () {})),
    );
    await tester.pumpAndSettle();

    expect(find.textContaining('Unable to load match preview'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(find.text('Insufficient data'), findsOneWidget);
    expect(find.text('No archived public matches recorded for these teams yet.'), findsOneWidget);
    expect(find.textContaining('%'), findsNothing);
  });

  testWidgets('ReplayControlBar triggers step/play/reset callbacks cleanly', (tester) async {
    int step1 = 0;
    int step6 = 0;
    int toggle = 0;
    int reset = 0;

    const status = ReplayStatusModel(
      sessionId: 's1',
      matchId: 'm1',
      status: 'PAUSED',
      mode: 'STEP',
      speedMs: 0,
      currentPosition: 12,
      totalEvents: 120,
      progressPercent: 10.0,
    );

    await tester.pumpWidget(
      MaterialApp(
        theme: ThemeData.light(),
        home: Scaffold(
          body: ReplayControlBar(
            status: status,
            busy: false,
            onStepOne: () => step1++,
            onStepOver: () => step6++,
            onFastOrPause: () => toggle++,
            onReset: () => reset++,
          ),
        ),
      ),
    );

    expect(find.text('PAUSED · 12/120'), findsOneWidget);
    await tester.tap(find.byKey(const Key('replay_step_1_btn')));
    await tester.tap(find.byKey(const Key('replay_step_6_btn')));
    await tester.tap(find.byKey(const Key('replay_toggle_btn')));
    await tester.tap(find.byKey(const Key('replay_reset_btn')));
    expect(step1, 1);
    expect(step6, 1);
    expect(toggle, 1);
    expect(reset, 1);
  });

  testWidgets('InsightsTab renders Tactical Precedents and WagonWheel empty state honestly',
      (tester) async {
    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/historical/matchups') {
        return http.Response(
          jsonEncode({
            'resolvedBatterName': 'Rohit',
            'resolvedBowlerName': 'Starc',
            'hasHistoricalData': false,
            'zeroDismissalsInObservedData': false,
            'statusMessage': 'No matchup history',
          }),
          200,
        );
      }
      if (req.url.path == '/api/matches/match-99/similar-matches') {
        return http.Response(
          jsonEncode({
            'archivedMatchesCount': 0,
            'evaluatedSnapshotsCount': 0,
            'message': 'No similar situations',
            'matches': const [],
          }),
          200,
        );
      }
      if (req.url.path == '/api/matches/match-99/tactical-precedents') {
        return http.Response(
          jsonEncode({
            'evaluatedEventsCount': 5,
            'aggregateObservation': 'Pace bowlers dominated powerplay overs.',
            'decisionPatterns': [
              {
                'category': 'PACE_ATTACK',
                'label': 'Pace Attack',
                'count': 4,
                'sharePercent': 80.0,
                'avgOverRunsConceded': 6.5,
                'avgOverWicketsTaken': 0.5,
              }
            ],
            'precedents': [
              {
                'eventId': 'e1',
                'matchId': 'm1',
                'matchTitle': 'India vs England',
                'format': 'T20',
                'inningsNumber': 1,
                'overNumber': 4,
                'situationSummary': '32/1 after 3.0',
                'matchPhase': 'POWERPLAY',
                'decisionCategory': 'PACE_ATTACK',
                'bowlerChosen': 'Bumrah',
                'overRunsConceded': 5,
                'overWicketsTaken': 1,
                'finalResult': 'India won',
                'evidenceSummary': 'Yorker length restricted scoring.',
                'confidence': 'HIGH',
                'similarityScore': 88.0,
              }
            ],
            'attribution': 'CRICSHEET',
          }),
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

    final centre = MatchCentreModel.fromLocalDetailJson({
      'matchId': 'match-99',
      'teamA': 'India',
      'teamB': 'Australia',
      'battingFirstTeam': 'India',
      'format': 'T20',
      'currentInningsNumber': 1,
      'innings': [
        {
          'inningsNumber': 1,
          'battingTeam': 'India',
          'bowlingTeam': 'Australia',
          'totalRuns': 32,
          'wickets': 1,
          'legalBalls': 18,
          'overs': '3.0',
          'striker': 'Rohit',
          'nonStriker': 'Gill',
          'currentBowler': 'Starc',
          'batters': [
            {'name': 'Rohit', 'runs': 20, 'ballsFaced': 12, 'fours': 3, 'sixes': 0, 'out': false},
          ],
          'bowlers': [
            {'name': 'Starc', 'legalBalls': 12, 'overs': '2.0', 'runsConceded': 18, 'wickets': 1},
          ],
        }
      ],
      'recentDeliveries': const [],
    });

    const insight = BallInsightReportModel(
      matchId: 'match-99',
      inningsNumber: 1,
      overNumber: 3,
      ballNumber: 6,
      overLabel: '3.6',
      runs: 32,
      wickets: 1,
      ballsRemaining: 102,
      currentRunRate: 10.67,
      battingWinProbability: 54.0,
      bowlingWinProbability: 46.0,
      boundaryWinProbDelta: 2.0,
      dotWinProbDelta: -1.0,
      wicketWinProbDelta: -5.0,
      headline: 'End of over 3',
      whyThisBallMatters: 'Powerplay setup',
      mostProbableMoves: [],
      partnerships: [],
      fallOfWickets: [],
      modelDisclaimer: 'Heuristic',
    );

    await tester.pumpWidget(
      _wrap(
        state,
        Scaffold(
          body: SingleChildScrollView(
            child: InsightsTab(
              centre: centre,
              insight: insight,
              deliveries: const [],
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Tactical precedents'), findsOneWidget);
    expect(find.text('Pace bowlers dominated powerplay overs.'), findsOneWidget);
    expect(find.text('India vs England · Ov 4'), findsOneWidget);
    expect(find.byType(WagonWheelAndShotMap), findsOneWidget);
    expect(find.text('Spatial data unavailable'), findsOneWidget);
  });

  Map<String, dynamic> _localMatchJson({required String matchId, required bool canModify}) {
    return {
      'matchId': matchId,
      'teamA': 'India',
      'teamB': 'Australia',
      'battingFirstTeam': 'India',
      'format': 'T20',
      'status': 'IN_PROGRESS',
      'outcomeType': 'IN_PROGRESS',
      'currentInningsNumber': 1,
      'source': 'CRICSHEET_REPLAY',
      'visibility': 'PRIVATE',
      'canModify': canModify,
      'innings': [
        {
          'inningsNumber': 1,
          'battingTeam': 'India',
          'bowlingTeam': 'Australia',
          'totalRuns': 12,
          'wickets': 0,
          'legalBalls': 6,
          'overs': '1.0',
          'batters': const [],
          'bowlers': const [],
        }
      ],
      'recentDeliveries': const [],
    };
  }

  testWidgets(
      'MatchCentreScreen displays initial replay error with retry, treats 404 as no replay, and hides Score when canModify=false',
      (tester) async {
    int replayCalls = 0;
    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/matches/m-r1') {
        return http.Response(jsonEncode(_localMatchJson(matchId: 'm-r1', canModify: false)), 200);
      }
      if (req.url.path == '/api/matches/m-r1/replay/status') {
        replayCalls++;
        if (replayCalls == 1) {
          return http.Response(jsonEncode({'message': 'Replay store timeout'}), 503);
        }
        return http.Response(jsonEncode({'message': 'No replay session found'}), 404);
      }
      if (req.url.path == '/api/matches/m-r1/intelligence') {
        return http.Response('{}', 503);
      }
      if (req.url.path == '/api/matches/m-r1/ball-insights') {
        return http.Response('{}', 503);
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

    await tester.pumpWidget(
      _wrap(
        state,
        MatchCentreScreen(
          matchId: 'm-r1',
          isLocal: true,
          onOpenPlayer: (_) {},
          onOpenTeam: (_) {},
        ),
      ),
    );
    await tester.pumpAndSettle();

    // Non-owner cannot see Score button
    expect(find.byKey(const Key('open_scoring_console_btn')), findsNothing);
    // Initial 503 replay error is visible with Retry action
    expect(find.byKey(const Key('replay_error_card')), findsOneWidget);
    expect(find.byKey(const Key('replay_status_retry_btn')), findsOneWidget);
    expect(find.textContaining('Replay store timeout'), findsOneWidget);

    // Retry returns 404 -> no replay session, error card cleared cleanly
    await tester.tap(find.byKey(const Key('replay_status_retry_btn')));
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('replay_error_card')), findsNothing);
    expect(find.byType(ReplayControlBar), findsNothing);
  });

  testWidgets(
      'MatchCentreScreen polls while replay is RUNNING, stops on COMPLETED, and shows Score when canModify=true',
      (tester) async {
    int replayStatusCalls = 0;
    String replayState = 'PAUSED';
    int position = 1;

    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/matches/m-r2') {
        return http.Response(jsonEncode(_localMatchJson(matchId: 'm-r2', canModify: true)), 200);
      }
      if (req.url.path == '/api/matches/m-r2/replay' && req.method == 'POST') {
        replayState = 'RUNNING';
        position = 2;
        return http.Response(
          jsonEncode({
            'sessionId': 's2',
            'matchId': 'm-r2',
            'status': replayState,
            'mode': 'FAST',
            'speedMs': 400,
            'currentPosition': position,
            'totalEvents': 10,
            'progressPercent': 20.0,
          }),
          200,
        );
      }
      if (req.url.path == '/api/matches/m-r2/replay/status') {
        replayStatusCalls++;
        if (replayState == 'RUNNING' && replayStatusCalls >= 3) {
          replayState = 'COMPLETED';
          position = 10;
        }
        return http.Response(
          jsonEncode({
            'sessionId': 's2',
            'matchId': 'm-r2',
            'status': replayState,
            'mode': 'FAST',
            'speedMs': 400,
            'currentPosition': position,
            'totalEvents': 10,
            'progressPercent': position * 10.0,
          }),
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

    await tester.pumpWidget(
      _wrap(
        state,
        MatchCentreScreen(
          matchId: 'm-r2',
          isLocal: true,
          onOpenPlayer: (_) {},
          onOpenTeam: (_) {},
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('open_scoring_console_btn')), findsOneWidget);
    expect(find.text('PAUSED · 1/10'), findsOneWidget);

    await tester.tap(find.byKey(const Key('replay_toggle_btn')));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 50));

    // Polling tick advances RUNNING -> COMPLETED
    await tester.pump(const Duration(milliseconds: 550));
    await tester.pumpAndSettle();

    expect(find.text('COMPLETED · 10/10'), findsOneWidget);
    final callsAtCompletion = replayStatusCalls;

    // Additional time elapses after COMPLETED -> polling must have stopped
    await tester.pump(const Duration(milliseconds: 1500));
    expect(replayStatusCalls, equals(callsAtCompletion));
  });
}
