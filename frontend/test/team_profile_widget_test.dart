import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/team_profile_screen.dart';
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

  testWidgets('TeamProfileScreen displays draws/ties/NR, splits, top performers, fixtures, and never fakes W W L W W',
      (tester) async {
    String? openedPlayer;
    String? openedMatchId;
    bool? openedMatchLocal;
    String? compareTeam;

    final client = MockClient((req) async {
      return http.Response(
        jsonEncode({
          'name': 'India',
          'shortName': 'IND',
          'wins': 3,
          'losses': 1,
          'ties': 1,
          'draws': 2,
          'noResult': 1,
          'matchesPlayed': 8,
          'winPercentage': 42.86,
          'battingFirstMatches': 4,
          'battingFirstWins': 2,
          'chasingMatches': 4,
          'chasingWins': 1,
          'tossWins': 5,
          'recentForm': [],
          'fixtures': [
            {
              'matchId': 'm-ind-1',
              'source': 'LOCAL',
              'title': 'India vs Australia',
              'format': 'TEST',
              'statusText': 'Match drawn',
            },
          ],
          'hasArchiveData': true,
          'dataSource': 'CRICSHEET_ARCHIVE',
          'status': 'READY',
          'attribution': 'Cricsheet Open Archive',
          'byFormat': [
            {
              'format': 'TEST',
              'matches': 2,
              'wins': 0,
              'losses': 0,
              'ties': 0,
              'draws': 2,
              'noResult': 0,
              'winPercentage': 0.0,
              'avgRunsFor': 350.0,
              'avgRunsAgainst': 340.0,
            },
          ],
          'bySeason': [
            {
              'season': '2024',
              'matches': 8,
              'wins': 3,
              'losses': 1,
              'ties': 1,
              'draws': 2,
              'noResult': 1,
              'winPercentage': 42.86,
            },
          ],
          'topBatters': [
            {
              'playerName': 'V Kohli',
              'matches': 6,
              'primaryValue': 410,
              'secondaryMetric': 92.5,
            },
          ],
          'topBowlers': [
            {
              'playerName': 'JJ Bumrah',
              'matches': 6,
              'primaryValue': 18,
              'secondaryMetric': 3.25,
            },
          ],
          'ambiguousTeamCandidates': [],
        }),
        200,
      );
    });

    await tester.pumpWidget(
      wrap(
        buildState(client),
        TeamProfileScreen(
          teamName: 'India',
          onOpenPlayer: (p) => openedPlayer = p,
          onOpenMatch: (id, isLocal) {
            openedMatchId = id;
            openedMatchLocal = isLocal;
          },
          onCompareTeam: (t) => compareTeam = t,
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Sample Team Summary'), findsNothing);
    expect(find.text('No completed match results recorded under active filters.'), findsOneWidget);
    expect(find.text('Played'), findsOneWidget);
    expect(find.text('Ties'), findsOneWidget);
    expect(find.text('Draws'), findsOneWidget);
    expect(find.text('42.9%'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('V Kohli'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('V Kohli'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('V Kohli'));
    await tester.pump();
    expect(openedPlayer, 'V Kohli');

    await tester.scrollUntilVisible(
      find.text('Compare Teams'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('Compare Teams'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Compare Teams'));
    await tester.pump();
    expect(compareTeam, 'India');

    await tester.tap(find.text('Splits'));
    await tester.pumpAndSettle();
    expect(find.text('Format-wise performance'), findsOneWidget);
    expect(find.text('Season-wise performance'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Results'),
      -200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Results'));
    await tester.pumpAndSettle();
    await tester.scrollUntilVisible(
      find.text('India vs Australia'),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.ensureVisible(find.text('India vs Australia'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('India vs Australia'));
    await tester.pump();
    expect(openedMatchId, 'm-ind-1');
    expect(openedMatchLocal, isTrue);
  });

  testWidgets('TeamProfileScreen handles AMBIGUOUS short name, INSUFFICIENT_DATA, and 429/503 Retry',
      (tester) async {
    int phase = 0;
    final client = MockClient((req) async {
      phase++;
      if (phase == 1) {
        return http.Response(jsonEncode({'message': 'Rate limit'}), 429);
      }
      if (phase == 2) {
        return http.Response(jsonEncode({'message': 'Unavailable'}), 503);
      }
      if (req.url.path.endsWith('/DUP')) {
        return http.Response(
          jsonEncode({
            'name': 'DUP',
            'shortName': 'DUP',
            'hasArchiveData': false,
            'status': 'AMBIGUOUS',
            'statusMessage': 'Multiple archived teams share short name DUP.',
            'ambiguousTeamCandidates': ['DupOne', 'DupTwo'],
            'dataSource': 'NO_ARCHIVE_DATA',
            'attribution': 'Cricsheet',
          }),
          200,
        );
      }
      return http.Response(
        jsonEncode({
          'name': 'DupOne',
          'shortName': 'DUP',
          'hasArchiveData': false,
          'status': 'INSUFFICIENT_DATA',
          'statusMessage': 'No canonical archive matches recorded for DupOne.',
          'ambiguousTeamCandidates': [],
          'dataSource': 'NO_ARCHIVE_DATA',
          'attribution': 'Cricsheet',
        }),
        200,
      );
    });

    await tester.pumpWidget(
      wrap(buildState(client), const TeamProfileScreen(teamName: 'DUP')),
    );
    await tester.pumpAndSettle();
    expect(find.textContaining('(429)'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.textContaining('(503)'), findsOneWidget);

    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();
    expect(find.text('Multiple archived teams match "DUP"'), findsOneWidget);
    expect(find.text('DupOne'), findsOneWidget);

    await tester.tap(find.text('DupOne'));
    await tester.pumpAndSettle();
    expect(find.text('Insufficient archive data'), findsOneWidget);
  });

  testWidgets('TeamProfileScreen ignores out-of-order stale responses and errors (L-2)',
      (tester) async {
    final delayedIndiaCompleter = Completer<http.Response>();

    http.Response teamJson(String name, String shortName, double winRate) => http.Response(
          jsonEncode({
            'name': name,
            'shortName': shortName,
            'hasArchiveData': true,
            'matches': 8,
            'wins': 7,
            'losses': 1,
            'ties': 0,
            'draws': 0,
            'noResult': 0,
            'winPercentage': winRate,
            'recentForm': ['W', 'W'],
            'fixtures': [],
            'byFormat': [],
            'bySeason': [],
            'topBatters': [],
            'topBowlers': [],
            'dataSource': 'CRICSHEET_ARCHIVE',
            'status': 'READY',
            'statusMessage': '$name ready.',
            'ambiguousTeamCandidates': [],
            'attribution': 'Cricsheet',
          }),
          200,
          headers: const {'content-type': 'application/json; charset=utf-8'},
        );

    final client = MockClient((req) async {
      if (req.url.path.endsWith('/India')) {
        return delayedIndiaCompleter.future;
      }
      return teamJson('Australia', 'AUS', 87.5);
    });

    final state = buildState(client);
    await tester.pumpWidget(
      wrap(state, const TeamProfileScreen(teamName: 'India')),
    );
    await tester.pump();

    // Update widget to Australia while India request is still in flight.
    await tester.pumpWidget(
      wrap(state, const TeamProfileScreen(teamName: 'Australia')),
    );
    await tester.pumpAndSettle();
    expect(find.text('Australia'), findsWidgets);
    expect(find.text('87.5%'), findsWidgets);

    // Complete older India request with 503 — must never overwrite newer Australia state.
    delayedIndiaCompleter.complete(
      http.Response(jsonEncode({'message': 'Stale team failure'}), 503),
    );
    await tester.pumpAndSettle();

    expect(find.text('Australia'), findsWidgets);
    expect(find.text('87.5%'), findsWidgets);
    expect(find.textContaining('Stale team failure'), findsNothing);
  });
}
