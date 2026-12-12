import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class ReplayControlBar extends StatelessWidget {
  final ReplayStatusModel status;
  final bool busy;
  final String? error;
  final VoidCallback onStepOne;
  final VoidCallback onStepOver;
  final VoidCallback onFastOrPause;
  final VoidCallback onReset;

  const ReplayControlBar({
    super.key,
    required this.status,
    required this.busy,
    this.error,
    required this.onStepOne,
    required this.onStepOver,
    required this.onFastOrPause,
    required this.onReset,
  });

  @override
  Widget build(BuildContext context) {
    final isRunning = status.status == 'RUNNING';
    final isCompleted = status.status == 'COMPLETED';
    final progress = status.totalEvents > 0
        ? (status.currentPosition / status.totalEvents).clamp(0.0, 1.0)
        : 0.0;

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.md),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              Text('Replay Session', style: Theme.of(context).textTheme.titleMedium),
              StatusPill(
                label: '${status.status} · ${status.currentPosition}/${status.totalEvents}',
                crimsonSoft: isRunning,
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.sm),
          ClipRRect(
            borderRadius: BorderRadius.circular(4),
            child: LinearProgressIndicator(
              value: progress,
              minHeight: 6,
              backgroundColor: CrickColors.secondarySurface,
              valueColor: const AlwaysStoppedAnimation<Color>(CrickColors.crimson),
            ),
          ),
          if (error != null) ...[
            const SizedBox(height: CrickSpacing.sm),
            Text(
              error!,
              style: const TextStyle(fontSize: 12, color: CrickColors.crimson),
            ),
          ],
          const SizedBox(height: CrickSpacing.md),
          Wrap(
            spacing: CrickSpacing.sm,
            runSpacing: CrickSpacing.xs,
            children: [
              OutlinedButton.icon(
                key: const Key('replay_step_1_btn'),
                onPressed: busy || isCompleted ? null : onStepOne,
                icon: const Icon(LucideIcons.stepForward, size: 15),
                label: const Text('+1 Ball'),
              ),
              OutlinedButton.icon(
                key: const Key('replay_step_6_btn'),
                onPressed: busy || isCompleted ? null : onStepOver,
                icon: const Icon(LucideIcons.fastForward, size: 15),
                label: const Text('+6 Balls'),
              ),
              OutlinedButton.icon(
                key: const Key('replay_toggle_btn'),
                onPressed: busy || isCompleted ? null : onFastOrPause,
                icon: Icon(isRunning ? LucideIcons.pause : LucideIcons.play, size: 15),
                label: Text(isRunning ? 'Pause' : 'Play'),
              ),
              TextButton.icon(
                key: const Key('replay_reset_btn'),
                onPressed: busy ? null : onReset,
                icon: const Icon(LucideIcons.rotateCcw, size: 15),
                label: const Text('Reset'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
