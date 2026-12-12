import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/player_profile_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  Widget wrap(AppState state, Widget child) {
    return ChangeNotifierProvider<AppState>.value(
      value: state,
      child: MaterialApp(
        theme: CrickTheme.buildLightTheme(),
        home: child,
      ),
    );
  }

  AppState buildState(http.Client client) {
    return AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: client,
        ),
      ),
    );
  }

  testWidgets('PlayerProfileScreen shows loading, 200 unbeaten null avg as em-dash, format/season splits, and separate recent form',
      (tester) async {
    final completer = Completer<http.Response>();
    int callCount = 0;
    String? requestedFormat;
    String? matchupTarget;
    String? compareTarget;

    final client = MockClient((req) async {
      callCount++;
      if (callCount == 1) {
        return completer.future;
      }
      requestedFormat = req.url.queryParameters['format'];
      return http.Response(
        jsonEncode({
          'name': 'Shubham Sharma',
          'roleSummary': 'Archived All-Rounder',
          'hasArchiveData': true,
          'matches': 2,
          'runs': 84,
          'ballsFaced': 52,
          'average': null,
          'strikeRate': 161.54,
          'fours': 9,
          'sixes': 3,
          'highestScore': 54,
          'wickets': 3,
          'bowlingEconomy': 6.5,
          'recentScores': [
            {'runs': 54, 'fixture': 'India vs Australia', 'format': 'T20'},
            {'runs': 30, 'fixture': 'India vs England', 'format': 'ODI'},
          ],
          'dataSource': 'CRICSHEET_ARCHIVE',
          'canonicalName': 'S Sharma',
          'status': 'READY',
          'statusMessage': 'Aggregated across 2 canonical archived match(es).',
          'ambiguousCandidates': [],
          'inningsBatted': 2,
          'notOuts': 2,
          'fifties': 1,
          'hundreds': 0,
          'bowlingInnings': 2,
          'bowlingBalls': 24,
          'runsConceded': 26,
          'bowlingAverage': 8.67,
          'bowlingStrikeRate': 8.0,
          'bestBowling': '2/11',
          'matchCount': 2,
          'byFormat': [
            {
              'format': 'T20',
              'matches': 1,
              'inningsBatted': 1,
              'runs': 54,
              'ballsFaced': 30,
              'notOuts': 1,
              'average': null,
              'strikeRate': 180.0,
              'fours': 6,
              'sixes': 2,
              'highestScore': 54,
              'fifties': 1,
              'hundreds': 0,
              'bowlingInnings': 1,
              'bowlingBalls': 12,
              'runsConceded': 11,
              'wickets': 2,
              'bowlingEconomy': 5.5,
              'bowlingAverage': 5.5,
              'bowlingStrikeRate': 6.0,
              'bestBowling': '2/11',
              'fourWicketHauls': 0,
              'fiveWicketHauls': 0,
            },
          ],
          'bySeason': [
            {
              'season': '2024',
              'matches': 2,
              'inningsBatted': 2,
              'runs': 84,
              'ballsFaced': 52,
              'notOuts': 2,
              'average': null,
              'strikeRate': 161.54,
              'highestScore': 54,
              'wickets': 3,
              'bowlingBalls': 24,
              'runsConceded': 26,
              'bowlingEconomy': 6.5,
              'bestBowling': '2/11',
            },
          ],
          'attribution': 'Cricsheet Open Archive',
        }),
        200,
      );
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        PlayerProfileScreen(
          playerName: 'Shubham Sharma',
          onExploreMatchups: (p) => matchupTarget = p,
          onComparePlayer: (p) => compareTarget = p,
        ),
      ),
    );
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    completer.complete(
      http.Response(
        jsonEncode({
          'name': 'Shubham Sharma',
          'roleSummary': 'Archived All-Rounder',
          'hasArchiveData': true,
          'matches': 2,
          'runs': 84,
          'ballsFaced': 52,
          'average': null,
          'strikeRate': 161.54,
          'fours': 9,
          'sixes': 3,
          'highestScore': 54,
          'wickets': 3,
          'bowlingEconomy': 6.5,
          'recentScores': [
            {'runs': 54, 'fixture': 'India vs Australia', 'format': 'T20'},
            {'runs': 30, 'fixture': 'India vs England', 'format': 'ODI'},
          ],
          'dataSource': 'CRICSHEET_ARCHIVE',
          'canonicalName': 'S Sharma',
          'status': 'READY',
          'ambiguousCandidates': [],
          'inningsBatted': 2,
          'notOuts': 2,
          'fifties': 1,
          'hundreds': 0,
          'bowlingInnings': 2,
          'bowlingBalls': 24,
          'runsConceded': 26,
          'bowlingAverage': 8.67,
          'bowlingStrikeRate': 8.0,
          'bestBowling': '2/11',
          'matchCount': 2,
          'byFormat': [
            {
              'format': 'T20',
              'matches': 1,
              'inningsBatted': 1,
              'runs': 54,
              'ballsFaced': 30,
              'notOuts': 1,
              'average': null,
              'strikeRate': 180.0,
              'fours': 6,
              'sixes': 2,
              'highestScore': 54,
              'fifties': 1,
              'hundreds': 0,
              'bowlingInnings': 1,
              'bowlingBalls': 12,
              'runsConceded': 11,
              'wickets': 2,
              'bowlingEconomy': 5.5,
              'bowlingAverage': 5.5,
              'bowlingStrikeRate': 6.0,
              'bestBowling': '2/11',
              'fourWicketHauls': 0,
              'fiveWicketHauls': 0,
            },
          ],
          'bySeason': [
            {
              'season': '2024',
              'matches': 2,
              'inningsBatted': 2,
              'runs': 84,
              'ballsFaced': 52,
              'notOuts': 2,
              'average': null,
              'strikeRate': 161.54,
              'highestScore': 54,
              'wickets': 3,
              'bowlingBalls': 24,
              'runsConceded': 26,
              'bowlingEconomy': 6.5,
              'bestBowling': '2/11',
            },
          ],
          'attribution': 'Cricsheet Open Archive',
        }),
        200,
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('OFFLINE_SAMPLE'), findsNothing);
    expect(find.text('—'), findsOneWidget);
    expect(find.text('Unbeaten (2 NO)'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Source: CRICSHEET_ARCHIVE · 2 canonical match(es) · Cricsheet Open Archive'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Source: CRICSHEET_ARCHIVE · 2 canonical match(es) · Cricsheet Open Archive'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Stats'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Stats'));
    await tester.pumpAndSettle();
    expect(find.text('Format-wise statistics'), findsOneWidget);
    expect(find.text('Season-wise statistics'), findsOneWidget);
    expect(find.text('2024'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Recent form'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Recent form'));
    await tester.pumpAndSettle();
    expect(find.text('India vs Australia (T20)'), findsOneWidget);
    expect(find.text('54'), findsNWidgets(2));

    await tester.scrollUntilVisible(
      find.text('Explore Matchups'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Explore Matchups'));
    await tester.pump();
    expect(matchupTarget, 'S Sharma');

    await tester.tap(find.text('Compare Player'));
    await tester.pump();
    expect(compareTarget, 'S Sharma');

    await tester.scrollUntilVisible(
      find.text('T20'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('T20'));
    await tester.pumpAndSettle();
    expect(requestedFormat, 'T20');
  });

  testWidgets('PlayerProfileScreen handles AMBIGUOUS candidate selection and INSUFFICIENT_DATA',
      (tester) async {
    final requests = <String>[];
    final client = MockClient((req) async {
      requests.add(req.url.path);
      if (req.url.path.endsWith('/Sharma')) {
        return http.Response(
          jsonEncode({
            'name': 'Sharma',
            'roleSummary': 'Multiple archived players match query',
            'hasArchiveData': false,
            'dataSource': 'NO_ARCHIVE_DATA',
            'status': 'AMBIGUOUS',
            'statusMessage': 'Multiple archived players matched "Sharma". Select an exact player.',
            'ambiguousCandidates': [
              {
                'playerId': 'p1',
                'canonicalName': 'RG Sharma',
                'displayName': 'Rohit Sharma',
                'cricsheetPersonId': 'cr1',
              },
              {
                'playerId': 'p2',
                'canonicalName': 'I Sharma',
                'displayName': 'Ishant Sharma',
                'cricsheetPersonId': 'cr2',
              },
            ],
            'attribution': 'Cricsheet Open Archive',
          }),
          200,
        );
      }
      return http.Response(
        jsonEncode({
          'name': 'Rohit Sharma',
          'roleSummary': 'Archived Batter',
          'hasArchiveData': false,
          'dataSource': 'NO_ARCHIVE_DATA',
          'status': 'INSUFFICIENT_DATA',
          'statusMessage': 'No canonical public archive deliveries found for Rohit Sharma.',
          'ambiguousCandidates': [],
          'attribution': 'Cricsheet Open Archive',
        }),
        200,
      );
    });

    await tester.pumpWidget(
      wrap(buildState(client), const PlayerProfileScreen(playerName: 'Sharma')),
    );
    await tester.pumpAndSettle();

    expect(find.text('Ambiguous'), findsOneWidget);
    expect(find.text('Rohit Sharma (RG Sharma · cr1)'), findsOneWidget);

    await tester.tap(find.text('Rohit Sharma (RG Sharma · cr1)'));
    await tester.pumpAndSettle();

    expect(requests.last, '/api/discovery/players/RG%20Sharma');
    expect(find.text('Insufficient archive data'), findsOneWidget);
  });

  testWidgets('PlayerProfileScreen handles 400, 404, 429, and 503 with honest Retry instead of OFFLINE_SAMPLE',
      (tester) async {
    final codes = [400, 404, 429, 503, 200];
    int idx = 0;
    final client = MockClient((_) async {
      final code = codes[idx++];
      if (code != 200) {
        return http.Response(jsonEncode({'message': 'Failure $code'}), code);
      }
      return http.Response(
        jsonEncode({
          'name': 'V Kohli',
          'roleSummary': 'Archived Batter',
          'hasArchiveData': true,
          'matches': 1,
          'runs': 45,
          'ballsFaced': 30,
          'average': 45.0,
          'strikeRate': 150.0,
          'fours': 4,
          'sixes': 1,
          'highestScore': 45,
          'wickets': 0,
          'bowlingEconomy': 0.0,
          'recentScores': [],
          'dataSource': 'CRICSHEET_ARCHIVE',
          'status': 'READY',
          'inningsBatted': 1,
          'notOuts': 0,
          'matchCount': 1,
          'byFormat': [],
          'bySeason': [],
          'attribution': 'Cricsheet',
        }),
        200,
      );
    });

    await tester.pumpWidget(
      wrap(buildState(client), const PlayerProfileScreen(playerName: 'V Kohli')),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('(400)'), findsOneWidget);
    expect(find.text('OFFLINE_SAMPLE'), findsNothing);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(404)'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(429)'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(503)'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('45'), findsWidgets);
  });

  testWidgets('PlayerProfileScreen ignores out-of-order stale responses and errors (L-2)',
      (tester) async {
    final delayedFirstCompleter = Completer<http.Response>();

    http.Response profileJson(String name, String role, int runs, int matches) => http.Response(
          jsonEncode({
            'name': name,
            'roleSummary': role,
            'hasArchiveData': true,
            'matches': matches,
            'runs': runs,
            'ballsFaced': 50,
            'average': 49.5,
            'strikeRate': 198.0,
            'fours': 8,
            'sixes': 5,
            'highestScore': 61,
            'wickets': 0,
            'bowlingEconomy': 0.0,
            'recentScores': [],
            'dataSource': 'CRICSHEET_ARCHIVE',
            'status': 'READY',
            'inningsBatted': matches,
            'notOuts': 1,
            'matchCount': matches,
            'byFormat': [],
            'bySeason': [],
            'attribution': 'Cricsheet',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );

    final client = MockClient((req) async {
      if (req.url.path.contains('S%20Sharma')) {
        return delayedFirstCompleter.future;
      }
      return profileJson('V Kohli', 'T20 Specialist', 99, 3);
    });

    final state = buildState(client);
    await tester.pumpWidget(
      wrap(state, const PlayerProfileScreen(playerName: 'S Sharma')),
    );
    await tester.pump();

    // Update widget to V Kohli while S Sharma request is still in flight.
    await tester.pumpWidget(
      wrap(state, const PlayerProfileScreen(playerName: 'V Kohli')),
    );
    await tester.pumpAndSettle();
    expect(find.text('99'), findsWidgets);
    expect(find.text('T20 Specialist'), findsOneWidget);

    // Complete the older S Sharma request with a 503 error — must be ignored.
    delayedFirstCompleter.complete(
      http.Response(jsonEncode({'message': 'Stale failure'}), 503),
    );
    await tester.pumpAndSettle();

    expect(find.text('99'), findsWidgets);
    expect(find.text('T20 Specialist'), findsOneWidget);
    expect(find.textContaining('Stale failure'), findsNothing);
  });
}
