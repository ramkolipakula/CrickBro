import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/features/match_centre/widgets/commentary_tab.dart';
import 'package:crickbro/features/match_centre/widgets/insights_tab.dart';
import 'package:crickbro/features/match_centre/widgets/overview_tab.dart';
import 'package:crickbro/features/match_centre/widgets/scorecard_tab.dart';
import 'package:crickbro/features/match_centre/widgets/why_this_ball_matters_card.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class MatchCentreScreen extends StatefulWidget {
  final String matchId;
  final bool isLocal;
  final ValueChanged<String> onOpenPlayer;
  final ValueChanged<String> onOpenTeam;

  const MatchCentreScreen({
    super.key,
    required this.matchId,
    required this.isLocal,
    required this.onOpenPlayer,
    required this.onOpenTeam,
  });

  @override
  State<MatchCentreScreen> createState() => _MatchCentreScreenState();
}

class _MatchCentreScreenState extends State<MatchCentreScreen> {
  MatchCentreLoadResult? _data;
  BallInsightReportModel? _activeInsight;
  BallEntryModel? _selectedBall;
  bool _loading = true;
  bool _updatingBall = false;
  int _tabIndex = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load({bool refresh = false}) async {
    setState(() => _loading = _data == null);
    final result = await context.read<AppState>().loadMatchCentre(
          matchId: widget.matchId,
          isLocal: widget.isLocal,
          forceRefresh: refresh,
        );
    if (!mounted) return;
    setState(() {
      _data = result;
      _activeInsight = result.ballInsight;
      _selectedBall = result.allDeliveries.isNotEmpty
          ? result.allDeliveries.first
          : null;
      _loading = false;
    });
  }

  Future<void> _onSelectDelivery(BallEntryModel ball) async {
    final loaded = _data;
    if (loaded == null) return;
    setState(() {
      _selectedBall = ball;
      _updatingBall = true;
    });

    final state = context.read<AppState>();
    if (!loaded.isSample && !widget.matchId.startsWith('sample-')) {
      try {
        final fetched = await state.api.fetchBallInsights(
          matchId: widget.matchId,
          isLocal: widget.isLocal,
          over: ball.over,
          ball: ball.ball,
          innings: ball.inningsNumber,
          eventSequence: ball.eventSequence,
        );
        if (mounted) {
          setState(() {
            _activeInsight = fetched;
            _updatingBall = false;
          });
          return;
        }
      } catch (_) {}
    }

    // Mathematically consistent insight recomputation for selected delivery
    final c = loaded.centre;
    if (c == null) {
      setState(() => _updatingBall = false);
      return;
    }
    final selectedLegalBalls = (ball.over * 6) + ball.ball.clamp(0, 5);
    final runsReq = CricketMath.computeRunsRequired(
      target: c.target,
      runs: c.runs,
    );
    final ballsRem = CricketMath.computeBallsRemaining(
      maxOvers: c.maxOvers,
      legalBalls: selectedLegalBalls,
    );
    final rrr = CricketMath.computeRequiredRunRate(
      runsRequired: runsReq,
      ballsRemaining: ballsRem,
    );
    final base = _activeInsight ?? loaded.ballInsight;
    if (base == null) {
      if (mounted) setState(() => _updatingBall = false);
      return;
    }
    final updatedNarrative = CricketMath.buildBallImportanceSummary(
      battingTeam: c.battingTeam,
      bowlingTeam: c.bowlingTeam,
      runs: c.runs,
      wickets: c.wickets,
      legalBalls: selectedLegalBalls,
      maxOvers: c.maxOvers,
      target: c.target,
      striker: ball.batter.isNotEmpty ? ball.batter : 'Striker',
      bowler: ball.bowler.isNotEmpty ? ball.bowler : 'Bowler',
    );

    if (mounted) {
      setState(() {
        _activeInsight = BallInsightReportModel(
          matchId: base.matchId,
          inningsNumber: ball.inningsNumber,
          overNumber: ball.over,
          ballNumber: ball.ball,
          overLabel: ball.overBallLabel,
          runs: base.runs,
          wickets: base.wickets,
          target: base.target,
          runsRequired: runsReq,
          ballsRemaining: ballsRem,
          currentRunRate: base.currentRunRate,
          requiredRunRate: rrr,
          battingWinProbability: base.battingWinProbability,
          bowlingWinProbability: base.bowlingWinProbability,
          drawProbability: base.drawProbability,
          boundaryWinProbDelta: base.boundaryWinProbDelta,
          dotWinProbDelta: base.dotWinProbDelta,
          wicketWinProbDelta: base.wicketWinProbDelta,
          headline: 'Ball ${ball.overBallLabel} · ${ball.outcomeLabel}',
          whyThisBallMatters: updatedNarrative,
          mostProbableMoves: base.mostProbableMoves,
          partnerships: base.partnerships,
          fallOfWickets: base.fallOfWickets,
          modelDisclaimer: base.modelDisclaimer,
        );
        _updatingBall = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final loaded = _data;
    final centre = loaded?.centre;
    final title = centre?.summary.name ?? 'Match Centre';

    return Scaffold(
      appBar: AppBar(
        title: Text(title, overflow: TextOverflow.ellipsis),
        actions: [
          IconButton(
            tooltip: 'Refresh match',
            onPressed: () => _load(refresh: true),
            icon: const Icon(LucideIcons.refreshCw, size: 18),
          ),
        ],
      ),
      body: _loading || loaded == null
          ? const Center(
              child: CircularProgressIndicator(color: CrickColors.crimson),
            )
          : centre == null
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(CrickSpacing.xl),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        const Icon(LucideIcons.triangleAlert, size: 36, color: CrickColors.crimson),
                        const SizedBox(height: CrickSpacing.md),
                        Text(
                          loaded.errorMessage ?? 'Unable to load match details.',
                          textAlign: TextAlign.center,
                        ),
                        const SizedBox(height: CrickSpacing.md),
                        ElevatedButton.icon(
                          onPressed: () => _load(refresh: true),
                          icon: const Icon(LucideIcons.refreshCw, size: 16),
                          label: const Text('Retry'),
                        ),
                      ],
                    ),
                  ),
                )
              : _buildMatchBody(loaded, centre),
    );
  }

  Widget _buildMatchBody(MatchCentreLoadResult loaded, MatchCentreModel centre) {
    return RefreshIndicator(
              color: CrickColors.crimson,
              onRefresh: () => _load(refresh: true),
              child: ListView(
                padding: const EdgeInsets.fromLTRB(
                  CrickSpacing.lg,
                  CrickSpacing.md,
                  CrickSpacing.lg,
                  CrickSpacing.xxxl,
                ),
                children: [
                  if (loaded.isSample || loaded.notice != null) ...[
                    Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 12,
                        vertical: 8,
                      ),
                      margin: const EdgeInsets.only(bottom: CrickSpacing.md),
                      decoration: BoxDecoration(
                        color: CrickColors.crimsonTint,
                        borderRadius: BorderRadius.circular(8),
                        border: Border.all(color: CrickColors.border),
                      ),
                      child: Text(
                        loaded.notice ??
                            'Sample Match Centre demonstration · Connect backend for live telemetry.',
                        style: const TextStyle(
                          fontSize: 12,
                          color: CrickColors.crimsonTintText,
                        ),
                      ),
                    ),
                  ],
                  _MatchScoreHeroCard(
                    centre: centre,
                    onOpenTeam: widget.onOpenTeam,
                  ),
                  const SizedBox(height: CrickSpacing.md),
                  if ((_activeInsight ?? loaded.ballInsight) != null) ...[
                    _PartnershipAndBattersCard(
                      centre: centre,
                      insight: (_activeInsight ?? loaded.ballInsight)!,
                      onOpenPlayer: widget.onOpenPlayer,
                    ),
                    const SizedBox(height: CrickSpacing.md),
                    WhyThisBallMattersCard(
                      insight: (_activeInsight ?? loaded.ballInsight)!,
                      loading: _updatingBall,
                    ),
                  ],
                  const SizedBox(height: CrickSpacing.lg),
                  SegmentedTabs(
                    tabs: const ['Overview', 'Scorecard', 'Commentary', 'Insights'],
                    selectedIndex: _tabIndex,
                    onChanged: (idx) => setState(() => _tabIndex = idx),
                  ),
                  const SizedBox(height: CrickSpacing.lg),
                  if (_tabIndex == 0 && (_activeInsight ?? loaded.ballInsight) != null)
                    OverviewTab(
                      centre: centre,
                      intelligence: loaded.intelligence,
                      insight: (_activeInsight ?? loaded.ballInsight)!,
                      deliveries: loaded.allDeliveries,
                      selectedBall: _selectedBall,
                      onSelectBall: _onSelectDelivery,
                      onOpenPlayer: widget.onOpenPlayer,
                    )
                  else if (_tabIndex == 1 && (_activeInsight ?? loaded.ballInsight) != null)
                    ScorecardTab(
                      centre: centre,
                      insight: (_activeInsight ?? loaded.ballInsight)!,
                      onOpenPlayer: widget.onOpenPlayer,
                    )
                  else if (_tabIndex == 2)
                    CommentaryTab(
                      deliveries: loaded.allDeliveries,
                      selectedBall: _selectedBall,
                      onSelectBall: _onSelectDelivery,
                      ballByBallAvailable: centre.ballByBallAvailable,
                    )
                  else if ((_activeInsight ?? loaded.ballInsight) != null)
                    InsightsTab(
                      centre: centre,
                      insight: (_activeInsight ?? loaded.ballInsight)!,
                      deliveries: loaded.allDeliveries,
                    ),
                ],
              ),
            );
  }
}

class _MatchScoreHeroCard extends StatelessWidget {
  final MatchCentreModel centre;
  final ValueChanged<String> onOpenTeam;

  const _MatchScoreHeroCard({
    required this.centre,
    required this.onOpenTeam,
  });

  @override
  Widget build(BuildContext context) {
    final isLive = centre.summary.category == 'LIVE';
    final chaseLine = centre.runsRequired != null && centre.ballsRemaining != null
        ? 'Need ${centre.runsRequired} runs from ${centre.ballsRemaining} balls'
        : centre.summary.statusText;

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Expanded(
                child: Text(
                  '${centre.summary.format}${centre.summary.venue != null ? ' · ${centre.summary.venue}' : ''}',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ),
              Text(
                isLive ? 'LIVE' : centre.summary.category,
                style: TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: isLive ? CrickColors.crimson : CrickColors.inkMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.md),
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    InkWell(
                      onTap: () => onOpenTeam(centre.battingTeam),
                      child: Text(
                        centre.battingTeam,
                        style: const TextStyle(
                          fontSize: 14,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                    const SizedBox(height: 4),
                    Text(
                      '${centre.runs}/${centre.wickets}',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(
                          fontSize: 30,
                          fontWeight: FontWeight.w700,
                          color: CrickColors.inkPrimary,
                        ),
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      '${centre.overs} overs · CRR ${centre.currentRunRate.toStringAsFixed(2)}',
                      style: CrickTextStyles.tabularStyle(
                        Theme.of(context).textTheme.bodySmall!,
                      ),
                    ),
                  ],
                ),
              ),
              Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  InkWell(
                    onTap: () => onOpenTeam(centre.bowlingTeam),
                    child: Text(
                      centre.bowlingTeam,
                      style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                  const SizedBox(height: 6),
                  if (centre.target != null)
                    Text(
                      'Target ${centre.target}',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(
                          fontSize: 16,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                  if (centre.requiredRunRate != null)
                    Padding(
                      padding: const EdgeInsets.only(top: 2),
                      child: Text(
                        'RRR ${centre.requiredRunRate!.toStringAsFixed(2)}',
                        style: CrickTextStyles.tabularStyle(
                          const TextStyle(
                            fontSize: 13,
                            fontWeight: FontWeight.w600,
                            color: CrickColors.crimson,
                          ),
                        ),
                      ),
                    ),
                ],
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.md),
          const Divider(),
          const SizedBox(height: CrickSpacing.md),
          Text(
            chaseLine,
            style: const TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
          ),
        ],
      ),
    );
  }
}

class _PartnershipAndBattersCard extends StatelessWidget {
  final MatchCentreModel centre;
  final BallInsightReportModel insight;
  final ValueChanged<String> onOpenPlayer;

  const _PartnershipAndBattersCard({
    required this.centre,
    required this.insight,
    required this.onOpenPlayer,
  });

  @override
  Widget build(BuildContext context) {
    final unbroken = insight.partnerships.where((p) => p.unbroken).toList();
    final partnershipText = unbroken.isNotEmpty
        ? '${unbroken.last.runs} (${unbroken.last.balls})'
        : '${centre.wicketsRemaining} wkts left';

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              const Text(
                'Partnership',
                style: TextStyle(fontSize: 14, fontWeight: FontWeight.w500),
              ),
              Text(
                partnershipText,
                style: CrickTextStyles.tabularStyle(
                  const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
          if (centre.currentBatters.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.md),
            ...centre.currentBatters.map(
              (b) => Padding(
                padding: const EdgeInsets.only(top: 6),
                child: InkWell(
                  onTap: () => onOpenPlayer(b.name),
                  child: Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text(b.name, style: const TextStyle(fontSize: 14)),
                      Text(
                        '${b.runs}* (${b.balls})',
                        style: CrickTextStyles.tabularStyle(
                          const TextStyle(
                            fontSize: 14,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
