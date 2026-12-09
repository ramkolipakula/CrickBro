import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class SearchScreen extends StatefulWidget {
  final void Function(String matchId, bool isLocal) onOpenMatch;
  final ValueChanged<String> onOpenPlayer;
  final ValueChanged<String> onOpenTeam;

  const SearchScreen({
    super.key,
    required this.onOpenMatch,
    required this.onOpenPlayer,
    required this.onOpenTeam,
  });

  @override
  State<SearchScreen> createState() => _SearchScreenState();
}

class _SearchScreenState extends State<SearchScreen> {
  final TextEditingController _controller = TextEditingController();
  DiscoverySearchResult? _result;
  bool _searching = false;
  final List<String> _recent = [
    'Australia tour schedule',
    'Virat Kohli stats',
  ];

  static const _suggested = [
    'Virat Kohli',
    'India vs Australia',
    'Border-Gavaskar Trophy',
  ];

  static const _trending = [
    '#INDvAUS',
    'Rohit Sharma',
    'Champions Trophy',
  ];

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _runSearch(String query) async {
    final clean = query.trim();
    if (clean.isEmpty) {
      setState(() => _result = null);
      return;
    }
    if (!_recent.contains(clean)) {
      _recent.insert(0, clean);
      if (_recent.length > 5) _recent.removeLast();
    }
    setState(() => _searching = true);
    final state = context.read<AppState>();
    try {
      final res = await state.api.searchDiscovery(clean);
      if (mounted) setState(() => _result = res);
    } catch (_) {
      final lower = clean.toLowerCase();
      final matches = state.allMatches
          .where((m) => m.name.toLowerCase().contains(lower))
          .map(
            (m) => SearchHitModel(
              matchId: m.matchId,
              source: m.isLocal ? 'LOCAL' : 'LIVE',
              title: m.name,
              format: m.format,
              statusText: m.statusText,
            ),
          )
          .toList();
      if (mounted) {
        setState(() {
          _result = DiscoverySearchResult(
            query: clean,
            matches: matches,
            players: lower.contains('kohli') ? const ['Virat Kohli'] : const [],
            teams: lower.contains('ind') ? const ['India'] : const [],
          );
        });
      }
    }
    if (mounted) setState(() => _searching = false);
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Search cricket')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          TextField(
            controller: _controller,
            textInputAction: TextInputAction.search,
            onSubmitted: _runSearch,
            onChanged: (v) {
              if (v.trim().isEmpty) setState(() => _result = null);
            },
            decoration: InputDecoration(
              hintText: 'Teams, players, matches',
              prefixIcon: const Icon(LucideIcons.search, size: 18),
              suffixIcon: IconButton(
                onPressed: () => _runSearch(_controller.text),
                icon: const Icon(LucideIcons.chevronRight, size: 18),
              ),
            ),
          ),
          const SizedBox(height: CrickSpacing.xxl),
          if (_searching) const LinearProgressIndicator(color: CrickColors.crimson),
          if (_result != null) ...[
            if (_result!.matches.isNotEmpty) ...[
              Text('Matches', style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: CrickSpacing.sm),
              ..._result!.matches.map(
                (m) => ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(m.title),
                  subtitle: Text('${m.format} · ${m.statusText}'),
                  trailing: const Icon(LucideIcons.chevronRight, size: 18),
                  onTap: () => widget.onOpenMatch(m.matchId, m.source == 'LOCAL'),
                ),
              ),
              const Divider(),
            ],
            if (_result!.players.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Players', style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: CrickSpacing.sm),
              ..._result!.players.map(
                (p) => ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(p),
                  trailing: const Icon(LucideIcons.chevronRight, size: 18),
                  onTap: () => widget.onOpenPlayer(p),
                ),
              ),
              const Divider(),
            ],
            if (_result!.teams.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.md),
              Text('Teams', style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: CrickSpacing.sm),
              ..._result!.teams.map(
                (t) => ListTile(
                  contentPadding: EdgeInsets.zero,
                  title: Text(t),
                  trailing: const Icon(LucideIcons.chevronRight, size: 18),
                  onTap: () => widget.onOpenTeam(t),
                ),
              ),
            ],
            if (_result!.matches.isEmpty &&
                _result!.players.isEmpty &&
                _result!.teams.isEmpty)
              CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.lg),
                child: Text('No results found for "${_result!.query}".'),
              ),
          ] else ...[
            Text('Suggested searches', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: CrickSpacing.sm),
            ..._suggested.map(
              (item) => Column(
                children: [
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(item),
                    trailing: const Icon(LucideIcons.chevronRight, size: 18),
                    onTap: () {
                      _controller.text = item;
                      _runSearch(item);
                    },
                  ),
                  const Divider(),
                ],
              ),
            ),
            const SizedBox(height: CrickSpacing.xl),
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Trending topics', style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: CrickSpacing.md),
                  Wrap(
                    spacing: 8,
                    runSpacing: 8,
                    children: _trending
                        .map(
                          (tag) => ActionChip(
                            label: Text(tag),
                            onPressed: () {
                              _controller.text = tag.replaceAll('#', '');
                              _runSearch(_controller.text);
                            },
                            backgroundColor: CrickColors.secondarySurface,
                            side: const BorderSide(color: CrickColors.border),
                          ),
                        )
                        .toList(),
                  ),
                ],
              ),
            ),
            const SizedBox(height: CrickSpacing.xl),
            Text('Recent', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: CrickSpacing.sm),
            ..._recent.map(
              (item) => Column(
                children: [
                  ListTile(
                    contentPadding: EdgeInsets.zero,
                    title: Text(item),
                    trailing: const Icon(LucideIcons.chevronRight, size: 18),
                    onTap: () {
                      _controller.text = item;
                      _runSearch(item);
                    },
                  ),
                  const Divider(),
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }
}
