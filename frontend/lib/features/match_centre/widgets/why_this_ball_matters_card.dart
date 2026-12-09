import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class WhyThisBallMattersCard extends StatelessWidget {
  final BallInsightReportModel insight;
  final bool loading;

  const WhyThisBallMattersCard({
    super.key,
    required this.insight,
    this.loading = false,
  });

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(
                LucideIcons.trendingUp,
                size: 16,
                color: CrickColors.crimson,
              ),
              const SizedBox(width: 8),
              const Expanded(
                child: Text(
                  'Why This Ball Matters',
                  style: TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w600,
                    color: CrickColors.inkPrimary,
                  ),
                ),
              ),
              StatusPill(
                label: 'Ball ${insight.overLabel}',
                crimsonSoft: true,
              ),
            ],
          ),
          if (loading) ...[
            const SizedBox(height: 8),
            const LinearProgressIndicator(
              minHeight: 2,
              color: CrickColors.crimson,
            ),
          ],
          const SizedBox(height: CrickSpacing.md),
          Text(
            insight.headline,
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: 6),
          Text(
            insight.whyThisBallMatters,
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          const SizedBox(height: CrickSpacing.md),
          const Divider(),
          const SizedBox(height: CrickSpacing.md),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: [
              _SwingChip(
                label: 'Boundary (4)',
                delta: insight.boundaryWinProbDelta,
              ),
              _SwingChip(
                label: 'Dot ball',
                delta: insight.dotWinProbDelta,
              ),
              _SwingChip(
                label: 'Wicket',
                delta: insight.wicketWinProbDelta,
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _SwingChip extends StatelessWidget {
  final String label;
  final double delta;

  const _SwingChip({required this.label, required this.delta});

  @override
  Widget build(BuildContext context) {
    final positive = delta >= 0;
    final sign = positive ? '+' : '';
    final color = positive ? CrickColors.positive : CrickColors.crimson;

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
      decoration: BoxDecoration(
        color: CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Text(
            '$label ',
            style: const TextStyle(
              fontSize: 12,
              color: CrickColors.inkSecondary,
            ),
          ),
          Text(
            '$sign${delta.toStringAsFixed(1)}%',
            style: CrickTextStyles.tabularStyle(
              TextStyle(
                fontSize: 12,
                fontWeight: FontWeight.w600,
                color: color,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
