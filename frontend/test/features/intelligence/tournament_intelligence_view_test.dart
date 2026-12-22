import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/features/intelligence/tournament_intelligence_view.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  Widget wrap(Widget child) {
    return MaterialApp(
      theme: CrickTheme.buildLightTheme(),
      home: Scaffold(
        body: SingleChildScrollView(child: child),
      ),
    );
  }

  List<Map<String, dynamic>> sampleStandingsJson() => [
        {
          'position': 1,
          'teamName': 'Royal Strikers',
          'shortName': 'RS',
          'played': 4,
          'won': 3,
          'lost': 1,
          'tied': 0,
          'drawn': 0,
          'noResult': 0,
          'points': 6,
          'netRunRate': 0.85,
          'netRunRateFormatted': '+0.850',
          'runsFor': 650,
          'oversFor': '80.0',
          'runsAgainst': 582,
          'oversAgainst': '80.0',
          'recentForm': ['W', 'W'],
        },
        {
          'position': 2,
          'teamName': 'Coastal XI',
          'shortName': 'CX',
          'played': 4,
          'won': 2,
          'lost': 2,
          'tied': 0,
          'drawn': 0,
          'noResult': 0,
          'points': 4,
          'netRunRate': 0.1,
          'netRunRateFormatted': '+0.100',
          'runsFor': 610,
          'oversFor': '80.0',
          'runsAgainst': 602,
          'oversAgainst': '80.0',
          'recentForm': ['W', 'L'],
        },
      ];

  testWidgets('renders loading skeleton and error retry state', (tester) async {
    await tester.pumpWidget(
      wrap(const TournamentIntelligenceView(loading: true)),
    );
    expect(find.byType(LoadingSkeletonCard), findsNWidgets(2));

    bool retried = false;
    await tester.pumpWidget(
      wrap(
        TournamentIntelligenceView(
          error: 'HTTP 503',
          onRetry: () => retried = true,
        ),
      ),
    );
    expect(find.text('Tournament intelligence error'), findsOneWidget);
    expect(find.text('HTTP 503'), findsOneWidget);
    await tester.tap(find.text('Retry'));
    expect(retried, isTrue);
  });

  testWidgets(
      'separates STAGE1_DETERMINISTIC_STANDINGS from UNAVAILABLE probabilistic projections',
      (tester) async {
    final model = TournamentIntelligenceModel.fromJson({
      'status': 'OK',
      'source': 'STAGE1_DETERMINISTIC_STANDINGS',
      'competitionId': 'ipl-2026',
      'seriesName': 'Premier T20 Cup',
      'format': 'T20',
      'standings': sampleStandingsJson(),
      'pointsAvailable': true,
      'nrrAvailable': true,
      'pointsRuleBasis': 'STANDARD_LIMITED_OVERS_2_1_0',
      'standingsNote': 'Derived from completed matches only.',
      'probabilisticStatus': 'UNAVAILABLE',
      'probabilisticSource': 'UNAVAILABLE',
      'probabilisticReason':
          'Probabilistic tournament projections are unavailable because crickbro.ml.enabled=false.',
      'qualificationProjections': [],
      'leaderProjections': [],
      'fallbackUsed': true,
      'disclaimer': 'Stage 1 standings reflect completed matches only.',
    });

    await tester.pumpWidget(wrap(TournamentIntelligenceView(intelligence: model)));
    expect(find.text('STAGE1_DETERMINISTIC_STANDINGS'), findsOneWidget);
    expect(find.text('Premier T20 Cup · Current Standings'), findsOneWidget);
    expect(find.text('Royal Strikers'), findsOneWidget);
    expect(find.text('6 pts'), findsOneWidget);

    expect(find.text('Probabilistic Qualification Projections'), findsOneWidget);
    expect(find.text('UNAVAILABLE'), findsOneWidget);
    expect(find.text('Probabilistic simulator unavailable'), findsOneWidget);
    expect(find.textContaining('95% CI:'), findsNothing);
    expect(find.text('ML_MODEL'), findsNothing);
  });

  testWidgets(
      'renders INSUFFICIENT_DATA when competition rules or remaining fixtures are missing',
      (tester) async {
    final model = TournamentIntelligenceModel.fromJson({
      'status': 'OK',
      'source': 'STAGE1_DETERMINISTIC_STANDINGS',
      'competitionId': 'series-1',
      'seriesName': 'Archive Series',
      'format': 'ODI',
      'standings': sampleStandingsJson(),
      'pointsAvailable': true,
      'nrrAvailable': true,
      'probabilisticStatus': 'INSUFFICIENT_DATA',
      'probabilisticSource': 'INSUFFICIENT_DATA',
      'probabilisticReason':
          'Probabilistic qualification projections require verified competition rules, current standings, and remaining fixtures.',
      'qualificationProjections': [],
      'leaderProjections': [],
      'fallbackUsed': true,
    });

    await tester.pumpWidget(wrap(TournamentIntelligenceView(intelligence: model)));
    expect(find.text('STAGE1_DETERMINISTIC_STANDINGS'), findsOneWidget);
    expect(find.text('INSUFFICIENT_DATA'), findsOneWidget);
    expect(
      find.text('Competition rules or remaining fixtures missing'),
      findsOneWidget,
    );
    expect(find.textContaining('95% CI:'), findsNothing);
  });

  testWidgets(
      'renders ML_MODEL probabilistic qualification projections and expected leader totals separately from Stage 1 standings',
      (tester) async {
    final model = TournamentIntelligenceModel.fromJson({
      'status': 'OK',
      'source': 'ML_MODEL',
      'competitionId': 'ipl-2026',
      'seriesName': 'Premier T20 Cup',
      'format': 'T20',
      'standings': sampleStandingsJson(),
      'pointsAvailable': true,
      'nrrAvailable': true,
      'probabilisticStatus': 'OK',
      'probabilisticSource': 'ML_MODEL',
      'nSimulations': 1000,
      'seed': 42,
      'qualificationProjections': [
        {
          'team': 'Royal Strikers',
          'currentPoints': 6,
          'currentNrr': 0.85,
          'qualificationProbability': 0.82,
          'uncertaintyCiLow': 0.78,
          'uncertaintyCiHigh': 0.86,
        },
        {
          'team': 'Coastal XI',
          'currentPoints': 4,
          'currentNrr': 0.1,
          'qualificationProbability': 0.18,
          'uncertaintyCiLow': 0.14,
          'uncertaintyCiHigh': 0.22,
        },
      ],
      'leaderProjections': [
        {
          'playerId': 'player_1',
          'team': 'Royal Strikers',
          'status': 'OK',
          'expectedRemainingTotal': 142.5,
          'intervalLow': 98.0,
          'intervalHigh': 187.0,
          'isGuaranteedRanking': false,
        },
      ],
      'fallbackUsed': false,
    });

    await tester.pumpWidget(wrap(TournamentIntelligenceView(intelligence: model)));
    expect(find.text('STAGE1_DETERMINISTIC_STANDINGS'), findsOneWidget);
    expect(find.text('ML_MODEL'), findsOneWidget);
    expect(find.text('Seeded Monte Carlo (1000 runs, seed=42)'), findsOneWidget);
    expect(find.text('82.0%'), findsOneWidget);
    expect(find.text('95% CI: [78.0%, 86.0%]'), findsOneWidget);
    expect(
      find.text('Expected Leader Totals (Not Guaranteed Rankings)'),
      findsOneWidget,
    );
    expect(find.text('142.5'), findsOneWidget);
  });
}
