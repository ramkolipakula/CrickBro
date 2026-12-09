import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/features/reels/reel_viewer_screen.dart';
import 'package:crickbro/features/reels/upload_reel_sheet.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ReelsScreen extends StatefulWidget {
  const ReelsScreen({super.key});

  @override
  State<ReelsScreen> createState() => _ReelsScreenState();
}

class _ReelsScreenState extends State<ReelsScreen> {
  final _pageController = PageController();
  final _searchController = TextEditingController();
  int _activeIndex = 0;
  bool _showSearch = false;

  static const _tabs = [
    ('for_you', 'For You'),
    ('following', 'Following'),
    ('trending', 'Trending'),
  ];

  static const _categories = [
    ('ALL', 'All'),
    ('HIGHLIGHTS', 'Highlights'),
    ('PLAYER_MOMENTS', 'Player Moments'),
    ('TACTICAL', 'Tactical'),
  ];

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addPostFrameCallback((_) {
      if (mounted && context.read<AppState>().reels.isEmpty) {
        context.read<AppState>().loadReels();
      }
    });
  }

  @override
  void dispose() {
    _pageController.dispose();
    _searchController.dispose();
    super.dispose();
  }

  Future<void> _openUpload() async {
    await showModalBottomSheet<bool>(
      context: context,
      isScrollControlled: true,
      backgroundColor: CrickColors.white,
      builder: (_) => const UploadReelSheet(),
    );
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final reels = state.reels;

    return SafeArea(
      child: Column(
        children: [
          Container(
            padding: const EdgeInsets.fromLTRB(
              CrickSpacing.lg,
              CrickSpacing.sm,
              CrickSpacing.md,
              CrickSpacing.xs,
            ),
            color: CrickColors.canvas,
            child: Column(
              children: [
                Row(
                  children: [
                    Expanded(
                      child: SingleChildScrollView(
                        scrollDirection: Axis.horizontal,
                        child: Row(
                          children: _tabs.map((t) {
                            final selected = state.reelsTab == t.$1;
                            return Padding(
                              padding: const EdgeInsets.only(right: CrickSpacing.md),
                              child: InkWell(
                                onTap: () {
                                  setState(() => _activeIndex = 0);
                                  state.loadReels(tab: t.$1);
                                },
                                borderRadius: BorderRadius.circular(6),
                                child: Column(
                                  children: [
                                    Padding(
                                      padding: const EdgeInsets.symmetric(
                                        horizontal: 4,
                                        vertical: 6,
                                      ),
                                      child: Text(
                                        t.$2,
                                        style: TextStyle(
                                          fontSize: 15,
                                          fontWeight: selected
                                              ? FontWeight.w600
                                              : FontWeight.w500,
                                          color: selected
                                              ? CrickColors.inkPrimary
                                              : CrickColors.inkMuted,
                                        ),
                                      ),
                                    ),
                                    Container(
                                      height: 2,
                                      width: 28,
                                      color: selected
                                          ? CrickColors.crimson
                                          : Colors.transparent,
                                    ),
                                  ],
                                ),
                              ),
                            );
                          }).toList(),
                        ),
                      ),
                    ),
                    IconButton(
                      tooltip: 'Search reels',
                      onPressed: () => setState(() => _showSearch = !_showSearch),
                      icon: Icon(
                        _showSearch ? LucideIcons.x : LucideIcons.search,
                        size: 19,
                      ),
                    ),
                    IconButton(
                      tooltip: 'Upload reel',
                      onPressed: _openUpload,
                      icon: const Icon(
                        LucideIcons.plus,
                        size: 20,
                        color: CrickColors.crimson,
                      ),
                    ),
                  ],
                ),
                if (_showSearch) ...[
                  const SizedBox(height: CrickSpacing.xs),
                  TextField(
                    controller: _searchController,
                    decoration: const InputDecoration(
                      hintText: 'Search reels or creators...',
                      prefixIcon: Icon(LucideIcons.search, size: 17),
                    ),
                    onChanged: (q) => state.loadReels(query: q.trim()),
                  ),
                ],
                const SizedBox(height: CrickSpacing.xs),
                SizedBox(
                  height: 32,
                  child: SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: _categories.map((cat) {
                        final selected = state.reelsCategory == cat.$1;
                        return Padding(
                          padding: const EdgeInsets.only(right: 8),
                          child: ChoiceChip(
                            label: Text(cat.$2),
                            selected: selected,
                            showCheckmark: false,
                            selectedColor: CrickColors.crimsonTint,
                            labelStyle: TextStyle(
                              fontSize: 12,
                              fontWeight: selected ? FontWeight.w600 : FontWeight.w500,
                              color: selected
                                  ? CrickColors.crimson
                                  : CrickColors.inkSecondary,
                            ),
                            side: BorderSide(
                              color: selected ? CrickColors.crimson : CrickColors.border,
                            ),
                            backgroundColor: CrickColors.white,
                            onSelected: (_) => state.loadReels(category: cat.$1),
                          ),
                        );
                      }).toList(),
                    ),
                  ),
                ),
              ],
            ),
          ),
          Expanded(
            child: state.reelsLoading && reels.isEmpty
                ? const Center(
                    child: CircularProgressIndicator(color: CrickColors.crimson),
                  )
                : reels.isEmpty
                    ? Center(
                        child: Padding(
                          padding: const EdgeInsets.all(CrickSpacing.lg),
                          child: EmptyStateCard(
                            title: 'No reels match this filter',
                            message:
                                'Switch tabs or clear your search filter to explore cricket highlights and tactical reels.',
                            actionLabel: 'Reset filters',
                            onAction: () {
                              _searchController.clear();
                              state.loadReels(
                                tab: 'for_you',
                                category: 'ALL',
                                query: '',
                              );
                            },
                          ),
                        ),
                      )
                    : PageView.builder(
                        controller: _pageController,
                        scrollDirection: Axis.vertical,
                        itemCount: reels.length,
                        onPageChanged: (idx) => setState(() => _activeIndex = idx),
                        itemBuilder: (_, i) => ReelStageCard(
                          reel: reels[i],
                          isActive: i == _activeIndex,
                          onSelectReel: (selected) {
                            final idx = reels.indexWhere((r) => r.id == selected.id);
                            if (idx >= 0) {
                              _pageController.jumpToPage(idx);
                            } else {
                              Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => ReelViewerScreen(reel: selected),
                                ),
                              );
                            }
                          },
                        ),
                      ),
          ),
        ],
      ),
    );
  }
}
