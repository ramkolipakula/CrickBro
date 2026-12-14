import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/wagon_wheel_painter.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class InsightsTab extends StatefulWidget {
  final MatchCentreModel centre;
  final BallInsightReportModel insight;
  final List<BallEntryModel> deliveries;

  const InsightsTab({
    super.key,
    required this.centre,
    required this.insight,
    required this.deliveries,
  });

  @override
  State<InsightsTab> createState() => _InsightsTabState();
}

class _InsightsTabState extends State<InsightsTab> {
  String _selectedBatter = '';
  String _selectedBowler = '';
  PlayerMatchupReportModel? _matchup;
  HistoricalScenarioSearchResponseModel? _similar;
  TacticalPrecedentsResponseModel? _precedents;
  PhaseAnalyticsReportModel? _matchPhases;
  MatchPartnershipsReportModel? _matchPartnerships;
  bool _loadingAnalytics = false;
  String? _analyticsError;
  int _loadSeq = 0;

  @override
  void initState() {
    super.initState();
    _selectedBatter = widget.centre.currentBatters.isNotEmpty
        ? widget.centre.currentBatters.first.name
        : '';
    _selectedBowler = widget.centre.currentBowler?.name ??
        (widget.centre.bowlingQuota.isNotEmpty
            ? widget.centre.bowlingQuota.first.name
            : '');
    _loadAnalyticalPanels();
  }

  Future<void> _loadAnalyticalPanels() async {
    final seq = ++_loadSeq;
    setState(() {
      _loadingAnalytics = true;
      _analyticsError = null;
    });
    final api = context.read<AppState>().api;
    final isSample = widget.centre.summary.matchId.startsWith('sample-');
    PlayerMatchupReportModel? h2h;
    HistoricalScenarioSearchResponseModel? sim;
    TacticalPrecedentsResponseModel? precedents;
    PhaseAnalyticsReportModel? matchPhases;
    MatchPartnershipsReportModel? matchPartnerships;

    if (!isSample) {
      try {
        if (_selectedBatter.isNotEmpty && _selectedBowler.isNotEmpty) {
          h2h = await api.fetchMatchup(
            batter: _selectedBatter,
            bowler: _selectedBowler,
          );
        }
        sim = await api.fetchSimilarMatches(
          matchId: widget.centre.summary.matchId,
          isLocal: widget.centre.summary.isLocal,
        );
        precedents = await api.fetchTacticalPrecedents(
          matchId: widget.centre.summary.matchId,
          isLocal: widget.centre.summary.isLocal,
        );
        try {
          matchPhases = await api.fetchMatchPhases(
            matchId: widget.centre.summary.matchId,
            isLocal: widget.centre.summary.isLocal,
          );
        } catch (_) {}
        try {
          matchPartnerships = await api.fetchMatchPartnerships(
            matchId: widget.centre.summary.matchId,
            isLocal: widget.centre.summary.isLocal,
          );
        } catch (_) {}
      } catch (e) {
        if (mounted && seq == _loadSeq) {
          setState(() {
            _analyticsError = 'Unable to load match analytics: $e';
            _loadingAnalytics = false;
          });
        }
        return;
      }
    } else {
      h2h = PlayerMatchupReportModel(
        resolvedBatterName: _selectedBatter.isEmpty ? 'Sample Batter' : _selectedBatter,
        resolvedBowlerName: _selectedBowler.isEmpty ? 'Sample Bowler' : _selectedBowler,
        hasHistoricalData: false,
        zeroDismissalsInObservedData: false,
        statusMessage: 'Sample demonstration matchup — import Cricsheet archives on backend for verified historical H2H.',
        runs: 18,
        ballsFaced: 14,
        legalBalls: 14,
        dotBalls: 4,
        strikeRate: 128.57,
        dotBallPercentage: 28.57,
        fours: 2,
        sixes: 0,
        dismissals: 1,
        matchesCount: 3,
        filterDescription: 'Sample demonstration',
      );
      sim = const HistoricalScenarioSearchResponseModel(
        archivedMatchesCount: 0,
        evaluatedSnapshotsCount: 0,
        message: 'Sample demonstration chase situations.',
        matches: [],
      );
      precedents = const TacticalPrecedentsResponseModel(
        evaluatedEventsCount: 0,
        aggregateObservation: 'Sample demonstration mode — connect backend archive for historical tactical precedents.',
        decisionPatterns: [],
        precedents: [],
        attribution: 'SAMPLE_DEMO',
      );
    }

    if (!mounted || seq != _loadSeq) return;
    setState(() {
      _matchup = h2h;
      _similar = sim;
      _precedents = precedents;
      _matchPhases = matchPhases;
      _matchPartnerships = matchPartnerships;
      _loadingAnalytics = false;
    });
  }

  @override
  Widget build(BuildContext context) {
    final batters = widget.centre.innings.isNotEmpty
        ? widget.centre.innings.last.batting.map((b) => b.name).toList()
        : (_selectedBatter.isNotEmpty ? <String>[_selectedBatter] : <String>[]);
    final bowlers = widget.centre.bowlingQuota.isNotEmpty
        ? widget.centre.bowlingQuota.map((b) => b.name).toList()
        : (_selectedBowler.isNotEmpty ? <String>[_selectedBowler] : <String>[]);

    if (_selectedBatter.isNotEmpty && !batters.contains(_selectedBatter)) batters.insert(0, _selectedBatter);
    if (_selectedBowler.isNotEmpty && !bowlers.contains(_selectedBowler)) bowlers.insert(0, _selectedBowler);

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (_analyticsError != null) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(_analyticsError!, style: const TextStyle(color: CrickColors.crimson)),
                const SizedBox(height: CrickSpacing.sm),
                TextButton(onPressed: _loadAnalyticalPanels, child: const Text('Retry')),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SizedBox(
                width: double.infinity,
                child: Wrap(
                  alignment: WrapAlignment.spaceBetween,
                  crossAxisAlignment: WrapCrossAlignment.center,
                  spacing: CrickSpacing.sm,
                  runSpacing: 4,
                  children: [
                    Text('Batter vs Bowler', style: Theme.of(context).textTheme.titleMedium),
                    if (_matchup != null) StatusPill(label: _matchup!.filterDescription),
                  ],
                ),
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _selectedBatter,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Batter'),
                      items: batters
                          .map((b) => DropdownMenuItem(value: b, child: Text(b, overflow: TextOverflow.ellipsis)))
                          .toList(),
                      onChanged: (v) {
                        if (v != null) {
                          _selectedBatter = v;
                          _loadAnalyticalPanels();
                        }
                      },
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _selectedBowler,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Bowler'),
                      items: bowlers
                          .map((b) => DropdownMenuItem(value: b, child: Text(b, overflow: TextOverflow.ellipsis)))
                          .toList(),
                      onChanged: (v) {
                        if (v != null) {
                          _selectedBowler = v;
                          _loadAnalyticalPanels();
                        }
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              if (_loadingAnalytics)
                const LinearProgressIndicator(minHeight: 2, color: CrickColors.crimson)
              else if (_matchup != null) ...[
                Text(
                  '${_matchup!.resolvedBatterName} vs ${_matchup!.resolvedBowlerName}',
                  style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
                ),
                const SizedBox(height: 6),
                Text(
                  _matchup!.statusMessage,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    _MiniMetric('Runs', '${_matchup!.runs}'),
                    _MiniMetric('Balls', '${_matchup!.ballsFaced}'),
                    _MiniMetric('Outs', '${_matchup!.dismissals}'),
                    _MiniMetric('SR', _matchup!.strikeRate.toStringAsFixed(1)),
                    _MiniMetric('Bdry%', '${_matchup!.boundaryPercentage.toStringAsFixed(0)}%'),
                  ],
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Most probable moves', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 6),
              Text(
                widget.insight.modelDisclaimer,
                style: Theme.of(context).textTheme.bodySmall,
              ),
              const SizedBox(height: CrickSpacing.md),
              if (widget.insight.mostProbableMoves.isEmpty)
                const Text('Tactical move probabilities unavailable for current state.')
              else
                ...widget.insight.mostProbableMoves.map(
                  (m) => Padding(
                    padding: const EdgeInsets.only(bottom: 12),
                    child: Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: CrickColors.canvas,
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(color: CrickColors.border),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            children: [
                              StatusPill(
                                label: m.side,
                                crimsonSoft: m.side == 'BATTING',
                              ),
                              const Spacer(),
                              Text(
                                '~${m.probabilityPercent}%',
                                style: CrickTextStyles.tabularStyle(
                                  const TextStyle(
                                    fontWeight: FontWeight.w600,
                                    color: CrickColors.crimson,
                                  ),
                                ),
                              ),
                            ],
                          ),
                          const SizedBox(height: 8),
                          Text(m.title, style: const TextStyle(fontWeight: FontWeight.w600)),
                          const SizedBox(height: 4),
                          Text(m.reasoning, style: Theme.of(context).textTheme.bodySmall),
                        ],
                      ),
                    ),
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Historical situation analysis', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 6),
              if (_similar != null) ...[
                Text(_similar!.message, style: Theme.of(context).textTheme.bodySmall),
                const SizedBox(height: CrickSpacing.md),
                ..._similar!.matches.map(
                  (s) => Padding(
                    padding: const EdgeInsets.only(bottom: 10),
                    child: Container(
                      padding: const EdgeInsets.all(12),
                      decoration: BoxDecoration(
                        color: CrickColors.canvas,
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(color: CrickColors.border),
                      ),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Row(
                            mainAxisAlignment: MainAxisAlignment.spaceBetween,
                            children: [
                              Expanded(
                                child: Text(
                                  s.teams,
                                  style: const TextStyle(fontWeight: FontWeight.w600),
                                ),
                              ),
                              const SizedBox(width: CrickSpacing.sm),
                              StatusPill(
                                label: '${s.similarityScore.round()}% match',
                                crimsonSoft: true,
                              ),
                            ],
                          ),
                          const SizedBox(height: 4),
                          Text(s.similarSituation, style: Theme.of(context).textTheme.bodySmall),
                          const SizedBox(height: 4),
                          Text(
                            '${s.finalResult} · ${s.dataSource == 'SAMPLE_DEMO' ? 'Prototype sample' : 'Cricsheet'}',
                            style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w500),
                          ),
                        ],
                      ),
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: WagonWheelAndShotMap(deliveries: widget.deliveries),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Expanded(
                    child: Text('Tactical precedents', style: Theme.of(context).textTheme.titleMedium),
                  ),
                  if (_precedents != null) ...[
                    const SizedBox(width: CrickSpacing.sm),
                    StatusPill(
                      label: _precedents!.evaluatedEventsCount > 0
                          ? '${_precedents!.evaluatedEventsCount} events'
                          : 'Insufficient data',
                    ),
                  ],
                ],
              ),
              const SizedBox(height: 6),
              if (_precedents == null)
                Text(
                  _loadingAnalytics
                      ? 'Loading historical tactical precedents...'
                      : 'Tactical precedents unavailable.',
                  style: Theme.of(context).textTheme.bodySmall,
                )
              else if (_precedents!.evaluatedEventsCount == 0 && _precedents!.precedents.isEmpty)
                Text(
                  _precedents!.aggregateObservation.isNotEmpty
                      ? _precedents!.aggregateObservation
                      : 'Insufficient archived tactical events for this match situation.',
                  style: Theme.of(context).textTheme.bodySmall,
                )
              else ...[
                Text(
                  _precedents!.aggregateObservation,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                if (_precedents!.decisionPatterns.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.md),
                  Wrap(
                    spacing: CrickSpacing.sm,
                    runSpacing: CrickSpacing.xs,
                    children: _precedents!.decisionPatterns.take(4).map((p) {
                      return StatusPill(
                        label: '${p.label}: ${p.sharePercent.toStringAsFixed(0)}% (${p.avgOverRunsConceded.toStringAsFixed(1)} rpo)',
                        crimsonSoft: true,
                      );
                    }).toList(),
                  ),
                ],
                if (_precedents!.precedents.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.md),
                  ..._precedents!.precedents.take(4).map(
                        (item) => Padding(
                          padding: const EdgeInsets.only(bottom: 10),
                          child: Container(
                            padding: const EdgeInsets.all(12),
                            decoration: BoxDecoration(
                              color: CrickColors.canvas,
                              borderRadius: BorderRadius.circular(8),
                              border: Border.all(color: CrickColors.border),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Row(
                                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                                  children: [
                                    Expanded(
                                      child: Text(
                                        '${item.matchTitle} · Ov ${item.overNumber}',
                                        style: const TextStyle(fontWeight: FontWeight.w600),
                                      ),
                                    ),
                                    StatusPill(label: item.decisionCategory),
                                  ],
                                ),
                                const SizedBox(height: 4),
                                Text(
                                  '${item.bowlerChosen} · ${item.overRunsConceded} runs, ${item.overWicketsTaken} wkts',
                                  style: Theme.of(context).textTheme.bodySmall,
                                ),
                                if (item.evidenceSummary.isNotEmpty) ...[
                                  const SizedBox(height: 4),
                                  Text(
                                    item.evidenceSummary,
                                    style: Theme.of(context).textTheme.bodySmall,
                                  ),
                                ],
                              ],
                            ),
                          ),
                        ),
                      ),
                ],
              ],
            ],
          ),
        ),
        if (_matchPhases != null && _matchPhases!.phases.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Match Phase Splits', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: 6),
                ..._matchPhases!.phases.map((p) => Padding(
                      padding: const EdgeInsets.symmetric(vertical: 4),
                      child: Row(
                        mainAxisAlignment: MainAxisAlignment.spaceBetween,
                        children: [
                          Text('${p.phaseLabel} (${p.overRangeLabel})'),
                          Text(
                            '${p.runs}/${p.wickets} · RR ${p.runRate.toStringAsFixed(2)}',
                            style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!),
                          ),
                        ],
                      ),
                    )),
              ],
            ),
          ),
        ],
        if (_matchPartnerships != null && _matchPartnerships!.innings.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Reconstructed Partnerships', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: 6),
                ..._matchPartnerships!.innings.expand((inn) => [
                      Text('Innings ${inn.inningsNumber} · ${inn.battingTeam}', style: Theme.of(context).textTheme.labelLarge),
                      ...inn.partnerships.map((p) => Padding(
                            padding: const EdgeInsets.symmetric(vertical: 3),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              children: [
                                Expanded(child: Text('${p.wicketNumber}. ${p.displayPair}${p.unbroken ? '*' : ''} (${p.endReason})')),
                                Text('${p.runs} (${p.legalBalls}b)', style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!)),
                              ],
                            ),
                          )),
                    ]),
              ],
            ),
          ),
        ],
      ],
    );
  }
}

class _MiniMetric extends StatelessWidget {
  final String label;
  final String value;

  const _MiniMetric(this.label, this.value);

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: Column(
        children: [
          Text(
            value,
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontSize: 16, fontWeight: FontWeight.w600),
            ),
          ),
          const SizedBox(height: 2),
          Text(label, style: Theme.of(context).textTheme.bodySmall),
        ],
      ),
    );
  }
}
