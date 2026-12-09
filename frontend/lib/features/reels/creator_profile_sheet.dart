import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class CreatorProfileSheet extends StatefulWidget {
  final ReelModel seedReel;
  final ValueChanged<ReelModel>? onSelectReel;

  const CreatorProfileSheet({
    super.key,
    required this.seedReel,
    this.onSelectReel,
  });

  @override
  State<CreatorProfileSheet> createState() => _CreatorProfileSheetState();
}

class _CreatorProfileSheetState extends State<CreatorProfileSheet> {
  CreatorProfileModel? _profile;
  bool _loading = true;
  bool _following = false;
  int _followers = 0;

  @override
  void initState() {
    super.initState();
    _following = widget.seedReel.followingCreator;
    _followers = 14200;
    _load();
  }

  Future<void> _load() async {
    final state = context.read<AppState>();
    try {
      final fetched = await state.api.fetchCreator(
        widget.seedReel.creatorHandle,
        state.clientId,
      );
      if (mounted) {
        setState(() {
          _profile = fetched;
          _following = fetched.following;
          _followers = fetched.followersCount;
          _loading = false;
        });
        return;
      }
    } catch (_) {}

    if (mounted) {
      final localReels = state.reels
          .where((r) => r.creatorHandle == widget.seedReel.creatorHandle)
          .toList();
      setState(() {
        _profile = CreatorProfileModel(
          name: widget.seedReel.creatorName,
          handle: widget.seedReel.creatorHandle,
          initials: widget.seedReel.creatorInitials,
          bio: 'Cricket tactician & short-form analyst on CrickBro.',
          followersCount: _followers,
          following: _following,
          reels: localReels.isNotEmpty ? localReels : [widget.seedReel],
        );
        _loading = false;
      });
    }
  }

  Future<void> _toggleFollow() async {
    final nextFollowing = !_following;
    setState(() {
      _following = nextFollowing;
      _followers = (_followers + (nextFollowing ? 1 : -1)).clamp(0, 99999999);
    });
    final state = context.read<AppState>();
    try {
      final updated = await state.api.toggleFollowCreator(
        widget.seedReel.creatorHandle,
        state.clientId,
      );
      if (mounted) {
        setState(() {
          _profile = updated;
          _following = updated.following;
          _followers = updated.followersCount;
        });
      }
    } catch (_) {
      // Optimistic state kept for sample/offline mode
    }
    await state.loadReels();
  }

  String _fmtCount(int n) {
    if (n >= 1000000) return '${(n / 1000000).toStringAsFixed(1)}M';
    if (n >= 1000) return '${(n / 1000).toStringAsFixed(1)}K';
    return '$n';
  }

  @override
  Widget build(BuildContext context) {
    final prof = _profile;
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.fromLTRB(
          CrickSpacing.lg,
          CrickSpacing.md,
          CrickSpacing.lg,
          CrickSpacing.xxl,
        ),
        child: _loading || prof == null
            ? const SizedBox(
                height: 200,
                child: Center(
                  child: CircularProgressIndicator(color: CrickColors.crimson),
                ),
              )
            : Column(
                mainAxisSize: MainAxisSize.min,
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      CircleAvatar(
                        radius: 26,
                        backgroundColor: CrickColors.crimsonTint,
                        child: Text(
                          prof.initials,
                          style: const TextStyle(
                            color: CrickColors.crimson,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                      const SizedBox(width: CrickSpacing.md),
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              prof.name,
                              style: Theme.of(context).textTheme.titleMedium,
                            ),
                            Text(
                              '@${prof.handle}',
                              style: Theme.of(context).textTheme.bodySmall,
                            ),
                          ],
                        ),
                      ),
                      _following
                          ? OutlinedButton.icon(
                              onPressed: _toggleFollow,
                              icon: const Icon(LucideIcons.userCheck, size: 16),
                              label: const Text('Following'),
                            )
                          : FilledButton(
                              onPressed: _toggleFollow,
                              child: const Text('Follow'),
                            ),
                    ],
                  ),
                  const SizedBox(height: CrickSpacing.md),
                  Text(prof.bio, style: Theme.of(context).textTheme.bodyMedium),
                  const SizedBox(height: CrickSpacing.md),
                  Row(
                    children: [
                      StatusPill(
                        label: '${_fmtCount(_followers)} followers',
                        crimsonSoft: true,
                      ),
                      const SizedBox(width: CrickSpacing.sm),
                      StatusPill(label: '${prof.reels.length} reels'),
                    ],
                  ),
                  const SizedBox(height: CrickSpacing.lg),
                  Text(
                    'Recent reels',
                    style: Theme.of(context).textTheme.titleSmall,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  SizedBox(
                    height: 112,
                    child: ListView.separated(
                      scrollDirection: Axis.horizontal,
                      itemCount: prof.reels.length,
                      separatorBuilder: (_, _) => const SizedBox(width: CrickSpacing.sm),
                      itemBuilder: (_, i) {
                        final r = prof.reels[i];
                        return SizedBox(
                          width: 156,
                          child: CrickCard(
                            onTap: () {
                              Navigator.of(context).pop();
                              widget.onSelectReel?.call(r);
                            },
                            child: Stack(
                              fit: StackFit.expand,
                              children: [
                                Image.asset(r.assetPath, fit: BoxFit.cover),
                                Container(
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
                                Padding(
                                  padding: const EdgeInsets.all(8),
                                  child: Align(
                                    alignment: Alignment.bottomLeft,
                                    child: Text(
                                      r.title,
                                      maxLines: 2,
                                      overflow: TextOverflow.ellipsis,
                                      style: const TextStyle(
                                        color: CrickColors.white,
                                        fontSize: 11,
                                        fontWeight: FontWeight.w600,
                                      ),
                                    ),
                                  ),
                                ),
                              ],
                            ),
                          ),
                        );
                      },
                    ),
                  ),
                ],
              ),
      ),
    );
  }
}
