import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/points_table_screen.dart';
import 'package:crickbro/features/discovery/series_hub_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  http.Response jsonOk(Object body, [int status = 200, Map<String, String>? headers]) {
    return http.Response(
      jsonEncode(body),
      status,
      headers: {
        'content-type': 'application/json; charset=utf-8',
        ...?headers,
      },
    );
  }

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

  Map<String, dynamic> summaryJson({
    required String id,
    required String name,
    String season = '2024',
    String format = 'T20',
    int matches = 4,
    int completed = 3,
    int teams = 3,
    bool hasStandings = true,
  }) =>
      {
        'seriesId': id,
        'competitionId': id,
        'name': name,
        'season': season,
        'format': format,
        'matchesCount': matches,
        'completedMatchesCount': completed,
        'teamsCount': teams,
        'earliestDate': '2024-04-01',
        'latestDate': '2024-04-20',
        'hasStandings': hasStandings,
        'dataSource': 'CRICSHEET_ARCHIVE',
      };

  testWidgets('SeriesHubScreen loads real 200 series, Overview leaders, Fixtures, Standings, and has zero hardcoded Border-Gavaskar text',
      (tester) async {
    final completer = Completer<http.Response>();
    String? openedPointsId;
    String? openedMatchId;
    String? openedPlayer;
    String? openedTeam;

    const seriesId = '11111111-1111-1111-1111-111111111111';
    final client = MockClient((req) async {
      if (req.url.path == '/api/discovery/series') {
        return completer.future;
      }
      if (req.url.path == '/api/discovery/series/$seriesId/standings') {
        return jsonOk({
          'series': summaryJson(id: seriesId, name: 'Premier T20 Cup', teams: 3),
          'standings': [
            {
              'position': 1,
              'teamName': 'Royal Strikers',
              'shortName': 'RS',
              'played': 2,
              'won': 2,
              'lost': 0,
              'tied': 0,
              'drawn': 0,
              'noResult': 0,
              'points': 4,
              'netRunRate': 1.25,
              'netRunRateFormatted': '+1.250',
              'runsFor': 340,
              'oversFor': '40.0',
              'runsAgainst': 290,
              'oversAgainst': '40.0',
              'recentForm': ['W', 'W'],
            },
            {
              'position': 2,
              'teamName': 'Coastal XI',
              'shortName': 'CX',
              'played': 2,
              'won': 0,
              'lost': 1,
              'tied': 0,
              'drawn': 0,
              'noResult': 1,
              'points': 1,
              'netRunRate': -0.85,
              'netRunRateFormatted': '-0.850',
              'runsFor': 140,
              'oversFor': '20.0',
              'runsAgainst': 157,
              'oversAgainst': '20.0',
              'recentForm': ['L', 'N'],
            },
          ],
          'fixtures': [
            {
              'matchId': 'm-fix-1',
              'matchNumber': '2',
              'matchDate': '2024-04-10',
              'format': 'T20',
              'venue': 'Chinnaswamy',
              'teamA': 'Royal Strikers',
              'teamB': 'Coastal XI',
              'outcomeType': 'WIN',
              'winnerTeam': 'Royal Strikers',
              'resultSummary': 'Royal Strikers won by 17 runs',
              'inningsSummaries': ['Royal Strikers 157/4 (20.0)', 'Coastal XI 140/9 (20.0)'],
            },
          ],
          'topRunScorers': [
            {
              'playerName': 'A batter',
              'teamName': 'Royal Strikers',
              'matches': 2,
              'primaryValue': 142,
              'secondaryMetric': 154.3,
              'metricLabel': 'Runs',
            },
          ],
          'topWicketTakers': [
            {
              'playerName': 'B bowler',
              'teamName': 'Royal Strikers',
              'matches': 2,
              'primaryValue': 6,
              'secondaryMetric': 6.25,
              'metricLabel': 'Wickets',
            },
          ],
          'status': 'READY',
          'statusMessage': 'Royal Strikers lead on 4 points across 2 completed match(es).',
          'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
          'pointsSystemNote': 'Derived using standard 2 pts/win, 1 pt/tie or NR, 0 pts/loss.',
          'pointsAvailable': true,
          'nrrAvailable': true,
          'seriesHeadline': 'Royal Strikers lead Premier T20 Cup',
          'attribution': 'Cricsheet Open Archive',
        });
      }
      return jsonOk({'message': 'Not found'}, 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        SeriesHubScreen(
          onOpenPointsTable: (id) => openedPointsId = id,
          onOpenMatchCentre: (id) => openedMatchId = id,
          onOpenPlayer: (p) => openedPlayer = p,
          onOpenTeam: (t) => openedTeam = t,
        ),
      ),
    );
    expect(find.byType(LoadingSkeletonCard), findsWidgets);

    completer.complete(
      jsonOk(
        [summaryJson(id: seriesId, name: 'Premier T20 Cup', teams: 3)],
        200,
        const {'x-page': '0', 'x-size': '20', 'x-total-elements': '1', 'x-total-pages': '1'},
      ),
    );
    await tester.pumpAndSettle();

    // Zero hardcoded legacy strings
    expect(find.text('Border-Gavaskar Trophy'), findsNothing);
    expect(find.textContaining('Australia Tour of India'), findsNothing);
    expect(find.text('Virat Kohli'), findsNothing);
    expect(find.text('Jasprit Bumrah'), findsNothing);

    expect(find.text('Premier T20 Cup'), findsWidgets);
    expect(find.text('Royal Strikers lead Premier T20 Cup'), findsOneWidget);
    expect(find.text('A batter'), findsOneWidget);

    final mainScrollable = find.byType(Scrollable).first;
    await tester.scrollUntilVisible(find.text('A batter'), 200, scrollable: mainScrollable);
    await tester.ensureVisible(find.text('A batter'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('A batter'));
    await tester.pump();
    expect(openedPlayer, 'A batter');

    await tester.scrollUntilVisible(find.text('Fixtures'), -250, scrollable: mainScrollable);
    await tester.ensureVisible(find.text('Fixtures'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Fixtures'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Royal Strikers vs Coastal XI'), 200, scrollable: mainScrollable);
    await tester.ensureVisible(find.text('Royal Strikers vs Coastal XI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Royal Strikers vs Coastal XI'));
    await tester.pump();
    expect(openedMatchId, 'm-fix-1');

    await tester.scrollUntilVisible(find.text('Standings'), -250, scrollable: mainScrollable);
    await tester.ensureVisible(find.text('Standings'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Standings'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('NRR +1.250'), 200, scrollable: mainScrollable);
    expect(find.text('NRR +1.250'), findsOneWidget);

    await tester.ensureVisible(find.text('Coastal XI'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Coastal XI'));
    await tester.pump();
    expect(openedTeam, 'Coastal XI');

    await tester.scrollUntilVisible(find.text('Open Points Table'), 200, scrollable: mainScrollable);
    await tester.ensureVisible(find.text('Open Points Table'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Open Points Table'));
    await tester.pump();
    expect(openedPointsId, seriesId);
  });

  testWidgets('PointsTableScreen handles MIXED_FORMAT_NO_POINTS, TEST_SERIES_NO_POINTS N/A NRR, and PARTIAL_NRR without fabricating points or NRR',
      (tester) async {
    const mixedId = '22222222-2222-2222-2222-222222222222';
    const partialId = '33333333-3333-3333-3333-333333333333';
    const testId = '44444444-4444-4444-4444-444444444444';

    final client = MockClient((req) async {
      if (req.url.path == '/api/discovery/series') {
        return jsonOk(
          [
            summaryJson(id: mixedId, name: 'All-Format Tour', format: 'MIXED', teams: 3),
            summaryJson(id: partialId, name: 'Rain Affected Cup', format: 'ODI', teams: 3),
            summaryJson(id: testId, name: 'Five-Day Trophy', format: 'TEST', teams: 2),
          ],
          200,
          const {'x-page': '0', 'x-size': '20', 'x-total-elements': '3', 'x-total-pages': '1'},
        );
      }
      if (req.url.path.endsWith('/$mixedId/standings')) {
        return jsonOk({
          'series': summaryJson(id: mixedId, name: 'All-Format Tour', format: 'MIXED', teams: 3),
          'standings': [
            {
              'position': 1,
              'teamName': 'North Stars',
              'shortName': 'NS',
              'played': 2,
              'won': 1,
              'lost': 0,
              'tied': 0,
              'drawn': 1,
              'noResult': 0,
              'points': null,
              'netRunRate': null,
              'netRunRateFormatted': 'N/A',
              'runsFor': 0,
              'oversFor': '0.0',
              'runsAgainst': 0,
              'oversAgainst': '0.0',
              'recentForm': ['D', 'W'],
            },
          ],
          'fixtures': [],
          'topRunScorers': [],
          'topWicketTakers': [],
          'status': 'SERIES_RECORD_ONLY',
          'statusMessage': 'North Stars 1W · Cross-format points and NRR are not applicable.',
          'pointsRuleBasis': 'MIXED_FORMAT_NO_POINTS',
          'pointsSystemNote': 'Mixed-format competition (TEST, T20) — displaying verified overall record without fabricated points or NRR.',
          'pointsAvailable': false,
          'nrrAvailable': false,
          'attribution': 'Cricsheet',
        });
      }
      if (req.url.path.endsWith('/$partialId/standings')) {
        return jsonOk({
          'series': summaryJson(id: partialId, name: 'Rain Affected Cup', format: 'ODI', teams: 3),
          'standings': [
            {
              'position': 1,
              'teamName': 'Team A',
              'shortName': 'TA',
              'played': 2,
              'won': 2,
              'lost': 0,
              'tied': 0,
              'drawn': 0,
              'noResult': 0,
              'points': 4,
              'netRunRate': 1.0,
              'netRunRateFormatted': '+1.000',
              'runsFor': 200,
              'oversFor': '20.0',
              'runsAgainst': 180,
              'oversAgainst': '20.0',
              'recentForm': ['W', 'W'],
            },
            {
              'position': 2,
              'teamName': 'Team B',
              'shortName': 'TB',
              'played': 1,
              'won': 0,
              'lost': 1,
              'tied': 0,
              'drawn': 0,
              'noResult': 0,
              'points': 0,
              'netRunRate': null,
              'netRunRateFormatted': 'N/A',
              'runsFor': 0,
              'oversFor': '0.0',
              'runsAgainst': 0,
              'oversAgainst': '0.0',
              'recentForm': ['L'],
            },
          ],
          'fixtures': [],
          'topRunScorers': [],
          'topWicketTakers': [],
          'status': 'PARTIAL_NRR',
          'statusMessage': 'NRR computed across 1 match(es) (1 DLS/revised-target excluded).',
          'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
          'pointsSystemNote': '2 pts/win, 1 pt/tie or NR.',
          'pointsAvailable': true,
          'nrrAvailable': true,
          'attribution': 'Cricsheet',
        });
      }
      return jsonOk({
        'series': summaryJson(id: testId, name: 'Five-Day Trophy', format: 'TEST', teams: 2),
        'standings': [
          {
            'position': 1,
            'teamName': 'Test XI',
            'shortName': 'TX',
            'played': 2,
            'won': 1,
            'lost': 0,
            'tied': 0,
            'drawn': 1,
            'noResult': 0,
            'points': null,
            'netRunRate': null,
            'netRunRateFormatted': 'N/A',
            'runsFor': 0,
            'oversFor': '0.0',
            'runsAgainst': 0,
            'oversAgainst': '0.0',
            'recentForm': ['W', 'D'],
          },
        ],
        'fixtures': [],
        'topRunScorers': [],
        'topWicketTakers': [],
        'status': 'SERIES_RECORD_ONLY',
        'statusMessage': 'Test NRR and championship points are not applicable/stored.',
        'pointsRuleBasis': 'TEST_SERIES_NO_POINTS',
        'pointsSystemNote': 'Test championship rules are not stored in archive.',
        'pointsAvailable': false,
        'nrrAvailable': false,
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(
      wrap(buildState(client), const PointsTableScreen()),
    );
    await tester.pumpAndSettle();

    // Never renders hardcoded ICC Champions Trophy / Group A / Group B
    expect(find.textContaining('ICC Champions Trophy'), findsNothing);
    expect(find.text('Group A'), findsNothing);
    expect(find.text('Top two advance to semi-finals'), findsNothing);

    // Mixed-format series: SERIES_RECORD_ONLY + MIXED_FORMAT_NO_POINTS + N/A + —
    expect(find.text('SERIES_RECORD_ONLY'), findsOneWidget);
    expect(find.text('MIXED_FORMAT_NO_POINTS'), findsOneWidget);
    expect(find.text('N/A'), findsOneWidget);
    expect(find.text('—'), findsOneWidget);

    // Switch to PARTIAL_NRR ODI cup
    await tester.tap(find.byType(DropdownButtonFormField<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Rain Affected Cup (2024) · ODI').last);
    await tester.pumpAndSettle();
    expect(find.text('PARTIAL_NRR'), findsOneWidget);
    expect(find.text('+1.000'), findsOneWidget);
    expect(find.text('N/A'), findsOneWidget);

    // Switch to TEST series -> TEST_SERIES_NO_POINTS + N/A + —
    await tester.tap(find.byType(DropdownButtonFormField<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Five-Day Trophy (2024) · TEST').last);
    await tester.pumpAndSettle();
    expect(find.text('TEST_SERIES_NO_POINTS'), findsOneWidget);
    expect(find.text('N/A'), findsOneWidget);
    expect(find.text('—'), findsOneWidget);
  });

  testWidgets('SeriesHubScreen and PointsTableScreen handle empty archive, 404/429/503 Retry, and GoRouter navigation',
      (tester) async {
    int mode = 0; // 0 = 503 error, 1 = 429 error, 2 = empty [], 3 = 404 standings
    final client = MockClient((req) async {
      if (req.url.path == '/api/discovery/series') {
        if (mode == 0) return jsonOk({'message': 'Down'}, 503);
        if (mode == 1) return jsonOk({'message': 'Slow down'}, 429);
        return jsonOk(
          const [],
          200,
          const {'x-page': '0', 'x-size': '20', 'x-total-elements': '0', 'x-total-pages': '1'},
        );
      }
      if (req.url.path.startsWith('/api/discovery/series/')) {
        return jsonOk({'message': 'Missing series'}, 404);
      }
      return jsonOk({'message': 'Not found'}, 404);
    });

    final state = buildState(client);
    await tester.pumpWidget(wrap(state, const SeriesHubScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('(503)'), findsOneWidget);

    mode = 1;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(429)'), findsOneWidget);

    mode = 2;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('No canonical archived series'), findsOneWidget);

    // Direct /points-table route with empty archive -> honest EmptyStateCard
    final routerEmpty = createCrickBroRouter(initialLocation: '/points-table');
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp.router(
          theme: CrickTheme.buildLightTheme(),
          routerConfig: routerEmpty,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('No canonical series available'), findsOneWidget);

    // Direct /points-table?seriesId=... with 404 -> honest 404 + Retry
    mode = 3;
    final router404 = createCrickBroRouter(
      initialLocation: '/points-table?seriesId=99999999-9999-9999-9999-999999999999',
    );
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp.router(
          theme: CrickTheme.buildLightTheme(),
          routerConfig: router404,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('(404)'), findsOneWidget);
  });

  testWidgets('SeriesHubScreen supports Load more pagination and format filter re-query (L-3)',
      (tester) async {
    const id1 = 'aaaa1111-1111-1111-1111-111111111111';
    const id2 = 'bbbb2222-2222-2222-2222-222222222222';
    const idT20 = 'cccc3333-3333-3333-3333-333333333333';
    final requests = <Uri>[];

    Map<String, dynamic> standingsPayload(String id, String name, String format) => {
          'series': summaryJson(id: id, name: name, format: format, teams: 2),
          'standings': [],
          'fixtures': [],
          'topRunScorers': [],
          'topWicketTakers': [],
          'status': 'READY',
          'statusMessage': '$name ready.',
          'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
          'pointsSystemNote': '2 pts/win',
          'pointsAvailable': true,
          'nrrAvailable': true,
          'attribution': 'Cricsheet',
        };

    final client = MockClient((req) async {
      requests.add(req.url);
      if (req.url.path == '/api/discovery/series') {
        final format = req.url.queryParameters['format'];
        final page = req.url.queryParameters['page'] ?? '0';
        if (format == 'T20') {
          return jsonOk(
            [summaryJson(id: idT20, name: 'T20 Blast', format: 'T20', teams: 4)],
            200,
            const {'x-page': '0', 'x-size': '20', 'x-total-elements': '1', 'x-total-pages': '1'},
          );
        }
        if (page == '1') {
          return jsonOk(
            [summaryJson(id: id2, name: 'Series Page 2', format: 'ODI', teams: 3)],
            200,
            const {'x-page': '1', 'x-size': '20', 'x-total-elements': '2', 'x-total-pages': '2'},
          );
        }
        return jsonOk(
          [summaryJson(id: id1, name: 'Series Page 1', format: 'ODI', teams: 3)],
          200,
          const {'x-page': '0', 'x-size': '20', 'x-total-elements': '2', 'x-total-pages': '2'},
        );
      }
      if (req.url.path.endsWith('/$idT20/standings')) {
        return jsonOk(standingsPayload(idT20, 'T20 Blast', 'T20'));
      }
      return jsonOk(standingsPayload(id1, 'Series Page 1', 'ODI'));
    });

    await tester.pumpWidget(wrap(buildState(client), const SeriesHubScreen()));
    await tester.pumpAndSettle();

    expect(find.text('Series Page 1'), findsWidgets);
    expect(find.text('Load more'), findsOneWidget);

    await tester.ensureVisible(find.text('Load more'));
    await tester.tap(find.text('Load more'));
    await tester.pumpAndSettle();

    expect(find.textContaining('Series Page 2'), findsWidgets);
    expect(find.text('Load more'), findsNothing);
    expect(
      requests.any((u) => u.path == '/api/discovery/series' && u.queryParameters['page'] == '1'),
      isTrue,
    );

    await tester.scrollUntilVisible(
      find.text('T20'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('T20'));
    await tester.pumpAndSettle();

    expect(find.text('T20 Blast'), findsWidgets);
    expect(
      requests.any((u) => u.path == '/api/discovery/series' && u.queryParameters['format'] == 'T20'),
      isTrue,
    );
  });

  testWidgets('SeriesHubScreen and PointsTableScreen ignore stale out-of-order responses (L-2)',
      (tester) async {
    const idAll = 'dddd4444-4444-4444-4444-444444444444';
    const idT20 = 'eeee5555-5555-5555-5555-555555555555';
    final staleHubCatalog = Completer<http.Response>();
    final staleStandings = Completer<http.Response>();

    final hubClient = MockClient((req) async {
      if (req.url.path == '/api/discovery/series') {
        if (req.url.queryParameters['format'] == 'T20') {
          return jsonOk(
            [summaryJson(id: idT20, name: 'Fresh T20 Series', format: 'T20', teams: 4)],
            200,
            const {'x-page': '0', 'x-size': '20', 'x-total-elements': '1', 'x-total-pages': '1'},
          );
        }
        return staleHubCatalog.future;
      }
      return jsonOk({
        'series': summaryJson(id: idT20, name: 'Fresh T20 Series', format: 'T20', teams: 4),
        'standings': [],
        'fixtures': [],
        'topRunScorers': [],
        'topWicketTakers': [],
        'status': 'READY',
        'statusMessage': 'Fresh T20 standings.',
        'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
        'pointsSystemNote': '2 pts/win',
        'pointsAvailable': true,
        'nrrAvailable': true,
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(wrap(buildState(hubClient), const SeriesHubScreen()));
    await tester.pump();

    await tester.scrollUntilVisible(
      find.text('T20'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('T20'));
    await tester.pumpAndSettle();
    expect(find.text('Fresh T20 Series'), findsWidgets);

    staleHubCatalog.complete(
      jsonOk(
        [summaryJson(id: idAll, name: 'Stale All Series', format: 'ODI', teams: 2)],
        200,
        const {'x-page': '0', 'x-size': '20', 'x-total-elements': '1', 'x-total-pages': '1'},
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Fresh T20 Series'), findsWidgets);
    expect(find.text('Stale All Series'), findsNothing);

    // Now test PointsTableScreen rapid series switching with stale error response.
    int seriesACalls = 0;
    final pointsClient = MockClient((req) async {
      if (req.url.path == '/api/discovery/series') {
        return jsonOk(
          [
            summaryJson(id: idAll, name: 'Series Alpha', format: 'ODI', teams: 2),
            summaryJson(id: idT20, name: 'Series Beta', format: 'T20', teams: 2),
          ],
          200,
          const {'x-page': '0', 'x-size': '20', 'x-total-elements': '2', 'x-total-pages': '1'},
        );
      }
      if (req.url.path.endsWith('/$idAll/standings')) {
        seriesACalls++;
        if (seriesACalls == 1) {
          return jsonOk({
            'series': summaryJson(id: idAll, name: 'Series Alpha', format: 'ODI', teams: 2),
            'standings': [],
            'fixtures': [],
            'topRunScorers': [],
            'topWicketTakers': [],
            'status': 'READY',
            'statusMessage': 'Alpha loaded.',
            'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
            'pointsSystemNote': '2 pts/win',
            'pointsAvailable': true,
            'nrrAvailable': true,
            'attribution': 'Cricsheet',
          });
        }
        return staleStandings.future;
      }
      return jsonOk({
        'series': summaryJson(id: idT20, name: 'Series Beta', format: 'T20', teams: 2),
        'standings': [],
        'fixtures': [],
        'topRunScorers': [],
        'topWicketTakers': [],
        'status': 'READY',
        'statusMessage': 'Beta loaded.',
        'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
        'pointsSystemNote': '2 pts/win',
        'pointsAvailable': true,
        'nrrAvailable': true,
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(wrap(buildState(pointsClient), const PointsTableScreen()));
    await tester.pumpAndSettle();
    expect(find.text('Alpha loaded.'), findsWidgets);

    // Switch to Alpha again (2nd call -> delayed completer), then immediately switch to Beta.
    await tester.tap(find.byType(DropdownButtonFormField<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Series Alpha (2024) · ODI').last);
    await tester.pump();

    await tester.tap(find.byType(DropdownButtonFormField<String>));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Series Beta (2024) · T20').last);
    await tester.pumpAndSettle();
    expect(find.text('Beta loaded.'), findsWidgets);

    // Complete stale Alpha request with 503 — must be ignored.
    staleStandings.complete(jsonOk({'message': 'Stale Alpha failure'}, 503));
    await tester.pumpAndSettle();
    expect(find.text('Beta loaded.'), findsWidgets);
    expect(find.textContaining('Stale Alpha failure'), findsNothing);
  });
}
