import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ModelCalibrationScreen extends StatefulWidget {
  const ModelCalibrationScreen({super.key});

  @override
  State<ModelCalibrationScreen> createState() => _ModelCalibrationScreenState();
}

class _ModelCalibrationScreenState extends State<ModelCalibrationScreen> {
  String _selectedFormat = 'ALL';
  bool _includeHeuristicBacktest = false;

  ModelCalibrationReportModel? _report;
  ModelDriftStatusModel? _driftStatus;
  bool _driftLoading = false;
  String? _driftError;
  bool _loading = true;
  String? _error;
  int _loadSeq = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final seq = ++_loadSeq;
    setState(() {
      _loading = true;
      _error = null;
    });

    try {
      final res = await context.read<AppState>().api.fetchModelCalibration(
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
            includeHeuristicBacktest: _includeHeuristicBacktest,
          );
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _report = res;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = '${e.message}${e.statusCode != null ? ' (${e.statusCode})' : ''}';
      });
    } catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = 'Unable to load model calibration: $e';
      });
    }
  }

  Future<void> _loadDriftStatus() async {
    setState(() {
      _driftLoading = true;
      _driftError = null;
    });
    try {
      final res = await context.read<AppState>().api.fetchModelDriftStatus(
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
          );
      if (!mounted) return;
      setState(() {
        _driftStatus = res;
        _driftLoading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _driftLoading = false;
        _driftError = '${e.message}${e.statusCode != null ? ' (${e.statusCode})' : ''}';
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _driftLoading = false;
        _driftError = 'Unable to load drift telemetry: $e';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Model Calibration & Reliability'),
        actions: [
          IconButton(
            tooltip: 'Refresh calibration',
            icon: const Icon(LucideIcons.refreshCw, size: 18),
            onPressed: _load,
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.md),
        children: [
          _buildControls(),
          const SizedBox(height: CrickSpacing.md),
          _buildBody(),
        ],
      ),
    );
  }

  Widget _buildControls() {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: ['ALL', 'T20', 'ODI', 'TEST'].map((fmt) {
              return ChoiceChip(
                label: Text(fmt == 'ALL' ? 'All formats' : fmt),
                selected: _selectedFormat == fmt,
                onSelected: (_) {
                  if (_selectedFormat == fmt) return;
                  setState(() => _selectedFormat = fmt);
                  _load();
                },
              );
            }).toList(),
          ),
          const SizedBox(height: CrickSpacing.sm),
          SwitchListTile(
            contentPadding: EdgeInsets.zero,
            dense: true,
            title: const Text('Include Deterministic Heuristic Backtest'),
            subtitle: const Text('Evaluated separately from persisted ML predictions'),
            value: _includeHeuristicBacktest,
            onChanged: (v) {
              setState(() => _includeHeuristicBacktest = v);
              _load();
            },
          ),
        ],
      ),
    );
  }

  Widget _buildBody() {
    if (_loading) {
      return const LoadingSkeletonCard(height: 160);
    }
    if (_error != null) {
      return EmptyStateCard(
        title: 'Calibration unavailable',
        message: _error!,
        actionLabel: 'Retry',
        onAction: _load,
      );
    }
    final r = _report;
    if (r == null) return const SizedBox.shrink();

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _buildAvailabilityAndTimingCard(r),
        const SizedBox(height: CrickSpacing.md),
        _buildDriftAndRegistryCard(),
        const SizedBox(height: CrickSpacing.md),
        _buildCoverageAndExclusionsCard(r),
        const SizedBox(height: CrickSpacing.md),
        _buildPersistedCalibrationSection(r),
        if (r.heuristicBacktest != null) ...[
          const SizedBox(height: CrickSpacing.md),
          _buildHeuristicBacktestCard(r.heuristicBacktest!),
        ],
        if (r.offlineEvaluations.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          _buildOfflineEvaluationsCard(r.offlineEvaluations),
        ],
      ],
    );
  }

  Widget _buildAvailabilityAndTimingCard(ModelCalibrationReportModel r) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  'Persisted ML Calibration',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
              Chip(
                label: Text(r.status),
                backgroundColor: CrickColors.warningBg,
              ),
            ],
          ),
          const SizedBox(height: 6),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              Chip(label: Text(r.mlEnabled ? 'ML Enabled' : 'ML Disabled (crickbro.ml.enabled=false)')),
              Chip(label: Text('Promoted Models: ${r.promotedModelCount}${r.promotedModelVersion != null ? ' (${r.promotedModelVersion})' : ''}')),
              Chip(label: Text('Timing: ${r.predictionTimingStatus}')),
            ],
          ),
          const SizedBox(height: CrickSpacing.sm),
          Text(r.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
          if (!r.predictionTimingVerified && r.predictionTimingNote.isNotEmpty) ...[
            const SizedBox(height: 6),
            Container(
              padding: const EdgeInsets.all(CrickSpacing.sm),
              decoration: BoxDecoration(
                color: CrickColors.warningBg,
                borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
              ),
              child: Text(
                r.predictionTimingNote,
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildDriftAndRegistryCard() {
    final drift = _driftStatus;
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  'PSI Drift & Multi-Slot Registry',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
              TextButton.icon(
                key: const Key('load_drift_status_button'),
                onPressed: _driftLoading ? null : _loadDriftStatus,
                icon: const Icon(LucideIcons.activity, size: 15),
                label: Text(_driftLoading ? 'Checking...' : 'Check Drift'),
              ),
            ],
          ),
          if (_driftError != null) ...[
            const SizedBox(height: 6),
            Text(
              _driftError!,
              style: Theme.of(context)
                  .textTheme
                  .bodySmall
                  ?.copyWith(color: CrickColors.crimson),
            ),
          ] else if (drift == null) ...[
            const SizedBox(height: 4),
            Text(
              'Inspect active multi-slot model versions, integrity status, and N >= 100 PSI drift indicators on demand.',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ] else ...[
            const SizedBox(height: 6),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: [
                Chip(label: Text('Drift: ${drift.status}')),
                Chip(label: Text('Integrity: ${drift.integrityStatus}')),
                Chip(label: Text('Gen: ${drift.registryGeneration}')),
                if (drift.maxPsi != null)
                  Chip(label: Text('Max PSI: ${drift.maxPsi!.toStringAsFixed(3)}')),
                if (drift.investigationRequired)
                  const Chip(
                    label: Text('Investigation Required (No Auto-Demote)'),
                    backgroundColor: CrickColors.warningBg,
                  ),
              ],
            ),
            if (drift.reason != null && drift.reason!.isNotEmpty) ...[
              const SizedBox(height: 6),
              Text(drift.reason!, style: Theme.of(context).textTheme.bodySmall),
            ],
            if (drift.slots.isNotEmpty) ...[
              const SizedBox(height: 8),
              ...drift.slots.map(
                (s) => Padding(
                  padding: const EdgeInsets.symmetric(vertical: 2),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Expanded(
                        child: Text(
                          s.slotKey,
                          style: Theme.of(context).textTheme.bodySmall,
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                      Text(
                        '${s.version ?? 'none'} · ${s.integrityStatus}',
                        style: CrickTextStyles.tabularStyle(
                          Theme.of(context).textTheme.bodySmall!,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          ],
        ],
      ),
    );
  }

  Widget _buildCoverageAndExclusionsCard(ModelCalibrationReportModel r) {
    final cov = r.persistedPredictionCoverage;
    final ex = r.exclusionBreakdown;
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Sample Coverage & Exclusions', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          Text(
            'Coverage: ${cov.matchesWithPredictions} / ${cov.totalDecidedCanonicalMatches} decided canonical matches (${cov.coveragePercentage.toStringAsFixed(1)}%)',
            style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!),
          ),
          const SizedBox(height: 4),
          Text(
            'Examined: ${ex.totalExamined} · Eligible: ${ex.eligibleSnapshots} (${ex.distinctMatches} distinct matches) · Excluded: ${ex.excludedSnapshots}',
            style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodySmall!),
          ),
          const SizedBox(height: 4),
          Text(
            'Exclusion reasons — Missing prob: ${ex.missingProbability} · Invalid prob: ${ex.invalidProbability} · Unsupported outcome: ${ex.unsupportedOutcome} · Missing actual result: ${ex.missingActualResult}',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }

  Widget _buildPersistedCalibrationSection(ModelCalibrationReportModel r) {
    final cal = r.persistedCalibration;
    if (cal == null) {
      return EmptyStateCard(
        title: 'Insufficient persisted calibration sample',
        message: r.statusMessage,
      );
    }

    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  'Match-Balanced Persisted Diagnostics',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
              Chip(label: Text(cal.weightingMethodology)),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            'Each distinct match (${cal.distinctMatches}) contributes equal weight (1/M) across ${cal.eligibleSnapshots} eligible snapshots. Pre-result timing is NOT_VERIFIABLE.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: CrickSpacing.sm),
          Wrap(
            spacing: 16,
            runSpacing: 12,
            children: [
              _metricTile('Brier (Match-Bal)', cal.brierScore.toStringAsFixed(4)),
              _metricTile('Log Loss (Match-Bal)', cal.logLoss.toStringAsFixed(4)),
              _metricTile('ECE', cal.expectedCalibrationError.toStringAsFixed(4)),
              _metricTile('Acc @ 50%', '${(cal.accuracyAt50Percent * 100).toStringAsFixed(1)}%'),
              _metricTile('Brier (Snapshot)', cal.snapshotWeightedBrierScore.toStringAsFixed(4)),
              _metricTile('Log Loss (Snapshot)', cal.snapshotWeightedLogLoss.toStringAsFixed(4)),
            ],
          ),
          if (cal.calibrationBins.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.md),
            Text('Calibration Bins (Predicted vs Observed)', style: Theme.of(context).textTheme.labelLarge),
            const SizedBox(height: 4),
            ...cal.calibrationBins.map((b) => Padding(
                  padding: const EdgeInsets.symmetric(vertical: 2),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text('${b.rangeLabel} (n=${b.count})'),
                      Text(
                        'Pred ${b.meanPredictedProbability.toStringAsFixed(3)} · Obs ${b.actualWinRate.toStringAsFixed(3)}',
                        style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodySmall!),
                      ),
                    ],
                  ),
                )),
          ],
        ],
      ),
    );
  }

  Widget _buildHeuristicBacktestCard(HeuristicBacktestSummaryModel h) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            'Deterministic Heuristic Backtest (Non-ML Baseline)',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 4),
          Text(
            'Strictly separate from persisted ML calibration. ${h.totalMatchesEvaluated} matches · ${h.totalSnapshotsEvaluated} snapshots.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: CrickSpacing.sm),
          Wrap(
            spacing: 16,
            runSpacing: 12,
            children: [
              _metricTile('Heuristic Brier', h.brierScore.toStringAsFixed(4)),
              _metricTile('Heuristic Log Loss', h.logLoss.toStringAsFixed(4)),
              _metricTile('Heuristic ECE', h.expectedCalibrationError.toStringAsFixed(4)),
              _metricTile('Heuristic Acc @ 50%', '${(h.accuracyAt50Percent * 100).toStringAsFixed(1)}%'),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildOfflineEvaluationsCard(List<Map<String, dynamic>> evals) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Offline Model Evaluations (ml_evaluations)', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...evals.map((e) => ListTile(
                dense: true,
                contentPadding: EdgeInsets.zero,
                title: Text('${e['model_name'] ?? 'model'} ${e['version'] ?? ''} · ${e['format'] ?? ''} (${e['split_name'] ?? 'test'})'),
                subtitle: Text('Brier: ${e['brier_score'] ?? '—'} · Baseline: ${e['baseline_brier'] ?? '—'} · Beats baseline: ${e['beats_baseline'] ?? false}'),
              )),
        ],
      ),
    );
  }

  Widget _metricTile(String label, String value) {
    return SizedBox(
      width: 135,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(label, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 2),
          Text(value, style: CrickTextStyles.tabularStyle(const TextStyle(fontWeight: FontWeight.w700, fontSize: 15))),
        ],
      ),
    );
  }
}
