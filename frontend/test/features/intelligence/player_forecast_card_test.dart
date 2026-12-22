import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/features/intelligence/player_forecast_card.dart';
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

  testWidgets('renders loading skeleton and error retry state', (tester) async {
    await tester.pumpWidget(wrap(const PlayerForecastCard(loading: true)));
    expect(find.byType(LoadingSkeletonCard), findsOneWidget);

    bool retried = false;
    await tester.pumpWidget(
      wrap(
        PlayerForecastCard(
          error: 'Network timeout',
          onRetry: () => retried = true,
        ),
      ),
    );
    expect(find.text('Player forecast error'), findsOneWidget);
    expect(find.text('Network timeout'), findsOneWidget);
    await tester.tap(find.text('Retry'));
    expect(retried, isTrue);
  });

  testWidgets('renders ML_MODEL with [intervalLow, intervalHigh] uncertainty band',
      (tester) async {
    final model = PlayerForecastModel.fromJson({
      'status': 'OK',
      'source': 'ML_MODEL',
      'playerId': 'player_1',
      'format': 'T20',
      'task': 'BATTING',
      'horizon': 'NEXT_1_MATCH',
      'inningsCount': 24,
      'ballsCount': 380,
      'pointEstimate': 34.5,
      'intervalLow': 18.25,
      'intervalHigh': 50.75,
      'modelVersion': 'pf-t20-v1',
      'fallbackUsed': false,
      'disclaimer': 'Probabilistic out-of-sample projection; not a causal explanation or guarantee.',
    });

    await tester.pumpWidget(wrap(PlayerForecastCard(forecast: model)));
    expect(find.text('T20 · BATTING Forecast'), findsOneWidget);
    expect(find.text('ML_MODEL · pf-t20-v1'), findsOneWidget);
    expect(find.text('34.50 runs / inn'), findsOneWidget);
    expect(find.text('80% Uncertainty Band'), findsOneWidget);
    expect(find.text('[18.25, 50.75]'), findsOneWidget);
    expect(find.text('Evidence: 24 innings · 380 balls'), findsOneWidget);
  });

  testWidgets('renders INSUFFICIENT_DATA without fabricated point estimates',
      (tester) async {
    final model = PlayerForecastModel.fromJson({
      'status': 'INSUFFICIENT_DATA',
      'source': 'INSUFFICIENT_DATA',
      'playerId': 'player_2',
      'format': 'ODI',
      'task': 'BOWLING',
      'horizon': 'ROLLING_5_MATCH',
      'inningsCount': 7,
      'ballsCount': 180,
      'reason': 'BOWLING requires >= 10 innings and >= 60 balls in ODI.',
    });

    await tester.pumpWidget(wrap(PlayerForecastCard(forecast: model)));
    expect(find.text('INSUFFICIENT_DATA'), findsOneWidget);
    expect(find.text('Insufficient Data (7 inn · 180 balls)'), findsOneWidget);
    expect(
      find.text('BOWLING requires >= 10 innings and >= 60 balls in ODI.'),
      findsOneWidget,
    );
    expect(find.textContaining('80% Uncertainty Band'), findsNothing);
    expect(find.textContaining('wickets / inn'), findsNothing);
  });

  testWidgets(
      'renders STAGE1_DETERMINISTIC_FALLBACK distinctly from ML_MODEL without uncertainty bands',
      (tester) async {
    final model = PlayerForecastModel.fromJson({
      'status': 'OK',
      'source': 'STAGE1_DETERMINISTIC_FALLBACK',
      'playerId': 'player_3',
      'format': 'T20',
      'task': 'BATTING',
      'horizon': 'NEXT_1_MATCH',
      'inningsCount': 15,
      'ballsCount': 210,
      'pointEstimate': 29.4,
      'intervalLow': null,
      'intervalHigh': null,
      'fallbackUsed': true,
      'reason': 'ML disabled (crickbro.ml.enabled=false); serving Stage 1 deterministic historical average.',
      'disclaimer': 'Stage 1 deterministic historical per-innings average; not an ML prediction or guarantee.',
    });

    await tester.pumpWidget(wrap(PlayerForecastCard(forecast: model)));
    expect(find.text('Stage 1 Fallback'), findsOneWidget);
    expect(find.text('STAGE1_DETERMINISTIC_FALLBACK'), findsOneWidget);
    expect(find.text('Historical average (Stage 1)'), findsOneWidget);
    expect(find.text('29.40 runs / inn'), findsOneWidget);
    expect(find.text('ML_MODEL'), findsNothing);
    expect(find.text('80% Uncertainty Band'), findsNothing);
  });

  testWidgets('renders UNAVAILABLE state without fabricated numbers', (tester) async {
    final model = PlayerForecastModel.fromJson({
      'status': 'UNAVAILABLE',
      'source': 'UNAVAILABLE',
      'playerId': 'player_4',
      'format': 'TEST',
      'task': 'BOWLING',
      'horizon': 'NEXT_1_MATCH',
      'inningsCount': 0,
      'ballsCount': 0,
      'reason': 'Archive discovery service is unavailable.',
    });

    await tester.pumpWidget(wrap(PlayerForecastCard(forecast: model)));
    expect(find.text('UNAVAILABLE'), findsOneWidget);
    expect(find.text('Forecast Unavailable'), findsOneWidget);
    expect(find.text('Archive discovery service is unavailable.'), findsOneWidget);
    expect(find.textContaining('wickets / inn'), findsNothing);
  });
}
