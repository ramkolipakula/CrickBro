import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/comparison_screen.dart';
import 'package:crickbro/features/home/home_screen.dart';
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

  Map<String, dynamic> playerJson(String name, {bool hasData = true, int runs = 100}) => {
        'name': name,
        'canonicalName': name,
        'roleSummary': 'Archived Batter',
        'hasArchiveData': hasData,
        'matches': hasData ? 3 : 0,
        'inningsBatted': hasData ? 3 : 0,
        'notOuts': hasData ? 1 : 0,
        'runs': hasData ? runs : 0,
        'ballsFaced': hasData ? 75 : 0,
        'average': hasData ? runs / 2.0 : null,
        'strikeRate': hasData ? 133.33 : 0.0,
        'fours': hasData ? 10 : 0,
        'sixes': hasData ? 3 : 0,
        'highestScore': hasData ? 62 : 0,
        'fifties': hasData ? 1 : 0,
        'hundreds': 0,
        'bowlingInnings': 0,
        'bowlingBalls': 0,
        'runsConceded': 0,
        'wickets': 0,
        'bowlingEconomy': 0.0,
        'bowlingAverage': null,
        'bowlingStrikeRate': null,
        'bestBowling': null,
        'recentScores': [],
        'dataSource': hasData ? 'CRICSHEET_ARCHIVE' : 'NO_ARCHIVE_DATA',
        'status': hasData ? 'READY' : 'INSUFFICIENT_DATA',
        'ambiguousCandidates': [],
        'byFormat': [],
        'bySeason': [],
        'attribution': 'Cricsheet Open Archive',
      };

  Map<String, dynamic> teamJson(String name, {bool hasData = true, int wins = 2}) => {
        'name': name,
        'shortName': name.substring(0, 3).toUpperCase(),
        'wins': hasData ? wins : 0,
        'losses': hasData ? 1 : 0,
        'ties': 0,
        'draws': 0,
        'noResult': 0,
        'matchesPlayed': hasData ? wins + 1 : 0,
        'winPercentage': hasData ? 66.67 : null,
        'battingFirstMatches': hasData ? 2 : 0,
        'battingFirstWins': hasData ? 1 : 0,
        'chasingMatches': hasData ? 1 : 0,
        'chasingWins': hasData ? 1 : 0,
        'tossWins': hasData ? 2 : 0,
        'recentForm': [],
        'fixtures': [],
        'hasArchiveData': hasData,
        'dataSource': hasData ? 'CRICSHEET_ARCHIVE' : 'NO_ARCHIVE_DATA',
        'status': hasData ? 'READY' : 'INSUFFICIENT_DATA',
        'attribution': 'Cricsheet Open Archive',
        'byFormat': [],
        'bySeason': [],
        'topBatters': [],
        'topBowlers': [],
        'ambiguousTeamCandidates': [],
      };

  testWidgets('ComparisonScreen renders Players PARTIAL_DATA, H2H matchup link, and Teams comparison with meetings',
      (tester) async {
    String? h2hBatter;
    String? h2hBowler;
    String? openedMatchId;

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(
          jsonEncode({'seasons': ['2024'], 'formats': ['T20'], 'competitions': [], 'teams': [], 'venues': [], 'totalCanonicalMatches': 5, 'playersCount': 10, 'attribution': 'Cricsheet'}),
          200,
        );
      }
      if (req.url.path == '/api/discovery/compare/players') {
        return http.Response(
          jsonEncode({
            'playerA': playerJson('V Kohli', hasData: true, runs: 120),
            'playerB': playerJson('Unknown Player', hasData: false),
            'mode': 'ALL',
            'status': 'PARTIAL_DATA',
            'statusMessage': 'No canonical public archive data recorded for Unknown Player under the active filters.',
            'headToHeadMatchup': {
              'batterName': 'V Kohli',
              'bowlerName': 'MA Starc',
              'hasHistoricalData': true,
              'zeroDismissalsInObservedData': false,
              'runs': 30,
              'ballsFaced': 18,
              'legalBalls': 18,
              'strikeRate': 166.67,
              'dotBallPercentage': 22.2,
              'dismissals': 1,
              'fours': 4,
              'sixes': 1,
              'scopeLabel': 'All formats',
            },
            'dataSource': 'CRICSHEET_ARCHIVE',
            'attribution': 'Cricsheet Open Archive',
          }),
          200,
        );
      }
      if (req.url.path == '/api/discovery/compare/teams') {
        return http.Response(
          jsonEncode({
            'teamA': teamJson('India', wins: 4),
            'teamB': teamJson('Australia', wins: 2),
            'headToHead': {
              'totalMatches': 3,
              'teamAWins': 2,
              'teamBWins': 1,
              'ties': 0,
              'draws': 0,
              'noResult': 0,
              'summary': 'India 2 – 1 Australia',
              'byFormat': [
                {
                  'format': 'ODI',
                  'totalMatches': 3,
                  'teamAWins': 2,
                  'teamBWins': 1,
                  'ties': 0,
                  'draws': 0,
                  'noResult': 0,
                },
              ],
            },
            'recentMeetings': [
              {
                'matchId': 'meet-1',
                'matchDate': '2024-03-01',
                'format': 'ODI',
                'competition': 'Bilateral',
                'season': '2024',
                'teamA': 'India',
                'teamB': 'Australia',
                'outcomeType': 'WIN',
                'winnerTeam': 'India',
                'resultSummary': 'India won by 5 wickets',
              },
            ],
            'status': 'READY',
            'statusMessage': 'India 2 – 1 Australia',
            'dataSource': 'CRICSHEET_ARCHIVE',
            'attribution': 'Cricsheet Open Archive',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('Not found', 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        ComparisonScreen(
          initialTab: 0,
          initialFirst: 'V Kohli',
          initialSecond: 'Unknown Player',
          onExploreMatchup: (bat, bowl) {
            h2hBatter = bat;
            h2hBowler = bowl;
          },
          onOpenMatch: (id, _) => openedMatchId = id,
        ),
      ),
    );
    await tester.pumpAndSettle();

    final mainScrollable = find.byType(Scrollable).first;
    await tester.scrollUntilVisible(
      find.text('PARTIAL_DATA'),
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('PARTIAL_DATA'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('120'),
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('120'), findsOneWidget);
    // Missing Player B data renders '—', never '0' fabricated metrics
    expect(find.text('—'), findsWidgets);

    await tester.scrollUntilVisible(
      find.text('Open in Matchup Explorer'),
      250,
      scrollable: mainScrollable,
    );
    await tester.ensureVisible(find.text('Open in Matchup Explorer'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Open in Matchup Explorer'));
    await tester.pump();
    expect(h2hBatter, 'V Kohli');
    expect(h2hBowler, 'MA Starc');

    // Switch to Teams tab and compare India vs Australia
    await tester.scrollUntilVisible(
      find.text('Teams'),
      -300,
      scrollable: mainScrollable,
    );
    await tester.tap(find.text('Teams'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const ValueKey('compare-team-a')), 'India');
    await tester.enterText(find.byKey(const ValueKey('compare-team-b')), 'Australia');
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('compare-submit-btn')),
      200,
      scrollable: mainScrollable,
    );
    await tester.tap(find.byKey(const ValueKey('compare-submit-btn')));
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.text('India 2 – 1 Australia').first,
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('India 2 – 1 Australia'), findsNWidgets(2));
    await tester.scrollUntilVisible(
      find.text('India vs Australia'),
      250,
      scrollable: mainScrollable,
    );
    await tester.ensureVisible(find.text('India vs Australia'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('India vs Australia'));
    await tester.pump();
    expect(openedMatchId, 'meet-1');
  });

  testWidgets('ComparisonScreen handles AMBIGUOUS, INSUFFICIENT_DATA, and 400/503 Retry',
      (tester) async {
    int calls = 0;
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode({'seasons': [], 'formats': [], 'competitions': [], 'teams': [], 'venues': [], 'totalCanonicalMatches': 0, 'playersCount': 0, 'attribution': 'Cricsheet'}), 200);
      }
      if (req.url.path == '/api/discovery/compare/players') {
        calls++;
        if (calls == 1) {
          return http.Response(jsonEncode({'message': 'Distinct players required'}), 400);
        }
        if (calls == 2) {
          return http.Response(jsonEncode({'message': 'Backend unavailable'}), 503);
        }
        if (calls == 3) {
          final ambA = playerJson('Sharma', hasData: false);
          ambA['status'] = 'AMBIGUOUS';
          ambA['ambiguousCandidates'] = [
            {'playerId': 'p1', 'canonicalName': 'RG Sharma', 'displayName': 'Rohit Sharma'},
          ];
          return http.Response(
            jsonEncode({
              'playerA': ambA,
              'playerB': playerJson('V Kohli', hasData: true),
              'mode': 'ALL',
              'status': 'AMBIGUOUS',
              'statusMessage': 'Select an exact player name.',
              'dataSource': 'NO_ARCHIVE_DATA',
              'attribution': 'Cricsheet',
            }),
            200,
          );
        }
        return http.Response(
          jsonEncode({
            'playerA': playerJson('RG Sharma', hasData: false),
            'playerB': playerJson('V Kohli', hasData: false),
            'mode': 'ALL',
            'status': 'INSUFFICIENT_DATA',
            'statusMessage': 'No canonical public archive data found for either player.',
            'dataSource': 'NO_ARCHIVE_DATA',
            'attribution': 'Cricsheet',
          }),
          200,
        );
      }
      return http.Response('Not found', 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        const ComparisonScreen(
          initialTab: 0,
          initialFirst: 'Sharma',
          initialSecond: 'V Kohli',
        ),
      ),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.textContaining('(400)'),
      250,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.textContaining('(400)'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Retry'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(503)'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Retry'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('Rohit Sharma (RG Sharma)'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Rohit Sharma (RG Sharma)'), findsOneWidget);

    await tester.tap(find.text('Rohit Sharma (RG Sharma)'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('INSUFFICIENT_DATA · No archive records'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('INSUFFICIENT_DATA · No archive records'), findsOneWidget);
  });

  testWidgets('Router mounts /matchups and /compare and HomeScreen invokes discovery callbacks',
      (tester) async {
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode({'seasons': [], 'formats': [], 'competitions': [], 'teams': [], 'venues': [], 'totalCanonicalMatches': 0, 'playersCount': 0, 'attribution': 'Cricsheet'}), 200);
      }
      if (req.url.path == '/api/historical/matchups') {
        return http.Response(
          jsonEncode({
            'batterQuery': 'V Kohli',
            'bowlerQuery': 'MA Starc',
            'resolvedBatterName': 'V Kohli',
            'resolvedBowlerName': 'MA Starc',
            'hasHistoricalData': false,
            'zeroDismissalsInObservedData': false,
            'statusMessage': 'Empty matchup.',
          }),
          200,
        );
      }
      if (req.url.path == '/api/discovery/compare/teams') {
        return http.Response(
          jsonEncode({
            'teamA': teamJson('India', hasData: false),
            'teamB': teamJson('Australia', hasData: false),
            'headToHead': {
              'totalMatches': 0,
              'teamAWins': 0,
              'teamBWins': 0,
              'ties': 0,
              'draws': 0,
              'noResult': 0,
              'summary': 'No matches.',
              'byFormat': [],
            },
            'recentMeetings': [],
            'status': 'INSUFFICIENT_DATA',
            'statusMessage': 'No archive data.',
            'dataSource': 'NO_ARCHIVE_DATA',
            'attribution': 'Cricsheet',
          }),
          200,
        );
      }
      return http.Response('Not found', 404);
    });

    final state = buildState(client);
    state.feedStatus = DataFeedStatus.liveBackend;
    final routerMatchups = createCrickBroRouter(
      initialLocation: '/matchups?batter=V%20Kohli&bowler=MA%20Starc',
    );
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp.router(
          theme: CrickTheme.buildLightTheme(),
          routerConfig: routerMatchups,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Matchup Explorer'), findsOneWidget);

    final routerCompare = createCrickBroRouter(
      initialLocation: '/compare?tab=teams&a=India&b=Australia',
    );
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp.router(
          theme: CrickTheme.buildLightTheme(),
          routerConfig: routerCompare,
        ),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Compare Intelligence'), findsOneWidget);

    bool openedMatchups = false;
    bool openedCompare = false;
    await tester.pumpWidget(
      wrap(
        state,
        Scaffold(
          body: HomeScreen(
            onOpenMatchCentre: (_) {},
            onOpenMatchPreview: (_) {},
            onOpenSearch: () {},
            onOpenNotifications: () {},
            onOpenSettings: () {},
            onOpenFixtures: () {},
            onOpenSeriesHub: () {},
            onOpenPointsTable: () {},
            onOpenMatchups: () => openedMatchups = true,
            onOpenCompare: () => openedCompare = true,
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(find.text('Matchups'), 250, scrollable: find.byType(Scrollable).first);
    await tester.tap(find.text('Matchups'));
    await tester.tap(find.text('Compare'));
    await tester.pump();
    expect(openedMatchups, isTrue);
    expect(openedCompare, isTrue);
  });
}
