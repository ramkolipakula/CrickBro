import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class VenueProfileScreen extends StatefulWidget {
  final String? initialVenueKey;
  final void Function(String matchId, bool isLocal)? onOpenMatch;
  final void Function(String playerName)? onOpenPlayer;

  const VenueProfileScreen({
    super.key,
    this.initialVenueKey,
    this.onOpenMatch,
    this.onOpenPlayer,
  });

  @override
  State<VenueProfileScreen> createState() => _VenueProfileScreenState();
}

class _VenueProfileScreenState extends State<VenueProfileScreen> {
  final TextEditingController _searchController = TextEditingController();
  String _selectedFormat = 'ALL';
  String _selectedSeason = '';
  String? _activeVenueKey;

  final List<VenueDirectoryItemModel> _venues = [];
  int _page = 0;
  int _totalPages = 1;
  bool _catalogLoading = true;
  bool _catalogLoadingMore = false;
  String? _catalogError;

  VenueAnalyticsReportModel? _report;
  bool _detailLoading = false;
  String? _detailError;

  int _catalogSeq = 0;
  int _detailSeq = 0;

  @override
  void initState() {
    super.initState();
    _activeVenueKey = widget.initialVenueKey?.trim().isNotEmpty == true
        ? widget.initialVenueKey!.trim()
        : null;
    _loadCatalog(reset: true);
    if (_activeVenueKey != null) {
      _loadDetail(_activeVenueKey!);
    }
  }

  @override
  void dispose() {
    _searchController.dispose();
    super.dispose();
  }

  bool get _hasMore => _page + 1 < _totalPages;

  Future<void> _loadCatalog({bool reset = false}) async {
    if (!reset && (_catalogLoading || _catalogLoadingMore)) return;
    final seq = ++_catalogSeq;
    final nextPage = reset ? 0 : _page + 1;
    setState(() {
      if (reset) {
        _catalogLoading = true;
        _catalogError = null;
        _catalogLoadingMore = false;
      } else {
        _catalogLoadingMore = true;
      }
    });

    try {
      final res = await context.read<AppState>().api.fetchVenues(
            query: _searchController.text.trim(),
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
            page: nextPage,
            size: 20,
          );
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        if (reset) {
          _venues
            ..clear()
            ..addAll(res.items);
        } else {
          _venues.addAll(res.items);
        }
        _page = res.page;
        _totalPages = res.totalPages;
        _catalogLoading = false;
        _catalogLoadingMore = false;
        if (_activeVenueKey == null && _venues.isNotEmpty) {
          _activeVenueKey = _venues.first.venueId;
          _loadDetail(_activeVenueKey!);
        } else if (_venues.isEmpty && widget.initialVenueKey == null) {
          _activeVenueKey = null;
          _report = null;
          ++_detailSeq;
        }
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        _catalogLoading = false;
        _catalogLoadingMore = false;
        _catalogError = _formatApiError(e);
      });
    } catch (e) {
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        _catalogLoading = false;
        _catalogLoadingMore = false;
        _catalogError = 'Unable to load venues: $e';
      });
    }
  }

  Future<void> _loadDetail(String venueKey) async {
    final seq = ++_detailSeq;
    setState(() {
      _activeVenueKey = venueKey;
      _detailLoading = true;
      _detailError = null;
    });
    try {
      final res = await context.read<AppState>().api.fetchVenueAnalytics(
            venueKey,
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
            season: _selectedSeason.trim().isEmpty ? null : _selectedSeason.trim(),
          );
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _report = res;
        _detailLoading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _detailLoading = false;
        _detailError = _formatApiError(e);
      });
    } catch (e) {
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _detailLoading = false;
        _detailError = 'Unable to load venue intelligence: $e';
      });
    }
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode != null ? ' (${e.statusCode})' : '';
    return '${e.message}$code';
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('Venue Intelligence'),
        actions: [
          IconButton(
            tooltip: 'Refresh venues',
            icon: const Icon(LucideIcons.refreshCw, size: 18),
            onPressed: () {
              _loadCatalog(reset: true);
              if (_activeVenueKey != null) _loadDetail(_activeVenueKey!);
            },
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.md),
        children: [
          _buildFilterHeader(),
          const SizedBox(height: CrickSpacing.md),
          _buildCatalogSelector(),
          const SizedBox(height: CrickSpacing.md),
          _buildDetailSection(),
        ],
      ),
    );
  }

  Widget _buildFilterHeader() {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          TextField(
            controller: _searchController,
            decoration: InputDecoration(
              hintText: 'Search canonical venues (e.g. Melbourne, Lord\'s)',
              prefixIcon: const Icon(LucideIcons.search, size: 18),
              suffixIcon: IconButton(
                tooltip: 'Search venues',
                icon: const Icon(LucideIcons.arrowRight, size: 18),
                onPressed: () => _loadCatalog(reset: true),
              ),
              isDense: true,
              border: const OutlineInputBorder(),
            ),
            onSubmitted: (_) => _loadCatalog(reset: true),
          ),
          const SizedBox(height: CrickSpacing.sm),
          Wrap(
            spacing: 8,
            runSpacing: 8,
            children: ['ALL', 'T20', 'ODI', 'TEST'].map((fmt) {
              final selected = _selectedFormat == fmt;
              return ChoiceChip(
                label: Text(fmt == 'ALL' ? 'All formats' : fmt),
                selected: selected,
                onSelected: (_) {
                  if (_selectedFormat == fmt) return;
                  setState(() => _selectedFormat = fmt);
                  _loadCatalog(reset: true);
                  if (_activeVenueKey != null) _loadDetail(_activeVenueKey!);
                },
              );
            }).toList(),
          ),
        ],
      ),
    );
  }

  Widget _buildCatalogSelector() {
    if (_catalogLoading) {
      return const LoadingSkeletonCard(height: 80);
    }
    if (_catalogError != null) {
      return EmptyStateCard(
        title: 'Venue directory unavailable',
        message: _catalogError!,
        actionLabel: 'Retry',
        onAction: () => _loadCatalog(reset: true),
      );
    }
    if (_venues.isEmpty) {
      return const EmptyStateCard(
        title: 'No canonical archived venues',
        message: 'Import canonical public Cricsheet matches to browse venue intelligence.',
      );
    }
    return SizedBox(
      height: 76,
      child: ListView.separated(
        scrollDirection: Axis.horizontal,
        itemCount: _venues.length + (_hasMore ? 1 : 0),
        separatorBuilder: (_, _) => const SizedBox(width: CrickSpacing.sm),
        itemBuilder: (context, idx) {
          if (idx >= _venues.length) {
            return Center(
              child: OutlinedButton(
                onPressed: _catalogLoadingMore ? null : () => _loadCatalog(reset: false),
                child: Text(_catalogLoadingMore ? 'Loading...' : 'Load more'),
              ),
            );
          }
          final v = _venues[idx];
          final selected = v.venueId == _activeVenueKey ||
              v.normalizedName == _activeVenueKey?.toLowerCase();
          return InkWell(
            borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
            onTap: () => _loadDetail(v.venueId),
            child: Container(
              width: 220,
              padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
              decoration: BoxDecoration(
                color: selected ? CrickColors.crimsonTint : CrickColors.white,
                borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
                border: Border.all(
                  color: selected ? CrickColors.crimson : CrickColors.border,
                ),
              ),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                mainAxisAlignment: MainAxisAlignment.center,
                children: [
                  Text(
                    v.name,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: TextStyle(
                      fontWeight: FontWeight.w600,
                      color: selected ? CrickColors.crimsonTintText : CrickColors.inkPrimary,
                    ),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    '${v.matchesCount} matches${v.city != null ? ' · ${v.city}' : ''}',
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ),
            ),
          );
        },
      ),
    );
  }

  Widget _buildDetailSection() {
    if (_activeVenueKey == null) return const SizedBox.shrink();
    if (_detailLoading) {
      return const LoadingSkeletonCard(height: 160);
    }
    if (_detailError != null) {
      return EmptyStateCard(
        title: 'Venue analytics unavailable',
        message: _detailError!,
        actionLabel: 'Retry',
        onAction: () => _loadDetail(_activeVenueKey!),
      );
    }
    final r = _report;
    if (r == null) return const SizedBox.shrink();

    if (r.status == 'AMBIGUOUS' && r.ambiguousVenueCandidates.isNotEmpty) {
      return CrickCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('Multiple venues matched "${r.name}"', style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: 6),
            Text(r.statusMessage, style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: CrickSpacing.sm),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: r.ambiguousVenueCandidates.map((c) {
                final label = c.city != null ? '${c.name} (${c.city})' : c.name;
                return ActionChip(
                  label: Text(label),
                  onPressed: () => _loadDetail(c.venueId),
                );
              }).toList(),
            ),
          ],
        ),
      );
    }

    if (r.status == 'INSUFFICIENT_DATA') {
      return Column(
        children: [
          EmptyStateCard(
            title: 'Insufficient venue sample',
            message: r.statusMessage,
          ),
          const SizedBox(height: CrickSpacing.sm),
          _buildSampleCoverageCard(r),
        ],
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _buildSampleCoverageCard(r),
        const SizedBox(height: CrickSpacing.md),
        _buildScoringAndOutcomesCard(r),
        const SizedBox(height: CrickSpacing.md),
        if (r.tossImpact != null) ...[
          _buildTossImpactCard(r.tossImpact!),
          const SizedBox(height: CrickSpacing.md),
        ],
        _buildPaceSpinHonestBanner(r),
        const SizedBox(height: CrickSpacing.md),
        if (r.byFormat.isNotEmpty || r.bySeason.isNotEmpty) ...[
          _buildSplitsCard(r),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (r.topBatters.isNotEmpty || r.topBowlers.isNotEmpty) ...[
          _buildLeadersCard(r),
          const SizedBox(height: CrickSpacing.md),
        ],
        if (r.recentMatches.isNotEmpty) _buildRecentMatchesCard(r),
      ],
    );
  }

  Widget _buildSampleCoverageCard(VenueAnalyticsReportModel r) {
    final isPartial = r.status == 'PARTIAL_DATA';
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  r.name,
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
              Chip(
                label: Text(r.status),
                backgroundColor: isPartial ? CrickColors.warningBg : CrickColors.secondarySurface,
              ),
            ],
          ),
          if (r.city != null || r.country != null)
            Text(
              [r.city, r.country].whereType<String>().join(', '),
              style: Theme.of(context).textTheme.bodySmall,
            ),
          const SizedBox(height: 6),
          Text(r.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
          const SizedBox(height: CrickSpacing.sm),
          Text(
            'Coverage: ${r.coverageSummary} · Thresholds: ${r.earlyDescriptiveThreshold} early / ${r.comparativeThreshold} comparative',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: 4),
          Text(
            'Tendency: ${r.venueCharacterLabel}',
            style: Theme.of(context).textTheme.bodySmall?.copyWith(fontWeight: FontWeight.w600),
          ),
        ],
      ),
    );
  }

  Widget _buildScoringAndOutcomesCard(VenueAnalyticsReportModel r) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Scoring & Outcomes', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          Wrap(
            spacing: 16,
            runSpacing: 12,
            children: [
              _metricTile('1st Inn Avg', r.avgFirstInningsScore?.toStringAsFixed(1) ?? '—'),
              _metricTile('2nd Inn Avg', r.avgSecondInningsScore?.toStringAsFixed(1) ?? '—'),
              _metricTile('Highest', r.highestTeamTotal?.toString() ?? '—'),
              _metricTile('Lowest', r.lowestTeamTotal?.toString() ?? '—'),
              _metricTile('Bat-1st Wins', '${r.battingFirstWins}'),
              _metricTile('Chasing Wins', '${r.chasingWins}'),
              _metricTile('Ties / Draws', '${r.completedNonDecidedMatches} (${r.ties}T · ${r.draws}D)'),
              _metricTile('No Result', '${r.noResults}'),
            ],
          ),
        ],
      ),
    );
  }

  Widget _buildTossImpactCard(TossImpactModel t) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Toss Impact', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          Text(
            'Toss winners won ${t.tossWinsConverted} of ${t.tossTotalWithMetadata} match(es) with toss metadata.',
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          const SizedBox(height: 6),
          Text(
            'Chose bat: ${t.batFirstAfterTossCount} (${t.batFirstAfterTossWins} won) · Chose field: ${t.fieldFirstAfterTossCount} (${t.fieldFirstAfterTossWins} won)',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }

  Widget _buildPaceSpinHonestBanner(VenueAnalyticsReportModel r) {
    return CrickCard(
      child: Row(
        children: [
          const Icon(LucideIcons.info, size: 18, color: CrickColors.inkSecondary),
          const SizedBox(width: CrickSpacing.sm),
          Expanded(
            child: Text(
              r.paceVsSpinAvailable
                  ? 'Pace vs Spin splits available.'
                  : 'Pace vs Spin: Unavailable — ${r.paceVsSpinNote}',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ),
        ],
      ),
    );
  }

  Widget _buildSplitsCard(VenueAnalyticsReportModel r) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Format & Season Splits', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          if (r.byFormat.isNotEmpty)
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: r.byFormat
                  .map((f) => Chip(label: Text('${f.format}: ${f.matchesCount}')))
                  .toList(),
            ),
          if (r.bySeason.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.sm),
            Wrap(
              spacing: 8,
              runSpacing: 8,
              children: r.bySeason
                  .map((s) => Chip(label: Text('${s.season}: ${s.matchesCount}')))
                  .toList(),
            ),
          ],
        ],
      ),
    );
  }

  Widget _buildLeadersCard(VenueAnalyticsReportModel r) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Top Performers at Venue', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          if (r.topBatters.isNotEmpty) ...[
            Text('Top Run Scorers', style: Theme.of(context).textTheme.labelLarge),
            ...r.topBatters.map((b) => ListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(b.playerName),
                  trailing: Text('${b.primaryValue} runs (${b.matches}m)', style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!)),
                  onTap: widget.onOpenPlayer != null ? () => widget.onOpenPlayer!(b.playerName) : null,
                )),
          ],
          if (r.topBowlers.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.sm),
            Text('Top Wicket Takers', style: Theme.of(context).textTheme.labelLarge),
            ...r.topBowlers.map((b) => ListTile(
                  dense: true,
                  contentPadding: EdgeInsets.zero,
                  title: Text(b.playerName),
                  trailing: Text('${b.primaryValue} wkts (${b.matches}m)', style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodyMedium!)),
                  onTap: widget.onOpenPlayer != null ? () => widget.onOpenPlayer!(b.playerName) : null,
                )),
          ],
        ],
      ),
    );
  }

  Widget _buildRecentMatchesCard(VenueAnalyticsReportModel r) {
    return CrickCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Recent Venue Matches', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...r.recentMatches.map((m) => ListTile(
                dense: true,
                contentPadding: EdgeInsets.zero,
                title: Text('${m.teamA} vs ${m.teamB}'),
                subtitle: Text('${m.format} · ${m.matchDate ?? 'Unknown date'} · ${m.resultSummary ?? m.outcomeType}'),
                onTap: widget.onOpenMatch != null ? () => widget.onOpenMatch!(m.matchId, true) : null,
              )),
        ],
      ),
    );
  }

  Widget _metricTile(String label, String value) {
    return SizedBox(
      width: 110,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(label, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: 2),
          Text(value, style: CrickTextStyles.tabularStyle(const TextStyle(fontWeight: FontWeight.w700, fontSize: 16))),
        ],
      ),
    );
  }
}
