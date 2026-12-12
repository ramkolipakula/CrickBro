import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class MatchPreviewScreen extends StatefulWidget {
  final MatchSummaryModel match;
  final VoidCallback onOpenMatchCentre;

  const MatchPreviewScreen({
    super.key,
    required this.match,
    required this.onOpenMatchCentre,
  });

  @override
  State<MatchPreviewScreen> createState() => _MatchPreviewScreenState();
}

class _MatchPreviewScreenState extends State<MatchPreviewScreen> {
  MatchPreviewModel? _preview;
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

    if (widget.match.isSample || widget.match.matchId.startsWith('sample-')) {
      final tA = widget.match.teams.isNotEmpty ? widget.match.teams[0].name : 'Team A';
      final tB = widget.match.teams.length > 1 ? widget.match.teams[1].name : 'Team B';
      setState(() {
        _preview = MatchPreviewModel(
          matchId: widget.match.matchId,
          matchSource: 'SAMPLE_DEMO',
          teamA: tA,
          teamB: tB,
          format: widget.match.format,
          venue: widget.match.venue,
          hasArchiveData: false,
          status: 'INSUFFICIENT_DATA',
          statusMessage: 'Demo Preview mode — connect CrickBro backend with archived matches for real team form and pre-match outlook.',
          teamAForm: TeamFormPreviewModel(
            teamName: tA,
            recentForm: const [],
            wins: 0,
            losses: 0,
            drawsOrNoResult: 0,
            matchesEvaluated: 0,
          ),
          teamBForm: TeamFormPreviewModel(
            teamName: tB,
            recentForm: const [],
            wins: 0,
            losses: 0,
            drawsOrNoResult: 0,
            matchesEvaluated: 0,
          ),
          headToHead: const HeadToHeadPreviewModel(
            totalMatches: 0,
            teamAWins: 0,
            teamBWins: 0,
            drawsOrNoResult: 0,
            summary: 'Unavailable in Demo Preview mode.',
          ),
          venueSummary: null,
          teamAWinOutlookPercent: null,
          teamBWinOutlookPercent: null,
          outlookBasis: 'Demo Preview',
          dataSource: 'SAMPLE_DEMO',
        );
        _loading = false;
      });
      return;
    }

    try {
      final tA = widget.match.teams.isNotEmpty ? widget.match.teams[0].name : null;
      final tB = widget.match.teams.length > 1 ? widget.match.teams[1].name : null;
      final fetched = await context.read<AppState>().api.fetchMatchPreview(
            matchId: widget.match.matchId,
            isLocal: widget.match.isLocal,
            teamA: tA,
            teamB: tB,
            format: widget.match.format,
            venue: widget.match.venue,
          );
      if (!mounted) return;
      setState(() {
        _preview = fetched;
        _loading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _error = 'Unable to load match preview: $e';
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final tA = widget.match.teams.isNotEmpty ? widget.match.teams[0].name : 'Team A';
    final tB = widget.match.teams.length > 1 ? widget.match.teams[1].name : 'Team B';
    final preview = _preview;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Match Preview'),
        actions: [
          IconButton(
            tooltip: 'Refresh preview',
            onPressed: _load,
            icon: const Icon(LucideIcons.refreshCw, size: 18),
          ),
        ],
      ),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SizedBox(
                  height: 176,
                  width: double.infinity,
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      Image.asset('assets/images/stadium_day.jpg', fit: BoxFit.cover),
                      const DecoratedBox(
                        decoration: BoxDecoration(
                          gradient: LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [Colors.transparent, Color(0xAA000000)],
                          ),
                        ),
                      ),
                      Positioned(
                        left: 16,
                        bottom: 12,
                        child: Text(
                          preview != null ? 'Match preview · ${preview.dataSource}' : 'Match preview',
                          style: const TextStyle(
                            color: CrickColors.white,
                            fontSize: 12,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                      ),
                    ],
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(widget.match.name, style: Theme.of(context).textTheme.titleLarge),
                      const SizedBox(height: 4),
                      Text(
                        '${widget.match.format} · ${widget.match.statusText}',
                        style: Theme.of(context).textTheme.bodyMedium,
                      ),
                      if (widget.match.venue != null) ...[
                        const SizedBox(height: 4),
                        Text(widget.match.venue!, style: Theme.of(context).textTheme.bodySmall),
                      ],
                    ],
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
          if (_loading)
            const Padding(
              padding: EdgeInsets.symmetric(vertical: CrickSpacing.xl),
              child: Center(child: CircularProgressIndicator(color: CrickColors.crimson)),
            )
          else if (_error != null)
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(_error!, style: const TextStyle(color: CrickColors.crimson)),
                  const SizedBox(height: CrickSpacing.sm),
                  ElevatedButton.icon(
                    onPressed: _load,
                    icon: const Icon(LucideIcons.refreshCw, size: 16),
                    label: const Text('Retry'),
                  ),
                ],
              ),
            )
          else if (preview != null) ...[
            Row(
              children: [
                Expanded(
                  child: _TeamFormCard(
                    teamName: preview.teamAForm.teamName.isNotEmpty
                        ? preview.teamAForm.teamName
                        : tA,
                    form: preview.teamAForm,
                  ),
                ),
                const SizedBox(width: CrickSpacing.md),
                Expanded(
                  child: _TeamFormCard(
                    teamName: preview.teamBForm.teamName.isNotEmpty
                        ? preview.teamBForm.teamName
                        : tB,
                    form: preview.teamBForm,
                  ),
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.md),
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text('Head-to-head', style: Theme.of(context).textTheme.titleMedium),
                      StatusPill(label: '${preview.headToHead.totalMatches} archived'),
                    ],
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  Text(preview.headToHead.summary, style: Theme.of(context).textTheme.bodyMedium),
                  if (preview.venueSummary != null) ...[
                    const SizedBox(height: CrickSpacing.md),
                    const Divider(),
                    const SizedBox(height: CrickSpacing.md),
                    Text(
                      'Venue: ${preview.venueSummary!.venueName}',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    const SizedBox(height: 4),
                    Text(
                      preview.venueSummary!.summary,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ],
              ),
            ),
            const SizedBox(height: CrickSpacing.md),
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Row(
                    mainAxisAlignment: MainAxisAlignment.spaceBetween,
                    children: [
                      Text('Pre-match win outlook', style: Theme.of(context).textTheme.titleMedium),
                      StatusPill(
                        label: preview.hasOutlook ? 'Empirical archive' : 'Insufficient data',
                        crimsonSoft: preview.hasOutlook,
                      ),
                    ],
                  ),
                  const SizedBox(height: CrickSpacing.md),
                  if (preview.hasOutlook) ...[
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Text('$tA ${preview.teamAWinOutlookPercent!.toStringAsFixed(1)}%'),
                        Text(
                          '$tB ${preview.teamBWinOutlookPercent!.toStringAsFixed(1)}%',
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                    const SizedBox(height: 8),
                    ClipRRect(
                      borderRadius: BorderRadius.circular(6),
                      child: LinearProgressIndicator(
                        value: (preview.teamAWinOutlookPercent! / 100.0).clamp(0.0, 1.0),
                        minHeight: 10,
                        backgroundColor: CrickColors.secondarySurface,
                        valueColor: const AlwaysStoppedAnimation<Color>(CrickColors.crimson),
                      ),
                    ),
                    const SizedBox(height: CrickSpacing.sm),
                    Text(preview.outlookBasis, style: Theme.of(context).textTheme.bodySmall),
                  ] else ...[
                    Text(
                      preview.statusMessage,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ],
              ),
            ),
          ],
          const SizedBox(height: CrickSpacing.xl),
          OutlinedButton(
            onPressed: widget.onOpenMatchCentre,
            child: const Text('Open Match Centre'),
          ),
        ],
      ),
    );
  }
}

class _TeamFormCard extends StatelessWidget {
  final String teamName;
  final TeamFormPreviewModel form;

  const _TeamFormCard({required this.teamName, required this.form});

  @override
  Widget build(BuildContext context) {
    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(teamName, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 6),
          Text(
            form.recentForm.isNotEmpty
                ? form.recentForm.join(' ')
                : 'No completed archive matches',
            style: Theme.of(context).textTheme.bodySmall,
          ),
          if (form.matchesEvaluated > 0) ...[
            const SizedBox(height: 4),
            Text(
              '${form.wins}W · ${form.losses}L (${form.matchesEvaluated})',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ],
        ],
      ),
    );
  }
}
