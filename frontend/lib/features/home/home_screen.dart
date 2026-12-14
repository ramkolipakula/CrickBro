import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/features/match_centre/create_match_sheet.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:crickbro/widgets/team_badge.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class HomeScreen extends StatefulWidget {
  final ValueChanged<MatchSummaryModel> onOpenMatchCentre;
  final ValueChanged<MatchSummaryModel> onOpenMatchPreview;
  final VoidCallback onOpenSearch;
  final VoidCallback onOpenNotifications;
  final VoidCallback onOpenSettings;
  final VoidCallback onOpenFixtures;
  final VoidCallback onOpenSeriesHub;
  final VoidCallback onOpenPointsTable;
  final VoidCallback? onOpenArchive;
  final VoidCallback? onOpenMatchups;
  final VoidCallback? onOpenCompare;
  final VoidCallback? onOpenVenues;
  final VoidCallback? onOpenPhasePartnerships;

  const HomeScreen({
    super.key,
    required this.onOpenMatchCentre,
    required this.onOpenMatchPreview,
    required this.onOpenSearch,
    required this.onOpenNotifications,
    required this.onOpenSettings,
    required this.onOpenFixtures,
    required this.onOpenSeriesHub,
    required this.onOpenPointsTable,
    this.onOpenArchive,
    this.onOpenMatchups,
    this.onOpenCompare,
    this.onOpenVenues,
    this.onOpenPhasePartnerships,
  });

  @override
  State<HomeScreen> createState() => _HomeScreenState();
}

class _HomeScreenState extends State<HomeScreen> {
  static const List<String> _filters = [
    'All',
    'Live',
    'Upcoming',
    'Completed',
    'International',
    'IPL',
    'T20',
    'ODI',
    'Test',
  ];

  String _selectedFilter = 'All';
  String _inlineSearch = '';
  final TextEditingController _searchController = TextEditingController();

  Future<void> _openCreateMatch() async {
    final created = await showCreateMatchSheet(context);
    if (created != null && mounted) {
      await context.read<AppState>().refreshHomeDashboard();
      if (!mounted) return;
      widget.onOpenMatchCentre(created.summary);
    }
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  List<MatchSummaryModel> _filterMatches(List<MatchSummaryModel> source) {
    final query = _inlineSearch.trim().toLowerCase();
    return source.where((m) {
      if (query.isNotEmpty) {
        final hits = m.name.toLowerCase().contains(query) ||
            m.seriesName.toLowerCase().contains(query) ||
            (m.venue ?? '').toLowerCase().contains(query) ||
            m.teams.any(
              (t) =>
                  t.name.toLowerCase().contains(query) ||
                  t.shortName.toLowerCase().contains(query),
            );
        if (!hits) return false;
      }

      switch (_selectedFilter) {
        case 'Live':
          return m.category == 'LIVE';
        case 'Upcoming':
          return m.category == 'UPCOMING';
        case 'Completed':
          return m.category == 'COMPLETED';
        case 'IPL':
          return m.seriesName.toLowerCase().contains('ipl') ||
              m.name.toLowerCase().contains('super kings') ||
              m.name.toLowerCase().contains('indians');
        case 'International':
          return !m.seriesName.toLowerCase().contains('ipl');
        case 'T20':
          return m.format.toUpperCase() == 'T20';
        case 'ODI':
          return m.format.toUpperCase() == 'ODI';
        case 'Test':
          return m.format.toUpperCase() == 'TEST';
        case 'All':
        default:
          return true;
      }
    }).toList();
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final unreadCount = state.notifications.where((n) => !n.read).length;
    final filtered = _filterMatches(state.allMatches);
    final liveList = filtered.where((m) => m.category == 'LIVE').toList();
    final upcomingList = filtered.where((m) => m.category == 'UPCOMING').toList();
    final completedList = filtered.where((m) => m.category == 'COMPLETED').toList();
    final featuredLive = liveList.isNotEmpty
        ? liveList.first
        : (filtered.isNotEmpty ? filtered.first : null);

    return SafeArea(
      bottom: false,
      child: RefreshIndicator(
        color: CrickColors.crimson,
        onRefresh: () => state.refreshHomeDashboard(forceRefresh: true),
        child: ListView(
          padding: const EdgeInsets.fromLTRB(
            CrickSpacing.lg,
            CrickSpacing.md,
            CrickSpacing.lg,
            CrickSpacing.xxxl,
          ),
          children: [
            _HomeHeader(
              initials: _initials(state.preferences.displayName),
              unreadCount: unreadCount,
              onCreateMatch: _openCreateMatch,
              onSearch: widget.onOpenSearch,
              onNotifications: widget.onOpenNotifications,
              onProfile: widget.onOpenSettings,
            ),
            const SizedBox(height: CrickSpacing.md),
            FeedStatusBanner(
              status: state.feedStatus,
              freshnessStatus: state.freshnessStatus,
              notice: state.statusNotice,
              hitsToday: state.hitsToday,
              hitsLimit: state.hitsLimit,
              onRefresh: () => state.refreshHomeDashboard(forceRefresh: true),
              onEnterDemoPreview: state.enterDemoPreviewMode,
            ),
            const SizedBox(height: CrickSpacing.lg),
            TextField(
              controller: _searchController,
              onChanged: (v) => setState(() => _inlineSearch = v),
              decoration: InputDecoration(
                hintText: 'Search matches, teams, series',
                prefixIcon: const Icon(
                  LucideIcons.search,
                  size: 18,
                  color: CrickColors.inkMuted,
                ),
                suffixIcon: _inlineSearch.isNotEmpty
                    ? IconButton(
                        icon: const Icon(LucideIcons.x, size: 16),
                        onPressed: () {
                          _searchController.clear();
                          setState(() => _inlineSearch = '');
                        },
                      )
                    : IconButton(
                        tooltip: 'Full cricket search',
                        icon: const Icon(
                          LucideIcons.slidersHorizontal,
                          size: 17,
                          color: CrickColors.inkMuted,
                        ),
                        onPressed: widget.onOpenSearch,
                      ),
              ),
            ),
            const SizedBox(height: CrickSpacing.md),
            SingleChildScrollView(
              scrollDirection: Axis.horizontal,
              child: Row(
                children: List.generate(_filters.length, (i) {
                  final label = _filters[i];
                  final selected = _selectedFilter == label;
                  return Padding(
                    padding: EdgeInsets.only(right: i < _filters.length - 1 ? CrickSpacing.sm : 0),
                    child: ChoiceChip(
                      label: Text(label),
                      selected: selected,
                      onSelected: (_) => setState(() => _selectedFilter = label),
                      showCheckmark: false,
                      selectedColor: CrickColors.crimson,
                      backgroundColor: CrickColors.white,
                      side: BorderSide(
                        color: selected ? CrickColors.crimson : CrickColors.border,
                      ),
                      labelStyle: TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.w500,
                        color: selected ? CrickColors.white : CrickColors.inkSecondary,
                      ),
                      padding: const EdgeInsets.symmetric(horizontal: 10),
                      shape: RoundedRectangleBorder(
                        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                      ),
                    ),
                  );
                }),
              ),
            ),
            const SizedBox(height: CrickSpacing.xl),
            if (state.feedStatus == DataFeedStatus.loading && state.allMatches.isEmpty) ...[
              const LoadingSkeletonCard(height: 240),
              const SizedBox(height: CrickSpacing.md),
              const LoadingSkeletonCard(height: 110),
            ] else ...[
              if (featuredLive != null) ...[
                SectionHeader(
                  title: featuredLive.category == 'LIVE'
                      ? 'Live match'
                      : 'Featured match',
                  actionLabel: 'Fixtures',
                  onAction: widget.onOpenFixtures,
                ),
                const SizedBox(height: CrickSpacing.md),
                _FeaturedLiveHeroCard(
                  match: featuredLive,
                  onFollowLive: () => widget.onOpenMatchCentre(featuredLive),
                ),
                const SizedBox(height: CrickSpacing.xxl),
              ],
              if (liveList.length > 1) ...[
                const SectionHeader(title: 'More live matches'),
                const SizedBox(height: CrickSpacing.md),
                ...liveList.skip(1).map(
                      (m) => Padding(
                        padding: const EdgeInsets.only(bottom: CrickSpacing.md),
                        child: MatchSummaryCard(
                          match: m,
                          onTap: () => widget.onOpenMatchCentre(m),
                        ),
                      ),
                    ),
                const SizedBox(height: CrickSpacing.lg),
              ],
              if (upcomingList.isNotEmpty) ...[
                SectionHeader(
                  title: 'Today & upcoming',
                  actionLabel: 'All fixtures',
                  onAction: widget.onOpenFixtures,
                ),
                const SizedBox(height: CrickSpacing.md),
                ...upcomingList.take(4).map(
                      (m) => Padding(
                        padding: const EdgeInsets.only(bottom: CrickSpacing.md),
                        child: MatchSummaryCard(
                          match: m,
                          onTap: () => widget.onOpenMatchPreview(m),
                        ),
                      ),
                    ),
                const SizedBox(height: CrickSpacing.lg),
              ],
              if (completedList.isNotEmpty) ...[
                const SectionHeader(title: 'Completed & archive'),
                const SizedBox(height: CrickSpacing.md),
                ...completedList.take(5).map(
                      (m) => Padding(
                        padding: const EdgeInsets.only(bottom: CrickSpacing.md),
                        child: MatchSummaryCard(
                          match: m,
                          onTap: () => widget.onOpenMatchCentre(m),
                        ),
                      ),
                    ),
                const SizedBox(height: CrickSpacing.lg),
              ],
              if (filtered.isEmpty)
                EmptyStateCard(
                  title: 'No matching fixtures',
                  message:
                      'Try clearing your search or choosing a different format filter.',
                  actionLabel: 'Reset filters',
                  onAction: () {
                    _searchController.clear();
                    setState(() {
                      _inlineSearch = '';
                      _selectedFilter = 'All';
                    });
                  },
                ),
              const SizedBox(height: CrickSpacing.md),
              const SectionHeader(title: 'Personalized for you'),
              const SizedBox(height: CrickSpacing.md),
              _PersonalizedSection(
                state: state,
                onOpenSettings: widget.onOpenSettings,
                onOpenMatchCentre: widget.onOpenMatchCentre,
              ),
              const SizedBox(height: CrickSpacing.xl),
              const SectionHeader(title: 'Your cricket briefing'),
              const SizedBox(height: CrickSpacing.md),
              _BriefingCard(
                match: featuredLive,
                onOpenMatch: featuredLive != null
                    ? () => widget.onOpenMatchCentre(featuredLive)
                    : null,
              ),
              const SizedBox(height: CrickSpacing.xl),
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton(
                      onPressed: widget.onOpenSeriesHub,
                      child: const Text('Series Hub'),
                    ),
                  ),
                  const SizedBox(width: CrickSpacing.md),
                  Expanded(
                    child: OutlinedButton(
                      onPressed: widget.onOpenPointsTable,
                      child: const Text('Points Table'),
                    ),
                  ),
                ],
              ),
              if (widget.onOpenArchive != null) ...[
                const SizedBox(height: CrickSpacing.md),
                SizedBox(
                  width: double.infinity,
                  child: OutlinedButton.icon(
                    onPressed: widget.onOpenArchive,
                    icon: const Icon(LucideIcons.database, size: 16),
                    label: const Text('Archive Explorer'),
                  ),
                ),
              ],
              if (widget.onOpenMatchups != null || widget.onOpenCompare != null) ...[
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    if (widget.onOpenMatchups != null)
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: widget.onOpenMatchups,
                          icon: const Icon(LucideIcons.swords, size: 16),
                          label: const Text('Matchups'),
                        ),
                      ),
                    if (widget.onOpenMatchups != null &&
                        widget.onOpenCompare != null)
                      const SizedBox(width: CrickSpacing.md),
                    if (widget.onOpenCompare != null)
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: widget.onOpenCompare,
                          icon: const Icon(LucideIcons.scale, size: 16),
                          label: const Text('Compare'),
                        ),
                      ),
                  ],
                ),
              ],
              if (widget.onOpenVenues != null || widget.onOpenPhasePartnerships != null) ...[
                const SizedBox(height: CrickSpacing.sm),
                Row(
                  children: [
                    if (widget.onOpenVenues != null)
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: widget.onOpenVenues,
                          icon: const Icon(LucideIcons.mapPin, size: 16),
                          label: const Text('Venues'),
                        ),
                      ),
                    if (widget.onOpenVenues != null && widget.onOpenPhasePartnerships != null)
                      const SizedBox(width: CrickSpacing.md),
                    if (widget.onOpenPhasePartnerships != null)
                      Expanded(
                        child: OutlinedButton.icon(
                          onPressed: widget.onOpenPhasePartnerships,
                          icon: const Icon(LucideIcons.barChart3, size: 16),
                          label: const Text('Phases & Stands'),
                        ),
                      ),
                  ],
                ),
              ],
            ],
          ],
        ),
      ),
    );
  }

  String _initials(String name) {
    final parts = name.trim().split(RegExp(r'\s+'));
    if (parts.isEmpty || parts.first.isEmpty) return 'AK';
    if (parts.length == 1) {
      return parts.first.substring(0, parts.first.length.clamp(0, 2)).toUpperCase();
    }
    return '${parts.first[0]}${parts[1][0]}'.toUpperCase();
  }
}

class _HomeHeader extends StatelessWidget {
  final String initials;
  final int unreadCount;
  final VoidCallback onCreateMatch;
  final VoidCallback onSearch;
  final VoidCallback onNotifications;
  final VoidCallback onProfile;

  const _HomeHeader({
    required this.initials,
    required this.unreadCount,
    required this.onCreateMatch,
    required this.onSearch,
    required this.onNotifications,
    required this.onProfile,
  });

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        Container(
          width: 10,
          height: 10,
          decoration: const BoxDecoration(
            color: CrickColors.crimson,
            shape: BoxShape.circle,
          ),
        ),
        const SizedBox(width: 8),
        const Text(
          'CrickBro',
          style: TextStyle(
            fontSize: 18,
            fontWeight: FontWeight.w700,
            letterSpacing: -0.2,
            color: CrickColors.inkPrimary,
          ),
        ),
        const Spacer(),
        IconButton(
          key: const Key('home_create_match_btn'),
          tooltip: 'New local match',
          onPressed: onCreateMatch,
          icon: const Icon(LucideIcons.plus, size: 20),
        ),
        IconButton(
          tooltip: 'Search cricket',
          onPressed: onSearch,
          icon: const Icon(LucideIcons.search, size: 20),
        ),
        Stack(
          children: [
            IconButton(
              tooltip: 'Notifications',
              onPressed: onNotifications,
              icon: const Icon(LucideIcons.bell, size: 20),
            ),
            if (unreadCount > 0)
              Positioned(
                right: 10,
                top: 10,
                child: Container(
                  width: 8,
                  height: 8,
                  decoration: const BoxDecoration(
                    color: CrickColors.crimson,
                    shape: BoxShape.circle,
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(width: 4),
        InkWell(
          onTap: onProfile,
          borderRadius: BorderRadius.circular(18),
          child: Container(
            width: 36,
            height: 36,
            alignment: Alignment.center,
            decoration: const BoxDecoration(
              color: CrickColors.secondarySurface,
              shape: BoxShape.circle,
            ),
            child: Text(
              initials,
              style: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w600,
                color: CrickColors.inkPrimary,
              ),
            ),
          ),
        ),
      ],
    );
  }
}

class _FeaturedLiveHeroCard extends StatelessWidget {
  final MatchSummaryModel match;
  final VoidCallback onFollowLive;

  const _FeaturedLiveHeroCard({
    required this.match,
    required this.onFollowLive,
  });

  @override
  Widget build(BuildContext context) {
    final topScore = match.scores.isNotEmpty ? match.scores.last : null;
    final teamLabel = topScore != null
        ? '${CricketMath.abbreviateTeam(topScore.battingTeam)} ${topScore.runs}/${topScore.wickets}'
        : match.name;
    final oversLabel =
        topScore != null ? '${topScore.overs} overs' : match.statusText;

    return CrickCard(
      onTap: onFollowLive,
      child: Column(
        children: [
          SizedBox(
            height: 216,
            width: double.infinity,
            child: Stack(
              fit: StackFit.expand,
              children: [
                Image.asset(
                  'assets/images/stadium_night.jpg',
                  fit: BoxFit.cover,
                ),
                const DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: LinearGradient(
                      begin: Alignment.topCenter,
                      end: Alignment.bottomCenter,
                      colors: [
                        Colors.transparent,
                        Color(0x55000000),
                        Color(0xC2000000),
                      ],
                    ),
                  ),
                ),
                Positioned(
                  left: CrickSpacing.lg,
                  right: CrickSpacing.lg,
                  bottom: CrickSpacing.lg,
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        match.name,
                        style: const TextStyle(
                          fontSize: 18,
                          fontWeight: FontWeight.w600,
                          color: CrickColors.white,
                        ),
                      ),
                      const SizedBox(height: 2),
                      Text(
                        '${match.format}${match.venue != null ? ' · ${match.venue}' : ''}',
                        style: TextStyle(
                          fontSize: 13,
                          color: CrickColors.white.withValues(alpha: 0.84),
                        ),
                      ),
                      const SizedBox(height: 10),
                      Text(
                        teamLabel,
                        style: CrickTextStyles.tabularStyle(
                          const TextStyle(
                            fontSize: 26,
                            fontWeight: FontWeight.w700,
                            color: CrickColors.white,
                          ),
                        ),
                      ),
                      Text(
                        oversLabel,
                        style: CrickTextStyles.tabularStyle(
                          TextStyle(
                            fontSize: 13,
                            color: CrickColors.white.withValues(alpha: 0.85),
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: SizedBox(
              width: double.infinity,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                spacing: 8,
                runSpacing: 8,
                children: [
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      StatusPill(
                        label: match.category == 'LIVE'
                            ? 'Live now'
                            : match.format,
                        crimsonSoft: match.category == 'LIVE',
                      ),
                      if (match.isSample) ...[
                        const SizedBox(width: 8),
                        const StatusPill(label: 'Sample'),
                      ],
                    ],
                  ),
                  FilledButton(
                    onPressed: onFollowLive,
                    child: Text(
                      match.category == 'LIVE' ? 'Follow live' : 'Open match',
                    ),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class MatchSummaryCard extends StatelessWidget {
  final MatchSummaryModel match;
  final VoidCallback onTap;

  const MatchSummaryCard({
    super.key,
    required this.match,
    required this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final teamA = match.teams.isNotEmpty
        ? match.teams[0]
        : TeamBadgeModel(name: match.name, shortName: 'T1');
    final teamB = match.teams.length > 1
        ? match.teams[1]
        : const TeamBadgeModel(name: 'Opponent', shortName: 'T2');

    InningsSummaryModel? scoreFor(String teamName) {
      for (final s in match.scores.reversed) {
        if (s.battingTeam.toLowerCase().contains(teamName.toLowerCase()) ||
            teamName.toLowerCase().contains(s.battingTeam.toLowerCase())) {
          return s;
        }
      }
      return null;
    }

    final sA = scoreFor(teamA.name) ?? (match.scores.isNotEmpty ? match.scores.first : null);
    final sB = scoreFor(teamB.name) ?? (match.scores.length > 1 ? match.scores[1] : null);

    double? crr;
    if (match.scores.isNotEmpty) {
      final latest = match.scores.last;
      if (latest.legalBalls > 0) {
        crr = CricketMath.computeCurrentRunRate(latest.runs, latest.legalBalls);
      }
    }

    return CrickCard(
      onTap: onTap,
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              StatusPill(
                label: match.category == 'LIVE' ? 'Live' : match.format,
                crimsonSolid: match.category == 'LIVE',
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  match.seriesName,
                  style: Theme.of(context).textTheme.bodySmall,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              if (match.isSample)
                const StatusPill(label: 'Sample')
              else if (match.isLocal)
                const StatusPill(label: 'Archive'),
            ],
          ),
          const SizedBox(height: CrickSpacing.md),
          _TeamScoreRow(
            badge: teamA,
            score: sA,
          ),
          const SizedBox(height: CrickSpacing.sm),
          _TeamScoreRow(
            badge: teamB,
            score: sB,
          ),
          const SizedBox(height: CrickSpacing.md),
          const Divider(),
          const SizedBox(height: CrickSpacing.sm),
          Row(
            children: [
              Expanded(
                child: Text(
                  match.statusText,
                  style: TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w500,
                    color: match.category == 'LIVE'
                        ? CrickColors.crimson
                        : CrickColors.inkSecondary,
                  ),
                ),
              ),
              if (crr != null)
                Text(
                  'CRR ${crr.toStringAsFixed(2)}',
                  style: CrickTextStyles.tabularStyle(
                    Theme.of(context).textTheme.bodySmall!,
                  ),
                ),
              const SizedBox(width: 6),
              const Icon(
                LucideIcons.chevronRight,
                size: 16,
                color: CrickColors.inkMuted,
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _TeamScoreRow extends StatelessWidget {
  final TeamBadgeModel badge;
  final InningsSummaryModel? score;

  const _TeamScoreRow({required this.badge, this.score});

  @override
  Widget build(BuildContext context) {
    return Row(
      children: [
        TeamBadge(
          teamName: badge.name,
          shortName: badge.shortName,
          logoUrl: badge.logoUrl,
          size: 32,
        ),
        const SizedBox(width: CrickSpacing.md),
        Expanded(
          child: Text(
            badge.name,
            style: Theme.of(context).textTheme.titleMedium,
            overflow: TextOverflow.ellipsis,
          ),
        ),
        if (score != null)
          Text(
            '${score!.runs}/${score!.wickets} (${score!.overs})',
            style: CrickTextStyles.tabularStyle(
              const TextStyle(
                fontSize: 15,
                fontWeight: FontWeight.w600,
                color: CrickColors.inkPrimary,
              ),
            ),
          )
        else
          Text(
            badge.shortName,
            style: Theme.of(context).textTheme.bodySmall,
          ),
      ],
    );
  }
}

class _BriefingCard extends StatelessWidget {
  final MatchSummaryModel? match;
  final VoidCallback? onOpenMatch;

  const _BriefingCard({this.match, this.onOpenMatch});

  @override
  Widget build(BuildContext context) {
    final headline = match != null && match!.category == 'LIVE'
        ? 'The chase equation'
        : 'Matchday intelligence ready';
    final copy = match != null
        ? '${match!.name}: ${match!.statusText}. Open the Match Centre for ball-by-ball impact, bowling quotas, and historical precedents.'
        : 'Connect to live cricket feeds or open archived Cricsheet matches for tactical analytics.';

    return CrickCard(
      onTap: onOpenMatch,
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(headline, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          Text(copy, style: Theme.of(context).textTheme.bodyMedium),
        ],
      ),
    );
  }
}

class _PersonalizedSection extends StatelessWidget {
  final AppState state;
  final VoidCallback onOpenSettings;
  final ValueChanged<MatchSummaryModel> onOpenMatchCentre;

  const _PersonalizedSection({
    required this.state,
    required this.onOpenSettings,
    required this.onOpenMatchCentre,
  });

  @override
  Widget build(BuildContext context) {
    final prefs = state.preferences;
    final hasAny = prefs.favoriteTeams.isNotEmpty ||
        prefs.favoritePlayers.isNotEmpty ||
        state.savedMatches.isNotEmpty ||
        state.savedPlayers.isNotEmpty;

    if (state.savedEntitiesLoading && !hasAny) {
      return const CrickCard(
        padding: EdgeInsets.all(CrickSpacing.lg),
        child: Row(
          children: [
            SizedBox(
              width: 16,
              height: 16,
              child: CircularProgressIndicator(
                strokeWidth: 2,
                color: CrickColors.crimson,
              ),
            ),
            SizedBox(width: 12),
            Text('Loading your personalized feed...'),
          ],
        ),
      );
    }

    if (!hasAny) {
      return CrickCard(
        key: const Key('personalized_empty_card'),
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              'Set your favorites in Settings',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: CrickSpacing.xs),
            Text(
              state.savedEntitiesError ??
                  'Pick favorite teams or players in Settings, or follow players and save matches to see them here.',
              style: Theme.of(context).textTheme.bodyMedium,
            ),
            const SizedBox(height: CrickSpacing.md),
            OutlinedButton(
              onPressed: onOpenSettings,
              child: const Text('Open Settings'),
            ),
          ],
        ),
      );
    }

    return CrickCard(
      key: const Key('personalized_content_card'),
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          if (state.savedEntitiesError != null) ...[
            Text(
              state.savedEntitiesError!,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: CrickColors.inkMuted,
                  ),
            ),
            const SizedBox(height: CrickSpacing.sm),
          ],
          if (prefs.favoriteTeams.isNotEmpty) ...[
            Text('Favorite teams', style: Theme.of(context).textTheme.titleSmall),
            const SizedBox(height: 6),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: prefs.favoriteTeams
                  .map((t) => StatusPill(label: t, crimsonSoft: true))
                  .toList(),
            ),
            const SizedBox(height: CrickSpacing.md),
          ],
          if (prefs.favoritePlayers.isNotEmpty || state.savedPlayers.isNotEmpty) ...[
            Text('Followed & favorite players', style: Theme.of(context).textTheme.titleSmall),
            const SizedBox(height: 6),
            Wrap(
              spacing: 6,
              runSpacing: 6,
              children: {
                ...prefs.favoritePlayers,
                ...state.savedPlayers.map((p) => p.playerName),
              }.map((p) => StatusPill(label: p)).toList(),
            ),
            const SizedBox(height: CrickSpacing.md),
          ],
          if (state.savedMatches.isNotEmpty) ...[
            Text('Saved matches', style: Theme.of(context).textTheme.titleSmall),
            const SizedBox(height: 6),
            ...state.savedMatches.take(5).map((sm) {
              final existing = state.allMatches.where((m) => m.matchId == sm.matchId);
              final targetSummary = existing.isNotEmpty
                  ? existing.first
                  : MatchSummaryModel(
                      matchId: sm.matchId,
                      name: sm.title ?? sm.matchId,
                      format: 'T20',
                      seriesName: 'Saved Match',
                      category: 'LIVE',
                      statusText: sm.matchSource,
                      scores: const [],
                      matchStarted: true,
                      matchEnded: false,
                      dataSource: sm.matchSource,
                      isLocal: sm.matchSource.toUpperCase() == 'LOCAL' ||
                          sm.matchSource.toUpperCase() == 'HISTORICAL',
                      teams: const [],
                    );
              return ListTile(
                contentPadding: EdgeInsets.zero,
                dense: true,
                title: Text(sm.title ?? sm.matchId),
                trailing: StatusPill(label: sm.matchSource),
                onTap: () => onOpenMatchCentre(targetSummary),
              );
            }),
          ],
        ],
      ),
    );
  }
}
