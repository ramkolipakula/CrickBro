import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/matchup_explorer_screen.dart';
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

  Map<String, dynamic> facetsJson() => {
        'formats': ['T20', 'ODI', 'TEST'],
        'competitions': ['IPL', 'Bilateral'],
        'seasons': ['2024', '2023'],
        'teams': ['India', 'Australia'],
        'venues': ['MCG'],
        'totalCanonicalMatches': 42,
        'playersCount': 120,
        'earliestDate': '2020-01-01',
        'latestDate': '2024-06-01',
        'attribution': 'Cricsheet Open Archive',
      };

  testWidgets('MatchupExplorerScreen renders loading, 200 report with low-sample & zeroDismissals badges, dismissal breakdown, format splits, and match history',
      (tester) async {
    final completer = Completer<http.Response>();
    String? openedMatchId;
    bool? openedLocal;

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsJson()), 200);
      }
      if (req.url.path == '/api/historical/matchups') {
        return completer.future;
      }
      return http.Response('Not found', 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        MatchupExplorerScreen(
          initialBatter: 'V Kohli',
          initialBowler: 'M Starc',
          onOpenMatch: (id, isLocal) {
            openedMatchId = id;
            openedLocal = isLocal;
          },
        ),
      ),
    );
    await tester.pump();
    expect(find.byType(CircularProgressIndicator), findsOneWidget);

    completer.complete(
      http.Response(
        jsonEncode({
          'batterQuery': 'V Kohli',
          'bowlerQuery': 'M Starc',
          'resolvedBatterName': 'V Kohli',
          'resolvedBowlerName': 'MA Starc',
          'ambiguousBatterCandidates': [],
          'ambiguousBowlerCandidates': [],
          'hasHistoricalData': true,
          'zeroDismissalsInObservedData': true,
          'statusMessage': 'Observed across 2 matches.',
          'runs': 28,
          'ballsFaced': 14,
          'legalBalls': 12,
          'dotBalls': 3,
          'strikeRate': 200.0,
          'dotBallPercentage': 25.0,
          'fours': 4,
          'sixes': 1,
          'dismissals': 0,
          'nonBowlerDismissals': 1,
          'averageRunsPerDismissal': null,
          'dismissalTypes': {'RUN_OUT': 1},
          'matchesCount': 2,
          'formatBreakdown': [
            {
              'format': 'T20',
              'matchesCount': 2,
              'runs': 28,
              'ballsFaced': 14,
              'legalBalls': 12,
              'strikeRate': 200.0,
              'fours': 4,
              'sixes': 1,
              'dismissals': 0,
              'nonBowlerDismissals': 1,
              'dotBalls': 3,
              'dotBallPercentage': 25.0,
              'averageRunsPerDismissal': null,
            },
          ],
          'coverage': {
            'totalCanonicalMatches': 42,
            'filteredMatchesEvaluated': 12,
            'matchesWithPair': 2,
            'earliestMatchDate': '2024-03-01',
            'latestMatchDate': '2024-05-01',
            'appliedFiltersDescription': 'T20 · 2024',
            'attribution': 'Cricsheet Open Archive',
          },
          'matchHistory': [
            {
              'matchId': 'm-h2h-1',
              'matchDate': '2024-05-01',
              'format': 'T20',
              'competition': 'IPL',
              'season': '2024',
              'fixture': 'RCB vs KKR',
              'runs': 18,
              'ballsFaced': 8,
              'legalBalls': 7,
              'fours': 2,
              'sixes': 1,
              'dismissals': 0,
            },
          ],
        }),
        200,
        headers: const {'content-type': 'application/json; charset=utf-8'},
      ),
    );
    await tester.pumpAndSettle();

    final mainScrollable = find.byType(Scrollable).first;
    await tester.scrollUntilVisible(
      find.text('V Kohli vs MA Starc'),
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('V Kohli vs MA Starc'), findsOneWidget);
    expect(find.text('0 dismissals observed in sample'), findsOneWidget);
    expect(find.text('Low sample size (14 balls across 2 match(es))'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('RUN_OUT: 1'),
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('RUN_OUT: 1'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('RCB vs KKR'),
      250,
      scrollable: mainScrollable,
    );
    expect(find.text('RCB vs KKR'), findsOneWidget);
    await tester.ensureVisible(find.text('RCB vs KKR'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('RCB vs KKR'));
    await tester.pump();
    expect(openedMatchId, 'm-h2h-1');
    expect(openedLocal, isTrue);
  });

  testWidgets('MatchupExplorerScreen handles invalid dates, AMBIGUOUS candidates, INSUFFICIENT_DATA, and 400/429/503 Retry',
      (tester) async {
    int matchupCalls = 0;
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsJson()), 200);
      }
      if (req.url.path == '/api/historical/matchups') {
        matchupCalls++;
        if (matchupCalls == 1) {
          return http.Response(jsonEncode({'message': 'Rate limit'}), 429);
        }
        if (matchupCalls == 2) {
          return http.Response(jsonEncode({'message': 'Down'}), 503);
        }
        if (matchupCalls == 3) {
          return http.Response(
            jsonEncode({
              'batterQuery': 'Sharma',
              'bowlerQuery': 'Zampa',
              'resolvedBatterName': 'Sharma',
              'resolvedBowlerName': 'A Zampa',
              'ambiguousBatterCandidates': [
                {
                  'playerId': 'p1',
                  'canonicalName': 'RG Sharma',
                  'displayName': 'Rohit Sharma',
                },
              ],
              'ambiguousBowlerCandidates': [],
              'hasHistoricalData': false,
              'zeroDismissalsInObservedData': false,
              'statusMessage': 'Multiple batters matched.',
            }),
            200,
          );
        }
        return http.Response(
          jsonEncode({
            'batterQuery': 'RG Sharma',
            'bowlerQuery': 'Zampa',
            'resolvedBatterName': 'RG Sharma',
            'resolvedBowlerName': 'A Zampa',
            'ambiguousBatterCandidates': [],
            'ambiguousBowlerCandidates': [],
            'hasHistoricalData': false,
            'zeroDismissalsInObservedData': false,
            'statusMessage': 'No archive deliveries recorded for this pair.',
          }),
          200,
        );
      }
      return http.Response('Not found', 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const MatchupExplorerScreen()));
    await tester.pumpAndSettle();

    // Missing inputs -> client validation error without backend call
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('matchup-analyze-btn')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.byKey(const ValueKey('matchup-analyze-btn')));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.textContaining('Enter both a batter and a bowler'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.textContaining('Enter both a batter and a bowler'), findsOneWidget);
    expect(matchupCalls, 0);

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('matchup-batter-input')),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.enterText(find.byKey(const ValueKey('matchup-batter-input')), 'Sharma');
    await tester.enterText(find.byKey(const ValueKey('matchup-bowler-input')), 'Zampa');
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('matchup-from-date')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.enterText(find.byKey(const ValueKey('matchup-from-date')), '2024-06-01');
    await tester.enterText(find.byKey(const ValueKey('matchup-to-date')), '2024-01-01');
    await tester.tap(find.byKey(const ValueKey('matchup-analyze-btn')));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('From date must not be after To date.'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('From date must not be after To date.'), findsOneWidget);
    expect(matchupCalls, 0);

    // Clear invalid dates -> hits 429, then Retry -> 503, then Retry -> AMBIGUOUS -> pick RG Sharma -> INSUFFICIENT_DATA
    await tester.enterText(find.byKey(const ValueKey('matchup-from-date')), '');
    await tester.enterText(find.byKey(const ValueKey('matchup-to-date')), '');
    await tester.tap(find.byKey(const ValueKey('matchup-analyze-btn')));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.textContaining('(429)'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.textContaining('(429)'), findsOneWidget);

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
      find.text('INSUFFICIENT_DATA · No deliveries found'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('INSUFFICIENT_DATA · No deliveries found'), findsOneWidget);
  });

  testWidgets('MatchupExplorerScreen supports player autocomplete selection and batter/bowler swap (L-3)',
      (tester) async {
    final matchupQueries = <Map<String, String>>[];
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/players') {
        final q = req.url.queryParameters['q'] ?? '';
        if (q == 'Ko') {
          return http.Response(
            jsonEncode([
              {
                'playerId': 'p-kohli',
                'canonicalName': 'V Kohli',
                'displayName': 'Virat Kohli',
                'cricsheetPersonId': 'cr-kohli',
              },
            ]),
            200,
            headers: const {'content-type': 'application/json; charset=utf-8'},
          );
        }
        if (q == 'St') {
          return http.Response(
            jsonEncode([
              {
                'playerId': 'p-starc',
                'canonicalName': 'MA Starc',
                'displayName': 'Mitchell Starc',
                'cricsheetPersonId': 'cr-starc',
              },
            ]),
            200,
            headers: const {'content-type': 'application/json; charset=utf-8'},
          );
        }
        return http.Response('[]', 200);
      }
      if (req.url.path == '/api/historical/matchups') {
        matchupQueries.add(req.url.queryParameters);
        return http.Response(
          jsonEncode({
            'batterQuery': req.url.queryParameters['batter'] ?? '',
            'bowlerQuery': req.url.queryParameters['bowler'] ?? '',
            'resolvedBatterName': req.url.queryParameters['batter'] ?? '',
            'resolvedBowlerName': req.url.queryParameters['bowler'] ?? '',
            'ambiguousBatterCandidates': [],
            'ambiguousBowlerCandidates': [],
            'hasHistoricalData': true,
            'zeroDismissalsInObservedData': false,
            'inningsSampleSize': 4,
            'runsScored': 42,
            'ballsFaced': 28,
            'dismissals': 1,
            'strikeRate': 150.0,
            'average': 42.0,
            'dotBallPercentage': 32.1,
            'fours': 5,
            'sixes': 1,
            'statusMessage': 'Sample observed.',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );
      }
      return http.Response('Not found', 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const MatchupExplorerScreen()));
    await tester.pumpAndSettle();

    // Type 'Ko' -> wait for 220ms debounce -> tap autocomplete chip 'Virat Kohli'
    await tester.enterText(find.byKey(const ValueKey('matchup-batter-input')), 'Ko');
    await tester.pump(const Duration(milliseconds: 260));
    await tester.pumpAndSettle();
    expect(find.text('Virat Kohli'), findsOneWidget);
    await tester.tap(find.text('Virat Kohli'));
    await tester.pumpAndSettle();

    // Type 'St' -> wait for 220ms debounce -> tap autocomplete chip 'Mitchell Starc'
    await tester.enterText(find.byKey(const ValueKey('matchup-bowler-input')), 'St');
    await tester.pump(const Duration(milliseconds: 260));
    await tester.pumpAndSettle();
    expect(find.text('Mitchell Starc'), findsOneWidget);
    await tester.tap(find.text('Mitchell Starc'));
    await tester.pumpAndSettle();

    // Swap batter and bowler -> triggers re-analysis with swapped query params
    await tester.tap(find.byTooltip('Swap batter and bowler'));
    await tester.pumpAndSettle();

    expect(matchupQueries.isNotEmpty, isTrue);
    expect(matchupQueries.last['batter'], 'MA Starc');
    expect(matchupQueries.last['bowler'], 'V Kohli');
  });
}
