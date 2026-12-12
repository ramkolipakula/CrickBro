import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class SeriesHubScreen extends StatefulWidget {
  final String? initialSeriesId;
  final ValueChanged<String?>? onOpenPointsTable;
  final ValueChanged<String>? onOpenMatchCentre;
  final ValueChanged<String>? onOpenPlayer;
  final ValueChanged<String>? onOpenTeam;

  const SeriesHubScreen({
    super.key,
    this.initialSeriesId,
    this.onOpenPointsTable,
    this.onOpenMatchCentre,
    this.onOpenPlayer,
    this.onOpenTeam,
  });

  @override
  State<SeriesHubScreen> createState() => _SeriesHubScreenState();
}

class _SeriesHubScreenState extends State<SeriesHubScreen> {
  static const List<String> _formats = ['ALL', 'T20', 'ODI', 'TEST'];

  final TextEditingController _searchController = TextEditingController();
  String _selectedFormat = 'ALL';

  final List<SeriesSummaryModel> _seriesList = [];
  int _page = 0;
  int _totalPages = 1;
  bool _catalogLoading = true;
  bool _catalogLoadingMore = false;
  String? _catalogError;

  String? _selectedSeriesId;
  SeriesStandingsModel? _standingsDetail;
  bool _detailLoading = false;
  String? _detailError;
  int _tabIndex = 0;
  int _catalogSeq = 0;
  int _detailSeq = 0;

  @override
  void initState() {
    super.initState();
    _selectedSeriesId = widget.initialSeriesId;
    _loadCatalog(reset: true);
    if (widget.initialSeriesId != null && widget.initialSeriesId!.trim().isNotEmpty) {
      _loadDetail(widget.initialSeriesId!.trim());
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
      final res = await context.read<AppState>().api.fetchSeries(
            query: _searchController.text.trim(),
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
            page: nextPage,
            size: 20,
          );
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        if (reset) {
          _seriesList
            ..clear()
            ..addAll(res.items);
        } else {
          _seriesList.addAll(res.items);
        }
        _page = res.page;
        _totalPages = res.totalPages;
        _catalogLoading = false;
        _catalogLoadingMore = false;
      });

      if (reset && _seriesList.isNotEmpty) {
        final targetId = _selectedSeriesId != null &&
                _seriesList.any((s) => s.seriesId == _selectedSeriesId)
            ? _selectedSeriesId!
            : (widget.initialSeriesId != null && widget.initialSeriesId!.isNotEmpty
                ? widget.initialSeriesId!
                : _seriesList.first.seriesId);
        if (_selectedSeriesId != targetId || _standingsDetail == null) {
          _selectedSeriesId = targetId;
          await _loadDetail(targetId);
        }
      } else if (reset && _seriesList.isEmpty && widget.initialSeriesId == null) {
        ++_detailSeq;
        setState(() {
          _selectedSeriesId = null;
          _standingsDetail = null;
          _detailLoading = false;
          _detailError = null;
        });
      }
    } on ApiException catch (e) {
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        _catalogLoading = false;
        _catalogLoadingMore = false;
        _catalogError = _formatApiError(e, 'series catalog');
      });
    } catch (e) {
      if (!mounted || seq != _catalogSeq) return;
      setState(() {
        _catalogLoading = false;
        _catalogLoadingMore = false;
        _catalogError = 'Unable to load series catalog: $e';
      });
    }
  }

  Future<void> _loadDetail(String seriesId) async {
    final seq = ++_detailSeq;
    setState(() {
      _selectedSeriesId = seriesId;
      _detailLoading = true;
      _detailError = null;
    });
    try {
      final detail = await context.read<AppState>().api.fetchSeriesStandings(seriesId);
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _standingsDetail = detail;
        _detailLoading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _detailLoading = false;
        _detailError = _formatApiError(e, 'series details');
      });
    } catch (e) {
      if (!mounted || seq != _detailSeq) return;
      setState(() {
        _detailLoading = false;
        _detailError = 'Unable to load series details: $e';
      });
    }
  }

  String _formatApiError(ApiException e, String scope) {
    final code = e.statusCode;
    if (code == 400) return 'Invalid $scope request (400): ${e.message}';
    if (code == 404) return 'Series not found in canonical archive (404): ${e.message}';
    if (code == 429) return 'Too many requests (429): ${e.message}. Please retry shortly.';
    if (code == 503) return 'CrickBro archive service temporarily unavailable (503).';
    return e.message;
  }

  @override
  Widget build(BuildContext context) {
    final activeSeries = _standingsDetail?.series;
    final appTitle = activeSeries != null && activeSeries.name.isNotEmpty
        ? activeSeries.name
        : 'Series Hub';

    return Scaffold(
      appBar: AppBar(title: Text(appTitle)),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                TextField(
                  key: const ValueKey('series-search-input'),
                  controller: _searchController,
                  textInputAction: TextInputAction.search,
                  onSubmitted: (_) => _loadCatalog(reset: true),
                  decoration: InputDecoration(
                    labelText: 'Search archived series & competitions',
                    prefixIcon: const Icon(LucideIcons.search, size: 18),
                    suffixIcon: IconButton(
                      icon: const Icon(LucideIcons.arrowRight, size: 18),
                      onPressed: () => _loadCatalog(reset: true),
                    ),
                  ),
                ),
                const SizedBox(height: CrickSpacing.sm),
                Wrap(
                  spacing: CrickSpacing.sm,
                  runSpacing: CrickSpacing.sm,
                  children: _formats
                      .map(
                        (fmt) => ChoiceChip(
                          label: Text(fmt == 'ALL' ? 'All formats' : fmt),
                          selected: _selectedFormat == fmt,
                          selectedColor: CrickColors.crimsonTint,
                          onSelected: (_) {
                            if (_selectedFormat == fmt) return;
                            setState(() => _selectedFormat = fmt);
                            _loadCatalog(reset: true);
                          },
                        ),
                      )
                      .toList(),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
          if (_catalogLoading) ...[
            const LoadingSkeletonCard(height: 96),
            const SizedBox(height: CrickSpacing.md),
            const LoadingSkeletonCard(height: 160),
          ] else if (_catalogError != null) ...[
            _ErrorRetryCard(
              message: _catalogError!,
              onRetry: () => _loadCatalog(reset: true),
            ),
          ] else if (_seriesList.isEmpty && _standingsDetail == null && _detailError == null) ...[
            EmptyStateCard(
              title: 'No canonical archived series',
              message:
                  'No canonical public competitions match your active filters. Import Cricsheet matches or clear filters to browse series.',
              actionLabel: (_searchController.text.isNotEmpty || _selectedFormat != 'ALL')
                  ? 'Clear filters'
                  : null,
              onAction: (_searchController.text.isNotEmpty || _selectedFormat != 'ALL')
                  ? () {
                      _searchController.clear();
                      setState(() => _selectedFormat = 'ALL');
                      _loadCatalog(reset: true);
                    }
                  : null,
            ),
          ] else ...[
            if (_seriesList.isNotEmpty) ...[
              SizedBox(
                height: 76,
                child: ListView.separated(
                  scrollDirection: Axis.horizontal,
                  itemCount: _seriesList.length + (_hasMore ? 1 : 0),
                  separatorBuilder: (_, _) => const SizedBox(width: CrickSpacing.sm),
                  itemBuilder: (context, idx) {
                    if (idx >= _seriesList.length) {
                      return Center(
                        child: OutlinedButton(
                          onPressed: _catalogLoadingMore
                              ? null
                              : () => _loadCatalog(reset: false),
                          child: Text(_catalogLoadingMore ? 'Loading...' : 'Load more'),
                        ),
                      );
                    }
                    final item = _seriesList[idx];
                    final selected = item.seriesId == _selectedSeriesId;
                    return InkWell(
                      borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
                      onTap: () => _loadDetail(item.seriesId),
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
                              item.displayTitle,
                              maxLines: 1,
                              overflow: TextOverflow.ellipsis,
                              style: TextStyle(
                                fontWeight: FontWeight.w600,
                                color: selected
                                    ? CrickColors.crimsonTintText
                                    : CrickColors.inkPrimary,
                              ),
                            ),
                            const SizedBox(height: 4),
                            Text(
                              '${item.format} · ${item.completedMatchesCount}/${item.matchesCount} matches · ${item.teamsCount} teams',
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
              ),
              const SizedBox(height: CrickSpacing.md),
            ],
            if (_detailLoading) ...[
              const LoadingSkeletonCard(height: 150),
              const SizedBox(height: CrickSpacing.md),
              const LoadingSkeletonCard(height: 180),
            ] else if (_detailError != null) ...[
              _ErrorRetryCard(
                message: _detailError!,
                onRetry: () {
                  final id = _selectedSeriesId;
                  if (id != null) {
                    _loadDetail(id);
                  } else {
                    _loadCatalog(reset: true);
                  }
                },
              ),
            ] else if (_standingsDetail != null) ...[
              _buildSeriesDetail(context, _standingsDetail!),
            ],
          ],
        ],
      ),
    );
  }

  Widget _buildSeriesDetail(BuildContext context, SeriesStandingsModel detail) {
    final s = detail.series;
    final progressRatio = s.matchesCount > 0
        ? (s.completedMatchesCount / s.matchesCount).clamp(0.0, 1.0)
        : 0.0;
    final dateSpan = (s.earliestDate != null || s.latestDate != null)
        ? '${s.earliestDate ?? '?'} to ${s.latestDate ?? s.earliestDate ?? '?'}'
        : 'Dates unavailable';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Expanded(
                    child: Text(
                      s.displayTitle,
                      style: Theme.of(context).textTheme.titleLarge,
                    ),
                  ),
                  StatusPill(label: s.format, crimsonSoft: true),
                ],
              ),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                detail.seriesHeadline ?? detail.statusMessage,
                style: Theme.of(context).textTheme.titleMedium,
              ),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                '${s.completedMatchesCount} of ${s.matchesCount} matches completed · ${s.teamsCount} teams · $dateSpan',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              const SizedBox(height: CrickSpacing.sm),
              ClipRRect(
                borderRadius: BorderRadius.circular(3),
                child: LinearProgressIndicator(
                  value: progressRatio,
                  minHeight: 6,
                  backgroundColor: CrickColors.secondarySurface,
                  color: CrickColors.crimson,
                ),
              ),
              const SizedBox(height: CrickSpacing.md),
              _SeriesRuleBanner(detail: detail),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.lg),
        SegmentedTabs(
          tabs: const ['Overview', 'Fixtures', 'Standings'],
          selectedIndex: _tabIndex,
          onChanged: (i) => setState(() => _tabIndex = i),
        ),
        const SizedBox(height: CrickSpacing.lg),
        if (_tabIndex == 0)
          _buildOverviewTab(context, detail)
        else if (_tabIndex == 1)
          _buildFixturesTab(context, detail)
        else
          _buildStandingsTab(context, detail),
        const SizedBox(height: CrickSpacing.lg),
        Container(
          padding: const EdgeInsets.all(CrickSpacing.md),
          decoration: BoxDecoration(
            color: CrickColors.secondarySurface,
            borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
            border: Border.all(color: CrickColors.border),
          ),
          child: Text(
            [
              'Source: ${s.dataSource}',
              if (detail.attribution.isNotEmpty) detail.attribution,
            ].join(' · '),
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ),
      ],
    );
  }

  Widget _buildOverviewTab(BuildContext context, SeriesStandingsModel detail) {
    final recentFixtures = detail.fixtures.take(4).toList();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Recent results', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (recentFixtures.isEmpty)
          const EmptyStateCard(
            title: 'No archived fixtures yet',
            message: 'No canonical matches recorded for this series.',
          )
        else
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Column(
              children: [
                for (int i = 0; i < recentFixtures.length; i++) ...[
                  if (i > 0) const Divider(),
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(
                      '${recentFixtures[i].teamA} vs ${recentFixtures[i].teamB}',
                    ),
                    subtitle: Text(
                      [
                        if (recentFixtures[i].matchNumber != null)
                          'Match ${recentFixtures[i].matchNumber}',
                        recentFixtures[i].format,
                        if (recentFixtures[i].matchDate != null)
                          recentFixtures[i].matchDate!,
                        if (recentFixtures[i].inningsSummaries.isNotEmpty)
                          recentFixtures[i].inningsSummaries.join(' · '),
                      ].join(' · '),
                    ),
                    trailing: SizedBox(
                      width: 120,
                      child: Text(
                        recentFixtures[i].resultSummary ?? recentFixtures[i].outcomeType,
                        textAlign: TextAlign.right,
                        maxLines: 2,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(fontSize: 12, fontWeight: FontWeight.w500),
                      ),
                    ),
                    onTap: widget.onOpenMatchCentre != null
                        ? () => widget.onOpenMatchCentre!(recentFixtures[i].matchId)
                        : null,
                  ),
                ],
              ],
            ),
          ),
        const SizedBox(height: CrickSpacing.lg),
        Text('Top run scorers', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (detail.topRunScorers.isEmpty)
          const CrickCard(
            padding: EdgeInsets.all(CrickSpacing.md),
            child: Text('No archived batting leaders recorded in this series yet.'),
          )
        else
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Column(
              children: [
                for (int i = 0; i < detail.topRunScorers.length; i++) ...[
                  if (i > 0) const Divider(),
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    title: Text(detail.topRunScorers[i].playerName),
                    subtitle: Text(
                      '${detail.topRunScorers[i].teamName ?? 'Team'} · ${detail.topRunScorers[i].matches} match(es) · SR ${detail.topRunScorers[i].secondaryMetric.toStringAsFixed(1)}',
                    ),
                    trailing: Text(
                      '${detail.topRunScorers[i].primaryValue} runs',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    onTap: widget.onOpenPlayer != null
                        ? () => widget.onOpenPlayer!(detail.topRunScorers[i].playerName)
                        : null,
                  ),
                ],
              ],
            ),
          ),
        const SizedBox(height: CrickSpacing.lg),
        Text('Top wicket takers', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (detail.topWicketTakers.isEmpty)
          const CrickCard(
            padding: EdgeInsets.all(CrickSpacing.md),
            child: Text('No archived bowling leaders recorded in this series yet.'),
          )
        else
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Column(
              children: [
                for (int i = 0; i < detail.topWicketTakers.length; i++) ...[
                  if (i > 0) const Divider(),
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    title: Text(detail.topWicketTakers[i].playerName),
                    subtitle: Text(
                      '${detail.topWicketTakers[i].teamName ?? 'Team'} · ${detail.topWicketTakers[i].matches} match(es) · Econ ${detail.topWicketTakers[i].secondaryMetric.toStringAsFixed(2)}',
                    ),
                    trailing: Text(
                      '${detail.topWicketTakers[i].primaryValue} wkts',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    onTap: widget.onOpenPlayer != null
                        ? () => widget.onOpenPlayer!(detail.topWicketTakers[i].playerName)
                        : null,
                  ),
                ],
              ],
            ),
          ),
      ],
    );
  }

  Widget _buildFixturesTab(BuildContext context, SeriesStandingsModel detail) {
    if (detail.fixtures.isEmpty) {
      return const EmptyStateCard(
        title: 'No fixtures recorded',
        message: 'No canonical public matches exist for this series.',
      );
    }
    return Column(
      children: detail.fixtures
          .map(
            (m) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.md),
              child: CrickCard(
                onTap: widget.onOpenMatchCentre != null
                    ? () => widget.onOpenMatchCentre!(m.matchId)
                    : null,
                padding: const EdgeInsets.all(CrickSpacing.lg),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            '${m.teamA} vs ${m.teamB}',
                            style: Theme.of(context).textTheme.titleMedium,
                          ),
                        ),
                        StatusPill(label: m.format, crimsonSoft: false),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(
                      [
                        if (m.matchNumber != null) 'Match ${m.matchNumber}',
                        if (m.matchDate != null) m.matchDate!,
                        if (m.venue != null && m.venue!.isNotEmpty) m.venue!,
                      ].join(' · '),
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    if (m.inningsSummaries.isNotEmpty) ...[
                      const SizedBox(height: 6),
                      Text(
                        m.inningsSummaries.join('\n'),
                        style: CrickTextStyles.tabularStyle(
                          Theme.of(context).textTheme.bodySmall!,
                        ),
                      ),
                    ],
                    const SizedBox(height: 6),
                    Text(
                      m.resultSummary ?? m.outcomeType,
                      style: Theme.of(context).textTheme.bodyMedium,
                    ),
                  ],
                ),
              ),
            ),
          )
          .toList(),
    );
  }

  Widget _buildStandingsTab(BuildContext context, SeriesStandingsModel detail) {
    if (detail.standings.isEmpty) {
      return EmptyStateCard(
        title: 'Standings unavailable (${detail.status})',
        message: detail.statusMessage,
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.md),
          child: Column(
            children: [
              for (int i = 0; i < detail.standings.length; i++) ...[
                if (i > 0) const Divider(),
                _CompactStandingRow(
                  row: detail.standings[i],
                  pointsAvailable: detail.pointsAvailable,
                  nrrAvailable: detail.nrrAvailable,
                  onOpenTeam: widget.onOpenTeam,
                ),
              ],
            ],
          ),
        ),
        if (widget.onOpenPointsTable != null) ...[
          const SizedBox(height: CrickSpacing.md),
          SizedBox(
            width: double.infinity,
            child: FilledButton(
              onPressed: () => widget.onOpenPointsTable!(detail.series.seriesId),
              child: const Text('Open Points Table'),
            ),
          ),
        ],
      ],
    );
  }
}

class _SeriesRuleBanner extends StatelessWidget {
  final SeriesStandingsModel detail;

  const _SeriesRuleBanner({required this.detail});

  @override
  Widget build(BuildContext context) {
    final isWarning = detail.status == 'PARTIAL_DATA' ||
        detail.status == 'PARTIAL_NRR' ||
        detail.status == 'INSUFFICIENT_DATA';
    final isRecordOnly = detail.status == 'SERIES_RECORD_ONLY';

    return Container(
      padding: const EdgeInsets.all(CrickSpacing.md),
      decoration: BoxDecoration(
        color: isWarning
            ? CrickColors.warningBg
            : CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            spacing: 8,
            runSpacing: 6,
            children: [
              StatusPill(
                label: detail.status,
                crimsonSoft: !isWarning && !isRecordOnly,
              ),
              Text(
                detail.pointsRuleBasis,
                style: Theme.of(context).textTheme.labelMedium,
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(
            detail.statusMessage,
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          if (detail.pointsSystemNote.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(
              detail.pointsSystemNote,
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
        ],
      ),
    );
  }
}

class _CompactStandingRow extends StatelessWidget {
  final TeamStandingRowModel row;
  final bool pointsAvailable;
  final bool nrrAvailable;
  final ValueChanged<String>? onOpenTeam;

  const _CompactStandingRow({
    required this.row,
    required this.pointsAvailable,
    required this.nrrAvailable,
    this.onOpenTeam,
  });

  @override
  Widget build(BuildContext context) {
    final ptsText = (pointsAvailable && row.points != null) ? '${row.points} pts' : '— pts';
    final nrrText = (nrrAvailable && row.netRunRate != null) ? row.netRunRateFormatted : 'N/A';

    return ListTile(
      contentPadding: EdgeInsets.zero,
      dense: true,
      onTap: onOpenTeam != null ? () => onOpenTeam!(row.teamName) : null,
      leading: CircleAvatar(
        radius: 14,
        backgroundColor: row.position == 1 ? CrickColors.crimsonTint : CrickColors.secondarySurface,
        child: Text(
          '${row.position}',
          style: CrickTextStyles.tabularStyle(
            TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: row.position == 1 ? CrickColors.crimsonTintText : CrickColors.inkSecondary,
            ),
          ),
        ),
      ),
      title: Text(row.teamName, style: const TextStyle(fontWeight: FontWeight.w600)),
      subtitle: Text(
        'P ${row.played} · W ${row.won} · L ${row.lost} · T ${row.tied} · D ${row.drawn} · NR ${row.noResult}',
        style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodySmall!),
      ),
      trailing: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          Text(
            ptsText,
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
          Text(
            'NRR $nrrText',
            style: CrickTextStyles.tabularStyle(Theme.of(context).textTheme.bodySmall!),
          ),
        ],
      ),
    );
  }
}

class _ErrorRetryCard extends StatelessWidget {
  final String message;
  final VoidCallback onRetry;

  const _ErrorRetryCard({required this.message, required this.onRetry});

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.xl),
      child: Column(
        children: [
          const Icon(LucideIcons.triangleAlert, size: 28, color: CrickColors.crimson),
          const SizedBox(height: CrickSpacing.md),
          Text(message, textAlign: TextAlign.center),
          const SizedBox(height: CrickSpacing.lg),
          FilledButton.icon(
            onPressed: onRetry,
            icon: const Icon(LucideIcons.refreshCw, size: 16),
            label: const Text('Retry'),
          ),
        ],
      ),
    );
  }
}
