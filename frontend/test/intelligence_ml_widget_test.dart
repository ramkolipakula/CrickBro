import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/mock/sample_data_repository.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/features/match_centre/widgets/overview_tab.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  TacticalIntelligenceReportModel _buildIntel({
    required String modelSource,
    String? modelVersion,
    bool fallbackUsed = false,
    double? calibrationEce,
    double battingWinProb = 0.0,
    double bowlingWinProb = 0.0,
    String modelNote = '',
    String dataLimitations = '',
  }) {
    return TacticalIntelligenceReportModel.fromJson({
      'matchId': 'sample-1',
      'matchTitle': 'India vs Australia',
      'dataSource': 'LOCAL',
      'confidence': 'HIGH',
      'confidenceReason': 'Test fixture',
      'modelSource': modelSource,
      'modelVersion': modelVersion,
      'fallbackUsed': fallbackUsed,
      'winProbability': {
        'battingWinProbability': battingWinProb,
        'bowlingWinProbability': bowlingWinProb,
        'pressureIndex': 5.0,
        'trend': const [],
        'turningPoints': const [],
        'modelNote': modelNote,
        'dataLimitations': dataLimitations,
        'modelSource': modelSource,
        'modelVersion': modelVersion,
        'fallbackUsed': fallbackUsed,
        'calibrationEce': calibrationEce,
      },
      'bowlingQuotas': const [],
      'predictedAllocations': const [],
      'remainingOverProjections': const [],
      'tacticalExplanation': 'Test',
    });
  }

  Widget _wrap(TacticalIntelligenceReportModel intel) {
    final centre = SampleDataRepository.sampleMatchCentre('sample-1');
    final insight = SampleDataRepository.sampleBallInsight(null);
    return MaterialApp(
      theme: ThemeData.light(),
      home: Scaffold(
        body: SingleChildScrollView(
          child: OverviewTab(
            centre: centre,
            intelligence: intel,
            insight: insight,
            deliveries: const [],
            selectedBall: null,
            onSelectBall: (_) {},
            onOpenPlayer: (_) {},
          ),
        ),
      ),
    );
  }

  testWidgets('renders PYTHON_ML with modelVersion and evaluated ECE', (tester) async {
    final intel = _buildIntel(
      modelSource: 'PYTHON_ML',
      modelVersion: 'wp-20261210',
      calibrationEce: 0.031,
      battingWinProb: 64.2,
      bowlingWinProb: 35.8,
      modelNote: 'Python ML calibrated Win Probability',
    );
    await tester.pumpWidget(_wrap(intel));
    expect(find.text('ML · wp-20261210'), findsOneWidget);
    expect(find.text('ECE 0.031'), findsOneWidget);
    expect(find.text('64%'), findsOneWidget);
  });

  testWidgets('renders HEURISTIC_FALLBACK without fabricated ECE', (tester) async {
    final intel = _buildIntel(
      modelSource: 'HEURISTIC_FALLBACK',
      fallbackUsed: true,
      battingWinProb: 55.0,
      bowlingWinProb: 45.0,
      modelNote: 'Stage 1 heuristic fallback',
    );
    await tester.pumpWidget(_wrap(intel));
    expect(find.text('Heuristic fallback'), findsOneWidget);
    expect(find.textContaining('ECE '), findsNothing);
    expect(find.text('55%'), findsOneWidget);
  });

  testWidgets('renders INSUFFICIENT_DATA without fabricated probability bars', (tester) async {
    final intel = _buildIntel(
      modelSource: 'INSUFFICIENT_DATA',
      dataLimitations: 'No promoted Win Probability ML artifact is active.',
    );
    await tester.pumpWidget(_wrap(intel));
    expect(find.text('Insufficient data'), findsOneWidget);
    expect(find.text('No promoted Win Probability ML artifact is active.'), findsOneWidget);
    expect(find.textContaining('%'), findsNothing);
    expect(find.textContaining('ECE '), findsNothing);
  });

  testWidgets('renders SERVICE_UNAVAILABLE without fabricated probability bars', (tester) async {
    final intel = _buildIntel(
      modelSource: 'SERVICE_UNAVAILABLE',
      modelNote: 'ML inference service unavailable',
      dataLimitations: 'Python ML HTTP 503',
    );
    await tester.pumpWidget(_wrap(intel));
    expect(find.text('ML unavailable'), findsOneWidget);
    expect(find.text('Python ML HTTP 503'), findsOneWidget);
    expect(find.textContaining('%'), findsNothing);
  });

  testWidgets('never converts null probabilities into 50% even when modelSource is PYTHON_ML', (tester) async {
    final intel = TacticalIntelligenceReportModel.fromJson({
      'matchId': 'sample-1',
      'matchTitle': 'India vs Australia',
      'dataSource': 'LOCAL',
      'confidence': 'LOW',
      'confidenceReason': 'Malformed response',
      'modelSource': 'PYTHON_ML',
      'modelVersion': 'wp-broken',
      'fallbackUsed': false,
      'winProbability': {
        'battingWinProbability': null,
        'bowlingWinProbability': null,
        'pressureIndex': 0.0,
        'trend': const [],
        'turningPoints': const [],
        'modelNote': 'Prediction unavailable',
        'dataLimitations': 'Missing probability values',
        'modelSource': 'PYTHON_ML',
        'modelVersion': 'wp-broken',
        'fallbackUsed': false,
      },
      'bowlingQuotas': const [],
      'predictedAllocations': const [],
      'remainingOverProjections': const [],
      'tacticalExplanation': 'Test',
    });
    expect(intel.winProbability.hasPrediction, isFalse);
    await tester.pumpWidget(_wrap(intel));
    expect(find.text('50%'), findsNothing);
    expect(find.text('Missing probability values'), findsOneWidget);
  });
}
