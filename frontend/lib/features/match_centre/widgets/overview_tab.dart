import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/delivery_chip.dart';
import 'package:crickbro/widgets/momentum_chart.dart';
import 'package:flutter/material.dart';

class OverviewTab extends StatelessWidget {
  final MatchCentreModel centre;
  final TacticalIntelligenceReportModel? intelligence;
  final BallInsightReportModel insight;
  final List<BallEntryModel> deliveries;
  final BallEntryModel? selectedBall;
  final ValueChanged<BallEntryModel> onSelectBall;
  final ValueChanged<String> onOpenPlayer;

  const OverviewTab({
    super.key,
    required this.centre,
    required this.intelligence,
    required this.insight,
    required this.deliveries,
    required this.selectedBall,
    required this.onSelectBall,
    required this.onOpenPlayer,
  });

  String _sourceLabel(WinProbabilityReportModel wp) {
    switch (wp.modelSource) {
      case 'PYTHON_ML':
        return wp.modelVersion != null && wp.modelVersion!.isNotEmpty
            ? 'ML · ${wp.modelVersion}'
            : 'ML Model';
      case 'INSUFFICIENT_DATA':
        return 'Insufficient data';
      case 'SERVICE_UNAVAILABLE':
        return 'ML unavailable';
      case 'HEURISTIC_FALLBACK':
      default:
        return wp.fallbackUsed ? 'Heuristic fallback' : 'Heuristic baseline';
    }
  }

  @override
  Widget build(BuildContext context) {
    final winProb = intelligence?.winProbability;
    final batProb = winProb?.battingWinProbability ?? insight.battingWinProbability;
    final bowlProb = winProb?.bowlingWinProbability ?? insight.bowlingWinProbability;
    final drawProb = winProb?.drawProbability ?? insight.drawProbability;

    final quotas = intelligence?.bowlingQuotas ?? [];
    final upcomingOvers = intelligence?.remainingOverProjections ?? [];
    final turningPoints = winProb?.turningPoints ?? [];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (centre.currentBowler != null) ...[
          CrickCard(
            onTap: () => onOpenPlayer(centre.currentBowler!.name),
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Current bowler',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    const SizedBox(height: 4),
                    Text(
                      centre.currentBowler!.name,
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ],
                ),
                Text(
                  '${centre.currentBowler!.wickets}/${centre.currentBowler!.runsConceded} (${centre.currentBowler!.overs})',
                  style: CrickTextStyles.tabularStyle(
                    const TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (deliveries.isNotEmpty) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Recent balls (tap to inspect)',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: CrickSpacing.md),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: deliveries.take(6).map((b) {
                    final isSelected = selectedBall?.overBallLabel == b.overBallLabel &&
                        selectedBall?.inningsNumber == b.inningsNumber;
                    return DeliveryChip(
                      label: b.outcomeLabel,
                      isWicket: b.wicket,
                      selected: isSelected,
                      onTap: () => onSelectBall(b),
                    );
                  }).toList(),
                ),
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
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Expanded(
                    child: Text(
                      'Win probability',
                      style: Theme.of(context).textTheme.titleMedium,
                      maxLines: 1,
                      overflow: TextOverflow.ellipsis,
                    ),
                  ),
                  if (winProb != null) ...[
                    const SizedBox(width: CrickSpacing.sm),
                    StatusPill(label: _sourceLabel(winProb)),
                  ],
                  if (winProb?.calibrationEce != null) ...[
                    const SizedBox(width: CrickSpacing.xs),
                    StatusPill(
                      label: 'ECE ${winProb!.calibrationEce!.toStringAsFixed(3)}',
                    ),
                  ],
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              if (winProb == null || winProb.hasPrediction) ...[
                _ProbBar(team: centre.battingTeam, pct: batProb, isCrimson: true),
                const SizedBox(height: CrickSpacing.md),
                _ProbBar(team: centre.bowlingTeam, pct: bowlProb, isCrimson: false),
                if (drawProb != null) ...[
                  const SizedBox(height: CrickSpacing.md),
                  _ProbBar(team: 'Draw', pct: drawProb, isCrimson: false),
                ],
              ] else ...[
                Text(
                  winProb.dataLimitations.isNotEmpty
                      ? winProb.dataLimitations
                      : winProb.modelNote,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
              if (winProb != null && winProb.hasPrediction && winProb.modelNote.isNotEmpty) ...[
                const SizedBox(height: CrickSpacing.md),
                Text(
                  winProb.modelNote,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        if (winProb != null && winProb.hasPrediction && winProb.trend.isNotEmpty) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Match momentum', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.md),
                MomentumTrendChart(points: winProb.trend),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (quotas.isNotEmpty || centre.bowlingQuota.isNotEmpty) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Bowling quota', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.md),
                if (quotas.isNotEmpty)
                  ...quotas.take(5).map((q) => _QuotaRow(
                        name: q.name,
                        bowled: q.oversBowled,
                        remaining: q.oversRemaining,
                        economy: q.economy,
                        maxOvers: q.maxOversAllowed,
                        legalBowled: q.legalBallsBowled,
                        onTap: () => onOpenPlayer(q.name),
                      ))
                else
                  ...centre.bowlingQuota.take(5).map((q) => _QuotaRow(
                        name: q.name,
                        bowled: q.overs,
                        remaining: q.oversRemaining ?? 'Unlimited',
                        economy: q.economy,
                        maxOvers: q.maxOversAllowed,
                        legalBowled: q.legalBalls,
                        onTap: () => onOpenPlayer(q.name),
                      )),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (upcomingOvers.isNotEmpty) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Upcoming overs', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.md),
                ...upcomingOvers.take(4).map((ov) => Padding(
                      padding: const EdgeInsets.only(bottom: 10),
                      child: Row(
                        children: [
                          StatusPill(
                            label: 'Ov ${ov.overNumber}',
                            crimsonSoft: intelligence?.keyOver?.overNumber == ov.overNumber,
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  ov.projectedBowler,
                                  style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 14),
                                ),
                                Text(
                                  ov.rationale,
                                  style: Theme.of(context).textTheme.bodySmall,
                                  maxLines: 2,
                                  overflow: TextOverflow.ellipsis,
                                ),
                              ],
                            ),
                          ),
                          Text(
                            '~${ov.expectedRuns.toStringAsFixed(1)}r',
                            style: CrickTextStyles.tabularStyle(
                              const TextStyle(fontWeight: FontWeight.w600, fontSize: 13),
                            ),
                          ),
                        ],
                      ),
                    )),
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
              Text('Match timeline & conditions', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              if (centre.summary.venue != null)
                Padding(
                  padding: const EdgeInsets.only(bottom: 8),
                  child: Text(
                    'Venue: ${centre.summary.venue} · Format: ${centre.summary.format}',
                    style: Theme.of(context).textTheme.bodyMedium,
                  ),
                ),
              if (turningPoints.isEmpty)
                Text(
                  centre.summary.statusText,
                  style: Theme.of(context).textTheme.bodyMedium,
                )
              else
                ...turningPoints.map(
                  (tp) => Padding(
                    padding: const EdgeInsets.only(top: 8),
                    child: Row(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        StatusPill(
                          label: tp.overLabel,
                          crimsonSoft: tp.battingWinProbDelta >= 0,
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: Text(
                            tp.description,
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
            ],
          ),
        ),
      ],
    );
  }
}

class _ProbBar extends StatelessWidget {
  final String team;
  final double pct;
  final bool isCrimson;

  const _ProbBar({
    required this.team,
    required this.pct,
    required this.isCrimson,
  });

  @override
  Widget build(BuildContext context) {
    final clamped = (pct / 100.0).clamp(0.0, 1.0);
    return Column(
      children: [
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(team, style: const TextStyle(fontSize: 14)),
            Text(
              '${pct.round()}%',
              style: CrickTextStyles.tabularStyle(
                const TextStyle(fontSize: 14, fontWeight: FontWeight.w600),
              ),
            ),
          ],
        ),
        const SizedBox(height: 6),
        ClipRRect(
          borderRadius: BorderRadius.circular(4),
          child: LinearProgressIndicator(
            value: clamped,
            minHeight: 7,
            backgroundColor: CrickColors.secondarySurface,
            valueColor: AlwaysStoppedAnimation<Color>(
              isCrimson ? CrickColors.crimson : CrickColors.inkSecondary,
            ),
          ),
        ),
      ],
    );
  }
}

class _QuotaRow extends StatelessWidget {
  final String name;
  final String bowled;
  final String remaining;
  final double economy;
  final int? maxOvers;
  final int legalBowled;
  final VoidCallback onTap;

  const _QuotaRow({
    required this.name,
    required this.bowled,
    required this.remaining,
    required this.economy,
    required this.maxOvers,
    required this.legalBowled,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final capBalls = maxOvers != null ? maxOvers! * 6 : 60;
    final frac = capBalls > 0 ? (legalBowled / capBalls).clamp(0.0, 1.0) : 0.0;
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.only(bottom: 12),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SizedBox(
              width: double.infinity,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: CrickSpacing.sm,
                runSpacing: 2,
                children: [
                  Text(name, style: const TextStyle(fontWeight: FontWeight.w500)),
                  Text(
                    '$bowled ov · Left $remaining · Econ ${economy.toStringAsFixed(2)}',
                    style: CrickTextStyles.tabularStyle(
                      Theme.of(context).textTheme.bodySmall!,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 4),
            ClipRRect(
              borderRadius: BorderRadius.circular(3),
              child: LinearProgressIndicator(
                value: frac,
                minHeight: 5,
                backgroundColor: CrickColors.secondarySurface,
                valueColor: const AlwaysStoppedAnimation<Color>(CrickColors.crimson),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
