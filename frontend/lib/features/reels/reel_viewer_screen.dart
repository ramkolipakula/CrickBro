import 'dart:async';

import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/features/reels/creator_profile_sheet.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ReelStageCard extends StatefulWidget {
  final ReelModel reel;
  final bool isActive;
  final ValueChanged<ReelModel>? onSelectReel;

  const ReelStageCard({
    super.key,
    required this.reel,
    required this.isActive,
    this.onSelectReel,
  });

  @override
  State<ReelStageCard> createState() => _ReelStageCardState();
}

class _ReelStageCardState extends State<ReelStageCard> {
  bool _playing = true;
  bool _muted = false;
  bool _showLikePop = false;
  double _progress = 0.28;
  Timer? _ticker;

  @override
  void initState() {
    super.initState();
    _syncTicker();
  }

  @override
  void didUpdateWidget(covariant ReelStageCard oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.isActive != widget.isActive) {
      _syncTicker();
    }
  }

  void _syncTicker() {
    _ticker?.cancel();
    if (!widget.isActive || !_playing) return;
    _ticker = Timer.periodic(const Duration(milliseconds: 500), (_) {
      if (!mounted) return;
      final step = 0.5 / widget.reel.durationSeconds.clamp(6, 120);
      setState(() {
        _progress = (_progress + step);
        if (_progress >= 1.0) _progress = 0.0;
      });
    });
  }

  @override
  void dispose() {
    _ticker?.cancel();
    super.dispose();
  }

  void _togglePlay() {
    setState(() => _playing = !_playing);
    _syncTicker();
  }

  void _handleDoubleTap() {
    final state = context.read<AppState>();
    if (!widget.reel.liked) {
      state.toggleLikeReel(widget.reel);
    }
    setState(() => _showLikePop = true);
    Future<void>.delayed(const Duration(milliseconds: 550), () {
      if (mounted) setState(() => _showLikePop = false);
    });
  }

  String _formatCount(int n) {
    if (n >= 1000000) return '${(n / 1000000).toStringAsFixed(1)}M';
    if (n >= 1000) return '${(n / 1000).toStringAsFixed(1)}K';
    return '$n';
  }

  String _formatDuration(int secs) {
    final m = secs ~/ 60;
    final s = secs % 60;
    return '$m:${s.toString().padLeft(2, '0')}';
  }

  Future<void> _openComments() async {
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: CrickColors.white,
      builder: (_) => _ReelCommentsSheet(reel: widget.reel),
    );
  }

  Future<void> _openCreator() async {
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      backgroundColor: CrickColors.white,
      builder: (_) => CreatorProfileSheet(
        seedReel: widget.reel,
        onSelectReel: widget.onSelectReel,
      ),
    );
  }

  Future<void> _handleShare() async {
    await context.read<AppState>().shareReel(widget.reel);
    await Clipboard.setData(
      ClipboardData(text: 'https://crickbro.app/reels/${widget.reel.id}'),
    );
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text('Shared "${widget.reel.title}" · link copied.'),
        behavior: SnackBarBehavior.floating,
      ),
    );
  }

  Future<void> _handleReport() async {
    final reason = await showDialog<String>(
      context: context,
      builder: (ctx) => SimpleDialog(
        backgroundColor: CrickColors.white,
        title: const Text('Report reel'),
        children: [
          for (final r in const [
            'Misleading match claim',
            'Spam or unrelated content',
            'Abusive language',
          ])
            SimpleDialogOption(
              onPressed: () => Navigator.of(ctx).pop(r),
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 6),
                child: Text(r),
              ),
            ),
        ],
      ),
    );
    if (reason == null || !mounted) return;
    try {
      await context.read<AppState>().api.reportReel(widget.reel.id, reason);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Report recorded for moderation review.')),
      );
    } catch (e) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Could not submit report: $e')),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final reel = widget.reel;
    final elapsedSec = (_progress * reel.durationSeconds).round();

    return Padding(
      padding: const EdgeInsets.fromLTRB(
        CrickSpacing.md,
        CrickSpacing.xs,
        CrickSpacing.md,
        CrickSpacing.md,
      ),
      child: CrickCard(
        borderRadius: CrickSpacing.radiusHero,
        child: Stack(
          fit: StackFit.expand,
          children: [
            GestureDetector(
              onTap: _togglePlay,
              onDoubleTap: _handleDoubleTap,
              child: Image.asset(reel.assetPath, fit: BoxFit.cover),
            ),
            // Legibility gradient strictly behind bottom caption
            Positioned(
              left: 0,
              right: 0,
              bottom: 0,
              height: 230,
              child: IgnorePointer(
                child: DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        Colors.transparent,
                        CrickColors.inkPrimary.withValues(alpha: 0.78),
                      ],
                    ),
                  ),
                ),
              ),
            ),
            // Top playback & category controls
            Positioned(
              top: CrickSpacing.md,
              left: CrickSpacing.md,
              right: CrickSpacing.md,
              child: Row(
                children: [
                  Container(
                    padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                    decoration: BoxDecoration(
                      color: CrickColors.white.withValues(alpha: 0.92),
                      borderRadius: BorderRadius.circular(20),
                      border: Border.all(color: CrickColors.border),
                    ),
                    child: Text(
                      reel.matchTag,
                      style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: CrickColors.inkPrimary,
                      ),
                    ),
                  ),
                  const Spacer(),
                  _LightPillIconButton(
                    tooltip: _playing ? 'Pause' : 'Play',
                    icon: _playing ? LucideIcons.pause : LucideIcons.play,
                    onPressed: _togglePlay,
                  ),
                  const SizedBox(width: 8),
                  _LightPillIconButton(
                    tooltip: _muted ? 'Unmute' : 'Mute',
                    icon: _muted ? LucideIcons.volumeX : LucideIcons.volume2,
                    onPressed: () => setState(() => _muted = !_muted),
                  ),
                ],
              ),
            ),
            if (!_playing)
              Center(
                child: GestureDetector(
                  onTap: _togglePlay,
                  child: Container(
                    width: 60,
                    height: 60,
                    decoration: BoxDecoration(
                      color: CrickColors.white.withValues(alpha: 0.94),
                      shape: BoxShape.circle,
                      border: Border.all(color: CrickColors.border),
                    ),
                    child: const Icon(
                      LucideIcons.play,
                      size: 26,
                      color: CrickColors.crimson,
                    ),
                  ),
                ),
              ),
            if (_showLikePop)
              Center(
                child: Container(
                  padding: const EdgeInsets.all(16),
                  decoration: BoxDecoration(
                    color: CrickColors.white.withValues(alpha: 0.92),
                    shape: BoxShape.circle,
                  ),
                  child: const Icon(
                    LucideIcons.heart,
                    size: 36,
                    color: CrickColors.crimson,
                  ),
                ),
              ),
            // Right action rail
            Positioned(
              right: CrickSpacing.md,
              bottom: 62,
              child: Column(
                children: [
                  _ReelActionButton(
                    tooltip: 'Like reel',
                    icon: LucideIcons.heart,
                    label: _formatCount(reel.likesCount),
                    active: reel.liked,
                    onPressed: () => context.read<AppState>().toggleLikeReel(reel),
                  ),
                  const SizedBox(height: 12),
                  _ReelActionButton(
                    tooltip: 'Comments',
                    icon: LucideIcons.messageCircle,
                    label: _formatCount(reel.commentsCount),
                    onPressed: _openComments,
                  ),
                  const SizedBox(height: 12),
                  _ReelActionButton(
                    tooltip: 'Save reel',
                    icon: LucideIcons.bookmark,
                    label: reel.saved ? 'Saved' : 'Save',
                    active: reel.saved,
                    onPressed: () => context.read<AppState>().toggleSaveReel(reel),
                  ),
                  const SizedBox(height: 12),
                  _ReelActionButton(
                    tooltip: 'Share reel',
                    icon: LucideIcons.share2,
                    label: _formatCount(reel.sharesCount),
                    onPressed: _handleShare,
                  ),
                  const SizedBox(height: 12),
                  _ReelActionButton(
                    tooltip: 'Report reel',
                    icon: LucideIcons.flag,
                    label: 'Report',
                    onPressed: _handleReport,
                  ),
                ],
              ),
            ),
            // Bottom creator metadata + playback scrubber
            Positioned(
              left: CrickSpacing.lg,
              right: 76,
              bottom: 42,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  InkWell(
                    onTap: _openCreator,
                    child: Row(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        CircleAvatar(
                          radius: 16,
                          backgroundColor: CrickColors.white,
                          child: Text(
                            reel.creatorInitials,
                            style: const TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w700,
                              color: CrickColors.crimson,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Flexible(
                          child: Text(
                            reel.creatorName,
                            maxLines: 1,
                            overflow: TextOverflow.ellipsis,
                            style: const TextStyle(
                              color: CrickColors.white,
                              fontSize: 14,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                        const SizedBox(width: 8),
                        Container(
                          padding: const EdgeInsets.symmetric(
                            horizontal: 8,
                            vertical: 3,
                          ),
                          decoration: BoxDecoration(
                            color: reel.followingCreator
                                ? CrickColors.white.withValues(alpha: 0.92)
                                : CrickColors.crimson,
                            borderRadius: BorderRadius.circular(12),
                          ),
                          child: Text(
                            reel.followingCreator ? 'Following' : 'Follow',
                            style: TextStyle(
                              fontSize: 11,
                              fontWeight: FontWeight.w600,
                              color: reel.followingCreator
                                  ? CrickColors.inkPrimary
                                  : CrickColors.white,
                            ),
                          ),
                        ),
                      ],
                    ),
                  ),
                  const SizedBox(height: 10),
                  Text(
                    reel.title,
                    style: const TextStyle(
                      color: CrickColors.white,
                      fontSize: 16,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    reel.caption,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      color: CrickColors.white.withValues(alpha: 0.88),
                      fontSize: 13,
                    ),
                  ),
                ],
              ),
            ),
            Positioned(
              left: CrickSpacing.md,
              right: CrickSpacing.md,
              bottom: 10,
              child: Row(
                children: [
                  Expanded(
                    child: SliderTheme(
                      data: SliderTheme.of(context).copyWith(
                        trackHeight: 3,
                        thumbShape: const RoundSliderThumbShape(enabledThumbRadius: 5),
                        overlayShape: const RoundSliderOverlayShape(overlayRadius: 10),
                      ),
                      child: Slider(
                        value: _progress.clamp(0.0, 1.0),
                        activeColor: CrickColors.crimson,
                        inactiveColor: CrickColors.white.withValues(alpha: 0.35),
                        onChanged: (v) => setState(() => _progress = v),
                      ),
                    ),
                  ),
                  const SizedBox(width: 6),
                  Text(
                    '${_formatDuration(elapsedSec)} / ${_formatDuration(reel.durationSeconds)}',
                    style: CrickTextStyles.tabularStyle(
                      const TextStyle(
                        color: CrickColors.white,
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _LightPillIconButton extends StatelessWidget {
  final String tooltip;
  final IconData icon;
  final VoidCallback onPressed;

  const _LightPillIconButton({
    required this.tooltip,
    required this.icon,
    required this.onPressed,
  });

  @override
  Widget build(BuildContext context) {
    return Material(
      color: CrickColors.white.withValues(alpha: 0.92),
      shape: const CircleBorder(side: BorderSide(color: CrickColors.border)),
      child: IconButton(
        tooltip: tooltip,
        constraints: const BoxConstraints(minWidth: 38, minHeight: 38),
        padding: EdgeInsets.zero,
        onPressed: onPressed,
        icon: Icon(icon, size: 17, color: CrickColors.inkPrimary),
      ),
    );
  }
}

class _ReelActionButton extends StatelessWidget {
  final String tooltip;
  final IconData icon;
  final String label;
  final bool active;
  final VoidCallback onPressed;

  const _ReelActionButton({
    required this.tooltip,
    required this.icon,
    required this.label,
    this.active = false,
    required this.onPressed,
  });

  @override
  Widget build(BuildContext context) {
    return Column(
      children: [
        Material(
          color: active
              ? CrickColors.crimson
              : CrickColors.white.withValues(alpha: 0.94),
          shape: CircleBorder(
            side: BorderSide(
              color: active ? CrickColors.crimson : CrickColors.border,
            ),
          ),
          child: IconButton(
            tooltip: tooltip,
            constraints: const BoxConstraints(minWidth: 42, minHeight: 42),
            padding: EdgeInsets.zero,
            onPressed: onPressed,
            icon: Icon(
              icon,
              size: 19,
              color: active ? CrickColors.white : CrickColors.inkPrimary,
            ),
          ),
        ),
        const SizedBox(height: 3),
        Container(
          padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 1),
          decoration: BoxDecoration(
            color: CrickColors.white.withValues(alpha: 0.90),
            borderRadius: BorderRadius.circular(8),
          ),
          child: Text(
            label,
            style: CrickTextStyles.tabularStyle(
              TextStyle(
                fontSize: 11,
                fontWeight: FontWeight.w600,
                color: active ? CrickColors.crimson : CrickColors.inkPrimary,
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _ReelCommentsSheet extends StatefulWidget {
  final ReelModel reel;

  const _ReelCommentsSheet({required this.reel});

  @override
  State<_ReelCommentsSheet> createState() => _ReelCommentsSheetState();
}

class _ReelCommentsSheetState extends State<_ReelCommentsSheet> {
  final _controller = TextEditingController();
  List<ReelCommentModel> _comments = [];
  bool _loading = true;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final api = context.read<AppState>().api;
    if (!widget.reel.id.startsWith('sample-')) {
      try {
        final list = await api.fetchReelComments(widget.reel.id);
        if (mounted) {
          setState(() {
            _comments = list;
            _loading = false;
          });
          return;
        }
      } catch (_) {}
    }
    if (mounted) {
      setState(() {
        _comments = const [
          ReelCommentModel(
            id: 'c1',
            authorName: 'Meera Nair',
            body: 'Clean head position and effortless balance through the shot.',
          ),
          ReelCommentModel(
            id: 'c2',
            authorName: 'Devansh Patel',
            body: 'That pickup length changed the momentum of the over.',
          ),
        ];
        _loading = false;
      });
    }
  }

  Future<void> _submit() async {
    final body = _controller.text.trim();
    if (body.isEmpty) return;
    _controller.clear();
    final state = context.read<AppState>();
    if (!widget.reel.id.startsWith('sample-')) {
      try {
        final posted = await state.api.postReelComment(
          widget.reel.id,
          authorName: state.preferences.displayName,
          body: body,
        );
        if (mounted) {
          setState(() => _comments = [posted, ..._comments]);
          return;
        }
      } catch (_) {}
    }
    if (mounted) {
      setState(() {
        _comments = [
          ReelCommentModel(
            id: 'local-${DateTime.now().millisecondsSinceEpoch}',
            authorName: state.preferences.displayName,
            body: body,
          ),
          ..._comments,
        ];
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          CrickSpacing.lg,
          CrickSpacing.md,
          CrickSpacing.lg,
          MediaQuery.of(context).viewInsets.bottom + CrickSpacing.lg,
        ),
        child: SizedBox(
          height: 380,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text('Comments', style: Theme.of(context).textTheme.titleMedium),
                  Text(
                    '${_comments.length} replies',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Expanded(
                child: _loading
                    ? const Center(
                        child: CircularProgressIndicator(color: CrickColors.crimson),
                      )
                    : _comments.isEmpty
                        ? const Center(child: Text('Start the conversation.'))
                        : ListView.separated(
                            itemCount: _comments.length,
                            separatorBuilder: (_, _) => const SizedBox(height: 10),
                            itemBuilder: (_, i) {
                              final c = _comments[i];
                              return Row(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  CircleAvatar(
                                    radius: 15,
                                    backgroundColor: CrickColors.secondarySurface,
                                    child: Text(
                                      c.authorName.isEmpty
                                          ? 'F'
                                          : c.authorName[0].toUpperCase(),
                                      style: const TextStyle(
                                        fontSize: 12,
                                        fontWeight: FontWeight.w600,
                                        color: CrickColors.inkPrimary,
                                      ),
                                    ),
                                  ),
                                  const SizedBox(width: 10),
                                  Expanded(
                                    child: Column(
                                      crossAxisAlignment: CrossAxisAlignment.start,
                                      children: [
                                        Text(
                                          c.authorName,
                                          style: const TextStyle(
                                            fontSize: 12,
                                            fontWeight: FontWeight.w600,
                                          ),
                                        ),
                                        const SizedBox(height: 2),
                                        Text(
                                          c.body,
                                          style: Theme.of(context).textTheme.bodyMedium,
                                        ),
                                      ],
                                    ),
                                  ),
                                ],
                              );
                            },
                          ),
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      key: const Key('reel_comment_input'),
                      controller: _controller,
                      decoration: const InputDecoration(
                        hintText: 'Add a comment...',
                      ),
                      onSubmitted: (_) => _submit(),
                    ),
                  ),
                  const SizedBox(width: 8),
                  IconButton.filled(
                    key: const Key('reel_comment_submit'),
                    style: IconButton.styleFrom(
                      backgroundColor: CrickColors.crimson,
                      foregroundColor: CrickColors.white,
                    ),
                    onPressed: _submit,
                    icon: const Icon(LucideIcons.send, size: 17),
                  ),
                ],
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class ReelViewerScreen extends StatelessWidget {
  final ReelModel reel;

  const ReelViewerScreen({super.key, required this.reel});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(reel.creatorName)),
      body: ReelStageCard(reel: reel, isActive: true),
    );
  }
}
