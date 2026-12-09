import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/delivery_chip.dart';
import 'package:flutter/material.dart';

class CommentaryTab extends StatelessWidget {
  final List<BallEntryModel> deliveries;
  final BallEntryModel? selectedBall;
  final ValueChanged<BallEntryModel> onSelectBall;
  final bool ballByBallAvailable;

  const CommentaryTab({
    super.key,
    required this.deliveries,
    required this.selectedBall,
    required this.onSelectBall,
    required this.ballByBallAvailable,
  });

  @override
  Widget build(BuildContext context) {
    if (deliveries.isEmpty) {
      return CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Text(
          ballByBallAvailable
              ? 'No deliveries recorded yet for this match.'
              : 'Ball-by-ball commentary stream is unavailable from the provider for this fixture.',
          style: Theme.of(context).textTheme.bodyMedium,
        ),
      );
    }

    return CrickCard(
      child: Column(
        children: List.generate(deliveries.length, (i) {
          final b = deliveries[i];
          final isSelected = selectedBall?.overBallLabel == b.overBallLabel &&
              selectedBall?.inningsNumber == b.inningsNumber;
          return Column(
            children: [
              if (i > 0) const Divider(),
              InkWell(
                onTap: () => onSelectBall(b),
                child: Container(
                  color: isSelected ? CrickColors.crimsonTint.withValues(alpha: 0.45) : null,
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Row(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            b.overBallLabel,
                            style: CrickTextStyles.tabularStyle(
                              const TextStyle(
                                fontSize: 12,
                                fontWeight: FontWeight.w600,
                                color: CrickColors.inkMuted,
                              ),
                            ),
                          ),
                          const SizedBox(height: 6),
                          DeliveryChip(
                            label: b.outcomeLabel,
                            isWicket: b.wicket,
                            selected: isSelected,
                          ),
                        ],
                      ),
                      const SizedBox(width: CrickSpacing.md),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            if (b.bowler.isNotEmpty || b.batter.isNotEmpty)
                              Padding(
                                padding: const EdgeInsets.only(bottom: 4),
                                child: Text(
                                  '${b.bowler} to ${b.batter}',
                                  style: const TextStyle(
                                    fontSize: 13,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                            Text(
                              b.commentary,
                              style: Theme.of(context).textTheme.bodyLarge,
                            ),
                            if (b.wicket || b.runs >= 4) ...[
                              const SizedBox(height: 6),
                              StatusPill(
                                label: b.wicket
                                    ? 'Key wicket'
                                    : b.runs >= 6
                                        ? 'Six'
                                        : 'Boundary',
                                crimsonSoft: true,
                              ),
                            ],
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ],
          );
        }),
      ),
    );
  }
}
