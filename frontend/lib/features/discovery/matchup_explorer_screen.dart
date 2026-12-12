import 'dart:async';

import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class MatchupExplorerScreen extends StatefulWidget {
  final String? initialBatter;
  final String? initialBowler;
  final void Function(String matchId, bool isLocal)? onOpenMatch;
  final ValueChanged<String>? onOpenPlayer;

  const MatchupExplorerScreen({
    super.key,
    this.initialBatter,
    this.initialBowler,
    this.onOpenMatch,
    this.onOpenPlayer,
  });

  @override
  State<MatchupExplorerScreen> createState() => _MatchupExplorerScreenState();
}

class _MatchupExplorerScreenState extends State<MatchupExplorerScreen> {
  static const List<String> _formats = ['ALL', 'T20', 'ODI', 'TEST'];

  late final TextEditingController _batterController;
  late final TextEditingController _bowlerController;
  final TextEditingController _fromDateController = TextEditingController();
  final TextEditingController _toDateController = TextEditingController();

  String _selectedFormat = 'ALL';
  String? _selectedCompetition;
  String? _selectedSeason;

  ArchiveFacetsModel? _facets;
  List<PlayerCandidateModel> _batterSuggestions = const [];
  List<PlayerCandidateModel> _bowlerSuggestions = const [];
  Timer? _batterDebounce;
  Timer? _bowlerDebounce;

  PlayerMatchupReportModel? _report;
  bool _loading = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _batterController = TextEditingController(text: widget.initialBatter ?? '');
    _bowlerController = TextEditingController(text: widget.initialBowler ?? '');
    _loadFacets();
    if ((widget.initialBatter ?? '').trim().isNotEmpty &&
        (widget.initialBowler ?? '').trim().isNotEmpty) {
      _analyze();
    }
  }

  @override
  void dispose() {
    _batterDebounce?.cancel();
    _bowlerDebounce?.cancel();
    _batterController.dispose();
    _bowlerController.dispose();
    _fromDateController.dispose();
    _toDateController.dispose();
    super.dispose();
  }

  Future<void> _loadFacets() async {
    try {
      final facets = await context.read<AppState>().api.fetchArchiveFacetsModel();
      if (!mounted) return;
      setState(() {
        _facets = facets;
        if (_selectedCompetition != null &&
            !facets.competitions.contains(_selectedCompetition)) {
          _selectedCompetition = null;
        }
        if (_selectedSeason != null && !facets.seasons.contains(_selectedSeason)) {
          _selectedSeason = null;
        }
      });
    } catch (_) {
      // Facets are progressive enhancement only.
    }
  }

  void _onPlayerQueryChanged(String value, {required bool isBatter}) {
    if (isBatter) {
      _batterDebounce?.cancel();
    } else {
      _bowlerDebounce?.cancel();
    }
    final clean = value.trim();
    if (clean.length < 2) {
      setState(() {
        if (isBatter) {
          _batterSuggestions = const [];
        } else {
          _bowlerSuggestions = const [];
        }
      });
      return;
    }
    final timer = Timer(const Duration(milliseconds: 220), () async {
      try {
        final page = await context.read<AppState>().api.searchHistoricalPlayers(
              query: clean,
              size: 6,
            );
        if (!mounted) return;
        setState(() {
          if (isBatter) {
            _batterSuggestions = page.items;
          } else {
            _bowlerSuggestions = page.items;
          }
        });
      } catch (_) {}
    });
    if (isBatter) {
      _batterDebounce = timer;
    } else {
      _bowlerDebounce = timer;
    }
  }

  DateTime? _parseStrictIsoDate(String raw) {
    if (!RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(raw)) {
      return null;
    }
    final parts = raw.split('-');
    final y = int.parse(parts[0]);
    final m = int.parse(parts[1]);
    final d = int.parse(parts[2]);
    final dt = DateTime(y, m, d);
    if (dt.year != y || dt.month != m || dt.day != d) {
      return null;
    }
    return dt;
  }

  Future<void> _analyze() async {
    final batter = _batterController.text.trim();
    final bowler = _bowlerController.text.trim();
    if (batter.isEmpty || bowler.isEmpty) {
      setState(() {
        _error = 'Enter both a batter and a bowler to analyze head-to-head archive deliveries.';
      });
      return;
    }

    final rawFrom = _fromDateController.text.trim();
    final rawTo = _toDateController.text.trim();
    DateTime? parsedFrom;
    DateTime? parsedTo;
    if (rawFrom.isNotEmpty) {
      parsedFrom = _parseStrictIsoDate(rawFrom);
      if (parsedFrom == null) {
        setState(() => _error = 'Invalid From date: expected YYYY-MM-DD (e.g. 2024-03-01).');
        return;
      }
    }
    if (rawTo.isNotEmpty) {
      parsedTo = _parseStrictIsoDate(rawTo);
      if (parsedTo == null) {
        setState(() => _error = 'Invalid To date: expected YYYY-MM-DD (e.g. 2024-06-30).');
        return;
      }
    }
    if (parsedFrom != null && parsedTo != null && parsedFrom.isAfter(parsedTo)) {
      setState(() => _error = 'From date must not be after To date.');
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
      _batterSuggestions = const [];
      _bowlerSuggestions = const [];
    });

    try {
      final fetched = await context.read<AppState>().api.fetchMatchup(
            batter: batter,
            bowler: bowler,
            format: _selectedFormat == 'ALL' ? null : _selectedFormat,
            competition: _selectedCompetition,
            season: _selectedSeason,
            fromDate: rawFrom.isEmpty ? null : rawFrom,
            toDate: rawTo.isEmpty ? null : rawTo,
          );
      if (mounted) {
        setState(() => _report = fetched);
      }
    } on ApiException catch (e) {
      if (mounted) {
        setState(() => _error = _formatApiError(e));
      }
    } catch (e) {
      if (mounted) {
        setState(() => _error = 'Unable to load matchup report: $e');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode;
    if (code == 400) {
      return 'Invalid matchup query (400): ${e.message}';
    }
    if (code == 404) {
      return 'Matchup endpoint not found (404): ${e.message}';
    }
    if (code == 429) {
      return 'Too many requests (429): ${e.message}. Please retry shortly.';
    }
    if (code == 503) {
      return 'Matchup archive service temporarily unavailable (503).';
    }
    return e.message;
  }

  void _swapPlayers() {
    final prevBatter = _batterController.text;
    _batterController.text = _bowlerController.text;
    _bowlerController.text = prevBatter;
    if (_batterController.text.trim().isNotEmpty &&
        _bowlerController.text.trim().isNotEmpty) {
      _analyze();
    } else {
      setState(() {});
    }
  }

  void _clearFilters() {
    _fromDateController.clear();
    _toDateController.clear();
    setState(() {
      _selectedFormat = 'ALL';
      _selectedCompetition = null;
      _selectedSeason = null;
    });
    if (_batterController.text.trim().isNotEmpty &&
        _bowlerController.text.trim().isNotEmpty) {
      _analyze();
    }
  }

  @override
  Widget build(BuildContext context) {
    final competitions = _facets?.competitions ?? const <String>[];
    final seasons = _facets?.seasons ?? const <String>[];
    final r = _report;

    return Scaffold(
      appBar: AppBar(title: const Text('Matchup Explorer')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Batter vs Bowler', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.md),
                TextField(
                  key: const ValueKey('matchup-batter-input'),
                  controller: _batterController,
                  onChanged: (v) => _onPlayerQueryChanged(v, isBatter: true),
                  onSubmitted: (_) => _analyze(),
                  decoration: const InputDecoration(
                    labelText: 'Batter',
                    hintText: 'e.g. V Kohli or Virat Kohli',
                    prefixIcon: Icon(LucideIcons.user, size: 18),
                  ),
                ),
                if (_batterSuggestions.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.xs),
                  Wrap(
                    spacing: 6,
                    runSpacing: 6,
                    children: _batterSuggestions
                        .map(
                          (c) => ActionChip(
                            label: Text(c.bestName),
                            onPressed: () {
                              _batterController.text = c.canonicalName;
                              setState(() => _batterSuggestions = const []);
                            },
                          ),
                        )
                        .toList(),
                  ),
                ],
                const SizedBox(height: CrickSpacing.sm),
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        key: const ValueKey('matchup-bowler-input'),
                        controller: _bowlerController,
                        onChanged: (v) => _onPlayerQueryChanged(v, isBatter: false),
                        onSubmitted: (_) => _analyze(),
                        decoration: const InputDecoration(
                          labelText: 'Bowler',
                          hintText: 'e.g. JJ Bumrah or Adam Zampa',
                          prefixIcon: Icon(LucideIcons.target, size: 18),
                        ),
                      ),
                    ),
                    const SizedBox(width: CrickSpacing.sm),
                    IconButton.outlined(
                      tooltip: 'Swap batter and bowler',
                      onPressed: _swapPlayers,
                      icon: const Icon(LucideIcons.arrowUpDown, size: 18),
                    ),
                  ],
                ),
                if (_bowlerSuggestions.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.xs),
                  Wrap(
                    spacing: 6,
                    runSpacing: 6,
                    children: _bowlerSuggestions
                        .map(
                          (c) => ActionChip(
                            label: Text(c.bestName),
                            onPressed: () {
                              _bowlerController.text = c.canonicalName;
                              setState(() => _bowlerSuggestions = const []);
                            },
                          ),
                        )
                        .toList(),
                  ),
                ],
                const SizedBox(height: CrickSpacing.md),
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
                            setState(() => _selectedFormat = fmt);
                            if (_batterController.text.trim().isNotEmpty &&
                                _bowlerController.text.trim().isNotEmpty) {
                              _analyze();
                            }
                          },
                        ),
                      )
                      .toList(),
                ),
                if (competitions.isNotEmpty || seasons.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.md),
                  Row(
                    children: [
                      if (competitions.isNotEmpty)
                        Expanded(
                          child: DropdownButtonFormField<String?>(
                            initialValue: _selectedCompetition,
                            isExpanded: true,
                            decoration: const InputDecoration(labelText: 'Competition'),
                            items: [
                              const DropdownMenuItem<String?>(
                                value: null,
                                child: Text('All competitions'),
                              ),
                              ...competitions.map(
                                (c) => DropdownMenuItem<String?>(
                                  value: c,
                                  child: Text(c, overflow: TextOverflow.ellipsis),
                                ),
                              ),
                            ],
                            onChanged: (v) => setState(() => _selectedCompetition = v),
                          ),
                        ),
                      if (competitions.isNotEmpty && seasons.isNotEmpty)
                        const SizedBox(width: CrickSpacing.sm),
                      if (seasons.isNotEmpty)
                        Expanded(
                          child: DropdownButtonFormField<String?>(
                            initialValue: _selectedSeason,
                            isExpanded: true,
                            decoration: const InputDecoration(labelText: 'Season'),
                            items: [
                              const DropdownMenuItem<String?>(
                                value: null,
                                child: Text('All seasons'),
                              ),
                              ...seasons.map(
                                (s) => DropdownMenuItem<String?>(
                                  value: s,
                                  child: Text(s, overflow: TextOverflow.ellipsis),
                                ),
                              ),
                            ],
                            onChanged: (v) => setState(() => _selectedSeason = v),
                          ),
                        ),
                    ],
                  ),
                ],
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        key: const ValueKey('matchup-from-date'),
                        controller: _fromDateController,
                        decoration: const InputDecoration(
                          labelText: 'From (YYYY-MM-DD)',
                        ),
                      ),
                    ),
                    const SizedBox(width: CrickSpacing.sm),
                    Expanded(
                      child: TextField(
                        key: const ValueKey('matchup-to-date'),
                        controller: _toDateController,
                        decoration: const InputDecoration(
                          labelText: 'To (YYYY-MM-DD)',
                        ),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.lg),
                Row(
                  children: [
                    Expanded(
                      child: FilledButton.icon(
                        key: const ValueKey('matchup-analyze-btn'),
                        onPressed: _loading ? null : _analyze,
                        icon: const Icon(LucideIcons.swords, size: 16),
                        label: const Text('Analyze Matchup'),
                      ),
                    ),
                    const SizedBox(width: CrickSpacing.sm),
                    TextButton(
                      onPressed: _clearFilters,
                      child: const Text('Clear'),
                    ),
                  ],
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.lg),
          if (_loading)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: CrickSpacing.xxl),
              child: Center(child: CircularProgressIndicator(color: CrickColors.crimson)),
            )
          else if (_error != null)
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    children: [
                      const Icon(LucideIcons.triangleAlert, size: 18, color: CrickColors.crimson),
                      const SizedBox(width: 8),
                      Expanded(child: Text(_error!)),
                    ],
                  ),
                  const SizedBox(height: CrickSpacing.md),
                  OutlinedButton.icon(
                    onPressed: _analyze,
                    icon: const Icon(LucideIcons.refreshCw, size: 15),
                    label: const Text('Retry'),
                  ),
                ],
              ),
            )
          else if (r == null)
            const EmptyStateCard(
              title: 'Ready to inspect a matchup',
              message:
                  'Choose any batter and bowler from the canonical Cricsheet archive to view runs, legal balls, dismissals, format splits, and match history.',
            )
          else if (r.hasAmbiguousCandidates)
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Disambiguate player identity',
                      style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: CrickSpacing.xs),
                  Text(r.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
                  if (r.ambiguousBatterCandidates.isNotEmpty) ...[
                    const SizedBox(height: CrickSpacing.md),
                    Text('Select Batter', style: Theme.of(context).textTheme.labelLarge),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: r.ambiguousBatterCandidates
                          .map(
                            (c) => ActionChip(
                              label: Text('${c.bestName} (${c.canonicalName})'),
                              onPressed: () {
                                _batterController.text = c.canonicalName;
                                _analyze();
                              },
                            ),
                          )
                          .toList(),
                    ),
                  ],
                  if (r.ambiguousBowlerCandidates.isNotEmpty) ...[
                    const SizedBox(height: CrickSpacing.md),
                    Text('Select Bowler', style: Theme.of(context).textTheme.labelLarge),
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      children: r.ambiguousBowlerCandidates
                          .map(
                            (c) => ActionChip(
                              label: Text('${c.bestName} (${c.canonicalName})'),
                              onPressed: () {
                                _bowlerController.text = c.canonicalName;
                                _analyze();
                              },
                            ),
                          )
                          .toList(),
                    ),
                  ],
                ],
              ),
            )
          else if (!r.hasHistoricalData)
            EmptyStateCard(
              title: 'INSUFFICIENT_DATA · No deliveries found',
              message: r.statusMessage.isNotEmpty
                  ? r.statusMessage
                  : 'No canonical archive deliveries matched ${r.resolvedBatterName} vs ${r.resolvedBowlerName} under the active filters.',
              actionLabel: 'Reset filters',
              onAction: _clearFilters,
            )
          else
            _buildReportBody(context, r),
        ],
      ),
    );
  }

  Widget _buildReportBody(BuildContext context, PlayerMatchupReportModel r) {
    final lowSample = r.ballsFaced < 18 || r.matchesCount < 3;
    final cov = r.coverage;
    final avgStr = r.averageRunsPerDismissal != null && r.averageRunsPerDismissal!.isFinite
        ? r.averageRunsPerDismissal!.toStringAsFixed(2)
        : '—';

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
                    child: InkWell(
                      onTap: widget.onOpenPlayer != null
                          ? () => widget.onOpenPlayer!(r.resolvedBatterName)
                          : null,
                      child: Text(
                        '${r.resolvedBatterName} vs ${r.resolvedBowlerName}',
                        style: Theme.of(context).textTheme.titleLarge,
                      ),
                    ),
                  ),
                  StatusPill(label: '${r.matchesCount} matches', crimsonSoft: true),
                ],
              ),
              const SizedBox(height: CrickSpacing.xs),
              Text(r.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
              const SizedBox(height: CrickSpacing.sm),
              Wrap(
                spacing: CrickSpacing.sm,
                runSpacing: CrickSpacing.sm,
                children: [
                  if (r.zeroDismissalsInObservedData)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                      decoration: BoxDecoration(
                        color: CrickColors.secondarySurface,
                        borderRadius: BorderRadius.circular(20),
                        border: Border.all(color: CrickColors.border),
                      ),
                      child: const Text(
                        '0 dismissals observed in sample',
                        style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
                      ),
                    ),
                  if (lowSample)
                    Container(
                      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                      decoration: BoxDecoration(
                        color: CrickColors.warningBg,
                        borderRadius: BorderRadius.circular(20),
                      ),
                      child: Text(
                        'Low sample size (${r.ballsFaced} balls across ${r.matchesCount} match(es))',
                        style: const TextStyle(
                          fontSize: 12,
                          fontWeight: FontWeight.w600,
                          color: CrickColors.warning,
                        ),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: CrickSpacing.sm),
              Text(
                cov != null
                    ? 'Scope: ${cov.appliedFiltersDescription} · Evaluated ${cov.filteredMatchesEvaluated}/${cov.totalCanonicalMatches} archive matches'
                        '${cov.earliestMatchDate != null ? ' · ${cov.earliestMatchDate} to ${cov.latestMatchDate ?? cov.earliestMatchDate}' : ''}'
                    : 'Scope: ${r.filterDescription}',
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        GridView.count(
          crossAxisCount: 2,
          crossAxisSpacing: 12,
          mainAxisSpacing: 12,
          childAspectRatio: 2.0,
          shrinkWrap: true,
          physics: const NeverScrollableScrollPhysics(),
          children: [
            _MetricCard(label: 'Runs', value: '${r.runs}'),
            _MetricCard(
              label: 'Balls faced',
              value: '${r.ballsFaced}',
              sub: '${r.legalBalls} legal balls',
            ),
            _MetricCard(
              label: 'Strike rate',
              value: r.strikeRate.toStringAsFixed(2),
              sub: '${r.fours}×4 · ${r.sixes}×6 (${r.boundaryPercentage.toStringAsFixed(1)}%)',
            ),
            _MetricCard(
              label: 'Dismissals',
              value: '${r.dismissals}',
              sub: r.nonBowlerDismissals > 0
                  ? 'Avg $avgStr · ${r.nonBowlerDismissals} non-bowler'
                  : 'Avg $avgStr · Dot ${r.dotBallPercentage.toStringAsFixed(1)}%',
            ),
          ],
        ),
        if (r.dismissalTypes.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Dismissal breakdown', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.sm),
                Wrap(
                  spacing: CrickSpacing.sm,
                  runSpacing: CrickSpacing.sm,
                  children: r.dismissalTypes.entries
                      .map(
                        (e) => Chip(
                          label: Text('${e.key}: ${e.value}'),
                        ),
                      )
                      .toList(),
                ),
              ],
            ),
          ),
        ],
        if (r.formatBreakdown.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          Text('Format breakdown', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...r.formatBreakdown.map(
            (f) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(f.format, style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 2),
                          Text(
                            '${f.matchesCount} match(es) · Dot ${f.dotBallPercentage.toStringAsFixed(1)}% · ${f.fours}×4 · ${f.sixes}×6',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                      ),
                    ),
                    Text(
                      '${f.runs} (${f.ballsFaced}) · ${f.dismissals} out · SR ${f.strikeRate.toStringAsFixed(1)}',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600, fontSize: 13),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
        if (r.matchHistory.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          Text('Match history (${r.matchHistory.length})',
              style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...r.matchHistory.map(
            (m) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                onTap: widget.onOpenMatch != null
                    ? () => widget.onOpenMatch!(m.matchId, true)
                    : null,
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(m.fixture, style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 2),
                          Text(
                            [
                              m.format,
                              if (m.matchDate != null) m.matchDate!,
                              if (m.competition != null && m.competition!.isNotEmpty) m.competition!,
                              if (m.season != null && m.season!.isNotEmpty) m.season!,
                            ].join(' · '),
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                      ),
                    ),
                    Column(
                      crossAxisAlignment: CrossAxisAlignment.end,
                      children: [
                        Text(
                          '${m.runs} (${m.ballsFaced})',
                          style: CrickTextStyles.tabularStyle(
                            const TextStyle(fontWeight: FontWeight.w600),
                          ),
                        ),
                        Text(
                          '${m.dismissals} out · ${m.fours}×4 ${m.sixes}×6',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ],
    );
  }
}

class _MetricCard extends StatelessWidget {
  final String label;
  final String value;
  final String? sub;

  const _MetricCard({required this.label, required this.value, this.sub});

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.md),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          Text(
            value,
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontSize: 20, fontWeight: FontWeight.w600),
            ),
          ),
          const SizedBox(height: 2),
          Text(label, style: Theme.of(context).textTheme.bodySmall),
          if (sub != null) ...[
            const SizedBox(height: 2),
            Text(
              sub!,
              maxLines: 1,
              overflow: TextOverflow.ellipsis,
              style: Theme.of(context).textTheme.bodySmall?.copyWith(fontSize: 11),
            ),
          ],
        ],
      ),
    );
  }
}
