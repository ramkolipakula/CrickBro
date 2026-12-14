import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class PhaseAndPartnershipExplorerScreen extends StatefulWidget {
  final void Function(String matchId, bool isLocal)? onOpenMatch;

  const PhaseAndPartnershipExplorerScreen({super.key, this.onOpenMatch});

  @override
  State<PhaseAndPartnershipExplorerScreen> createState() =>
      _PhaseAndPartnershipExplorerScreenState();
}

class _PhaseAndPartnershipExplorerScreenState
    extends State<PhaseAndPartnershipExplorerScreen> {
  final TextEditingController _teamController = TextEditingController();
  final TextEditingController _seasonController = TextEditingController();
  String _selectedFormat = 'ALL';
  int _tabIndex = 0;

  PhaseAnalyticsReportModel? _phaseReport;
  ArchivePartnershipsReportModel? _partnershipReport;
  bool _loading = true;
  String? _error;
  int _loadSeq = 0;
  int _partnershipPage = 0;

  @override
  void initState() {
    super.initState();
    _load(resetPage: true);
  }

  @override
  void dispose() {
    _teamController.dispose();
    _seasonController.dispose();
    super.dispose();
  }

  Future<void> _load({bool resetPage = false}) async {
    final seq = ++_loadSeq;
    final page = resetPage ? 0 : _partnershipPage;
    setState(() {
      _loading = true;
      _error = null;
      if (resetPage) _partnershipPage = 0;
    });

    final api = context.read<AppState>().api;
    final fmt = _selectedFormat == 'ALL' ? null : _selectedFormat;
    final team = _teamController.text.trim().isEmpty ? null : _teamController.text.trim();
    final season = _seasonController.text.trim().isEmpty ? null : _seasonController.text.trim();

    try {
      final results = await Future.wait([
        api.fetchPhaseAnalytics(format: fmt, team: team, season: season),
        api.fetchArchivePartnerships(format: fmt, team: team, season: season, page: page, size: 15),
      ]);
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _phaseReport = results[0] as PhaseAnalyticsReportModel;
        _partnershipReport = results[1] as ArchivePartnershipsReportModel;
        _partnershipPage = page;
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
        _error = 'Unable to load phase & partnership analytics: $e';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Phases & Partnerships'),
        actions: [
          IconButton(
            tooltip: 'Refresh analytics',
            icon: const Icon(LucideIcons.refreshCw, size: 18),
            onPressed: () => _load(resetPage: true),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.md),
        children: [
          _buildFilters(),
          const SizedBox(height: CrickSpacing.md),
          SegmentedButton<int>(
            segments: const [
              ButtonSegment(value: 0, label: Text('Phase Splits')),
              ButtonSegment(value: 1, label: Text('Partnerships')),
            ],
            selected: {_tabIndex},
            onSelectionChanged: (s) => setState(() => _tabIndex = s.first),
          ),
          const SizedBox(height: CrickSpacing.md),
          _buildBody(),
        ],
      ),
    );
  }

  Widget _buildFilters() {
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
                  _load(resetPage: true);
                },
              );
            }).toList(),
          ),
          const SizedBox(height: CrickSpacing.sm),
          Row(
            children: [
              Expanded(
                child: TextField(
                  controller: _teamController,
                  decoration: const InputDecoration(
                    labelText: 'Team (optional)',
                    isDense: true,
                    border: OutlineInputBorder(),
                  ),
                ),
              ),
              const SizedBox(width: CrickSpacing.sm),
              Expanded(
                child: TextField(
                  controller: _seasonController,
                  decoration: const InputDecoration(
                    labelText: 'Season (optional)',
                    isDense: true,
                    border: OutlineInputBorder(),
                  ),
                ),
              ),
              const SizedBox(width: CrickSpacing.sm),
              ElevatedButton(
                onPressed: () => _load(resetPage: true),
                child: const Text('Apply'),
              ),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildBody() {
    if (_loading) {
      return const LoadingSkeletonCard(height: 140);
    }
    if (_error != null) {
      return EmptyStateCard(
        title: 'Analytics unavailable',
        message: _error!,
        actionLabel: 'Retry',
        onAction: () => _load(resetPage: true),
      );
    }
    return _tabIndex == 0 ? _buildPhasesView() : _buildPartnershipsView();
  }

  Widget _buildPhasesView() {
    final r = _phaseReport;
    if (r == null || r.status == 'INSUFFICIENT_DATA' || r.phases.isEmpty) {
      return EmptyStateCard(
        title: 'Insufficient phase data',
        message: r?.statusMessage ?? 'No canonical deliveries matched the selected filters.',
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        CrickCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('${r.scopeLabel} · ${r.matchesEvaluated} match(es)', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 4),
              Text(r.statusMessage, style: Theme.of(context).textTheme.bodySmall),
              if (r.testPhaseBasis == 'CONFIGURABLE_ANALYTICAL_BUCKETS') ...[
                const SizedBox(height: 6),
                Text(
                  'Test phases use configurable analytical over buckets (not official new-ball or session boundaries).',
                  style: Theme.of(context).textTheme.bodySmall?.copyWith(fontWeight: FontWeight.w600),
                ),
              ],
              if (!r.sessionAnalyticsAvailable && r.sessionAnalyticsNote.isNotEmpty) ...[
                const SizedBox(height: 4),
                Text(r.sessionAnalyticsNote, style: Theme.of(context).textTheme.bodySmall),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        ...r.phases.map((p) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Expanded(
                          child: Text(
                            '${p.phaseLabel} (${p.overRangeLabel})',
                            style: Theme.of(context).textTheme.titleSmall,
                            overflow: TextOverflow.ellipsis,
                          ),
                        ),
                        const SizedBox(width: 8),
                        Text('${p.runs}/${p.wickets} (${p.oversFormatted} ov)', style: CrickTextStyles.tabularStyle(const TextStyle(fontWeight: FontWeight.w700))),
                      ],
                    ),
                    const SizedBox(height: 6),
                    Text(
                      'RR ${p.runRate.toStringAsFixed(2)} · Boundary ${p.boundaryPercentage.toStringAsFixed(1)}% · Dot ${p.dotBallPercentage.toStringAsFixed(1)}% · Extras ${p.extras} (${p.wides}wd, ${p.noBalls}nb)',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            )),
      ],
    );
  }

  Widget _buildPartnershipsView() {
    final r = _partnershipReport;
    if (r == null || r.status == 'INSUFFICIENT_DATA' || r.totalPartnerships == 0) {
      return EmptyStateCard(
        title: 'Insufficient partnership data',
        message: r?.statusMessage ?? 'No canonical partnerships matched the selected filters.',
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        CrickCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Partnership Summary (${r.totalPartnerships} stands)', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 6),
              Text(
                'Avg Runs: ${r.averagePartnershipRuns?.toStringAsFixed(1) ?? '—'} · Avg Legal Balls: ${r.averagePartnershipBalls?.toStringAsFixed(1) ?? '—'}',
                style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!),
              ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        if (r.wicketWiseBreakdown.isNotEmpty) ...[
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Wicket-wise Averages', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.sm),
                ...r.wicketWiseBreakdown.map((w) => Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text('Wicket ${w.wicketNumber} (${w.standsCount} stands)'),
                          Text('Avg ${w.averageRuns.toStringAsFixed(1)} · Best ${w.highestRuns}', style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!)),
                        ],
                      ),
                    )),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (r.highestPartnerships.isNotEmpty) ...[
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Highest Partnerships', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.sm),
                ...r.highestPartnerships.map((p) => ListTile(
                      dense: true,
                      contentPadding: EdgeInsets.zero,
                      title: Text('${p.batterA ?? 'Unknown batter'} & ${p.batterB ?? 'Unknown batter'}${p.unbroken ? '*' : ''}'),
                      subtitle: Text('Wicket ${p.wicketNumber} · ${p.fixture} (${p.format} Inn ${p.inningsNumber})'),
                      trailing: Text('${p.runs} (${p.legalBalls}b)', style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!)),
                      onTap: widget.onOpenMatch != null ? () => widget.onOpenMatch!(p.matchId, true) : null,
                    )),
                if (_partnershipPage + 1 < r.totalPages)
                  Align(
                    alignment: Alignment.centerRight,
                    child: OutlinedButton(
                      onPressed: () {
                        setState(() => _partnershipPage++);
                        _load(resetPage: false);
                      },
                      child: const Text('Next page'),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ],
    );
  }
}
