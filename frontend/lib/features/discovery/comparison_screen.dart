import 'dart:async';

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

class ComparisonScreen extends StatefulWidget {
  final int initialTab;
  final String? initialFirst;
  final String? initialSecond;
  final void Function(String matchId, bool isLocal)? onOpenMatch;
  final void Function(String batter, String bowler)? onExploreMatchup;
  final ValueChanged<String>? onOpenPlayer;
  final ValueChanged<String>? onOpenTeam;

  const ComparisonScreen({
    super.key,
    this.initialTab = 0,
    this.initialFirst,
    this.initialSecond,
    this.onOpenMatch,
    this.onExploreMatchup,
    this.onOpenPlayer,
    this.onOpenTeam,
  });

  @override
  State<ComparisonScreen> createState() => _ComparisonScreenState();
}

class _ComparisonScreenState extends State<ComparisonScreen> {
  static const List<String> _formats = ['ALL', 'T20', 'ODI', 'TEST'];
  static const List<String> _modes = ['ALL', 'BATTING', 'BOWLING'];

  late int _tabIndex;
  late final TextEditingController _playerAController;
  late final TextEditingController _playerBController;
  late final TextEditingController _teamAController;
  late final TextEditingController _teamBController;

  String _playerMode = 'ALL';
  String _selectedFormat = 'ALL';
  String? _selectedSeason;

  ArchiveFacetsModel? _facets;
  List<PlayerCandidateModel> _playerASuggestions = const [];
  List<PlayerCandidateModel> _playerBSuggestions = const [];
  Timer? _playerADebounce;
  Timer? _playerBDebounce;

  PlayerComparisonModel? _playerComparison;
  TeamComparisonModel? _teamComparison;
  bool _loading = false;
  String? _error;

  @override
  void initState() {
    super.initState();
    _tabIndex = widget.initialTab == 1 ? 1 : 0;
    _playerAController = TextEditingController(
      text: _tabIndex == 0 ? (widget.initialFirst ?? '') : '',
    );
    _playerBController = TextEditingController(
      text: _tabIndex == 0 ? (widget.initialSecond ?? '') : '',
    );
    _teamAController = TextEditingController(
      text: _tabIndex == 1 ? (widget.initialFirst ?? '') : '',
    );
    _teamBController = TextEditingController(
      text: _tabIndex == 1 ? (widget.initialSecond ?? '') : '',
    );
    _loadFacets();
    if (_tabIndex == 0 &&
        _playerAController.text.trim().isNotEmpty &&
        _playerBController.text.trim().isNotEmpty) {
      _compare();
    } else if (_tabIndex == 1 &&
        _teamAController.text.trim().isNotEmpty &&
        _teamBController.text.trim().isNotEmpty) {
      _compare();
    }
  }

  @override
  void didUpdateWidget(covariant ComparisonScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.initialTab != widget.initialTab ||
        oldWidget.initialFirst != widget.initialFirst ||
        oldWidget.initialSecond != widget.initialSecond) {
      _tabIndex = widget.initialTab == 1 ? 1 : 0;
      if (_tabIndex == 0) {
        _playerAController.text = widget.initialFirst ?? '';
        _playerBController.text = widget.initialSecond ?? '';
        if (_playerAController.text.trim().isNotEmpty &&
            _playerBController.text.trim().isNotEmpty) {
          _compare();
        }
      } else {
        _teamAController.text = widget.initialFirst ?? '';
        _teamBController.text = widget.initialSecond ?? '';
        if (_teamAController.text.trim().isNotEmpty &&
            _teamBController.text.trim().isNotEmpty) {
          _compare();
        }
      }
      setState(() {});
    }
  }

  @override
  void dispose() {
    _playerADebounce?.cancel();
    _playerBDebounce?.cancel();
    _playerAController.dispose();
    _playerBController.dispose();
    _teamAController.dispose();
    _teamBController.dispose();
    super.dispose();
  }

  Future<void> _loadFacets() async {
    try {
      final f = await context.read<AppState>().api.fetchArchiveFacetsModel();
      if (!mounted) return;
      setState(() {
        _facets = f;
        if (_selectedSeason != null && !f.seasons.contains(_selectedSeason)) {
          _selectedSeason = null;
        }
      });
    } catch (_) {}
  }

  void _onPlayerSearchChanged(String raw, {required bool isA}) {
    if (isA) {
      _playerADebounce?.cancel();
    } else {
      _playerBDebounce?.cancel();
    }
    final clean = raw.trim();
    if (clean.length < 2) {
      setState(() {
        if (isA) {
          _playerASuggestions = const [];
        } else {
          _playerBSuggestions = const [];
        }
      });
      return;
    }
    final timer = Timer(const Duration(milliseconds: 220), () async {
      try {
        final page = await context.read<AppState>().api.searchHistoricalPlayers(
              query: clean,
              size: 5,
            );
        if (!mounted) return;
        setState(() {
          if (isA) {
            _playerASuggestions = page.items;
          } else {
            _playerBSuggestions = page.items;
          }
        });
      } catch (_) {}
    });
    if (isA) {
      _playerADebounce = timer;
    } else {
      _playerBDebounce = timer;
    }
  }

  Future<void> _compare() async {
    final first = _tabIndex == 0
        ? _playerAController.text.trim()
        : _teamAController.text.trim();
    final second = _tabIndex == 0
        ? _playerBController.text.trim()
        : _teamBController.text.trim();

    if (first.isEmpty || second.isEmpty) {
      setState(() {
        _error = _tabIndex == 0
            ? 'Enter two players to compare.'
            : 'Enter two teams to compare.';
      });
      return;
    }

    setState(() {
      _loading = true;
      _error = null;
      _playerASuggestions = const [];
      _playerBSuggestions = const [];
    });

    final api = context.read<AppState>().api;
    try {
      if (_tabIndex == 0) {
        final res = await api.fetchPlayerComparison(
          playerA: first,
          playerB: second,
          mode: _playerMode,
          format: _selectedFormat == 'ALL' ? null : _selectedFormat,
          season: _selectedSeason,
        );
        if (mounted) setState(() => _playerComparison = res);
      } else {
        final res = await api.fetchTeamComparison(
          teamA: first,
          teamB: second,
          format: _selectedFormat == 'ALL' ? null : _selectedFormat,
          season: _selectedSeason,
        );
        if (mounted) setState(() => _teamComparison = res);
      }
    } on ApiException catch (e) {
      if (mounted) setState(() => _error = _formatApiError(e));
    } catch (e) {
      if (mounted) setState(() => _error = 'Unable to load comparison: $e');
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode;
    if (code == 400) {
      return 'Invalid comparison request (400): ${e.message}';
    }
    if (code == 404) {
      return 'Comparison resource not found (404): ${e.message}';
    }
    if (code == 429) {
      return 'Too many requests (429): ${e.message}. Wait a moment and retry.';
    }
    if (code == 503) {
      return 'Comparison archive service temporarily unavailable (503).';
    }
    return e.message;
  }

  void _swapInputs() {
    if (_tabIndex == 0) {
      final tmp = _playerAController.text;
      _playerAController.text = _playerBController.text;
      _playerBController.text = tmp;
    } else {
      final tmp = _teamAController.text;
      _teamAController.text = _teamBController.text;
      _teamBController.text = tmp;
    }
    final a = _tabIndex == 0 ? _playerAController.text.trim() : _teamAController.text.trim();
    final b = _tabIndex == 0 ? _playerBController.text.trim() : _teamBController.text.trim();
    if (a.isNotEmpty && b.isNotEmpty) {
      _compare();
    } else {
      setState(() {});
    }
  }

  String _fmtDouble(double? v, {int decimals = 2, String suffix = ''}) {
    if (v == null || !v.isFinite) return '—';
    return '${v.toStringAsFixed(decimals)}$suffix';
  }

  @override
  Widget build(BuildContext context) {
    final seasons = _facets?.seasons ?? const <String>[];

    return Scaffold(
      appBar: AppBar(title: const Text('Compare Intelligence')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          SegmentedTabs(
            tabs: const ['Players', 'Teams'],
            selectedIndex: _tabIndex,
            onChanged: (i) {
              setState(() {
                _tabIndex = i;
                _error = null;
              });
            },
          ),
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                if (_tabIndex == 0) ...[
                  TextField(
                    key: const ValueKey('compare-player-a'),
                    controller: _playerAController,
                    onChanged: (v) => _onPlayerSearchChanged(v, isA: true),
                    onSubmitted: (_) => _compare(),
                    decoration: const InputDecoration(
                      labelText: 'Player A',
                      hintText: 'e.g. V Kohli',
                      prefixIcon: Icon(LucideIcons.user, size: 18),
                    ),
                  ),
                  if (_playerASuggestions.isNotEmpty) ...[
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      children: _playerASuggestions
                          .map(
                            (c) => ActionChip(
                              label: Text(c.bestName),
                              onPressed: () {
                                _playerAController.text = c.canonicalName;
                                setState(() => _playerASuggestions = const []);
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
                          key: const ValueKey('compare-player-b'),
                          controller: _playerBController,
                          onChanged: (v) => _onPlayerSearchChanged(v, isA: false),
                          onSubmitted: (_) => _compare(),
                          decoration: const InputDecoration(
                            labelText: 'Player B',
                            hintText: 'e.g. RG Sharma',
                            prefixIcon: Icon(LucideIcons.userCheck, size: 18),
                          ),
                        ),
                      ),
                      const SizedBox(width: CrickSpacing.sm),
                      IconButton.outlined(
                        tooltip: 'Swap players',
                        onPressed: _swapInputs,
                        icon: const Icon(LucideIcons.arrowUpDown, size: 18),
                      ),
                    ],
                  ),
                  if (_playerBSuggestions.isNotEmpty) ...[
                    const SizedBox(height: 6),
                    Wrap(
                      spacing: 6,
                      runSpacing: 6,
                      children: _playerBSuggestions
                          .map(
                            (c) => ActionChip(
                              label: Text(c.bestName),
                              onPressed: () {
                                _playerBController.text = c.canonicalName;
                                setState(() => _playerBSuggestions = const []);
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
                    children: _modes
                        .map(
                          (m) => ChoiceChip(
                            label: Text(m == 'ALL' ? 'All skills' : m),
                            selected: _playerMode == m,
                            selectedColor: CrickColors.crimsonTint,
                            onSelected: (_) => setState(() => _playerMode = m),
                          ),
                        )
                        .toList(),
                  ),
                ] else ...[
                  TextField(
                    key: const ValueKey('compare-team-a'),
                    controller: _teamAController,
                    onSubmitted: (_) => _compare(),
                    decoration: const InputDecoration(
                      labelText: 'Team A',
                      hintText: 'e.g. India',
                      prefixIcon: Icon(LucideIcons.shield, size: 18),
                    ),
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  Row(
                    children: [
                      Expanded(
                        child: TextField(
                          key: const ValueKey('compare-team-b'),
                          controller: _teamBController,
                          onSubmitted: (_) => _compare(),
                          decoration: const InputDecoration(
                            labelText: 'Team B',
                            hintText: 'e.g. Australia',
                            prefixIcon: Icon(LucideIcons.shieldCheck, size: 18),
                          ),
                        ),
                      ),
                      const SizedBox(width: CrickSpacing.sm),
                      IconButton.outlined(
                        tooltip: 'Swap teams',
                        onPressed: _swapInputs,
                        icon: const Icon(LucideIcons.arrowUpDown, size: 18),
                      ),
                    ],
                  ),
                ],
                const SizedBox(height: CrickSpacing.md),
                Wrap(
                  spacing: CrickSpacing.sm,
                  runSpacing: CrickSpacing.sm,
                  children: _formats
                      .map(
                        (f) => ChoiceChip(
                          label: Text(f == 'ALL' ? 'All formats' : f),
                          selected: _selectedFormat == f,
                          selectedColor: CrickColors.crimsonTint,
                          onSelected: (_) => setState(() => _selectedFormat = f),
                        ),
                      )
                      .toList(),
                ),
                if (seasons.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.md),
                  DropdownButtonFormField<String?>(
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
                ],
                const SizedBox(height: CrickSpacing.lg),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton.icon(
                    key: const ValueKey('compare-submit-btn'),
                    onPressed: _loading ? null : _compare,
                    icon: const Icon(LucideIcons.scale, size: 16),
                    label: Text(_tabIndex == 0 ? 'Compare Players' : 'Compare Teams'),
                  ),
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
                    onPressed: _compare,
                    icon: const Icon(LucideIcons.refreshCw, size: 15),
                    label: const Text('Retry'),
                  ),
                ],
              ),
            )
          else if (_tabIndex == 0)
            _buildPlayerComparisonBody(context)
          else
            _buildTeamComparisonBody(context),
        ],
      ),
    );
  }

  Widget _buildPlayerComparisonBody(BuildContext context) {
    final comp = _playerComparison;
    if (comp == null) {
      return const EmptyStateCard(
        title: 'Compare two players side-by-side',
        message:
            'Enter two canonical or display player names to compare career batting, bowling, and direct head-to-head archive records.',
      );
    }

    if (comp.status == 'AMBIGUOUS') {
      return CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('AMBIGUOUS · Disambiguate player selection',
                style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: CrickSpacing.xs),
            Text(comp.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
            if (comp.playerA.ambiguousCandidates.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Player A candidates', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: comp.playerA.ambiguousCandidates
                    .map(
                      (c) => ActionChip(
                        label: Text('${c.bestName} (${c.canonicalName})'),
                        onPressed: () {
                          _playerAController.text = c.canonicalName;
                          _compare();
                        },
                      ),
                    )
                    .toList(),
              ),
            ],
            if (comp.playerB.ambiguousCandidates.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Player B candidates', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: comp.playerB.ambiguousCandidates
                    .map(
                      (c) => ActionChip(
                        label: Text('${c.bestName} (${c.canonicalName})'),
                        onPressed: () {
                          _playerBController.text = c.canonicalName;
                          _compare();
                        },
                      ),
                    )
                    .toList(),
              ),
            ],
          ],
        ),
      );
    }

    if (comp.status == 'INSUFFICIENT_DATA') {
      return EmptyStateCard(
        title: 'INSUFFICIENT_DATA · No archive records',
        message: comp.statusMessage,
      );
    }

    final a = comp.playerA;
    final b = comp.playerB;
    String aVal(String Function(PlayerProfileData p) fn) => a.hasArchiveData ? fn(a) : '—';
    String bVal(String Function(PlayerProfileData p) fn) => b.hasArchiveData ? fn(b) : '—';

    final showBat = comp.mode == 'ALL' || comp.mode == 'BATTING';
    final showBowl = comp.mode == 'ALL' || comp.mode == 'BOWLING';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _StatusProvenanceCard(
          status: comp.status,
          message: comp.statusMessage,
          dataSource: comp.dataSource,
          attribution: comp.attribution,
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            children: [
              Row(
                children: [
                  Expanded(
                    child: InkWell(
                      onTap: widget.onOpenPlayer != null
                          ? () => widget.onOpenPlayer!(a.canonicalName ?? a.name)
                          : null,
                      child: Text(
                        a.name,
                        textAlign: TextAlign.left,
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                  ),
                  const SizedBox(width: 8),
                  Text('Metric', style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(width: 8),
                  Expanded(
                    child: InkWell(
                      onTap: widget.onOpenPlayer != null
                          ? () => widget.onOpenPlayer!(b.canonicalName ?? b.name)
                          : null,
                      child: Text(
                        b.name,
                        textAlign: TextAlign.right,
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                  ),
                ],
              ),
              const Divider(),
              _CompareRow('Matches', aVal((p) => '${p.matches}'), bVal((p) => '${p.matches}')),
              if (showBat) ...[
                _CompareRow(
                  'Innings / NO',
                  aVal((p) => '${p.inningsBatted} / ${p.notOuts}'),
                  bVal((p) => '${p.inningsBatted} / ${p.notOuts}'),
                ),
                _CompareRow('Runs', aVal((p) => '${p.runs}'), bVal((p) => '${p.runs}')),
                _CompareRow(
                  'Average',
                  aVal((p) => _fmtDouble(p.average)),
                  bVal((p) => _fmtDouble(p.average)),
                ),
                _CompareRow(
                  'Strike rate',
                  aVal((p) => p.strikeRate.toStringAsFixed(2)),
                  bVal((p) => p.strikeRate.toStringAsFixed(2)),
                ),
                _CompareRow(
                  'Highest',
                  aVal((p) => '${p.highestScore}'),
                  bVal((p) => '${p.highestScore}'),
                ),
                _CompareRow(
                  '50s / 100s',
                  aVal((p) => '${p.fifties} / ${p.hundreds}'),
                  bVal((p) => '${p.fifties} / ${p.hundreds}'),
                ),
                _CompareRow(
                  '4s / 6s',
                  aVal((p) => '${p.fours} / ${p.sixes}'),
                  bVal((p) => '${p.fours} / ${p.sixes}'),
                ),
              ],
              if (showBowl) ...[
                _CompareRow(
                  'Wickets',
                  aVal((p) => '${p.wickets}'),
                  bVal((p) => '${p.wickets}'),
                ),
                _CompareRow(
                  'Economy',
                  aVal((p) => p.bowlingEconomy.toStringAsFixed(2)),
                  bVal((p) => p.bowlingEconomy.toStringAsFixed(2)),
                ),
                _CompareRow(
                  'Bowling avg',
                  aVal((p) => _fmtDouble(p.bowlingAverage)),
                  bVal((p) => _fmtDouble(p.bowlingAverage)),
                ),
                _CompareRow(
                  'Bowling SR',
                  aVal((p) => _fmtDouble(p.bowlingStrikeRate)),
                  bVal((p) => _fmtDouble(p.bowlingStrikeRate)),
                ),
                _CompareRow(
                  'Best bowling',
                  aVal((p) => p.bestBowling ?? '—'),
                  bVal((p) => p.bestBowling ?? '—'),
                ),
              ],
            ],
          ),
        ),
        if (comp.headToHeadMatchup != null &&
            comp.headToHeadMatchup!.hasHistoricalData) ...[
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text('Direct Head-to-Head Matchup',
                    style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: 6),
                Text(
                  '${comp.headToHeadMatchup!.batterName} vs ${comp.headToHeadMatchup!.bowlerName} (${comp.headToHeadMatchup!.scopeLabel})',
                  style: Theme.of(context).textTheme.bodyMedium,
                ),
                const SizedBox(height: 8),
                Text(
                  '${comp.headToHeadMatchup!.runs} runs (${comp.headToHeadMatchup!.ballsFaced} balls) · ${comp.headToHeadMatchup!.dismissals} out · SR ${comp.headToHeadMatchup!.strikeRate.toStringAsFixed(1)}',
                  style: CrickTextStyles.tabularStyle(
                    const TextStyle(fontWeight: FontWeight.w600),
                  ),
                ),
                if (widget.onExploreMatchup != null) ...[
                  const SizedBox(height: CrickSpacing.sm),
                  OutlinedButton.icon(
                    onPressed: () => widget.onExploreMatchup!(
                      comp.headToHeadMatchup!.batterName,
                      comp.headToHeadMatchup!.bowlerName,
                    ),
                    icon: const Icon(LucideIcons.swords, size: 15),
                    label: const Text('Open in Matchup Explorer'),
                  ),
                ],
              ],
            ),
          ),
        ],
      ],
    );
  }

  Widget _buildTeamComparisonBody(BuildContext context) {
    final comp = _teamComparison;
    if (comp == null) {
      return const EmptyStateCard(
        title: 'Compare two teams head-to-head',
        message:
            'Enter two canonical archived team names to inspect head-to-head results, format splits, and recent meetings.',
      );
    }

    if (comp.status == 'AMBIGUOUS') {
      return CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text('AMBIGUOUS · Disambiguate team selection',
                style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: CrickSpacing.xs),
            Text(comp.statusMessage, style: Theme.of(context).textTheme.bodyMedium),
            if (comp.teamA.ambiguousTeamCandidates.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Team A candidates', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: comp.teamA.ambiguousTeamCandidates
                    .map(
                      (t) => ActionChip(
                        label: Text(t),
                        onPressed: () {
                          _teamAController.text = t;
                          _compare();
                        },
                      ),
                    )
                    .toList(),
              ),
            ],
            if (comp.teamB.ambiguousTeamCandidates.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Team B candidates', style: Theme.of(context).textTheme.labelLarge),
              const SizedBox(height: 6),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                children: comp.teamB.ambiguousTeamCandidates
                    .map(
                      (t) => ActionChip(
                        label: Text(t),
                        onPressed: () {
                          _teamBController.text = t;
                          _compare();
                        },
                      ),
                    )
                    .toList(),
              ),
            ],
          ],
        ),
      );
    }

    if (comp.status == 'INSUFFICIENT_DATA') {
      return EmptyStateCard(
        title: 'INSUFFICIENT_DATA · No archive matches',
        message: comp.statusMessage,
      );
    }

    final a = comp.teamA;
    final b = comp.teamB;
    String aVal(String Function(TeamProfileData t) fn) => a.hasArchiveData ? fn(a) : '—';
    String bVal(String Function(TeamProfileData t) fn) => b.hasArchiveData ? fn(b) : '—';

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        _StatusProvenanceCard(
          status: comp.status,
          message: comp.statusMessage,
          dataSource: comp.dataSource,
          attribution: comp.attribution,
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Head-to-Head Summary', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: 4),
              Text(comp.headToHead.summary, style: Theme.of(context).textTheme.bodyMedium),
              const SizedBox(height: CrickSpacing.sm),
              _CompareRow('H2H Matches', '${comp.headToHead.totalMatches}', '${comp.headToHead.totalMatches}'),
              _CompareRow('H2H Wins', '${comp.headToHead.teamAWins}', '${comp.headToHead.teamBWins}'),
              if (comp.headToHead.byFormat.isNotEmpty) ...[
                const Divider(),
                ...comp.headToHead.byFormat.map(
                  (f) => Padding(
                    padding: const EdgeInsets.symmetric(vertical: 4),
                    child: Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text(f.format, style: Theme.of(context).textTheme.bodySmall),
                        Text(
                          '${a.name} ${f.teamAWins} – ${f.teamBWins} ${b.name} (${f.totalMatches} matches)',
                          style: CrickTextStyles.tabularStyle(
                            Theme.of(context).textTheme.bodySmall!,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            children: [
              Row(
                children: [
                  Expanded(
                    child: InkWell(
                      onTap: widget.onOpenTeam != null
                          ? () => widget.onOpenTeam!(a.name)
                          : null,
                      child: Text(a.name, style: Theme.of(context).textTheme.titleMedium),
                    ),
                  ),
                  Text('Overall', style: Theme.of(context).textTheme.bodySmall),
                  Expanded(
                    child: InkWell(
                      onTap: widget.onOpenTeam != null
                          ? () => widget.onOpenTeam!(b.name)
                          : null,
                      child: Text(
                        b.name,
                        textAlign: TextAlign.right,
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                    ),
                  ),
                ],
              ),
              const Divider(),
              _CompareRow('Played', aVal((t) => '${t.matchesPlayed}'), bVal((t) => '${t.matchesPlayed}')),
              _CompareRow('Wins', aVal((t) => '${t.wins}'), bVal((t) => '${t.wins}')),
              _CompareRow('Losses', aVal((t) => '${t.losses}'), bVal((t) => '${t.losses}')),
              _CompareRow('Ties / Draws', aVal((t) => '${t.ties} / ${t.draws}'), bVal((t) => '${t.ties} / ${t.draws}')),
              _CompareRow('No result', aVal((t) => '${t.noResult}'), bVal((t) => '${t.noResult}')),
              _CompareRow('Win %', aVal((t) => _fmtDouble(t.winPercentage, decimals: 1, suffix: '%')), bVal((t) => _fmtDouble(t.winPercentage, decimals: 1, suffix: '%'))),
              _CompareRow('Bat first W/M', aVal((t) => '${t.battingFirstWins}/${t.battingFirstMatches}'), bVal((t) => '${t.battingFirstWins}/${t.battingFirstMatches}')),
              _CompareRow('Chase W/M', aVal((t) => '${t.chasingWins}/${t.chasingMatches}'), bVal((t) => '${t.chasingWins}/${t.chasingMatches}')),
              _CompareRow('Toss wins', aVal((t) => '${t.tossWins}'), bVal((t) => '${t.tossWins}')),
            ],
          ),
        ),
        if (comp.recentMeetings.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.md),
          Text('Recent meetings (${comp.recentMeetings.length})',
              style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...comp.recentMeetings.map(
            (m) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                onTap: widget.onOpenMatch != null
                    ? () => widget.onOpenMatch!(m.matchId, true)
                    : null,
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text('${m.teamA} vs ${m.teamB}',
                        style: Theme.of(context).textTheme.titleMedium),
                    const SizedBox(height: 2),
                    Text(
                      [
                        m.format,
                        if (m.matchDate != null) m.matchDate!,
                        if (m.competition != null && m.competition!.isNotEmpty) m.competition!,
                        if (m.resultSummary != null && m.resultSummary!.isNotEmpty) m.resultSummary!,
                      ].join(' · '),
                      style: Theme.of(context).textTheme.bodySmall,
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

class _StatusProvenanceCard extends StatelessWidget {
  final String status;
  final String message;
  final String dataSource;
  final String attribution;

  const _StatusProvenanceCard({
    required this.status,
    required this.message,
    required this.dataSource,
    required this.attribution,
  });

  @override
  Widget build(BuildContext context) {
    final isPartial = status == 'PARTIAL_DATA';
    return Container(
      padding: const EdgeInsets.all(CrickSpacing.md),
      decoration: BoxDecoration(
        color: isPartial ? CrickColors.warningBg : CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              StatusPill(label: status, crimsonSoft: !isPartial),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  message,
                  style: Theme.of(context).textTheme.bodyMedium,
                ),
              ),
            ],
          ),
          const SizedBox(height: 4),
          Text(
            ['Source: $dataSource', if (attribution.isNotEmpty) attribution].join(' · '),
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }
}

class _CompareRow extends StatelessWidget {
  final String label;
  final String left;
  final String right;

  const _CompareRow(this.label, this.left, this.right);

  @override
  Widget build(BuildContext context) {
    final numStyle = CrickTextStyles.tabularStyle(
      const TextStyle(fontWeight: FontWeight.w600),
    );
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        children: [
          Expanded(child: Text(left, textAlign: TextAlign.left, style: numStyle)),
          Expanded(
            child: Text(
              label,
              textAlign: TextAlign.center,
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ),
          Expanded(child: Text(right, textAlign: TextAlign.right, style: numStyle)),
        ],
      ),
    );
  }
}
