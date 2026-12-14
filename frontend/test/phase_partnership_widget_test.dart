import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/phase_partnership_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  http.Response jsonOk(Object body, [int status = 200]) {
    return http.Response(
      jsonEncode(body),
      status,
      headers: const {'content-type': 'application/json; charset=utf-8'},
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

  testWidgets('PhaseAndPartnershipExplorerScreen renders T20 & TEST analytical buckets, honest session note, partnerships, and error retry',
      (tester) async {
    int mode = 0; // 0 = 500 error, 1 = READY
    final client = MockClient((req) async {
      if (mode == 0) return jsonOk({'message': 'Down'}, 500);
      final fmt = req.url.queryParameters['format'];
      if (req.url.path == '/api/analytics/phases') {
        if (fmt == 'TEST') {
          return jsonOk({
            'status': 'READY',
            'statusMessage': 'Aggregated across 3 canonical archived match(es).',
            'scopeLabel': 'TEST',
            'matchesEvaluated': 3,
            'phases': [
              {
                'phaseCode': 'OPENING_SPELL',
                'phaseLabel': 'Opening Overs (Analytical Bucket)',
                'overRangeLabel': 'Overs 1-30',
                'runs': 95,
                'wickets': 3,
                'legalBalls': 180,
                'ballsFaced': 180,
                'oversFormatted': '30.0',
                'runRate': 3.17,
                'boundaryCount': 12,
                'boundaryPercentage': 6.7,
                'dotBalls': 120,
                'dotBallPercentage': 66.7,
                'extras': 5,
                'wides': 1,
                'noBalls': 4,
              },
            ],
            'sessionAnalyticsAvailable': false,
            'sessionAnalyticsNote': 'Test day/session boundaries are not stored in canonical V1-V9 ball_events.',
            'testPhaseBasis': 'CONFIGURABLE_ANALYTICAL_BUCKETS',
            'superOversExcluded': true,
            'dataSource': 'CRICSHEET_ARCHIVE',
            'attribution': 'Cricsheet',
          });
        }
        return jsonOk({
          'status': 'READY',
          'statusMessage': 'Aggregated across 4 canonical archived match(es).',
          'scopeLabel': 'ALL_FORMATS',
          'matchesEvaluated': 4,
          'phases': [
            {
              'phaseCode': 'POWERPLAY',
              'phaseLabel': 'Powerplay',
              'overRangeLabel': 'Overs 1-6',
              'runs': 54,
              'wickets': 1,
              'legalBalls': 36,
              'ballsFaced': 36,
              'oversFormatted': '6.0',
              'runRate': 9.0,
              'boundaryCount': 8,
              'boundaryPercentage': 22.2,
              'dotBalls': 12,
              'dotBallPercentage': 33.3,
              'extras': 2,
              'wides': 1,
              'noBalls': 1,
            },
          ],
          'sessionAnalyticsAvailable': false,
          'sessionAnalyticsNote': 'Test day/session boundaries are not stored.',
          'testPhaseBasis': 'FORMAT_OVER_PHASES',
          'superOversExcluded': true,
          'dataSource': 'CRICSHEET_ARCHIVE',
          'attribution': 'Cricsheet',
        });
      }
      return jsonOk({
        'status': 'READY',
        'statusMessage': 'Aggregated 2 partnership stand(s).',
        'matchesEvaluated': 2,
        'totalPartnerships': 2,
        'averagePartnershipRuns': 45.0,
        'averagePartnershipBalls': 30.0,
        'wicketWiseBreakdown': [
          {'wicketNumber': 1, 'standsCount': 2, 'averageRuns': 45.0, 'averageBalls': 30.0, 'highestRuns': 62},
        ],
        'highestPartnerships': [
          {
            'matchId': 'm1',
            'format': 'T20',
            'fixture': 'India vs Australia',
            'inningsNumber': 1,
            'wicketNumber': 1,
            'batterA': 'V Kohli',
            'batterB': null,
            'runs': 62,
            'legalBalls': 40,
            'ballsFaced': 40,
            'runRate': 9.3,
            'unbroken': false,
          },
        ],
        'topBatterPairs': [],
        'page': 0,
        'size': 15,
        'totalElements': 2,
        'totalPages': 1,
        'dataSource': 'CRICSHEET_ARCHIVE',
        'attribution': 'Cricsheet',
      });
    });

    await tester.pumpWidget(wrap(buildState(client), const PhaseAndPartnershipExplorerScreen()));
    await tester.pumpAndSettle();
    expect(find.textContaining('(500)'), findsOneWidget);

    mode = 1;
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('Powerplay (Overs 1-6)'), findsOneWidget);

    await tester.tap(find.text('TEST'));
    await tester.pumpAndSettle();
    expect(find.text('Opening Overs (Analytical Bucket) (Overs 1-30)'), findsOneWidget);
    expect(find.textContaining('configurable analytical over buckets'), findsOneWidget);

    await tester.tap(find.text('Partnerships'));
    await tester.pumpAndSettle();
    expect(find.text('V Kohli & Unknown batter'), findsOneWidget);
    expect(find.textContaining('Avg Runs: 45.0 · Avg Legal Balls: 30.0'), findsOneWidget);
  });

  testWidgets('PhaseAndPartnershipExplorerScreen ignores stale out-of-order responses and supports GoRouter',
      (tester) async {
    final delayedT20 = Completer<http.Response>();
    final client = MockClient((req) async {
      if (req.url.queryParameters['format'] == 'T20') {
        return delayedT20.future;
      }
      return jsonOk({
        'status': 'INSUFFICIENT_DATA',
        'statusMessage': 'Fresh ODI empty.',
        'scopeLabel': 'ODI',
        'matchesEvaluated': 0,
        'phases': [],
        'sessionAnalyticsAvailable': false,
        'sessionAnalyticsNote': '',
        'testPhaseBasis': 'FORMAT_OVER_PHASES',
        'superOversExcluded': true,
        'dataSource': 'NO_ARCHIVE_DATA',
        'attribution': 'Cricsheet',
        'totalPartnerships': 0,
        'wicketWiseBreakdown': [],
        'highestPartnerships': [],
        'topBatterPairs': [],
        'page': 0,
        'size': 15,
        'totalElements': 0,
        'totalPages': 0,
      });
    });

    final router = createCrickBroRouter(initialLocation: '/analytics/phases-partnerships');
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: buildState(client),
        child: MaterialApp.router(theme: CrickTheme.buildLightTheme(), routerConfig: router),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('T20'));
    await tester.pump();
    await tester.tap(find.text('ODI'));
    await tester.pumpAndSettle();
    expect(find.text('Fresh ODI empty.'), findsOneWidget);

    delayedT20.complete(jsonOk({'message': 'Stale T20 error'}, 503));
    await tester.pumpAndSettle();
    expect(find.text('Fresh ODI empty.'), findsOneWidget);
    expect(find.textContaining('Stale T20 error'), findsNothing);
  });

  testWidgets('PhaseAndPartnershipExplorerScreen Next page button requests page=1 and renders next partnership page',
      (tester) async {
    final requestedPages = <String?>[];
    final client = MockClient((req) async {
      if (req.url.path == '/api/analytics/phases') {
        return jsonOk({
          'status': 'READY',
          'statusMessage': 'OK',
          'scopeLabel': 'ALL',
          'matchesEvaluated': 2,
          'phases': [],
          'sessionAnalyticsAvailable': false,
          'sessionAnalyticsNote': '',
          'testPhaseBasis': 'FORMAT_OVER_PHASES',
          'superOversExcluded': true,
          'dataSource': 'CANONICAL_PUBLIC_ARCHIVE',
          'attribution': 'Cricsheet',
        });
      }
      final page = req.url.queryParameters['page'] ?? '0';
      requestedPages.add(page);
      return jsonOk({
        'status': 'READY',
        'statusMessage': 'Page $page',
        'scopeLabel': 'ALL',
        'matchesEvaluated': 2,
        'totalPartnerships': 2,
        'wicketWiseBreakdown': [],
        'highestPartnerships': [
          {
            'matchId': 'm-$page',
            'fixture': 'India vs Australia',
            'format': 'T20',
            'inningsNumber': 1,
            'wicketNumber': 1,
            'batterA': page == '0' ? 'Alpha Batter' : 'Beta Batter',
            'batterB': page == '0' ? 'Gamma Batter' : 'Delta Batter',
            'runs': page == '0' ? 110 : 88,
            'legalBalls': 70,
            'runRate': 9.4,
            'endReason': 'CAUGHT',
            'unbroken': false,
            'incompleteData': false,
            'isSuperOver': false,
            'batterARuns': 60,
            'batterABalls': 36,
            'batterBRuns': 50,
            'batterBBalls': 34,
          },
        ],
        'topBatterPairs': [],
        'page': int.parse(page),
        'size': 15,
        'totalElements': 2,
        'totalPages': 2,
      });
    });

    await tester.pumpWidget(wrap(buildState(client), const PhaseAndPartnershipExplorerScreen()));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Partnerships'));
    await tester.pumpAndSettle();

    expect(find.text('Alpha Batter & Gamma Batter'), findsOneWidget);
    expect(find.text('Next page'), findsOneWidget);

    await tester.tap(find.text('Next page'));
    await tester.pumpAndSettle();

    expect(requestedPages, ['0', '1']);
    expect(find.text('Beta Batter & Delta Batter'), findsOneWidget);
    expect(find.text('Next page'), findsNothing);
  });
}
