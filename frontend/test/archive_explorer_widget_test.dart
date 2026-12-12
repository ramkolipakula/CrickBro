import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/archive_explorer_screen.dart';
import 'package:crickbro/features/match_centre/widgets/scorecard_tab.dart';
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

  AppState buildState(MockClient client) {
    return AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: client,
        ),
      ),
    );
  }

  Map<String, dynamic> facetsPayload() => {
        'formats': ['T20', 'ODI'],
        'competitions': ['IPL', 'ICC T20WC'],
        'seasons': ['2024', '2023'],
        'teams': ['India', 'Australia', 'Mumbai Indians'],
        'venues': ['Wankhede Stadium', 'MCG'],
        'totalCanonicalMatches': 2,
        'playersCount': 22,
        'attribution': 'Cricsheet archive',
      };

  testWidgets(
      'ArchiveExplorerScreen filters, paginates with Load more, and opens MatchCentre',
      (tester) async {
    final openedIds = <String>[];
    final requestedQueries = <Map<String, String>>[];

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsPayload()), 200);
      }
      if (req.url.path == '/api/historical/matches') {
        requestedQueries.add(req.url.queryParameters);
        final page = int.tryParse(req.url.queryParameters['page'] ?? '0') ?? 0;
        final soOnly = req.url.queryParameters['superOverOnly'] == 'true';
        if (soOnly) {
          return http.Response(
            jsonEncode([
              {
                'matchId': 'm-so-1',
                'teamA': 'India',
                'teamB': 'Australia',
                'format': 'T20',
                'venue': 'MCG',
                'competition': 'Bilateral',
                'season': '2024',
                'matchDate': '2024-02-10',
                'outcomeType': 'WIN',
                'resultSummary': 'Match tied (India won Super Over)',
                'hasSuperOver': true,
                'superOverRounds': 1,
                'inningsSummaries': [
                  {
                    'inningsNumber': 1,
                    'battingTeam': 'India',
                    'runs': 180,
                    'wickets': 5,
                    'legalBalls': 120,
                    'overs': '20.0',
                    'declared': false,
                    'superOver': false,
                    'superOverRound': 0,
                  }
                ],
                'dataSource': 'CRICSHEET_ARCHIVE',
              }
            ]),
            200,
            headers: {
              'x-page': '0',
              'x-size': '20',
              'x-total-elements': '1',
              'x-total-pages': '1',
            },
          );
        }
        if (page == 0) {
          return http.Response(
            jsonEncode([
              {
                'matchId': 'm-page-1',
                'teamA': 'Mumbai Indians',
                'teamB': 'Chennai Super Kings',
                'format': 'T20',
                'venue': 'Wankhede Stadium',
                'competition': 'IPL',
                'season': '2024',
                'matchDate': '2024-04-14',
                'outcomeType': 'WIN',
                'resultSummary': 'Chennai Super Kings won by 20 runs',
                'hasSuperOver': false,
                'superOverRounds': 0,
                'inningsSummaries': [],
                'dataSource': 'CRICSHEET_ARCHIVE',
              }
            ]),
            200,
            headers: {
              'x-page': '0',
              'x-size': '20',
              'x-total-elements': '2',
              'x-total-pages': '2',
            },
          );
        }
        return http.Response(
          jsonEncode([
            {
              'matchId': 'm-page-2',
              'teamA': 'India',
              'teamB': 'Australia',
              'format': 'ODI',
              'venue': 'MCG',
              'competition': 'Bilateral',
              'season': '2023',
              'matchDate': '2023-11-19',
              'outcomeType': 'WIN',
              'resultSummary': 'Australia won by 6 wickets',
              'hasSuperOver': false,
              'superOverRounds': 0,
              'inningsSummaries': [],
              'dataSource': 'CRICSHEET_ARCHIVE',
            }
          ]),
          200,
          headers: {
            'x-page': '1',
            'x-size': '20',
            'x-total-elements': '2',
            'x-total-pages': '2',
          },
        );
      }
      return http.Response('{}', 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        ArchiveExplorerScreen(onOpenLocalMatch: openedIds.add),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Mumbai Indians vs Chennai Super Kings'), findsOneWidget);
    expect(find.text('Showing 1 of 2 matches'), findsOneWidget);

    final loadMore = find.text('Load more matches');
    await tester.ensureVisible(loadMore);
    await tester.pumpAndSettle();
    await tester.tap(loadMore);
    await tester.pumpAndSettle();

    expect(find.text('India vs Australia'), findsOneWidget);
    expect(find.text('Showing 2 of 2 matches'), findsOneWidget);

    // Scroll back up to apply Super Over only filter
    final soChip = find.text('Super Over only');
    await tester.ensureVisible(soChip);
    await tester.pumpAndSettle();
    await tester.tap(soChip);
    await tester.pumpAndSettle();

    expect(
      requestedQueries.any((q) => q['superOverOnly'] == 'true'),
      isTrue,
    );
    expect(find.text('Super Over'), findsOneWidget);

    final matchCard = find.text('India vs Australia');
    await tester.ensureVisible(matchCard);
    await tester.pumpAndSettle();
    await tester.tap(matchCard);
    await tester.pumpAndSettle();
    expect(openedIds, ['m-so-1']);
  });

  testWidgets(
      'ArchiveExplorerScreen handles 429, 503 retry, and honest empty state without fake matches',
      (tester) async {
    int matchesCalls = 0;
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsPayload()), 200);
      }
      if (req.url.path == '/api/historical/matches') {
        matchesCalls++;
        if (matchesCalls == 1) {
          return http.Response(
            jsonEncode({'message': 'Rate limit exceeded'}),
            429,
          );
        }
        if (matchesCalls == 2) {
          return http.Response(
            jsonEncode({'message': 'Database offline'}),
            503,
          );
        }
        return http.Response(
          '[]',
          200,
          headers: {
            'x-page': '0',
            'x-size': '20',
            'x-total-elements': '0',
            'x-total-pages': '0',
          },
        );
      }
      return http.Response('{}', 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const ArchiveExplorerScreen()));
    await tester.pumpAndSettle();

    expect(find.textContaining('429'), findsOneWidget);
    expect(find.text('Retry'), findsOneWidget);
    expect(find.textContaining('Mumbai Indians'), findsNothing);

    await tester.ensureVisible(find.text('Retry'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(find.textContaining('503'), findsOneWidget);

    await tester.ensureVisible(find.text('Retry'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(find.text('No archived matches found'), findsOneWidget);
  });

  testWidgets('ScorecardTab renders Super Over section when superOvers present',
      (tester) async {
    final centre = MatchCentreModel.fromLocalDetailJson({
      'matchId': 'm-so-scorecard',
      'teamA': 'India',
      'teamB': 'Afghanistan',
      'battingFirstTeam': 'India',
      'format': 'T20',
      'oversPerInnings': 20,
      'status': 'COMPLETED',
      'outcomeType': 'WIN',
      'currentInningsNumber': 2,
      'innings1': {
        'inningsNumber': 1,
        'battingTeam': 'India',
        'bowlingTeam': 'Afghanistan',
        'totalRuns': 212,
        'wickets': 4,
        'legalBalls': 120,
        'overs': '20.0',
        'batters': [],
        'bowlers': [],
      },
      'innings': [
        {
          'inningsNumber': 1,
          'battingTeam': 'India',
          'bowlingTeam': 'Afghanistan',
          'totalRuns': 212,
          'wickets': 4,
          'legalBalls': 120,
          'overs': '20.0',
          'batters': [],
          'bowlers': [],
        }
      ],
      'recentDeliveries': [],
      'superOvers': [
        {
          'superOverRound': 1,
          'inningsNumber': 1,
          'battingTeam': 'Afghanistan',
          'bowlingTeam': 'India',
          'totalRuns': 16,
          'wickets': 1,
          'legalBalls': 6,
          'overs': '1.0',
          'targetRuns': null,
          'deliveries': [
            {
              'inningsNumber': 1,
              'overNumber': 0,
              'ballNumber': 1,
              'batter': 'Gurbaz',
              'bowler': 'Mukesh',
              'totalRuns': 6,
              'extraType': 'NONE',
              'wicket': false,
            }
          ],
        }
      ],
    });

    await tester.pumpWidget(
      MaterialApp(
        theme: CrickTheme.buildLightTheme(),
        home: Scaffold(
          body: SingleChildScrollView(
            padding: const EdgeInsets.all(16),
            child: ScorecardTab(
              centre: centre,
              insight: const BallInsightReportModel(
                matchId: 'm-so-scorecard',
                inningsNumber: 1,
                overNumber: 20,
                ballNumber: 0,
                overLabel: '20.0',
                runs: 212,
                wickets: 4,
                battingWinProbability: 50.0,
                bowlingWinProbability: 50.0,
                boundaryWinProbDelta: 1.5,
                dotWinProbDelta: -0.5,
                wicketWinProbDelta: -4.0,
                headline: 'Super Over tie-breaker followed regulation innings',
                whyThisBallMatters: 'Scores tied at 212 after 20 overs.',
                mostProbableMoves: [],
                partnerships: [],
                fallOfWickets: [],
                modelDisclaimer: 'Heuristic preview',
              ),
              onOpenPlayer: (_) {},
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Super Over'), findsOneWidget);
    expect(find.text('Round 1 · Afghanistan'), findsOneWidget);
    expect(find.text('16/1 (1.0)'), findsOneWidget);
    expect(find.text('0.1 6'), findsOneWidget);
  });

  testWidgets(
      'M-07: Slow pagination response cannot overwrite newer filter selection and prevents duplicate page fetches',
      (tester) async {
    final page1Completer = Completer<http.Response>();
    int page1Requests = 0;

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsPayload()), 200);
      }
      if (req.url.path == '/api/historical/matches') {
        final page = int.tryParse(req.url.queryParameters['page'] ?? '0') ?? 0;
        final format = req.url.queryParameters['format'];
        if (format == 'ODI') {
          return http.Response(
            jsonEncode([
              {
                'matchId': 'm-odi-fresh',
                'teamA': 'England',
                'teamB': 'South Africa',
                'format': 'ODI',
                'venue': 'Lords',
                'competition': 'Bilateral',
                'season': '2024',
                'matchDate': '2024-06-01',
                'outcomeType': 'WIN',
                'resultSummary': 'England won by 4 wickets',
                'hasSuperOver': false,
                'superOverRounds': 0,
                'inningsSummaries': [],
                'dataSource': 'CRICSHEET_ARCHIVE',
              }
            ]),
            200,
            headers: {
              'x-page': '0',
              'x-size': '20',
              'x-total-elements': '1',
              'x-total-pages': '1',
            },
          );
        }
        if (page == 1) {
          page1Requests++;
          return page1Completer.future;
        }
        return http.Response(
          jsonEncode([
            {
              'matchId': 'm-all-p0',
              'teamA': 'Mumbai Indians',
              'teamB': 'Chennai Super Kings',
              'format': 'T20',
              'venue': 'Wankhede Stadium',
              'competition': 'IPL',
              'season': '2024',
              'matchDate': '2024-04-14',
              'outcomeType': 'WIN',
              'resultSummary': 'Chennai Super Kings won by 20 runs',
              'hasSuperOver': false,
              'superOverRounds': 0,
              'inningsSummaries': [],
              'dataSource': 'CRICSHEET_ARCHIVE',
            }
          ]),
          200,
          headers: {
            'x-page': '0',
            'x-size': '20',
            'x-total-elements': '2',
            'x-total-pages': '2',
          },
        );
      }
      return http.Response('{}', 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const ArchiveExplorerScreen()));
    await tester.pumpAndSettle();

    expect(find.text('Mumbai Indians vs Chennai Super Kings'), findsOneWidget);

    // Trigger slow page 1 pagination
    final loadMore = find.text('Load more matches');
    await tester.ensureVisible(loadMore);
    await tester.pumpAndSettle();
    await tester.tap(loadMore);
    await tester.pump();

    // Button enters Loading more... state and ignores duplicate tap while in flight
    expect(find.text('Loading more...'), findsOneWidget);
    await tester.tap(find.text('Loading more...'));
    await tester.pump();
    expect(page1Requests, 1);

    // Rapidly change format filter to ODI while page 1 is still pending
    final formatDropdown = find.byKey(const ValueKey('format_ALL'));
    await tester.ensureVisible(formatDropdown);
    await tester.pump();
    await tester.tap(formatDropdown);
    await tester.pump(const Duration(milliseconds: 50));
    await tester.tap(find.text('ODI').last);
    await tester.pump(const Duration(milliseconds: 50));

    expect(find.text('England vs South Africa'), findsOneWidget);
    expect(find.text('Showing 1 of 1 matches'), findsOneWidget);

    // Now complete stale page 1 from the superseded unfiltered query
    page1Completer.complete(
      http.Response(
        jsonEncode([
          {
            'matchId': 'm-stale-p1',
            'teamA': 'India',
            'teamB': 'Australia',
            'format': 'T20',
            'venue': 'MCG',
            'competition': 'Bilateral',
            'season': '2024',
            'matchDate': '2024-02-10',
            'outcomeType': 'WIN',
            'resultSummary': 'India won',
            'hasSuperOver': false,
            'superOverRounds': 0,
            'inningsSummaries': [],
            'dataSource': 'CRICSHEET_ARCHIVE',
          }
        ]),
        200,
        headers: {
          'x-page': '1',
          'x-size': '20',
          'x-total-elements': '2',
          'x-total-pages': '2',
        },
      ),
    );
    await tester.pumpAndSettle();

    // Stale page 1 must never overwrite or append to ODI results
    expect(find.text('England vs South Africa'), findsOneWidget);
    expect(find.text('India vs Australia'), findsNothing);
    expect(find.text('Mumbai Indians vs Chennai Super Kings'), findsNothing);
    expect(find.text('Showing 1 of 1 matches'), findsOneWidget);
    expect(page1Requests, 1);
  });

  testWidgets(
      'L-06: Date filter inputs validate YYYY-MM-DD calendar dates and range before calling backend',
      (tester) async {
    int matchesRequests = 0;

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(jsonEncode(facetsPayload()), 200);
      }
      if (req.url.path == '/api/historical/matches') {
        matchesRequests++;
        return http.Response('[]', 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '0',
          'x-total-pages': '0',
        });
      }
      return http.Response('{}', 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const ArchiveExplorerScreen()));
    await tester.pumpAndSettle();
    expect(matchesRequests, 1);

    final fromField = find.widgetWithText(TextField, 'From (YYYY-MM-DD)');
    final toField = find.widgetWithText(TextField, 'To (YYYY-MM-DD)');

    // 1. Impossible calendar date (Feb 31) rejected locally
    await tester.enterText(fromField, '2024-02-31');
    await tester.tap(find.text('Apply'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Invalid From date "2024-02-31"'), findsOneWidget);
    expect(matchesRequests, 1);

    // 2. Inverted range rejected locally
    await tester.enterText(fromField, '2024-05-10');
    await tester.enterText(toField, '2024-05-01');
    await tester.tap(find.text('Apply'));
    await tester.pumpAndSettle();
    expect(find.text('From date must not be after To date.'), findsOneWidget);
    expect(matchesRequests, 1);

    // 3. Valid date range fires API query
    await tester.enterText(toField, '2024-05-20');
    await tester.tap(find.text('Apply'));
    await tester.pumpAndSettle();
    expect(matchesRequests, 2);
  });
}
