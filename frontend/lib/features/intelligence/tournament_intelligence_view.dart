import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class TournamentIntelligenceView extends StatelessWidget {
  final TournamentIntelligenceModel? intelligence;
  final bool loading;
  final String? error;
  final VoidCallback? onRetry;

  const TournamentIntelligenceView({
    super.key,
    this.intelligence,
    this.loading = false,
    this.error,
    this.onRetry,
  });

  @override
  Widget build(BuildContext context) {
    if (loading) {
      return const Column(
        children: [
          LoadingSkeletonCard(height: 140),
          SizedBox(height: CrickSpacing.md),
          LoadingSkeletonCard(height: 120),
        ],
      );
    }

    if (error != null) {
      return CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                const Icon(
                  LucideIcons.triangleAlert,
                  size: 18,
                  color: CrickColors.crimson,
                ),
                const SizedBox(width: CrickSpacing.sm),
                Text(
                  'Tournament intelligence error',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.sm),
            Text(error!, style: Theme.of(context).textTheme.bodyMedium),
            if (onRetry != null) ...[
              const SizedBox(height: CrickSpacing.md),
              OutlinedButton.icon(
                onPressed: onRetry,
                icon: const Icon(LucideIcons.refreshCw, size: 15),
                label: const Text('Retry'),
              ),
            ],
          ],
        ),
      );
    }

    final data = intelligence;
    if (data == null) {
      return const EmptyStateCard(
        title: 'No tournament data loaded',
        message: 'Select a series to view deterministic standings and qualification status.',
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        // 1. Current Deterministic Standings Section (Stage 1 Authoritative)
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      data.seriesName != null && data.seriesName!.isNotEmpty
                          ? '${data.seriesName} · Current Standings'
                          : 'Current Standings',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ),
                  const StatusPill(label: 'STAGE1_DETERMINISTIC_STANDINGS'),
                ],
              ),
              if (data.standingsNote != null &&
                  data.standingsNote!.isNotEmpty) ...[
                const SizedBox(height: CrickSpacing.xs),
                Text(
                  data.standingsNote!,
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
              const SizedBox(height: CrickSpacing.md),
              if (data.standings.isEmpty)
                Text(
                  'No completed standings rows available.',
                  style: Theme.of(context).textTheme.bodyMedium,
                )
              else
                for (int i = 0; i < data.standings.length; i++) ...[
                  if (i > 0) const Divider(),
                  _DeterministicStandingRow(
                    row: data.standings[i],
                    pointsAvailable: data.pointsAvailable,
                    nrrAvailable: data.nrrAvailable,
                  ),
                ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),

        // 2. Probabilistic Qualification Projections Section (Strictly Separated)
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      'Probabilistic Qualification Projections',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                  ),
                  StatusPill(
                    label: data.hasProbabilisticProjections
                        ? 'ML_MODEL'
                        : data.isProbabilisticInsufficientData
                            ? 'INSUFFICIENT_DATA'
                            : 'UNAVAILABLE',
                    crimsonSolid: data.hasProbabilisticProjections,
                    crimsonSoft: data.isProbabilisticInsufficientData,
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              if (!data.hasProbabilisticProjections) ...[
                Container(
                  width: double.infinity,
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  decoration: BoxDecoration(
                    color: data.isProbabilisticInsufficientData
                        ? CrickColors.warningBg
                        : CrickColors.secondarySurface,
                    borderRadius:
                        BorderRadius.circular(CrickSpacing.radiusControl),
                    border: Border.all(color: CrickColors.border),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        data.isProbabilisticInsufficientData
                            ? 'Competition rules or remaining fixtures missing'
                            : 'Probabilistic simulator unavailable',
                        style: TextStyle(
                          fontSize: 13,
                          fontWeight: FontWeight.w600,
                          color: data.isProbabilisticInsufficientData
                              ? CrickColors.warning
                              : CrickColors.inkPrimary,
                        ),
                      ),
                      const SizedBox(height: 4),
                      Text(
                        data.probabilisticReason ??
                            'Qualification probabilities are not fabricated from current standings alone.',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
              ] else ...[
                if (data.nSimulations != null)
                  Padding(
                    padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
                    child: Text(
                      'Seeded Monte Carlo (${data.nSimulations} runs${data.seed != null ? ', seed=${data.seed}' : ''})',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                for (int i = 0;
                    i < data.qualificationProjections.length;
                    i++) ...[
                  if (i > 0) const Divider(),
                  _QualificationProjectionRow(
                    proj: data.qualificationProjections[i],
                  ),
                ],
                if (data.leaderProjections.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.lg),
                  Text(
                    'Expected Leader Totals (Not Guaranteed Rankings)',
                    style: Theme.of(context).textTheme.titleSmall,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  for (int i = 0; i < data.leaderProjections.length; i++) ...[
                    if (i > 0) const Divider(),
                    _LeaderProjectionRow(leader: data.leaderProjections[i]),
                  ],
                ],
              ],
              const SizedBox(height: CrickSpacing.md),
              Text(
                data.disclaimer,
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _DeterministicStandingRow extends StatelessWidget {
  final TeamStandingRowModel row;
  final bool pointsAvailable;
  final bool nrrAvailable;

  const _DeterministicStandingRow({
    required this.row,
    required this.pointsAvailable,
    required this.nrrAvailable,
  });

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        children: [
          SizedBox(
            width: 24,
            child: Text(
              '${row.position}',
              style: CrickTextStyles.tabularStyle(
                const TextStyle(fontWeight: FontWeight.w600),
              ),
            ),
          ),
          Expanded(
            child: Text(
              row.teamName,
              style: const TextStyle(fontWeight: FontWeight.w500),
              overflow: TextOverflow.ellipsis,
            ),
          ),
          Text(
            'P${row.played} · W${row.won}',
            style: CrickTextStyles.tabularStyle(
              Theme.of(context).textTheme.bodySmall!,
            ),
          ),
          const SizedBox(width: CrickSpacing.md),
          Text(
            nrrAvailable && row.netRunRate != null
                ? row.netRunRateFormatted
                : 'N/A',
            style: CrickTextStyles.tabularStyle(
              Theme.of(context).textTheme.bodySmall!,
            ),
          ),
          const SizedBox(width: CrickSpacing.md),
          Text(
            pointsAvailable && row.points != null ? '${row.points} pts' : '—',
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
    );
  }
}

class _QualificationProjectionRow extends StatelessWidget {
  final TournamentQualificationProjectionModel proj;

  const _QualificationProjectionRow({required this.proj});

  @override
  Widget build(BuildContext context) {
    final pct = (proj.qualificationProbability * 100.0).toStringAsFixed(1);
    final lowPct = (proj.uncertaintyCiLow * 100.0).toStringAsFixed(1);
    final highPct = (proj.uncertaintyCiHigh * 100.0).toStringAsFixed(1);
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  proj.team,
                  style: const TextStyle(fontWeight: FontWeight.w600),
                ),
                Text(
                  '95% CI: [$lowPct%, $highPct%]',
                  style: CrickTextStyles.tabularStyle(
                    Theme.of(context).textTheme.bodySmall!,
                  ),
                ),
              ],
            ),
          ),
          Text(
            '$pct%',
            style: CrickTextStyles.tabularStyle(
              const TextStyle(
                fontSize: 16,
                fontWeight: FontWeight.w600,
                color: CrickColors.crimson,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _LeaderProjectionRow extends StatelessWidget {
  final TournamentLeaderProjectionModel leader;

  const _LeaderProjectionRow({required this.leader});

  @override
  Widget build(BuildContext context) {
    if (leader.status != 'OK' || leader.expectedRemainingTotal == null) {
      return Padding(
        padding: const EdgeInsets.symmetric(vertical: 4),
        child: Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text('${leader.playerId} (${leader.team})'),
            const StatusPill(label: 'INSUFFICIENT_DATA'),
          ],
        ),
      );
    }
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 4),
      child: Row(
        children: [
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  '${leader.playerId} · ${leader.team}',
                  style: const TextStyle(fontWeight: FontWeight.w500),
                ),
                if (leader.intervalLow != null && leader.intervalHigh != null)
                  Text(
                    'Expected range [${leader.intervalLow!.toStringAsFixed(1)}, ${leader.intervalHigh!.toStringAsFixed(1)}] · Expected total only',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
              ],
            ),
          ),
          Text(
            leader.expectedRemainingTotal!.toStringAsFixed(1),
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
    );
  }
}
