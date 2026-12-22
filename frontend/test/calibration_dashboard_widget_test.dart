import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/discovery/model_calibration_screen.dart';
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

  Map<String, dynamic> notVerifiableReport({
    bool includeHeuristic = false,
    String scopeLabel = 'ALL',
  }) {
    return {
      'status': 'NOT_VERIFIABLE',
      'statusMessage':
          'Persisted prediction diagnostics computed across 6 distinct matches, but pre-result timing is NOT_VERIFIABLE.',
      'mlEnabled': false,
      'promotedModelCount': 0,
      'promotedModelVersion': null,
      'predictionTimingVerified': false,
      'predictionTimingStatus': 'NOT_VERIFIABLE',
      'predictionTimingNote':
          'V1–V9 matches schema has no authoritative result-finalization timestamp; post-result predictions cannot be excluded.',
      'persistedPredictionCoverage': {
        'totalDecidedCanonicalMatches': 20,
        'matchesWithPredictions': 6,
        'totalPredictionSnapshots': 64,
        'coveragePercentage': 30.0,
      },
      'exclusionBreakdown': {
        'totalExamined': 70,
        'eligibleSnapshots': 64,
        'distinctMatches': 6,
        'excludedSnapshots': 6,
        'missingProbability': 2,
        'invalidProbability': 1,
        'unsupportedOutcome': 2,
        'missingActualResult': 1,
      },
      'persistedCalibration': {
        'weightingMethodology': 'EQUAL_PER_MATCH',
        'distinctMatches': 6,
        'eligibleSnapshots': 64,
        'brierScore': 0.1942,
        'logLoss': 0.5618,
        'expectedCalibrationError': 0.0412,
        'accuracyAt50Percent': 0.75,
        'snapshotWeightedBrierScore': 0.2410,
        'snapshotWeightedLogLoss': 0.6821,
        'calibrationBins': [
          {
            'rangeLabel': '0.00–0.10',
            'lowerBound': 0.0,
            'upperBound': 0.1,
            'count': 12,
            'meanPredictedProbability': 0.062,
            'actualWinRate': 0.083,
          },
          {
            'rangeLabel': '0.70–0.80',
            'lowerBound': 0.7,
            'upperBound': 0.8,
            'count': 52,
            'meanPredictedProbability': 0.748,
            'actualWinRate': 0.731,
          },
        ],
        'byModelSource': [],
        'byFormat': [
          {
            'key': scopeLabel == 'ALL' ? 'T20' : scopeLabel,
            'matchesCount': 6,
            'predictionsCount': 64,
            'brierScore': 0.1942,
            'logLoss': 0.5618,
          },
        ],
      },
      'offlineEvaluations': [
        {
          'model_name': 'xgb-v1',
          'version': '1.0',
          'format': 'T20',
          'split_name': 'test',
          'brier_score': 0.2011,
          'baseline_brier': 0.24,
          'beats_baseline': true,
        },
      ],
      'heuristicBacktest': includeHeuristic
          ? {
              'totalMatchesEvaluated': 12,
              'totalSnapshotsEvaluated': 240,
              'brierScore': 0.2250,
              'logLoss': 0.6410,
              'accuracyAt50Percent': 0.68,
              'expectedCalibrationError': 0.055,
              'calibrationBins': [],
              'datasetSource': 'CANONICAL_PUBLIC_ARCHIVE',
              'honestyDisclaimer': 'Deterministic heuristic baseline only.',
            }
          : null,
    };
  }

  testWidgets(
      'ModelCalibrationScreen renders INSUFFICIENT_DATA cleanly with mlEnabled=false and no fabricated metrics',
      (tester) async {
    final client = MockClient((req) async {
      expect(req.url.path, '/api/intelligence/calibration');
      return jsonOk({
        'status': 'INSUFFICIENT_DATA',
        'statusMessage':
            'Fewer than 5 distinct matches or 25 eligible snapshots available.',
        'mlEnabled': false,
        'promotedModelCount': 0,
        'promotedModelVersion': null,
        'predictionTimingVerified': false,
        'predictionTimingStatus': 'NOT_VERIFIABLE',
        'predictionTimingNote':
            'No authoritative match result-finalization timestamp in V1–V9.',
        'persistedPredictionCoverage': {
          'totalDecidedCanonicalMatches': 20,
          'matchesWithPredictions': 2,
          'totalPredictionSnapshots': 10,
          'coveragePercentage': 10.0,
        },
        'exclusionBreakdown': {
          'totalExamined': 12,
          'eligibleSnapshots': 10,
          'distinctMatches': 2,
          'excludedSnapshots': 2,
          'missingProbability': 1,
          'invalidProbability': 0,
          'unsupportedOutcome': 1,
          'missingActualResult': 0,
        },
        'persistedCalibration': null,
        'offlineEvaluations': [],
        'heuristicBacktest': null,
      });
    });

    await tester.pumpWidget(wrap(buildState(client), const ModelCalibrationScreen()));
    await tester.pumpAndSettle();

    expect(find.text('INSUFFICIENT_DATA'), findsOneWidget);
    expect(find.text('ML Disabled (crickbro.ml.enabled=false)'), findsOneWidget);
    expect(find.text('Insufficient persisted calibration sample'), findsOneWidget);
    expect(find.text('Coverage: 2 / 20 decided canonical matches (10.0%)'), findsOneWidget);
    expect(find.text('Deterministic Heuristic Backtest (Non-ML Baseline)'), findsNothing);
    expect(find.textContaining('Match-Balanced Brier'), findsNothing);
  });

  testWidgets(
      'ModelCalibrationScreen renders NOT_VERIFIABLE, EQUAL_PER_MATCH vs snapshot metrics, bins, exclusions, and separate heuristic backtest toggle',
      (tester) async {
    final capturedQueries = <Map<String, String>>[];
    final client = MockClient((req) async {
      capturedQueries.add(req.url.queryParameters);
      final includeHeuristic = req.url.queryParameters['includeHeuristicBacktest'] == 'true';
      final fmt = req.url.queryParameters['format'] ?? 'ALL';
      return jsonOk(notVerifiableReport(includeHeuristic: includeHeuristic, scopeLabel: fmt));
    });

    await tester.pumpWidget(wrap(buildState(client), const ModelCalibrationScreen()));
    await tester.pumpAndSettle();

    expect(find.text('NOT_VERIFIABLE'), findsOneWidget);
    expect(find.text('Timing: NOT_VERIFIABLE'), findsOneWidget);
    expect(find.text('EQUAL_PER_MATCH'), findsOneWidget);
    expect(find.textContaining('Missing prob: 2'), findsOneWidget);
    expect(find.textContaining('Unsupported outcome: 2'), findsOneWidget);
    expect(find.text('0.1942'), findsWidgets);
    expect(find.text('0.2410'), findsWidgets);
    expect(find.text('0.00–0.10 (n=12)'), findsOneWidget);
    expect(find.text('0.70–0.80 (n=52)'), findsOneWidget);
    expect(find.text('Deterministic Heuristic Backtest (Non-ML Baseline)'), findsNothing);

    await tester.tap(find.text('Include Deterministic Heuristic Backtest'));
    await tester.pumpAndSettle();

    expect(capturedQueries.last['includeHeuristicBacktest'], 'true');
    expect(find.text('Deterministic Heuristic Backtest (Non-ML Baseline)'), findsOneWidget);
    expect(find.text('0.2250'), findsOneWidget);
    expect(find.text('0.6410'), findsOneWidget);

    await tester.tap(find.text('T20').first);
    await tester.pumpAndSettle();
    expect(capturedQueries.last['format'], 'T20');
  });

  testWidgets(
      'ModelCalibrationScreen handles 429 error retry and guards against stale out-of-order responses',
      (tester) async {
    int mode = 0; // 0 = 429, 1 = stale delayed ALL vs fresh T20
    final staleCompleter = Completer<http.Response>();
    final client = MockClient((req) async {
      if (mode == 0) {
        return jsonOk({'message': 'Rate limit exceeded'}, 429);
      }
      final fmt = req.url.queryParameters['format'];
      if (fmt == 'T20') {
        return jsonOk(notVerifiableReport(scopeLabel: 'T20'));
      }
      return staleCompleter.future;
    });

    final router = createCrickBroRouter(initialLocation: '/intelligence/calibration');
    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: buildState(client),
        child: MaterialApp.router(theme: CrickTheme.buildLightTheme(), routerConfig: router),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Calibration unavailable'), findsOneWidget);
    expect(find.textContaining('429'), findsOneWidget);

    mode = 1;
    await tester.tap(find.text('Retry'));
    await tester.pump();
    await tester.tap(find.text('T20'));
    await tester.pumpAndSettle();

    expect(find.text('NOT_VERIFIABLE'), findsOneWidget);

    staleCompleter.complete(jsonOk({'message': 'Stale error'}, 500));
    await tester.pumpAndSettle();
    expect(find.text('NOT_VERIFIABLE'), findsOneWidget);
    expect(find.textContaining('Stale error'), findsNothing);
  });

  testWidgets(
      'ModelCalibrationScreen loads multi-slot registry & PSI drift investigation status on demand without auto-demote',
      (tester) async {
    final client = MockClient((req) async {
      if (req.url.path == '/api/intelligence/calibration') {
        return jsonOk(notVerifiableReport());
      }
      if (req.url.path == '/api/intelligence/ml/drift') {
        return jsonOk({
          'status': 'INVESTIGATION_REQUIRED',
          'slotKey': 'win_probability:T20:WIN_PROBABILITY:MATCH',
          'modelVersion': 'wp-v2',
          'mlEnabled': true,
          'integrityStatus': 'OK',
          'registryGeneration': 5,
          'investigationRequired': true,
          'autoDemote': false,
          'sampleCount': 140,
          'minSampleCount': 100,
          'maxPsi': 0.275,
          'predictionTimingStatus': 'NOT_VERIFIABLE',
          'predictionTimingNote': 'No completed_at in V1-V10',
          'slots': [
            {
              'slotKey': 'win_probability:T20:WIN_PROBABILITY:MATCH',
              'version': 'wp-v2',
              'promoted': true,
              'gatesPassed': true,
              'integrityStatus': 'OK',
            }
          ],
          'reason': 'Max PSI 0.275 exceeds 0.20 investigation threshold.',
          'honestyNote': 'No automatic demotion.'
        });
      }
      return jsonOk({}, 404);
    });

    await tester.pumpWidget(wrap(buildState(client), const ModelCalibrationScreen()));
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('load_drift_status_button')), findsOneWidget);
    await tester.tap(find.byKey(const Key('load_drift_status_button')));
    await tester.pumpAndSettle();

    expect(find.text('Drift: INVESTIGATION_REQUIRED'), findsOneWidget);
    expect(find.text('Max PSI: 0.275'), findsOneWidget);
    expect(find.text('Investigation Required (No Auto-Demote)'), findsOneWidget);
    expect(find.text('win_probability:T20:WIN_PROBABILITY:MATCH'), findsOneWidget);
    expect(find.text('wp-v2 · OK'), findsOneWidget);
  });
}
