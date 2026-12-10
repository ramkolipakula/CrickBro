import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class FeedStatusBanner extends StatelessWidget {
  final DataFeedStatus status;
  final String freshnessStatus;
  final String? notice;
  final int? hitsToday;
  final int? hitsLimit;
  final VoidCallback onRefresh;
  final VoidCallback? onEnterDemoPreview;

  const FeedStatusBanner({
    super.key,
    required this.status,
    required this.freshnessStatus,
    this.notice,
    this.hitsToday,
    this.hitsLimit,
    required this.onRefresh,
    this.onEnterDemoPreview,
  });

  @override
  Widget build(BuildContext context) {
    final String label;
    final Color bg;
    final Color fg;

    switch (status) {
      case DataFeedStatus.liveBackend:
        label = hitsToday != null && hitsLimit != null
            ? 'Live backend · $freshnessStatus ($hitsToday/$hitsLimit)'
            : 'Live backend · $freshnessStatus';
        bg = CrickColors.secondarySurface;
        fg = CrickColors.inkSecondary;
        break;
      case DataFeedStatus.unconfiguredBackend:
        label = 'Backend active · CRICKET_API_KEY not configured (showing local archive)';
        bg = CrickColors.warningBg;
        fg = CrickColors.warning;
        break;
      case DataFeedStatus.offlineSample:
        label = 'Offline sample preview · Connect backend on port 8080 for live data';
        bg = CrickColors.crimsonTint;
        fg = CrickColors.crimsonTintText;
        break;
      case DataFeedStatus.error:
        label = notice ?? 'Unable to load match feed';
        bg = CrickColors.crimsonTint;
        fg = CrickColors.crimsonTintText;
        break;
      case DataFeedStatus.loading:
        label = 'Syncing with CrickBro backend...';
        bg = CrickColors.secondarySurface;
        fg = CrickColors.inkMuted;
        break;
    }

    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Row(
        children: [
          Container(
            width: 8,
            height: 8,
            decoration: BoxDecoration(
              color: status == DataFeedStatus.liveBackend
                  ? CrickColors.positive
                  : status == DataFeedStatus.offlineSample
                      ? CrickColors.crimson
                      : CrickColors.warning,
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              label,
              style: TextStyle(fontSize: 12, fontWeight: FontWeight.w500, color: fg),
            ),
          ),
          if (status == DataFeedStatus.error && onEnterDemoPreview != null) ...[
            TextButton(
              onPressed: onEnterDemoPreview,
              style: TextButton.styleFrom(
                foregroundColor: fg,
                padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
                minimumSize: Size.zero,
                tapTargetSize: MaterialTapTargetSize.shrinkWrap,
              ),
              child: const Text('Demo Preview', style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600)),
            ),
            const SizedBox(width: 4),
          ],
          InkWell(
            onTap: onRefresh,
            borderRadius: BorderRadius.circular(6),
            child: Padding(
              padding: const EdgeInsets.all(4),
              child: Icon(LucideIcons.refreshCw, size: 15, color: fg),
            ),
          ),
        ],
      ),
    );
  }
}

class EmptyStateCard extends StatelessWidget {
  final String title;
  final String message;
  final String? actionLabel;
  final VoidCallback? onAction;

  const EmptyStateCard({
    super.key,
    required this.title,
    required this.message,
    this.actionLabel,
    this.onAction,
  });

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.xl),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(title, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 6),
          Text(message, style: Theme.of(context).textTheme.bodyMedium),
          if (actionLabel != null && onAction != null) ...[
            const SizedBox(height: CrickSpacing.md),
            OutlinedButton(onPressed: onAction, child: Text(actionLabel!)),
          ],
        ],
      ),
    );
  }
}

class LoadingSkeletonCard extends StatelessWidget {
  final double height;
  const LoadingSkeletonCard({super.key, this.height = 120});

  @override
  Widget build(BuildContext context) {
    return Container(
      height: height,
      decoration: BoxDecoration(
        color: CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
        border: Border.all(color: CrickColors.border),
      ),
    );
  }
}
