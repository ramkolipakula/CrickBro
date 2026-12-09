import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ArchiveExplorerScreen extends StatefulWidget {
  final ValueChanged<String>? onOpenLocalMatch;

  const ArchiveExplorerScreen({super.key, this.onOpenLocalMatch});

  @override
  State<ArchiveExplorerScreen> createState() => _ArchiveExplorerScreenState();
}

class _ArchiveExplorerScreenState extends State<ArchiveExplorerScreen> {
  String _format = 'ODI';
  int _innings = 2;
  final _scoreController = TextEditingController(text: '212');
  final _targetController = TextEditingController(text: '309');
  final _oversRemController = TextEditingController(text: '17.2');
  final _wicketsRemController = TextEditingController(text: '7');

  Map<String, dynamic>? _facets;
  HistoricalScenarioSearchResponseModel? _results;
  bool _searching = false;
  String? _statusNote;

  @override
  void initState() {
    super.initState();
    _loadFacets();
  }

  @override
  void dispose() {
    _scoreController.dispose();
    _targetController.dispose();
    _oversRemController.dispose();
    _wicketsRemController.dispose();
    super.dispose();
  }

  Future<void> _loadFacets() async {
    try {
      final f = await context.read<AppState>().api.fetchArchiveFacets();
      if (mounted) setState(() => _facets = f);
    } catch (_) {}
  }

  Future<void> _search() async {
    setState(() {
      _searching = true;
      _statusNote = null;
    });
    final score = int.tryParse(_scoreController.text.trim()) ?? 212;
    final target = int.tryParse(_targetController.text.trim());
    final oversRem = double.tryParse(_oversRemController.text.trim()) ?? 17.2;
    final wktsRem = (int.tryParse(_wicketsRemController.text.trim()) ?? 7).clamp(0, 10);
    double? rrr;
    if (target != null && oversRem > 0) {
      rrr = (target - score) / oversRem;
    }

    try {
      final resp = await context.read<AppState>().api.searchHistoricalScenarios(
            format: _format,
            inningsNumber: _innings,
            oversRemaining: oversRem,
            score: score,
            target: _innings == 2 ? target : null,
            wicketsRemaining: wktsRem,
            requiredRunRate: _innings == 2 ? rrr : null,
          );
      if (mounted) {
        setState(() {
          _results = resp;
          _searching = false;
        });
      }
    } catch (e) {
      if (mounted) {
        setState(() {
          _searching = false;
          _statusNote =
              'Could not query Cricsheet archive ($e). Start the Spring Boot backend with imported matches to search historical precedents.';
        });
      }
    }
  }

  @override
  Widget build(BuildContext context) {
    final localMatches = context.watch<AppState>().localArchiveMatches;

    return Scaffold(
      appBar: AppBar(title: const Text('Cricsheet Archive Explorer')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          if (_facets != null)
            Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.md),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Row(
                  children: [
                    const Icon(
                      LucideIcons.activity,
                      size: 16,
                      color: CrickColors.crimson,
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        'Canonical archive facets loaded · Formats: ${(_facets!['formats'] as List<dynamic>? ?? const ['ODI', 'T20']).join(', ')}',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Scenario Similarity Search',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                const SizedBox(height: CrickSpacing.xs),
                Text(
                  'Find archived innings with comparable runs, wickets in hand, and overs remaining.',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    Expanded(
                      child: DropdownButtonFormField<String>(
                        initialValue: _format,
                        isExpanded: true,
                        decoration: const InputDecoration(labelText: 'Format'),
                        items: const [
                          DropdownMenuItem(value: 'T20', child: Text('T20')),
                          DropdownMenuItem(value: 'ODI', child: Text('ODI')),
                          DropdownMenuItem(value: 'TEST', child: Text('TEST')),
                        ],
                        onChanged: (v) {
                          if (v != null) setState(() => _format = v);
                        },
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: DropdownButtonFormField<int>(
                        initialValue: _innings,
                        isExpanded: true,
                        decoration: const InputDecoration(labelText: 'Innings'),
                        items: const [
                          DropdownMenuItem(value: 1, child: Text('1st Innings')),
                          DropdownMenuItem(value: 2, child: Text('2nd (Chase)')),
                        ],
                        onChanged: (v) {
                          if (v != null) setState(() => _innings = v);
                        },
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        controller: _scoreController,
                        keyboardType: TextInputType.number,
                        decoration: const InputDecoration(labelText: 'Current score'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: TextField(
                        controller: _targetController,
                        keyboardType: TextInputType.number,
                        enabled: _innings == 2,
                        decoration: const InputDecoration(labelText: 'Target'),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: [
                    Expanded(
                      child: TextField(
                        controller: _oversRemController,
                        keyboardType: const TextInputType.numberWithOptions(decimal: true),
                        decoration: const InputDecoration(labelText: 'Overs remaining'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: TextField(
                        controller: _wicketsRemController,
                        keyboardType: TextInputType.number,
                        decoration: const InputDecoration(labelText: 'Wickets left'),
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.lg),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: _searching ? null : _search,
                    child: Text(_searching ? 'Searching archive...' : 'Search Similar Situations'),
                  ),
                ),
              ],
            ),
          ),
          if (_statusNote != null) ...[
            const SizedBox(height: CrickSpacing.md),
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.md),
              child: Text(_statusNote!, style: Theme.of(context).textTheme.bodyMedium),
            ),
          ],
          if (_results != null) ...[
            const SizedBox(height: CrickSpacing.lg),
            Text(
              'Archive Results (${_results!.archivedMatchesCount} indexed matches)',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: CrickSpacing.xs),
            Text(_results!.message, style: Theme.of(context).textTheme.bodySmall),
            const SizedBox(height: CrickSpacing.md),
            ..._results!.matches.map(
              (m) => Padding(
                padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
                child: CrickCard(
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          Expanded(
                            child: Text(
                              m.teams,
                              style: const TextStyle(fontWeight: FontWeight.w600),
                            ),
                          ),
                          StatusPill(
                            label: '${m.similarityScore.round()}% match',
                            crimsonSoft: true,
                          ),
                        ],
                      ),
                      const SizedBox(height: 4),
                      Text(m.similarSituation, style: Theme.of(context).textTheme.bodySmall),
                      const SizedBox(height: 4),
                      Text(m.finalResult, style: const TextStyle(fontWeight: FontWeight.w500)),
                    ],
                  ),
                ),
              ),
            ),
          ],
          if (localMatches.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.lg),
            Text('Indexed Local Archive Matches', style: Theme.of(context).textTheme.titleMedium),
            const SizedBox(height: CrickSpacing.sm),
            ...localMatches.map(
              (m) => Padding(
                padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
                child: CrickCard(
                  onTap: () => widget.onOpenLocalMatch?.call(m.matchId),
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  child: Row(
                    children: [
                      Expanded(
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(m.name, style: const TextStyle(fontWeight: FontWeight.w600)),
                            const SizedBox(height: 2),
                            Text(m.statusText, style: Theme.of(context).textTheme.bodySmall),
                          ],
                        ),
                      ),
                      const Icon(LucideIcons.chevronRight, size: 16),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
