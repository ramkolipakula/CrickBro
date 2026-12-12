import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:crickbro/widgets/team_badge.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class TeamProfileScreen extends StatefulWidget {
  final String teamName;
  final ValueChanged<String>? onSelectTeam;
  final ValueChanged<String>? onOpenPlayer;
  final void Function(String matchId, bool isLocal)? onOpenMatch;
  final ValueChanged<String>? onCompareTeam;

  const TeamProfileScreen({
    super.key,
    required this.teamName,
    this.onSelectTeam,
    this.onOpenPlayer,
    this.onOpenMatch,
    this.onCompareTeam,
  });

  @override
  State<TeamProfileScreen> createState() => _TeamProfileScreenState();
}

class _TeamProfileScreenState extends State<TeamProfileScreen> {
  static const List<String> _formats = ['ALL', 'T20', 'ODI', 'TEST'];

  late String _activeTeamQuery;
  String _selectedFormat = 'ALL';
  String? _selectedSeason;

  TeamProfileData? _data;
  bool _loading = true;
  String? _error;
  int _tabIndex = 0;
  int _loadSeq = 0;

  @override
  void initState() {
    super.initState();
    _activeTeamQuery = widget.teamName;
    _load();
  }

  @override
  void didUpdateWidget(covariant TeamProfileScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.teamName != widget.teamName) {
      _activeTeamQuery = widget.teamName;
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
      final fetched = await state.api.fetchTeamProfile(
        _activeTeamQuery,
        format: _selectedFormat == 'ALL' ? null : _selectedFormat,
        season: _selectedSeason,
      );
      if (!mounted || seq != _loadSeq) return;
      setState(() => _data = fetched);
    } on ApiException catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() => _error = _formatApiError(e));
    } catch (e) {
      if (!mounted || seq != _loadSeq) return;
      setState(() => _error = 'Unable to load team profile: $e');
    } finally {
      if (mounted && seq == _loadSeq) setState(() => _loading = false);
    }
  }

  String _formatApiError(ApiException e) {
    final code = e.statusCode;
    if (code == 400) {
      return 'Invalid team query (400): ${e.message}';
    }
    if (code == 404) {
      return 'Team endpoint unavailable or not found (404): ${e.message}';
    }
    if (code == 429) {
      return 'Too many requests (429): ${e.message}. Wait a moment and retry.';
    }
    if (code == 503) {
      return 'CrickBro archive service temporarily unavailable (503).';
    }
    return e.message;
  }

  void _selectAmbiguousTeam(String teamName) {
    if (widget.onSelectTeam != null) {
      widget.onSelectTeam!(teamName);
      return;
    }
    setState(() {
      _activeTeamQuery = teamName;
      _selectedFormat = 'ALL';
      _selectedSeason = null;
    });
    _load();
  }

  String _formatNullableDouble(double? value, {int decimals = 1, String suffix = ''}) {
    if (value == null || !value.isFinite) return '—';
    return '${value.toStringAsFixed(decimals)}$suffix';
  }

  @override
  Widget build(BuildContext context) {
    final data = _data;
    final titleName = (data != null && data.name.isNotEmpty && !data.isAmbiguous)
        ? data.name
        : _activeTeamQuery;

    return Scaffold(
      appBar: AppBar(title: Text(titleName)),
      body: _loading
          ? const Center(child: CircularProgressIndicator(color: CrickColors.crimson))
          : _error != null || data == null
              ? _TeamErrorCard(
                  message: _error ?? 'Team profile unavailable.',
                  onRetry: _load,
                )
              : ListView(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  children: [
                    Center(
                      child: Column(
                        children: [
                          TeamBadge(
                            teamName: data.name.isNotEmpty ? data.name : _activeTeamQuery,
                            shortName: data.shortName,
                            size: 76,
                            highlightCrimson: data.hasArchiveData && !data.isAmbiguous,
                          ),
                          const SizedBox(height: CrickSpacing.md),
                          Text(
                            data.isAmbiguous
                                ? 'Ambiguous team short name'
                                : (data.hasArchiveData
                                    ? 'Canonical Archived Team · ${data.matchesPlayed} match(es)'
                                    : 'No Canonical Archive Data'),
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                      ),
                    ),
                    const SizedBox(height: CrickSpacing.md),
                    Wrap(
                      spacing: CrickSpacing.sm,
                      runSpacing: CrickSpacing.sm,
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
                    if (data.isAmbiguous) ...[
                      _AmbiguousTeamCard(
                        query: _activeTeamQuery,
                        statusMessage: data.statusMessage,
                        candidates: data.ambiguousTeamCandidates,
                        onSelect: _selectAmbiguousTeam,
                      ),
                    ] else if (!data.hasArchiveData) ...[
                      EmptyStateCard(
                        title: 'Insufficient archive data',
                        message: data.statusMessage ??
                            'No canonical public archive matches recorded for ${data.name} under the active filters.',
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
                      Row(
                        children: [
                          _RecordBox(label: 'Played', value: '${data.matchesPlayed}'),
                          const SizedBox(width: 8),
                          _RecordBox(label: 'Wins', value: '${data.wins}'),
                          const SizedBox(width: 8),
                          _RecordBox(label: 'Losses', value: '${data.losses}'),
                        ],
                      ),
                      const SizedBox(height: CrickSpacing.sm),
                      Row(
                        children: [
                          _RecordBox(label: 'Ties', value: '${data.ties}'),
                          const SizedBox(width: 8),
                          _RecordBox(label: 'Draws', value: '${data.draws}'),
                          const SizedBox(width: 8),
                          _RecordBox(label: 'No result', value: '${data.noResult}'),
                        ],
                      ),
                      if (widget.onCompareTeam != null) ...[
                        const SizedBox(height: CrickSpacing.lg),
                        SizedBox(
                          width: double.infinity,
                          child: OutlinedButton.icon(
                            onPressed: () => widget.onCompareTeam!(data.name),
                            icon: const Icon(LucideIcons.scale, size: 16),
                            label: const Text('Compare Teams'),
                          ),
                        ),
                      ],
                      const SizedBox(height: CrickSpacing.lg),
                      SegmentedTabs(
                        tabs: const ['Overview', 'Splits', 'Results'],
                        selectedIndex: _tabIndex,
                        onChanged: (i) => setState(() => _tabIndex = i),
                      ),
                      const SizedBox(height: CrickSpacing.lg),
                      if (_tabIndex == 0)
                        _buildOverviewTab(context, data)
                      else if (_tabIndex == 1)
                        _buildSplitsTab(context, data)
                      else
                        _buildResultsTab(context, data),
                    ],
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
                          'Source: ${data.dataSource}',
                          '${data.matchesPlayed} canonical match(es)',
                          if (data.attribution.isNotEmpty) data.attribution,
                        ].join(' · '),
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ),
                  ],
                ),
    );
  }

  Widget _buildOverviewTab(BuildContext context, TeamProfileData data) {
    return Column(
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Recent form', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.md),
              if (data.recentForm.isEmpty)
                Text(
                  'No completed match results recorded under active filters.',
                  style: Theme.of(context).textTheme.bodyMedium,
                )
              else
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: data.recentForm.map((r) {
                    final isWin = r == 'W';
                    final isLoss = r == 'L';
                    return CircleAvatar(
                      radius: 17,
                      backgroundColor: isWin
                          ? CrickColors.crimsonTint
                          : CrickColors.secondarySurface,
                      child: Text(
                        r,
                        style: TextStyle(
                          fontSize: 13,
                          fontWeight: FontWeight.w600,
                          color: isWin
                              ? CrickColors.crimsonTintText
                              : isLoss
                                  ? CrickColors.inkPrimary
                                  : CrickColors.inkMuted,
                        ),
                      ),
                    );
                  }).toList(),
                ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Match situations', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              _KeyValRow(
                'Win rate',
                _formatNullableDouble(data.winPercentage, suffix: '%'),
              ),
              const Divider(),
              _KeyValRow(
                'Batting first (W / M)',
                '${data.battingFirstWins} / ${data.battingFirstMatches}',
              ),
              const Divider(),
              _KeyValRow(
                'Chasing (W / M)',
                '${data.chasingWins} / ${data.chasingMatches}',
              ),
              const Divider(),
              _KeyValRow('Toss wins', '${data.tossWins}'),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Top batters', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              if (data.topBatters.isEmpty)
                const Text('No archived batting leaders under active filters.')
              else
                ...data.topBatters.map(
                  (b) => ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    title: Text(b.playerName),
                    subtitle: Text('${b.matches} match(es) · SR ${b.secondaryMetric.toStringAsFixed(1)}'),
                    trailing: Text(
                      '${b.primaryValue} runs',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    onTap: widget.onOpenPlayer != null
                        ? () => widget.onOpenPlayer!(b.playerName)
                        : null,
                  ),
                ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.md),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Top bowlers', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.sm),
              if (data.topBowlers.isEmpty)
                const Text('No archived bowling leaders under active filters.')
              else
                ...data.topBowlers.map(
                  (b) => ListTile(
                    contentPadding: EdgeInsets.zero,
                    dense: true,
                    title: Text(b.playerName),
                    subtitle: Text('${b.matches} match(es) · Econ ${b.secondaryMetric.toStringAsFixed(2)}'),
                    trailing: Text(
                      '${b.primaryValue} wkts',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    onTap: widget.onOpenPlayer != null
                        ? () => widget.onOpenPlayer!(b.playerName)
                        : null,
                  ),
                ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildSplitsTab(BuildContext context, TeamProfileData data) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text('Format-wise performance', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (data.byFormat.isEmpty)
          const EmptyStateCard(
            title: 'No format breakdown',
            message: 'No format splits available under the active filters.',
          )
        else
          ...data.byFormat.map(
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
                    const SizedBox(height: CrickSpacing.xs),
                    _KeyValRow(
                      'W / L / T / D / NR',
                      '${f.wins} / ${f.losses} / ${f.ties} / ${f.draws} / ${f.noResult} (${_formatNullableDouble(f.winPercentage, suffix: '%')})',
                    ),
                    const Divider(),
                    _KeyValRow(
                      'Avg Runs For / Against',
                      '${_formatNullableDouble(f.avgRunsFor)} / ${_formatNullableDouble(f.avgRunsAgainst)}',
                    ),
                  ],
                ),
              ),
            ),
          ),
        const SizedBox(height: CrickSpacing.lg),
        Text('Season-wise performance', style: Theme.of(context).textTheme.titleMedium),
        const SizedBox(height: CrickSpacing.sm),
        if (data.bySeason.isEmpty)
          const EmptyStateCard(
            title: 'No season breakdown',
            message: 'No season splits available under the active filters.',
          )
        else
          ...data.bySeason.map(
            (s) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                onTap: () {
                  setState(() => _selectedSeason = s.season);
                  _load();
                },
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(s.season, style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 2),
                          Text(
                            '${s.matches} match(es) · W ${s.wins} · L ${s.losses} · T ${s.ties} · D ${s.draws} · NR ${s.noResult}',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                      ),
                    ),
                    Text(
                      _formatNullableDouble(s.winPercentage, suffix: '%'),
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
      ],
    );
  }

  Widget _buildResultsTab(BuildContext context, TeamProfileData data) {
    if (data.fixtures.isEmpty) {
      return const CrickCard(
        padding: EdgeInsets.all(CrickSpacing.lg),
        child: Text('No completed fixtures stored in archive yet.'),
      );
    }
    return Column(
      children: data.fixtures
          .map(
            (f) => Padding(
              padding: const EdgeInsets.only(bottom: 10),
              child: CrickCard(
                onTap: widget.onOpenMatch != null
                    ? () => widget.onOpenMatch!(f.matchId, f.source == 'LOCAL')
                    : null,
                padding: const EdgeInsets.all(CrickSpacing.lg),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(f.title, style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 4),
                          Text('${f.format} · ${f.statusText}'),
                        ],
                      ),
                    ),
                    if (widget.onOpenMatch != null)
                      const Icon(LucideIcons.chevronRight, size: 18, color: CrickColors.inkMuted),
                  ],
                ),
              ),
            ),
          )
          .toList(),
    );
  }
}

class _AmbiguousTeamCard extends StatelessWidget {
  final String query;
  final String? statusMessage;
  final List<String> candidates;
  final ValueChanged<String> onSelect;

  const _AmbiguousTeamCard({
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
              const Icon(LucideIcons.shieldAlert, size: 18, color: CrickColors.warning),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  'Multiple archived teams match "$query"',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
              ),
            ],
          ),
          const SizedBox(height: CrickSpacing.xs),
          Text(
            statusMessage ??
                'Select a full canonical team name below so separate teams are not blended.',
            style: Theme.of(context).textTheme.bodyMedium,
          ),
          const SizedBox(height: CrickSpacing.md),
          Wrap(
            spacing: CrickSpacing.sm,
            runSpacing: CrickSpacing.sm,
            children: candidates
                .map(
                  (team) => ActionChip(
                    label: Text(team),
                    onPressed: () => onSelect(team),
                  ),
                )
                .toList(),
          ),
        ],
      ),
    );
  }
}

class _TeamErrorCard extends StatelessWidget {
  final String message;
  final VoidCallback onRetry;

  const _TeamErrorCard({required this.message, required this.onRetry});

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
              Text(message, textAlign: TextAlign.center),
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

class _RecordBox extends StatelessWidget {
  final String label;
  final String value;

  const _RecordBox({required this.label, required this.value});

  @override
  Widget build(BuildContext context) {
    return Expanded(
      child: CrickCard(
        padding: const EdgeInsets.symmetric(vertical: 14),
        child: Column(
          children: [
            Text(
              value,
              style: CrickTextStyles.tabularStyle(
                const TextStyle(fontSize: 20, fontWeight: FontWeight.w600),
              ),
            ),
            const SizedBox(height: 4),
            Text(label, style: Theme.of(context).textTheme.bodySmall),
          ],
        ),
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
