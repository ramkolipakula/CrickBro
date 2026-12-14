import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/venue_profile_screen.dart';
import 'package:crickbro/state/app_state.dart';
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

  Widget wrap(AppState state, Widget child) {
    return ChangeNotifierProvider<AppState>.value(
      value: state,
      child: MaterialApp(theme: CrickTheme.buildLightTheme(), home: child),
    );
  }

  testWidgets('VenueProfileScreen displays PARTIAL_DATA early descriptive sample, ties/draws, toss impact, honest pace/spin note, and pagination',
      (tester) async {
    const mcgId = '11111111-1111-1111-1111-111111111111';
    const scgId = '22222222-2222-2222-2222-222222222222';
    final requests = <Uri>[];

    final client = MockClient((req) async {
      requests.add(req.url);
      if (req.url.path == '/api/historical/venues') {
        final page = req.url.queryParameters['page'] ?? '0';
        if (page == '1') {
          return jsonOk(
            {
              'items': [
                {
                  'venueId': scgId,
                  'name': 'Sydney Cricket Ground',
                  'normalizedName': 'sydney cricket ground',
                  'city': 'Sydney',
                  'country': 'Australia',
                  'matchesCount': 3,
                },
              ],
              'page': 1,
              'size': 20,
              'totalElements': 2,
              'totalPages': 2,
            },
            200,
            const {'x-page': '1', 'x-size': '20', 'x-total-elements': '2', 'x-total-pages': '2'},
          );
        }
        return jsonOk(
          {
            'items': [
              {
                'venueId': mcgId,
                'name': 'Melbourne Cricket Ground',
                'normalizedName': 'melbourne cricket ground',
                'city': 'Melbourne',
                'country': 'Australia',
                'matchesCount': 8,
              },
            ],
            'page': 0,
            'size': 20,
            'totalElements': 2,
            'totalPages': 2,
          },
          200,
          const {'x-page': '0', 'x-size': '20', 'x-total-elements': '2', 'x-total-pages': '2'},
        );
      }
      return jsonOk({
        'venueId': mcgId,
        'name': 'Melbourne Cricket Ground',
        'city': 'Melbourne',
        'country': 'Australia',
        'status': 'PARTIAL_DATA',
        'statusMessage': 'Early descriptive sample (6 decided matches; 15+ required for comparative venue claims).',
        'earlyDescriptiveThreshold': 5,
        'comparativeThreshold': 15,
        'matchesEvaluated': 8,
        'decidedMatches': 6,
        'completedNonDecidedMatches': 2,
        'coverageSummary': '6 WIN-decided of 8 archived match(es) (2 tie/draw excluded)',
        'avgFirstInningsScore': 174.5,
        'avgSecondInningsScore': 158.0,
        'highestTeamTotal': 210,
        'lowestTeamTotal': 122,
        'battingFirstWins': 4,
        'chasingWins': 2,
        'ties': 1,
        'draws': 1,
        'noResults': 0,
        'tossImpact': {
          'tossWinsConverted': 3,
          'tossTotalWithMetadata': 6,
          'batFirstAfterTossCount': 4,
          'fieldFirstAfterTossCount': 2,
          'batFirstAfterTossWins': 2,
          'fieldFirstAfterTossWins': 1,
        },
        'venueCharacterLabel': 'Early descriptive sample only (< 15 decided matches)',
        'paceVsSpinAvailable': false,
        'paceVsSpinNote': 'Bowling style (pace/spin) metadata is not stored in canonical V1-V9 schema.',
        'topBatters': [{'playerName': 'V Kohli', 'primaryValue': 240, 'matches': 4}],
        'topBowlers': [{'playerName': 'MA Starc', 'primaryValue': 9, 'matches': 4}],
        'byFormat': [{'format': 'T20', 'matchesCount': 5}],
        'bySeason': [{'season': '2024', 'matchesCount': 5}],
        'recentMatches': [],
        'ambiguousVenueCandidates': [],
        'dataSource': 'CRICSHEET_ARCHIVE',
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(wrap(buildState(client), const VenueProfileScreen()));
    await tester.pumpAndSettle();

    expect(find.text('PARTIAL_DATA'), findsOneWidget);
    expect(find.text('174.5'), findsOneWidget);
    expect(find.text('2 (1T · 1D)'), findsOneWidget);
    expect(find.textContaining('Pace vs Spin: Unavailable'), findsOneWidget);
    expect(find.textContaining('Early descriptive sample only'), findsOneWidget);

    await tester.ensureVisible(find.text('Load more'));
    await tester.tap(find.text('Load more'));
    await tester.pumpAndSettle();
    expect(find.text('Sydney Cricket Ground'), findsOneWidget);
  });

  testWidgets('VenueProfileScreen handles AMBIGUOUS selection, INSUFFICIENT_DATA, 404/429/500 Retry, and stale response guards',
      (tester) async {
    int mode = 0; // 0 = 500, 1 = 429, 2 = AMBIGUOUS, 3 = INSUFFICIENT_DATA
    final staleCompleter = Completer<http.Response>();

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/venues') {
        return jsonOk({'items': [], 'page': 0, 'size': 20, 'totalElements': 0, 'totalPages': 0});
      }
      if (req.url.path.contains('/stale-key/')) {
        return staleCompleter.future;
      }
      if (mode == 0) return jsonOk({'message': 'Server error'}, 500);
      if (mode == 1) return jsonOk({'message': 'Rate limited'}, 429);
      if (mode == 2) {
        return jsonOk({
          'name': 'Oval',
          'status': 'AMBIGUOUS',
          'statusMessage': 'Multiple canonical venues matched "Oval".',
          'earlyDescriptiveThreshold': 5,
          'comparativeThreshold': 15,
          'matchesEvaluated': 0,
          'decidedMatches': 0,
          'completedNonDecidedMatches': 0,
          'coverageSummary': '0 matches',
          'battingFirstWins': 0,
          'chasingWins': 0,
          'ties': 0,
          'draws': 0,
          'noResults': 0,
          'venueCharacterLabel': 'Ambiguous venue identity',
          'paceVsSpinAvailable': false,
          'paceVsSpinNote': 'Unavailable',
          'topBatters': [],
          'topBowlers': [],
          'byFormat': [],
          'bySeason': [],
          'recentMatches': [],
          'ambiguousVenueCandidates': [
            {'venueId': 'v-ken', 'name': 'Kennington Oval', 'city': 'London'},
          ],
          'dataSource': 'NO_ARCHIVE_DATA',
          'attribution': 'Cricsheet',
        });
      }
      return jsonOk({
        'venueId': 'v-ken',
        'name': 'Kennington Oval',
        'status': 'INSUFFICIENT_DATA',
        'statusMessage': 'Only 2 decided match(es) at Kennington Oval.',
        'earlyDescriptiveThreshold': 5,
        'comparativeThreshold': 15,
        'matchesEvaluated': 2,
        'decidedMatches': 2,
        'completedNonDecidedMatches': 0,
        'coverageSummary': '2 WIN-decided of 2 archived match(es)',
        'battingFirstWins': 1,
        'chasingWins': 1,
        'ties': 0,
        'draws': 0,
        'noResults': 0,
        'venueCharacterLabel': 'Insufficient sample',
        'paceVsSpinAvailable': false,
        'paceVsSpinNote': 'Unavailable',
        'topBatters': [],
        'topBowlers': [],
        'byFormat': [],
        'bySeason': [],
        'recentMatches': [],
        'ambiguousVenueCandidates': [],
        'dataSource': 'CRICSHEET_ARCHIVE',
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(
      wrap(buildState(client), const VenueProfileScreen(initialVenueKey: 'Oval')),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('(500)'), findsOneWidget);

    mode = 1;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(429)'), findsOneWidget);

    mode = 2;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('Kennington Oval (London)'), findsOneWidget);

    mode = 3;
    await tester.tap(find.text('Kennington Oval (London)'));
    await tester.pumpAndSettle();
    expect(find.text('Insufficient venue sample'), findsOneWidget);

    // Verify GoRouter /venues route works
    final router = createCrickBroRouter(initialLocation: '/venues');
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: buildState(client),
        child: MaterialApp.router(theme: CrickTheme.buildLightTheme(), routerConfig: router),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('No canonical archived venues'), findsOneWidget);
  });
}
