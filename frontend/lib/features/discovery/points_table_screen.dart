import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/features/intelligence/tournament_intelligence_view.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class PointsTableScreen extends StatefulWidget {
  final String? seriesId;
  final ValueChanged<String>? onOpenTeam;

  const PointsTableScreen({
    super.key,
    this.seriesId,
    this.onOpenTeam,
  });

  @override
  State<PointsTableScreen> createState() => _PointsTableScreenState();
}

class _PointsTableScreenState extends State<PointsTableScreen> {
  List<SeriesSummaryModel> _seriesOptions = const [];
  String? _activeSeriesId;
  SeriesStandingsModel? _standings;
  bool _loading = true;
  bool _emptyArchive = false;
  String? _error;
  int _loadSeq = 0;

  TournamentIntelligenceModel? _tournamentIntel;
  bool _intelLoading = false;
  String? _intelError;
  bool _intelRequested = false;

  @override
  void initState() {
    super.initState();
    _activeSeriesId = widget.seriesId;
    _initLoad();
  }

  Future<void> _initLoad() async {
    final seq = ++_loadSeq;
    setState(() {
      _loading = true;
      _error = null;
      _emptyArchive = false;
    });

    final api = context.read<AppState>().api;
    try {
      String? targetId = _activeSeriesId;
      if (targetId == null || targetId.trim().isEmpty) {
        final page = await api.fetchSeries(page: 0, size: 20);
        if (!mounted || seq != _loadSeq) return;
        _seriesOptions = page.items;
        if (_seriesOptions.isEmpty) {
          setState(() {
            _emptyArchive = true;
            _loading = false;
          });
          return;
        }
        final withStandings = _seriesOptions.where((s) => s.hasStandings);
        targetId = withStandings.isNotEmpty
            ? withStandings.first.seriesId
            : _seriesOptions.first.seriesId;
        _activeSeriesId = targetId;
      }

      final detail = await api.fetchSeriesStandings(targetId);
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _standings = detail;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = _formatApiError(e);
      });
    } catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = 'Unable to load standings: $e';
      });
    }
  }

  Future<void> _switchSeries(String newId) async {
    final seq = ++_loadSeq;
    setState(() {
      _activeSeriesId = newId;
      _loading = true;
      _error = null;
    });
    try {
      final detail = await context.read<AppState>().api.fetchSeriesStandings(newId);
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _standings = detail;
        _loading = false;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = _formatApiError(e);
      });
    } catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _loading = false;
        _error = 'Unable to load standings: $e';
      });
    }
  }

  Future<void> _loadTournamentIntelligence() async {
    final seriesId = _activeSeriesId;
    if (seriesId == null || seriesId.trim().isEmpty) return;
    setState(() {
      _intelRequested = true;
      _intelLoading = true;
      _intelError = null;
    });
    try {
      final fetched = await context
          .read<AppState>()
          .api
          .fetchTournamentIntelligence(seriesId);
      if (!mounted) return;
      setState(() {
        _tournamentIntel = fetched;
        _intelLoading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _intelError = 'Unable to load tournament intelligence: $e';
        _intelLoading = false;
      });
    }
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode;
    if (code == 400) return 'Invalid series request (400): ${e.message}';
    if (code == 404) return 'Series standings not found (404): ${e.message}';
    if (code == 429) return 'Too many requests (429): ${e.message}. Please retry shortly.';
    if (code == 503) return 'Standings service temporarily unavailable (503).';
    return e.message;
  }

  @override
  Widget build(BuildContext context) {
    final data = _standings;
    final title = data != null && data.series.name.isNotEmpty
        ? '${data.series.name} Standings'
        : 'Points Table';

    return Scaffold(
      appBar: AppBar(title: Text(title)),
      body: _loading
          ? const Center(child: CircularProgressIndicator(color: CrickColors.crimson))
          : _error != null
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(CrickSpacing.xl),
                    child: CrickCard(
                      padding: const EdgeInsets.all(CrickSpacing.xl),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          const Icon(LucideIcons.triangleAlert, size: 28, color: CrickColors.crimson),
                          const SizedBox(height: CrickSpacing.md),
                          Text(_error!, textAlign: TextAlign.center),
                          const SizedBox(height: CrickSpacing.lg),
                          FilledButton.icon(
                            onPressed: _initLoad,
                            icon: const Icon(LucideIcons.refreshCw, size: 16),
                            label: const Text('Retry'),
                          ),
                        ],
                      ),
                    ),
                  ),
                )
              : _emptyArchive || data == null
                  ? ListView(
                      padding: const EdgeInsets.all(CrickSpacing.lg),
                      children: [
                        EmptyStateCard(
                          title: 'No canonical series available',
                          message:
                              'Import canonical Cricsheet competitions to compute verified series standings and ICC Net Run Rate.',
                          actionLabel: 'Refresh',
                          onAction: _initLoad,
                        ),
                      ],
                    )
                  : ListView(
                      padding: const EdgeInsets.all(CrickSpacing.lg),
                      children: [
                        if (_seriesOptions.length > 1) ...[
                          DropdownButtonFormField<String>(
                            initialValue: _seriesOptions.any((s) => s.seriesId == _activeSeriesId)
                                ? _activeSeriesId
                                : null,
                            isExpanded: true,
                            decoration: const InputDecoration(labelText: 'Select series'),
                            items: _seriesOptions
                                .map(
                                  (s) => DropdownMenuItem<String>(
                                    value: s.seriesId,
                                    child: Text(
                                      '${s.displayTitle} · ${s.format}',
                                      overflow: TextOverflow.ellipsis,
                                    ),
                                  ),
                                )
                                .toList(),
                            onChanged: (v) {
                              if (v != null && v != _activeSeriesId) {
                                _switchSeries(v);
                              }
                            },
                          ),
                          const SizedBox(height: CrickSpacing.md),
                        ],
                        Row(
                          children: [
                            Expanded(
                              child: Text(
                                data.series.displayTitle,
                                style: Theme.of(context).textTheme.titleLarge,
                              ),
                            ),
                            StatusPill(label: data.series.format, crimsonSoft: true),
                          ],
                        ),
                        const SizedBox(height: CrickSpacing.sm),
                        _RuleStatusCard(data: data),
                        const SizedBox(height: CrickSpacing.lg),
                        if (data.standings.isEmpty)
                          EmptyStateCard(
                            title: 'No standings rows (${data.status})',
                            message: data.statusMessage,
                          )
                        else ...[
                          CrickCard(
                            child: LayoutBuilder(
                              builder: (context, constraints) {
                                final minWidth = constraints.maxWidth > 540
                                    ? constraints.maxWidth
                                    : 540.0;
                                return SingleChildScrollView(
                                  scrollDirection: Axis.horizontal,
                                  child: SizedBox(
                                    width: minWidth,
                                    child: Column(
                                      children: [
                                        const _StandingRow(
                                          isHeader: true,
                                          pos: '#',
                                          team: 'Team',
                                          p: 'P',
                                          w: 'W',
                                          l: 'L',
                                          t: 'T',
                                          d: 'D',
                                          nr: 'NR',
                                          nrr: 'NRR',
                                          pts: 'Pts',
                                        ),
                                        const Divider(),
                                        for (int i = 0; i < data.standings.length; i++) ...[
                                          if (i > 0) const Divider(),
                                          _StandingRow(
                                            highlighted: data.pointsAvailable &&
                                                data.standings[i].position == 1,
                                            pos: '${data.standings[i].position}',
                                            team: data.standings[i].teamName,
                                            p: '${data.standings[i].played}',
                                            w: '${data.standings[i].won}',
                                            l: '${data.standings[i].lost}',
                                            t: '${data.standings[i].tied}',
                                            d: '${data.standings[i].drawn}',
                                            nr: '${data.standings[i].noResult}',
                                            nrr: (data.nrrAvailable &&
                                                    data.standings[i].netRunRate != null)
                                                ? data.standings[i].netRunRateFormatted
                                                : 'N/A',
                                            pts: (data.pointsAvailable &&
                                                    data.standings[i].points != null)
                                                ? '${data.standings[i].points}'
                                                : '—',
                                            onTap: widget.onOpenTeam != null
                                                ? () => widget.onOpenTeam!(
                                                      data.standings[i].teamName,
                                                    )
                                                : null,
                                          ),
                                        ],
                                      ],
                                    ),
                                  ),
                                );
                              },
                            ),
                          ),
                          const SizedBox(height: CrickSpacing.md),
                          if (data.standings.any((r) => r.recentForm.isNotEmpty ||
                              (data.nrrAvailable && r.netRunRate != null)))
                            CrickCard(
                              padding: const EdgeInsets.all(CrickSpacing.md),
                              child: Column(
                                crossAxisAlignment: CrossAxisAlignment.start,
                                children: [
                                  Text(
                                    'Team Form & Run-Rate Ledger',
                                    style: Theme.of(context).textTheme.titleMedium,
                                  ),
                                  const SizedBox(height: CrickSpacing.sm),
                                  for (int i = 0; i < data.standings.length; i++) ...[
                                    if (i > 0) const Divider(),
                                    Padding(
                                      padding: const EdgeInsets.symmetric(vertical: 6),
                                      child: Row(
                                        children: [
                                          Expanded(
                                            child: Column(
                                              crossAxisAlignment: CrossAxisAlignment.start,
                                              children: [
                                                Text(
                                                  data.standings[i].teamName,
                                                  style: const TextStyle(fontWeight: FontWeight.w600),
                                                ),
                                                if (data.nrrAvailable &&
                                                    data.standings[i].netRunRate != null)
                                                  Text(
                                                    'For ${data.standings[i].runsFor}/${data.standings[i].oversFor} · Against ${data.standings[i].runsAgainst}/${data.standings[i].oversAgainst}',
                                                    style: CrickTextStyles.tabularStyle(
                                                      Theme.of(context).textTheme.bodySmall!,
                                                    ),
                                                  ),
                                              ],
                                            ),
                                          ),
                                          Wrap(
                                            spacing: 4,
                                            children: data.standings[i].recentForm
                                                .map(
                                                  (tok) => Container(
                                                    padding: const EdgeInsets.symmetric(
                                                      horizontal: 6,
                                                      vertical: 2,
                                                    ),
                                                    decoration: BoxDecoration(
                                                      color: tok == 'W'
                                                          ? CrickColors.crimsonTint
                                                          : CrickColors.secondarySurface,
                                                      borderRadius: BorderRadius.circular(4),
                                                    ),
                                                    child: Text(
                                                      tok,
                                                      style: TextStyle(
                                                        fontSize: 11,
                                                        fontWeight: FontWeight.w600,
                                                        color: tok == 'W'
                                                            ? CrickColors.crimsonTintText
                                                            : CrickColors.inkSecondary,
                                                      ),
                                                    ),
                                                  ),
                                                )
                                                .toList(),
                                          ),
                                        ],
                                      ),
                                    ),
                                  ],
                                ],
                              ),
                            ),
                        ],
                        const SizedBox(height: CrickSpacing.lg),
                        CrickCard(
                          padding: const EdgeInsets.all(CrickSpacing.lg),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Row(
                                children: [
                                  Expanded(
                                    child: Text(
                                      'Tournament Qualification Projections',
                                      style: Theme.of(context).textTheme.titleMedium,
                                    ),
                                  ),
                                  OutlinedButton(
                                    onPressed: _intelLoading ? null : _loadTournamentIntelligence,
                                    child: Text(_intelRequested ? 'Refresh' : 'Check Projections'),
                                  ),
                                ],
                              ),
                              if (_intelRequested) ...[
                                const SizedBox(height: CrickSpacing.md),
                                TournamentIntelligenceView(
                                  intelligence: _tournamentIntel,
                                  loading: _intelLoading,
                                  error: _intelError,
                                  onRetry: _loadTournamentIntelligence,
                                ),
                              ],
                            ],
                          ),
                        ),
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
                              'Source: ${data.series.dataSource}',
                              if (data.attribution.isNotEmpty) data.attribution,
                            ].join(' · '),
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ),
                      ],
                    ),
    );
  }
}

class _RuleStatusCard extends StatelessWidget {
  final SeriesStandingsModel data;

  const _RuleStatusCard({required this.data});

  @override
  Widget build(BuildContext context) {
    final isWarning = data.status == 'PARTIAL_DATA' ||
        data.status == 'PARTIAL_NRR' ||
        data.status == 'INSUFFICIENT_DATA';
    final isRecordOnly = data.status == 'SERIES_RECORD_ONLY';

    return Container(
      padding: const EdgeInsets.all(CrickSpacing.md),
      decoration: BoxDecoration(
        color: isWarning ? CrickColors.warningBg : CrickColors.secondarySurface,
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
                label: data.status,
                crimsonSoft: !isWarning && !isRecordOnly,
              ),
              Text(
                data.pointsRuleBasis,
                style: Theme.of(context).textTheme.labelMedium,
              ),
            ],
          ),
          const SizedBox(height: 6),
          Text(data.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
          if (data.pointsSystemNote.isNotEmpty) ...[
            const SizedBox(height: 4),
            Text(data.pointsSystemNote, style: Theme.of(context).textTheme.bodySmall),
          ],
        ],
      ),
    );
  }
}

class _StandingRow extends StatelessWidget {
  final bool isHeader;
  final bool highlighted;
  final String pos;
  final String team;
  final String p;
  final String w;
  final String l;
  final String t;
  final String d;
  final String nr;
  final String nrr;
  final String pts;
  final VoidCallback? onTap;

  const _StandingRow({
    this.isHeader = false,
    this.highlighted = false,
    required this.pos,
    required this.team,
    required this.p,
    required this.w,
    required this.l,
    required this.t,
    required this.d,
    required this.nr,
    required this.nrr,
    required this.pts,
    this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final textColor = highlighted
        ? CrickColors.crimsonTintText
        : isHeader
            ? CrickColors.inkMuted
            : CrickColors.inkPrimary;
    final style = CrickTextStyles.tabularStyle(
      TextStyle(
        fontSize: isHeader ? 12 : 14,
        fontWeight: (isHeader || highlighted) ? FontWeight.w600 : FontWeight.w400,
        color: textColor,
      ),
    );

    final content = Container(
      color: highlighted ? CrickColors.crimsonTint : null,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      child: Row(
        children: [
          SizedBox(width: 28, child: Text(pos, style: style)),
          Expanded(
            flex: 3,
            child: Text(team, style: style, overflow: TextOverflow.ellipsis),
          ),
          SizedBox(width: 28, child: Text(p, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 28, child: Text(w, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 28, child: Text(l, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 26, child: Text(t, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 26, child: Text(d, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 30, child: Text(nr, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 64, child: Text(nrr, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 34, child: Text(pts, textAlign: TextAlign.center, style: style)),
        ],
      ),
    );

    if (onTap == null) return content;
    return InkWell(onTap: onTap, child: content);
  }
}
