import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class PlayerProfileScreen extends StatefulWidget {
  final String playerName;

  const PlayerProfileScreen({super.key, required this.playerName});

  @override
  State<PlayerProfileScreen> createState() => _PlayerProfileScreenState();
}

class _PlayerProfileScreenState extends State<PlayerProfileScreen> {
  PlayerProfileData? _profile;
  bool _loading = true;
  bool _following = false;
  int _tabIndex = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final state = context.read<AppState>();
    try {
      final fetched = await state.api.fetchPlayerProfile(widget.playerName);
      if (mounted) setState(() => _profile = fetched);
    } catch (_) {
      if (mounted) {
        setState(() {
          _profile = PlayerProfileData(
            name: widget.playerName,
            roleSummary: 'Sample profile (archive unavailable)',
            hasArchiveData: false,
            matches: 0,
            runs: 0,
            ballsFaced: 0,
            average: 0,
            strikeRate: 0,
            fours: 0,
            sixes: 0,
            highestScore: 0,
            wickets: 0,
            bowlingEconomy: 0,
            recentScores: const [],
            dataSource: 'OFFLINE_SAMPLE',
          );
        });
      }
    }
    if (mounted) setState(() => _loading = false);
  }

  @override
  Widget build(BuildContext context) {
    final p = _profile;
    return Scaffold(
      appBar: AppBar(title: Text(widget.playerName)),
      body: _loading || p == null
          ? const Center(child: CircularProgressIndicator(color: CrickColors.crimson))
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
                        _initials(p.name),
                        style: const TextStyle(fontWeight: FontWeight.w600),
                      ),
                    ),
                    const SizedBox(width: CrickSpacing.lg),
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(p.name, style: Theme.of(context).textTheme.titleLarge),
                          const SizedBox(height: 4),
                          Text(p.roleSummary, style: Theme.of(context).textTheme.bodySmall),
                        ],
                      ),
                    ),
                    StatusPill(
                      label: p.hasArchiveData ? 'Archive' : 'Sample',
                      crimsonSoft: p.hasArchiveData,
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.xl),
                GridView.count(
                  crossAxisCount: 2,
                  crossAxisSpacing: 12,
                  mainAxisSpacing: 12,
                  childAspectRatio: 2.0,
                  shrinkWrap: true,
                  physics: const NeverScrollableScrollPhysics(),
                  children: [
                    _StatBox(label: 'Runs', value: '${p.runs}'),
                    _StatBox(label: 'Average', value: p.average.toStringAsFixed(2)),
                    _StatBox(label: 'Strike rate', value: p.strikeRate.toStringAsFixed(2)),
                    _StatBox(label: 'Highest', value: '${p.highestScore}'),
                  ],
                ),
                const SizedBox(height: CrickSpacing.xl),
                SegmentedTabs(
                  tabs: const ['Overview', 'Stats', 'Recent form'],
                  selectedIndex: _tabIndex,
                  onChanged: (i) => setState(() => _tabIndex = i),
                ),
                const SizedBox(height: CrickSpacing.lg),
                if (!p.hasArchiveData)
                  CrickCard(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Text(
                      'No Cricsheet archive deliveries found yet for ${p.name}. Import Cricsheet matches in the backend to compute career runs, strike rates, and head-to-head splits.',
                      style: Theme.of(context).textTheme.bodyMedium,
                    ),
                  )
                else if (_tabIndex == 0)
                  CrickCard(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('Batting & bowling summary', style: Theme.of(context).textTheme.titleMedium),
                        const SizedBox(height: CrickSpacing.md),
                        _KeyValRow('Matches in archive', '${p.matches}'),
                        const Divider(),
                        _KeyValRow('Balls faced', '${p.ballsFaced}'),
                        const Divider(),
                        _KeyValRow('4s / 6s', '${p.fours} / ${p.sixes}'),
                        const Divider(),
                        _KeyValRow('Wickets / Economy', '${p.wickets} · ${p.bowlingEconomy.toStringAsFixed(2)}'),
                      ],
                    ),
                  )
                else
                  CrickCard(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('Recent innings in archive', style: Theme.of(context).textTheme.titleMedium),
                        const SizedBox(height: CrickSpacing.md),
                        if (p.recentScores.isEmpty)
                          const Text('No innings scores recorded.')
                        else
                          ...p.recentScores.map(
                            (s) => Padding(
                              padding: const EdgeInsets.only(bottom: 10),
                              child: Row(
                                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                                children: [
                                  Expanded(
                                    child: Text('${s['fixture']} (${s['format']})'),
                                  ),
                                  Text(
                                    '${s['runs']}',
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
                  ),
                const SizedBox(height: CrickSpacing.xl),
                FilledButton(
                  onPressed: () => setState(() => _following = !_following),
                  child: Text(_following ? 'Following player' : 'Follow player'),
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

class _StatBox extends StatelessWidget {
  final String label;
  final String value;

  const _StatBox({required this.label, required this.value});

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
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          Text(label, style: Theme.of(context).textTheme.bodyMedium),
          Text(
            value,
            style: CrickTextStyles.tabularStyle(
              const TextStyle(fontWeight: FontWeight.w600),
            ),
          ),
        ],
      ),
    );
  }
}
