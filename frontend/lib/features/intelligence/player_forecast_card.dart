import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class PlayerForecastCard extends StatelessWidget {
  final PlayerForecastModel? forecast;
  final bool loading;
  final String? error;
  final VoidCallback? onRetry;

  const PlayerForecastCard({
    super.key,
    this.forecast,
    this.loading = false,
    this.error,
    this.onRetry,
  });

  @override
  Widget build(BuildContext context) {
    if (loading) {
      return const LoadingSkeletonCard(height: 150);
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
                Expanded(
                  child: Text(
                    'Player forecast error',
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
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

    final f = forecast;
    if (f == null) {
      return const EmptyStateCard(
        title: 'No forecast loaded',
        message: 'Select a format and task to request player performance projections.',
      );
    }

    final String unitLabel = f.task == 'BOWLING' ? 'wickets / inn' : 'runs / inn';
    final String horizonLabel = f.horizon == 'ROLLING_5_MATCH'
        ? 'Rolling 5-match mean'
        : 'Next 1 match';

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      '${f.format} · ${f.task} Forecast',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    const SizedBox(height: 2),
                    Text(
                      horizonLabel,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
              _buildSourceBadge(f),
            ],
          ),
          const SizedBox(height: CrickSpacing.md),
          if (f.isInsufficientData) ...[
            _NoticeBox(
              background: CrickColors.warningBg,
              foreground: CrickColors.warning,
              icon: LucideIcons.info,
              title: 'Insufficient Data (${f.inningsCount} inn · ${f.ballsCount} balls)',
              message: f.reason ??
                  'Minimum format/task eligibility (>= 10 innings and >= 60 balls) is not met.',
            ),
          ] else if (f.isUnavailable) ...[
            _NoticeBox(
              background: CrickColors.secondarySurface,
              foreground: CrickColors.inkSecondary,
              icon: LucideIcons.circleOff,
              title: 'Forecast Unavailable',
              message: f.reason ?? 'Player forecast service is currently unavailable.',
            ),
          ] else if (f.isDeterministicFallback) ...[
            Text(
              'Historical average (Stage 1)',
              style: Theme.of(context).textTheme.bodySmall,
            ),
            const SizedBox(height: 4),
            Text(
              '${f.pointEstimate!.toStringAsFixed(2)} $unitLabel',
              style: CrickTextStyles.tabularStyle(
                Theme.of(context).textTheme.headlineMedium!,
              ),
            ),
            const SizedBox(height: CrickSpacing.sm),
            _NoticeBox(
              background: CrickColors.secondarySurface,
              foreground: CrickColors.inkSecondary,
              icon: LucideIcons.shieldCheck,
              title: 'STAGE1_DETERMINISTIC_FALLBACK',
              message: f.reason ??
                  'Deterministic historical mean served because ML is disabled or unavailable. Not an ML prediction.',
            ),
          ] else if (f.isMlPrediction) ...[
            Text(
              'Out-of-sample ML projection',
              style: Theme.of(context).textTheme.bodySmall,
            ),
            const SizedBox(height: 4),
            Text(
              '${f.pointEstimate!.toStringAsFixed(2)} $unitLabel',
              style: CrickTextStyles.tabularStyle(
                Theme.of(context).textTheme.headlineMedium!,
              ),
            ),
            if (f.hasInterval) ...[
              const SizedBox(height: CrickSpacing.sm),
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: CrickSpacing.md,
                  vertical: CrickSpacing.sm,
                ),
                decoration: BoxDecoration(
                  color: CrickColors.crimsonTint,
                  borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                ),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Text(
                      '80% Uncertainty Band',
                      style: TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: CrickColors.crimsonTintText,
                      ),
                    ),
                    Text(
                      '[${f.intervalLow!.toStringAsFixed(2)}, ${f.intervalHigh!.toStringAsFixed(2)}]',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(
                          fontSize: 13,
                          fontWeight: FontWeight.w600,
                          color: CrickColors.crimsonTintText,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ],
            if (f.modelVersion != null && f.modelVersion!.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.sm),
              Text(
                'Model version: ${f.modelVersion}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
          ],
          const SizedBox(height: CrickSpacing.md),
          Text(
            'Evidence: ${f.inningsCount} innings · ${f.ballsCount} balls',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: CrickSpacing.xs),
          Text(
            f.disclaimer,
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }

  Widget _buildSourceBadge(PlayerForecastModel f) {
    if (f.isMlPrediction) {
      return StatusPill(
        label: f.modelVersion != null && f.modelVersion!.isNotEmpty
            ? 'ML_MODEL · ${f.modelVersion}'
            : 'ML_MODEL',
        crimsonSolid: true,
      );
    }
    if (f.isDeterministicFallback) {
      return const StatusPill(label: 'Stage 1 Fallback');
    }
    if (f.isInsufficientData) {
      return const StatusPill(label: 'INSUFFICIENT_DATA', crimsonSoft: true);
    }
    return const StatusPill(label: 'UNAVAILABLE');
  }
}

class _NoticeBox extends StatelessWidget {
  final Color background;
  final Color foreground;
  final IconData icon;
  final String title;
  final String message;

  const _NoticeBox({
    required this.background,
    required this.foreground,
    required this.icon,
    required this.title,
    required this.message,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(CrickSpacing.md),
      decoration: BoxDecoration(
        color: background,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, size: 16, color: foreground),
          const SizedBox(width: CrickSpacing.sm),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w600,
                    color: foreground,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  message,
                  style: TextStyle(fontSize: 12, color: foreground),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
