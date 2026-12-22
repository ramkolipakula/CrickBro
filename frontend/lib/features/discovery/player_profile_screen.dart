import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/intelligence/player_forecast_card.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class PlayerProfileScreen extends StatefulWidget {
  final String playerName;
  final ValueChanged<String>? onSelectPlayer;
  final ValueChanged<String>? onExploreMatchups;
  final ValueChanged<String>? onComparePlayer;

  const PlayerProfileScreen({
    super.key,
    required this.playerName,
    this.onSelectPlayer,
    this.onExploreMatchups,
    this.onComparePlayer,
  });

  @override
  State<PlayerProfileScreen> createState() => _PlayerProfileScreenState();
}

class _PlayerProfileScreenState extends State<PlayerProfileScreen> {
  static const List<String> _formats = ['ALL', 'T20', 'ODI', 'TEST'];

  late String _activePlayerQuery;
  String _selectedFormat = 'ALL';
  String? _selectedSeason;

  PlayerProfileData? _profile;
  bool _loading = true;
  String? _error;
  bool _followBusy = false;
  int _tabIndex = 0;
  int _loadSeq = 0;

  @override
  void initState() {
    super.initState();
    _activePlayerQuery = widget.playerName;
    _load();
  }

  @override
  void didUpdateWidget(covariant PlayerProfileScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.playerName != widget.playerName) {
      _activePlayerQuery = widget.playerName;
      _selectedFormat = 'ALL';
      _selectedSeason = null;
      _load();
    }
  }

  Future<void> _load() async {
    final seq = ++_loadSeq;
    setState(() {
      _loading = true;
      _error = null;
    });
    final state = context.read<AppState>();
    try {
      final fetched = await state.api.fetchPlayerProfile(
        _activePlayerQuery,
        format: _selectedFormat == 'ALL' ? null : _selectedFormat,
        season: _selectedSeason,
      );
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _profile = fetched;
      });
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _error = _formatApiError(e);
      });
    } catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() {
        _error = 'Unable to load player profile: $e';
      });
    } finally {
      if (mounted && seq == _loadSeq) {
        setState(() => _loading = false);
      }
    }
  }

  void _openForecastSheet(PlayerProfileData p) {
    final queryName = (p.canonicalName != null && p.canonicalName!.isNotEmpty)
        ? p.canonicalName!
        : _activePlayerQuery;
    final fmt = _selectedFormat == 'ALL' ? 'T20' : _selectedFormat;
    showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      builder: (ctx) => _PlayerForecastSheet(
        playerName: queryName,
        format: fmt,
        api: context.read<AppState>().api,
      ),
    );
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode;
    if (code == 400) {
      return 'Invalid player query (400): ${e.message}';
    }
    if (code == 404) {
      return 'Player endpoint unavailable or not found (404): ${e.message}';
    }
    if (code == 429) {
      return 'Too many requests (429): ${e.message}. Wait a moment and retry.';
    }
    if (code == 503) {
      return 'CrickBro archive service temporarily unavailable (503).';
    }
    return e.message;
  }

  void _selectCandidate(PlayerCandidateModel candidate) {
    final target = candidate.canonicalName.isNotEmpty
        ? candidate.canonicalName
        : candidate.bestName;
    if (widget.onSelectPlayer != null) {
      widget.onSelectPlayer!(target);
      return;
    }
    setState(() {
      _activePlayerQuery = target;
      _selectedFormat = 'ALL';
      _selectedSeason = null;
    });
    _load();
  }

  String _formatNullableDouble(double? value, {int decimals = 2}) {
    if (value == null || !value.isFinite) return '—';
    return value.toStringAsFixed(decimals);
  }

  String _formatBallsAsOvers(int balls) {
    if (balls <= 0) return '0.0';
    return '${balls ~/ 6}.${balls % 6}';
  }

  @override
  Widget build(BuildContext context) {
    final p = _profile;
    final titleName = (p != null && p.name.isNotEmpty && !p.isAmbiguous)
        ? p.name
        : _activePlayerQuery;

    return Scaffold(
      appBar: AppBar(
        title: Text(titleName),
        actions: [
          if (p != null && !p.isAmbiguous && p.hasArchiveData)
            TextButton.icon(
              onPressed: () => _openForecastSheet(p),
              icon: const Icon(LucideIcons.trendingUp, size: 16),
              label: const Text('Forecast'),
            ),
        ],
      ),
      body: _loading
          ? const Center(child: CircularProgressIndicator(color: CrickColors.crimson))
          : _error != null || p == null
              ? _ErrorStateCard(
                  message: _error ?? 'Player profile unavailable.',
                  onRetry: _load,
                )
              : ListView(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  children: [
                    Row(
                      children: [
                        Container(
                          width: 56,
                          height: 56,
                          alignment: Alignment.center,
                          decoration: BoxDecoration(
                            color: CrickColors.white,
                            shape: BoxShape.circle,
                            border: Border.all(color: CrickColors.border),
                          ),
                          child: Text(
                            _initials(p.name.isNotEmpty ? p.name : _activePlayerQuery),
                            style: const TextStyle(fontWeight: FontWeight.w600),
                          ),
                        ),
                        const SizedBox(width: CrickSpacing.lg),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                p.name.isNotEmpty ? p.name : _activePlayerQuery,
                                style: Theme.of(context).textTheme.titleLarge,
                              ),
                              const SizedBox(height: 4),
                              Text(
                                p.roleSummary,
                                style: Theme.of(context).textTheme.bodySmall,
                              ),
                              if (p.canonicalName != null &&
                                  p.canonicalName!.isNotEmpty &&
                                  p.canonicalName != p.name) ...[
                                const SizedBox(height: 2),
                                Text(
                                  'Canonical: ${p.canonicalName}',
                                  style: Theme.of(context).textTheme.bodySmall,
                                ),
                              ],
                            ],
                          ),
                        ),
                        StatusPill(
                          label: p.isAmbiguous
                              ? 'Ambiguous'
                              : (p.hasArchiveData ? 'Archive' : 'No data'),
                          crimsonSoft: p.hasArchiveData && !p.isAmbiguous,
                        ),
                      ],
                    ),
                    const SizedBox(height: CrickSpacing.md),
                    Wrap(
                      spacing: CrickSpacing.sm,
                      runSpacing: CrickSpacing.sm,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        ..._formats.map(
                          (fmt) => ChoiceChip(
                            label: Text(fmt == 'ALL' ? 'All formats' : fmt),
                            selected: _selectedFormat == fmt,
                            selectedColor: CrickColors.crimsonTint,
                            onSelected: (_) {
                              if (_selectedFormat == fmt) return;
                              setState(() => _selectedFormat = fmt);
                              _load();
                            },
                          ),
                        ),
                        if (_selectedSeason != null)
                          InputChip(
                            label: Text('Season: $_selectedSeason'),
                            onDeleted: () {
                              setState(() => _selectedSeason = null);
                              _load();
                            },
                          ),
                      ],
                    ),
                    const SizedBox(height: CrickSpacing.lg),
                    if (p.isAmbiguous) ...[
                      _AmbiguousPlayerCard(
                        query: _activePlayerQuery,
                        statusMessage: p.statusMessage,
                        candidates: p.ambiguousCandidates,
                        onSelect: _selectCandidate,
                      ),
                    ] else if (!p.hasArchiveData) ...[
                      EmptyStateCard(
                        title: 'Insufficient archive data',
                        message: p.statusMessage ??
                            'No canonical public archive deliveries recorded for ${p.name} under the active filters.',
                        actionLabel: (_selectedFormat != 'ALL' || _selectedSeason != null)
                            ? 'Clear filters'
                            : null,
                        onAction: (_selectedFormat != 'ALL' || _selectedSeason != null)
                            ? () {
                                setState(() {
                                  _selectedFormat = 'ALL';
                                  _selectedSeason = null;
                                });
                                _load();
                              }
                            : null,
                      ),
                    ] else ...[
                      GridView.count(
                        crossAxisCount: 2,
                        crossAxisSpacing: 12,
                        mainAxisSpacing: 12,
                        childAspectRatio: 1.9,
                        shrinkWrap: true,
                        physics: const NeverScrollableScrollPhysics(),
                        children: [
                          _StatBox(label: 'Runs', value: '${p.runs}'),
                          _StatBox(
                            label: 'Average',
                            value: _formatNullableDouble(p.average),
                            footnote: p.average == null && p.inningsBatted > 0
                                ? 'Unbeaten (${p.notOuts} NO)'
                                : '${p.inningsBatted} inn · ${p.notOuts} NO',
                          ),
                          _StatBox(
                            label: 'Strike rate',
                            value: p.strikeRate.toStringAsFixed(2),
                            footnote: '${p.ballsFaced} balls',
                          ),
                          _StatBox(
                            label: 'Highest',
                            value: '${p.highestScore}',
                            footnote: '${p.fifties}×50 · ${p.hundreds}×100',
                          ),
                        ],
                      ),
                      const SizedBox(height: CrickSpacing.lg),
                      if (widget.onExploreMatchups != null || widget.onComparePlayer != null) ...[
                        Row(
                          children: [
                            if (widget.onExploreMatchups != null)
                              Expanded(
                                child: OutlinedButton.icon(
                                  onPressed: () => widget.onExploreMatchups!(
                                    p.canonicalName ?? p.name,
                                  ),
                                  icon: const Icon(LucideIcons.swords, size: 16),
                                  label: const Text('Explore Matchups'),
                                ),
                              ),
                            if (widget.onExploreMatchups != null &&
                                widget.onComparePlayer != null)
                              const SizedBox(width: CrickSpacing.sm),
                            if (widget.onComparePlayer != null)
                              Expanded(
                                child: OutlinedButton.icon(
                                  onPressed: () => widget.onComparePlayer!(
                                    p.canonicalName ?? p.name,
                                  ),
                                  icon: const Icon(LucideIcons.scale, size: 16),
                                  label: const Text('Compare Player'),
                                ),
                              ),
                          ],
                        ),
                        const SizedBox(height: CrickSpacing.lg),
                      ],
                      SegmentedTabs(
                        tabs: const ['Overview', 'Stats', 'Recent form'],
                        selectedIndex: _tabIndex,
                        onChanged: (i) => setState(() => _tabIndex = i),
                      ),
                      const SizedBox(height: CrickSpacing.lg),
                      if (_tabIndex == 0)
                        _buildOverviewTab(context, p)
                      else if (_tabIndex == 1)
                        _buildSplitsTab(context, p)
                      else
                        _buildRecentFormTab(context, p),
                    ],
                    const SizedBox(height: CrickSpacing.lg),
                    _ProvenanceFooter(
                      dataSource: p.dataSource,
                      matchCount: p.matchCount,
                      attribution: p.attribution,
                    ),
                    const SizedBox(height: CrickSpacing.lg),
                    Builder(
                      builder: (context) {
                        final state = context.watch<AppState>();
                        final followName =
                            (p.canonicalName != null && p.canonicalName!.isNotEmpty)
                                ? p.canonicalName!
                                : p.name;
                        final isFollowed = state.isPlayerFollowed(followName);
                        return FilledButton(
                          key: const Key('follow_player_btn'),
                          onPressed: _followBusy
                              ? null
                              : () async {
                                  setState(() => _followBusy = true);
                                  final ok = await state.toggleFollowPlayer(followName);
                                  if (!context.mounted) return;
                                  setState(() => _followBusy = false);
                                  if (!ok && state.engagementActionError != null) {
                                    ScaffoldMessenger.of(context).showSnackBar(
                                      SnackBar(content: Text(state.engagementActionError!)),
                                    );
                                  }
                                },
                          child: Text(isFollowed ? 'Following player' : 'Follow player'),
                        );
                      },
                    ),
                  ],
                ),
    );
  }

  Widget _buildOverviewTab(BuildContext context, PlayerProfileData p) {
    return Column(
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Career batting', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              _KeyValRow('Matches in archive', '${p.matches}'),
              const Divider(),
              _KeyValRow('Innings / Not outs', '${p.inningsBatted} / ${p.notOuts}'),
              const Divider(),
              _KeyValRow('Balls faced', '${p.ballsFaced}'),
              const Divider(),
              _KeyValRow('4s / 6s', '${p.fours} / ${p.sixes}'),
              const Divider(),
              _KeyValRow('50s / 100s', '${p.fifties} / ${p.hundreds}'),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Career bowling', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              _KeyValRow('Bowling innings', '${p.bowlingInnings}'),
              const Divider(),
              _KeyValRow(
                'Overs (legal balls)',
                '${_formatBallsAsOvers(p.bowlingBalls)} (${p.bowlingBalls})',
              ),
              const Divider(),
              _KeyValRow('Runs conceded / Wickets', '${p.runsConceded} / ${p.wickets}'),
              const Divider(),
              _KeyValRow('Economy', p.bowlingEconomy.toStringAsFixed(2)),
              const Divider(),
              _KeyValRow('Bowling average', _formatNullableDouble(p.bowlingAverage)),
              const Divider(),
              _KeyValRow('Bowling strike rate', _formatNullableDouble(p.bowlingStrikeRate)),
              const Divider(),
              _KeyValRow('Best bowling', p.bestBowling ?? '—'),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildSplitsTab(BuildContext context, PlayerProfileData p) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Format-wise statistics', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (p.byFormat.isEmpty)
          const EmptyStateCard(
            title: 'No format breakdown',
            message: 'No format splits available under the active filters.',
          )
        else
          ...p.byFormat.map(
            (f) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text(f.format, style: Theme.of(context).textTheme.titleMedium),
                        Text(
                          '${f.matches} match(es)',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                    const SizedBox(height: CrickSpacing.sm),
                    _KeyValRow(
                      'Batting',
                      '${f.runs} runs (${f.inningsBatted} inn, ${f.notOuts} NO) · Avg ${_formatNullableDouble(f.average)} · SR ${f.strikeRate.toStringAsFixed(1)} · HS ${f.highestScore}',
                    ),
                    if (f.bowlingBalls > 0 || f.wickets > 0) ...[
                      const Divider(),
                      _KeyValRow(
                        'Bowling',
                        '${f.wickets} wkts (${_formatBallsAsOvers(f.bowlingBalls)} ov) · Econ ${f.bowlingEconomy.toStringAsFixed(2)} · Best ${f.bestBowling ?? '—'}',
                      ),
                    ],
                  ],
                ),
              ),
            ),
          ),
        const SizedBox(height: CrickSpacing.lg),
        Text('Season-wise statistics', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (p.bySeason.isEmpty)
          const EmptyStateCard(
            title: 'No season breakdown',
            message: 'No season splits available under the active filters.',
          )
        else
          ...p.bySeason.map(
            (s) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                onTap: () {
                  setState(() => _selectedSeason = s.season);
                  _load();
                },
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text(s.season, style: Theme.of(context).textTheme.titleMedium),
                        Text(
                          '${s.matches} match(es)',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                    const SizedBox(height: CrickSpacing.xs),
                    _KeyValRow(
                      'Bat / Bowl',
                      '${s.runs} runs (Avg ${_formatNullableDouble(s.average)}, HS ${s.highestScore}) · ${s.wickets} wkts (Econ ${s.bowlingEconomy.toStringAsFixed(2)})',
                    ),
                  ],
                ),
              ),
            ),
          ),
      ],
    );
  }

  Widget _buildRecentFormTab(BuildContext context, PlayerProfileData p) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text('Recent innings in archive', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.xs),
          Text(
            'Ordered by most recent archived innings (multi-innings Test appearances listed separately).',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          const SizedBox(height: CrickSpacing.md),
          if (p.recentScores.isEmpty)
            const Text('No innings scores recorded under active filters.')
          else
            ...p.recentScores.map(
              (s) => Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Expanded(
                      child: Text('${s['fixture'] ?? 'Archived match'} (${s['format'] ?? ''})'),
                    ),
                    Text(
                      '${s['runs'] ?? 0}',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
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

  String _initials(String name) {
    final parts = name.trim().split(RegExp(r'\s+'));
    if (parts.isEmpty || parts.first.isEmpty) return 'PL';
    if (parts.length == 1) return parts.first[0].toUpperCase();
    return '${parts.first[0]}${parts[1][0]}'.toUpperCase();
  }
}

class _AmbiguousPlayerCard extends StatelessWidget {
  final String query;
  final String? statusMessage;
  final List<PlayerCandidateModel> candidates;
  final ValueChanged<PlayerCandidateModel> onSelect;

  const _AmbiguousPlayerCard({
    required this.query,
    required this.statusMessage,
    required this.candidates,
    required this.onSelect,
  });

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              const Icon(LucideIcons.users, size: 18, color: CrickColors.warning),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Multiple archived players match "$query"',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.xs),
          Text(
            statusMessage ??
                'Select an exact canonical player below to view career statistics without blending identities.',
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          const SizedBox(height: CrickSpacing.md),
          Wrap(
            spacing: CrickSpacing.sm,
            runSpacing: CrickSpacing.sm,
            children: candidates
                .map(
                  (c) => ActionChip(
                    label: Text(
                      c.cricsheetPersonId != null && c.cricsheetPersonId!.isNotEmpty
                          ? '${c.bestName} (${c.canonicalName} · ${c.cricsheetPersonId})'
                          : '${c.bestName} (${c.canonicalName})',
                    ),
                    onPressed: () => onSelect(c),
                  ),
                )
                .toList(),
          ),
        ],
      ),
    );
  }
}

class _ErrorStateCard extends StatelessWidget {
  final String message;
  final VoidCallback onRetry;

  const _ErrorStateCard({required this.message, required this.onRetry});

  @override
  Widget build(BuildContext context) {
    return Center(
      child: Padding(
        padding: const EdgeInsets.all(CrickSpacing.xl),
        child: CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.xl),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              const Icon(LucideIcons.triangleAlert, size: 28, color: CrickColors.crimson),
              const SizedBox(height: CrickSpacing.md),
              Text(
                message,
                textAlign: TextAlign.center,
                style: Theme.of(context).textTheme.bodyMedium,
              ),
              const SizedBox(height: CrickSpacing.lg),
              FilledButton.icon(
                onPressed: onRetry,
                icon: const Icon(LucideIcons.refreshCw, size: 16),
                label: const Text('Retry'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _ProvenanceFooter extends StatelessWidget {
  final String dataSource;
  final int matchCount;
  final String attribution;

  const _ProvenanceFooter({
    required this.dataSource,
    required this.matchCount,
    required this.attribution,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(CrickSpacing.md),
      decoration: BoxDecoration(
        color: CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
        border: Border.all(color: CrickColors.border),
      ),
      child: Text(
        [
          'Source: $dataSource',
          '$matchCount canonical match(es)',
          if (attribution.isNotEmpty) attribution,
        ].join(' · '),
        style: Theme.of(context).textTheme.bodySmall,
      ),
    );
  }
}

class _StatBox extends StatelessWidget {
  final String label;
  final String value;
  final String? footnote;

  const _StatBox({required this.label, required this.value, this.footnote});

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(12),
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
          if (footnote != null) ...[
            const SizedBox(height: 2),
            Text(
              footnote!,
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

class _KeyValRow extends StatelessWidget {
  final String label;
  final String value;

  const _KeyValRow(this.label, this.value);

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Flexible(child: Text(label, style: Theme.of(context).textTheme.bodyMedium)),
          const SizedBox(width: CrickSpacing.md),
          Flexible(
            child: Text(
              value,
              textAlign: TextAlign.right,
              style: CrickTextStyles.tabularStyle(
                const TextStyle(fontWeight: FontWeight.w600),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PlayerForecastSheet extends StatefulWidget {
  final String playerName;
  final String format;
  final CrickbroApiService api;

  const _PlayerForecastSheet({
    required this.playerName,
    required this.format,
    required this.api,
  });

  @override
  State<_PlayerForecastSheet> createState() => _PlayerForecastSheetState();
}

class _PlayerForecastSheetState extends State<_PlayerForecastSheet> {
  String _task = 'BATTING';
  PlayerForecastModel? _forecast;
  bool _loading = true;
  String? _error;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    setState(() {
      _loading = true;
      _error = null;
    });
    try {
      final fetched = await widget.api.fetchPlayerForecast(
        playerName: widget.playerName,
        format: widget.format,
        task: _task,
      );
      if (!mounted) return;
      setState(() {
        _forecast = fetched;
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = 'Unable to load player forecast: $e';
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Padding(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  '${widget.playerName} · Forecast',
                  style: Theme.of(context).textTheme.titleLarge,
                ),
                IconButton(
                  onPressed: () => Navigator.of(context).pop(),
                  icon: const Icon(LucideIcons.x),
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.sm),
            Wrap(
              spacing: CrickSpacing.sm,
              children: ['BATTING', 'BOWLING'].map((task) {
                return ChoiceChip(
                  label: Text(task),
                  selected: _task == task,
                  onSelected: (_) {
                    if (_task == task) return;
                    setState(() => _task = task);
                    _load();
                  },
                );
              }).toList(),
            ),
            const SizedBox(height: CrickSpacing.md),
            PlayerForecastCard(
              forecast: _forecast,
              loading: _loading,
              error: _error,
              onRetry: _load,
            ),
          ],
        ),
      ),
    );
  }
}
