import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/team_badge.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class FixturesScreen extends StatefulWidget {
  final ValueChanged<MatchSummaryModel> onOpenMatch;

  const FixturesScreen({super.key, required this.onOpenMatch});

  @override
  State<FixturesScreen> createState() => _FixturesScreenState();
}

class _FixturesScreenState extends State<FixturesScreen> {
  int _tabIndex = 0; // 0: Today, 1: Upcoming, 2: Results
  int _dayOffset = 0;
  String _formatFilter = 'ALL';

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final List<MatchSummaryModel> base;
    if (_tabIndex == 0) {
      base = [...state.liveMatches, ...state.upcomingMatches];
    } else if (_tabIndex == 1) {
      base = state.upcomingMatches;
    } else {
      base = [...state.completedMatches, ...state.localArchiveMatches];
    }

    final filtered = base.where((m) {
      if (_formatFilter != 'ALL' &&
          m.format.toUpperCase() != _formatFilter.toUpperCase()) {
        return false;
      }
      return true;
    }).toList();

    final dateLabel = _formatDateOffset(_dayOffset);

    return Scaffold(
      appBar: AppBar(
        title: const Text('Fixtures'),
        actions: [
          PopupMenuButton<String>(
            icon: const Icon(LucideIcons.slidersHorizontal, size: 20),
            onSelected: (v) => setState(() => _formatFilter = v),
            itemBuilder: (_) => const [
              PopupMenuItem(value: 'ALL', child: Text('All formats')),
              PopupMenuItem(value: 'T20', child: Text('T20')),
              PopupMenuItem(value: 'ODI', child: Text('ODI')),
              PopupMenuItem(value: 'TEST', child: Text('Test')),
            ],
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          SegmentedTabs(
            tabs: const ['Today', 'Upcoming', 'Results'],
            selectedIndex: _tabIndex,
            onChanged: (idx) => setState(() => _tabIndex = idx),
          ),
          const SizedBox(height: CrickSpacing.lg),
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              IconButton(
                onPressed: () => setState(() => _dayOffset--),
                icon: const Icon(LucideIcons.chevronLeft, size: 20),
              ),
              Text(
                dateLabel,
                style: const TextStyle(
                  fontSize: 13,
                  fontWeight: FontWeight.w600,
                  letterSpacing: 0.4,
                  color: CrickColors.inkPrimary,
                ),
              ),
              IconButton(
                onPressed: () => setState(() => _dayOffset++),
                icon: const Icon(LucideIcons.chevronRight, size: 20),
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.lg),
          if (filtered.isEmpty)
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.xl),
              child: Text(
                'No fixtures match the selected tab and format filter.',
                style: Theme.of(context).textTheme.bodyMedium,
              ),
            )
          else
            CrickCard(
              child: Column(
                children: List.generate(filtered.length, (i) {
                  final m = filtered[i];
                  final t1 = m.teams.isNotEmpty
                      ? m.teams[0]
                      : const TeamBadgeModel(name: 'Team A', shortName: 'TA');
                  final t2 = m.teams.length > 1
                      ? m.teams[1]
                      : const TeamBadgeModel(name: 'Team B', shortName: 'TB');

                  return Column(
                    children: [
                      if (i > 0) const Divider(),
                      InkWell(
                        onTap: () => widget.onOpenMatch(m),
                        child: Padding(
                          padding: const EdgeInsets.all(CrickSpacing.lg),
                          child: Row(
                            children: [
                              Expanded(
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Row(
                                      children: [
                                        TeamBadge(
                                          teamName: t1.name,
                                          shortName: t1.shortName,
                                          logoUrl: t1.logoUrl,
                                        ),
                                        const SizedBox(width: 8),
                                        Flexible(
                                          child: Text(
                                            t1.name,
                                            style: const TextStyle(
                                              fontSize: 14,
                                              fontWeight: FontWeight.w500,
                                            ),
                                            overflow: TextOverflow.ellipsis,
                                          ),
                                        ),
                                        const Padding(
                                          padding: EdgeInsets.symmetric(horizontal: 6),
                                          child: Text(
                                            'vs',
                                            style: TextStyle(
                                              fontSize: 12,
                                              color: CrickColors.inkMuted,
                                            ),
                                          ),
                                        ),
                                        TeamBadge(
                                          teamName: t2.name,
                                          shortName: t2.shortName,
                                          logoUrl: t2.logoUrl,
                                        ),
                                        const SizedBox(width: 8),
                                        Flexible(
                                          child: Text(
                                            t2.name,
                                            style: const TextStyle(
                                              fontSize: 14,
                                              fontWeight: FontWeight.w500,
                                            ),
                                            overflow: TextOverflow.ellipsis,
                                          ),
                                        ),
                                      ],
                                    ),
                                    const SizedBox(height: CrickSpacing.md),
                                    Text(
                                      '${m.format} · ${m.statusText}',
                                      style: const TextStyle(
                                        fontSize: 14,
                                        fontWeight: FontWeight.w500,
                                      ),
                                    ),
                                    if (m.venue != null) ...[
                                      const SizedBox(height: 2),
                                      Text(
                                        m.venue!,
                                        style: Theme.of(context).textTheme.bodySmall,
                                      ),
                                    ],
                                  ],
                                ),
                              ),
                              const Icon(
                                LucideIcons.chevronRight,
                                size: 18,
                                color: CrickColors.inkMuted,
                              ),
                            ],
                          ),
                        ),
                      ),
                    ],
                  );
                }),
              ),
            ),
        ],
      ),
    );
  }

  String _formatDateOffset(int offset) {
    final target = DateTime.now().add(Duration(days: offset));
    const weekdays = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
    const months = [
      'Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
      'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec',
    ];
    final wd = weekdays[target.weekday - 1];
    final mo = months[target.month - 1];
    return '$wd, ${target.day} $mo';
  }
}
