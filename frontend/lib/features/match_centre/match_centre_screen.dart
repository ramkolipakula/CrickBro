import 'dart:async';

import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/features/match_centre/widgets/commentary_tab.dart';
import 'package:crickbro/features/match_centre/widgets/insights_tab.dart';
import 'package:crickbro/features/match_centre/widgets/overview_tab.dart';
import 'package:crickbro/features/match_centre/widgets/replay_control_bar.dart';
import 'package:crickbro/features/match_centre/widgets/scorecard_tab.dart';
import 'package:crickbro/features/match_centre/widgets/scoring_console_sheet.dart';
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
  static const Duration _replayPollInterval = Duration(milliseconds: 500);

  MatchCentreLoadResult? _data;
  BallInsightReportModel? _activeInsight;
  BallEntryModel? _selectedBall;
  ReplayStatusModel? _replayStatus;
  bool _replayBusy = false;
  String? _replayError;
  Timer? _replayPollTimer;
  bool _replayPollInFlight = false;
  bool _loadInFlight = false;
  bool _loading = true;
  bool _updatingBall = false;
  bool _saveBusy = false;
  int _tabIndex = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void didUpdateWidget(covariant MatchCentreScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.matchId != widget.matchId || oldWidget.isLocal != widget.isLocal) {
      _stopReplayPolling();
      _data = null;
      _activeInsight = null;
      _selectedBall = null;
      _replayStatus = null;
      _replayError = null;
      _loading = true;
      _loadInFlight = false;
      _tabIndex = 0;
      _load(refresh: true);
    }
  }

  @override
  void dispose() {
    _stopReplayPolling();
    super.dispose();
  }

  void _stopReplayPolling() {
    _replayPollTimer?.cancel();
    _replayPollTimer = null;
  }

  void _syncReplayPolling(ReplayStatusModel? status) {
    if (!mounted || status == null || status.status != 'RUNNING') {
      _stopReplayPolling();
      return;
    }
    if (_replayPollTimer?.isActive == true) {
      return;
    }
    _replayPollTimer = Timer.periodic(_replayPollInterval, (_) {
      _pollReplayTick();
    });
  }

  Future<void> _pollReplayTick() async {
    if (!mounted || _replayPollInFlight || _replayBusy || _loadInFlight) {
      return;
    }
    _replayPollInFlight = true;
    try {
      final appState = context.read<AppState>();
      final status = await appState.api.fetchReplayStatus(widget.matchId);
      if (!mounted) return;
      if (status == null) {
        _stopReplayPolling();
        setState(() => _replayStatus = null);
        return;
      }
      final prevPos = _replayStatus?.currentPosition ?? -1;
      final prevStatus = _replayStatus?.status;
      setState(() {
        _replayStatus = status;
        _replayError = null;
      });
      if (status.status != 'RUNNING') {
        _stopReplayPolling();
      }
      if (status.currentPosition != prevPos || status.status != prevStatus) {
        await _load(refresh: true);
      }
    } on ApiException catch (e) {
      _stopReplayPolling();
      if (!mounted) return;
      setState(() {
        _replayError = e.statusCode == 401
            ? 'Sign in required to monitor match replay.'
            : e.statusCode == 403
                ? 'Only the match owner can monitor this replay.'
                : e.message;
      });
    } catch (e) {
      _stopReplayPolling();
      if (!mounted) return;
      setState(() {
        _replayError = 'Replay status refresh failed: $e';
      });
    } finally {
      _replayPollInFlight = false;
    }
  }

  Future<void> _load({bool refresh = false}) async {
    if (_loadInFlight) return;
    _loadInFlight = true;
    setState(() => _loading = _data == null);
    try {
      final appState = context.read<AppState>();
      final result = await appState.loadMatchCentre(
            matchId: widget.matchId,
            isLocal: widget.isLocal,
            forceRefresh: refresh,
          );
      ReplayStatusModel? replay;
      String? replayErr;
      if (widget.isLocal && !result.isSample && result.centre != null && !widget.matchId.startsWith('sample-')) {
        try {
          replay = await appState.api.fetchReplayStatus(widget.matchId);
        } on ApiException catch (e) {
          replayErr = e.statusCode == 401
              ? 'Sign in required to check replay status.'
              : e.statusCode == 403
                  ? 'You do not have permission to view this replay status.'
                  : 'Unable to check replay status: ${e.message}';
        } catch (e) {
          replayErr = 'Unable to check replay status: $e';
        }
      }
      if (!mounted) return;
      setState(() {
        _data = result;
        _activeInsight = result.ballInsight;
        _selectedBall = result.allDeliveries.isNotEmpty
            ? result.allDeliveries.first
            : null;
        _replayStatus = replay;
        _replayError = replayErr;
        _loading = false;
      });
      if (replayErr != null) {
        _stopReplayPolling();
      } else {
        _syncReplayPolling(replay);
      }
    } finally {
      _loadInFlight = false;
    }
  }

  Future<void> _controlReplay({
    required String action,
    String mode = 'STEP',
    int steps = 1,
    int speedMs = 0,
  }) async {
    setState(() {
      _replayBusy = true;
      _replayError = null;
    });
    try {
      final updated = await context.read<AppState>().api.controlReplay(
            widget.matchId,
            action: action,
            mode: mode,
            steps: steps,
            speedMs: speedMs,
          );
      if (!mounted) return;
      setState(() {
        _replayStatus = updated;
        _replayBusy = false;
      });
      _syncReplayPolling(updated);
      await _load(refresh: true);
    } on ApiException catch (e) {
      _stopReplayPolling();
      if (!mounted) return;
      setState(() {
        _replayBusy = false;
        _replayError = e.statusCode == 401
            ? 'Sign in required to control match replay.'
            : e.statusCode == 403
                ? 'Only the match owner can control this replay.'
                : e.message;
      });
    } catch (e) {
      _stopReplayPolling();
      if (!mounted) return;
      setState(() {
        _replayBusy = false;
        _replayError = 'Replay action failed: $e';
      });
    }
  }

  Future<void> _openScoringConsole(MatchCentreModel centre) async {
    final updated = await showScoringConsoleSheet(context, centre: centre);
    if (updated == true && mounted) {
      await _load(refresh: true);
    }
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
          if (widget.isLocal &&
              centre != null &&
              loaded != null &&
              !loaded.isSample &&
              centre.status != 'COMPLETED' &&
              centre.canModify)
            TextButton.icon(
              key: const Key('open_scoring_console_btn'),
              onPressed: () => _openScoringConsole(centre),
              icon: const Icon(LucideIcons.plusCircle, size: 16),
              label: const Text('Score'),
            ),
          IconButton(
            tooltip: 'Refresh match',
            onPressed: () => _load(refresh: true),
            icon: const Icon(LucideIcons.refreshCw, size: 18),
          ),
          Builder(
            builder: (context) {
              final appState = context.watch<AppState>();
              final rawSource = (centre?.summary.dataSource ?? '').toUpperCase();
              final matchSource = widget.isLocal
                  ? (rawSource.contains('CRICSHEET') || rawSource.contains('HISTORICAL')
                      ? 'HISTORICAL'
                      : 'LOCAL')
                  : 'LIVE';
              final saved = appState.isMatchSaved(widget.matchId, matchSource);
              return IconButton(
                key: const Key('match_save_btn'),
                tooltip: saved ? 'Remove saved match' : 'Save match',
                onPressed: _saveBusy
                    ? null
                    : () async {
                        setState(() => _saveBusy = true);
                        final ok = await appState.toggleSaveMatch(
                          matchId: widget.matchId,
                          matchSource: matchSource,
                          title: title,
                        );
                        if (!context.mounted) return;
                        setState(() => _saveBusy = false);
                        if (!ok && appState.engagementActionError != null) {
                          ScaffoldMessenger.of(context).showSnackBar(
                            SnackBar(content: Text(appState.engagementActionError!)),
                          );
                        }
                      },
                icon: Icon(
                  saved ? LucideIcons.bookmarkCheck : LucideIcons.bookmark,
                  size: 18,
                  color: saved ? CrickColors.crimson : null,
                ),
              );
            },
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
                  if (_replayStatus != null) ...[
                    const SizedBox(height: CrickSpacing.md),
                    ReplayControlBar(
                      status: _replayStatus!,
                      busy: _replayBusy,
                      error: _replayError,
                      onStepOne: () => _controlReplay(action: 'STEP', mode: 'STEP', steps: 1),
                      onStepOver: () => _controlReplay(action: 'STEP', mode: 'STEP', steps: 6),
                      onFastOrPause: () => _replayStatus!.status == 'RUNNING'
                          ? _controlReplay(action: 'PAUSE', mode: 'FAST')
                          : _controlReplay(action: 'START', mode: 'FAST', speedMs: 400),
                      onReset: () => _controlReplay(action: 'RESET', mode: 'STEP'),
                    ),
                  ] else if (_replayError != null) ...[
                    const SizedBox(height: CrickSpacing.md),
                    CrickCard(
                      key: const Key('replay_error_card'),
                      padding: const EdgeInsets.all(CrickSpacing.md),
                      child: Row(
                        children: [
                          const Icon(LucideIcons.triangleAlert, size: 18, color: CrickColors.crimson),
                          const SizedBox(width: CrickSpacing.sm),
                          Expanded(
                            child: Text(
                              _replayError!,
                              style: const TextStyle(fontSize: 13, color: CrickColors.crimson),
                            ),
                          ),
                          const SizedBox(width: CrickSpacing.sm),
                          TextButton.icon(
                            key: const Key('replay_status_retry_btn'),
                            onPressed: () => _load(refresh: true),
                            icon: const Icon(LucideIcons.refreshCw, size: 14),
                            label: const Text('Retry'),
                          ),
                        ],
                      ),
                    ),
                  ],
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
