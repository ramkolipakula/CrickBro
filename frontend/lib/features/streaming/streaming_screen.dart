import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/features/streaming/fan_connect_panel.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class StreamingScreen extends StatefulWidget {
  final ValueChanged<WatchAlongStreamModel> onOpenStreamPlayer;
  final VoidCallback onOpenHighlights;

  const StreamingScreen({
    super.key,
    required this.onOpenStreamPlayer,
    required this.onOpenHighlights,
  });

  @override
  State<StreamingScreen> createState() => _StreamingScreenState();
}

class _StreamingScreenState extends State<StreamingScreen> {
  int _sectionIndex = 0; // 0 = Fan Connect, 1 = Watch Live

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted) {
        final state = context.read<AppState>();
        if (state.streamingHub == null && !state.streamingHubLoading && state.streamingHubError == null) {
          state.loadStreamingHub();
        }
      }
    });
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final hub = state.streamingHub;

    return SafeArea(
      child: Column(
        children: [
          Padding(
            padding: const EdgeInsets.fromLTRB(
              CrickSpacing.lg,
              CrickSpacing.md,
              CrickSpacing.lg,
              CrickSpacing.sm,
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Streaming', style: Theme.of(context).textTheme.headlineMedium),
                const SizedBox(height: CrickSpacing.sm),
                SegmentedTabs(
                  tabs: const ['Fan Connect', 'Watch Live'],
                  selectedIndex: _sectionIndex,
                  onChanged: (idx) => setState(() => _sectionIndex = idx),
                ),
              ],
            ),
          ),
          Expanded(
            child: _sectionIndex == 0
                ? const FanConnectPanel()
                : _buildWatchLiveView(context, state, hub),
          ),
        ],
      ),
    );
  }

  Widget _buildWatchLiveView(
    BuildContext context,
    AppState state,
    StreamingHubModel? hub,
  ) {
    if (state.streamingHubLoading) {
      return const Center(
        child: CircularProgressIndicator(color: CrickColors.crimson),
      );
    }
    if (state.streamingHubError != null) {
      return ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Streaming hub unavailable', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.sm),
                Text(state.streamingHubError!, style: Theme.of(context).textTheme.bodyMedium),
                const SizedBox(height: CrickSpacing.md),
                OutlinedButton.icon(
                  onPressed: () => state.loadStreamingHub(),
                  icon: const Icon(LucideIcons.refreshCw, size: 15),
                  label: const Text('Retry'),
                ),
              ],
            ),
          ),
        ],
      );
    }
    if (hub == null) {
      return const Padding(
        padding: EdgeInsets.all(CrickSpacing.lg),
        child: EmptyStateCard(
          title: 'No streams loaded',
          message: 'Live streams and highlights will appear once the backend responds.',
        ),
      );
    }

    return ListView(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      children: [
        if (hub.infrastructureNote.isNotEmpty) ...[
          Container(
            padding: const EdgeInsets.all(10),
            margin: const EdgeInsets.only(bottom: CrickSpacing.md),
            decoration: BoxDecoration(
              color: CrickColors.secondarySurface,
              borderRadius: BorderRadius.circular(8),
            ),
            child: Text(
              hub.infrastructureNote,
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ),
        ],
        const SectionHeader(title: 'Watch Along Live'),
        const SizedBox(height: CrickSpacing.sm),
        ...hub.liveStreams.map(
          (stream) => Padding(
            padding: const EdgeInsets.only(bottom: CrickSpacing.md),
            child: CrickCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  SizedBox(
                    height: 176,
                    width: double.infinity,
                    child: Stack(
                      fit: StackFit.expand,
                      children: [
                        Image.asset(stream.assetPath, fit: BoxFit.cover),
                        Positioned(
                          top: 12,
                          left: 12,
                          child: StatusPill(
                            label: stream.live ? 'LIVE' : 'UPCOMING',
                            crimsonSolid: stream.live,
                          ),
                        ),
                      ],
                    ),
                  ),
                  Padding(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Row(
                      children: [
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                stream.title,
                                style: Theme.of(context).textTheme.titleMedium,
                              ),
                              const SizedBox(height: 4),
                              Text(
                                stream.subtitle,
                                style: Theme.of(context).textTheme.bodySmall,
                              ),
                            ],
                          ),
                        ),
                        const SizedBox(width: 12),
                        FilledButton(
                          onPressed: () => widget.onOpenStreamPlayer(stream),
                          child: const Text('Watch Now'),
                        ),
                      ],
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        SectionHeader(
          title: 'Match Highlights',
          actionLabel: 'View all',
          onAction: widget.onOpenHighlights,
        ),
        const SizedBox(height: CrickSpacing.sm),
        if (hub.highlights.isEmpty)
          const CrickCard(
            padding: EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'No match highlights published',
                  style: TextStyle(fontWeight: FontWeight.w600),
                ),
                SizedBox(height: 4),
                Text(
                  'Video highlights require configured media storage / LiveKit credentials.',
                  style: TextStyle(fontSize: 13, color: CrickColors.inkSecondary),
                ),
              ],
            ),
          ),
        ...hub.highlights.map(
          (h) => Padding(
            padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
            child: CrickCard(
              onTap: widget.onOpenHighlights,
              padding: const EdgeInsets.all(CrickSpacing.md),
              child: Row(
                children: [
                  ClipRRect(
                    borderRadius: BorderRadius.circular(8),
                    child: Image.asset(
                      h.assetPath,
                      width: 96,
                      height: 60,
                      fit: BoxFit.cover,
                    ),
                  ),
                  const SizedBox(width: CrickSpacing.md),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          h.title,
                          style: const TextStyle(fontWeight: FontWeight.w600),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          '${h.category} · ${h.duration} · ${h.viewsLabel}',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                  ),
                  const Icon(
                    LucideIcons.play,
                    size: 16,
                    color: CrickColors.crimson,
                  ),
                ],
              ),
            ),
          ),
        ),
      ],
    );
  }
}
