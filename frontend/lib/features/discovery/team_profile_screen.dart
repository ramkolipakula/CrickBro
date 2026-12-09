import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/team_badge.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class TeamProfileScreen extends StatefulWidget {
  final String teamName;

  const TeamProfileScreen({super.key, required this.teamName});

  @override
  State<TeamProfileScreen> createState() => _TeamProfileScreenState();
}

class _TeamProfileScreenState extends State<TeamProfileScreen> {
  TeamProfileData? _data;
  bool _loading = true;
  int _tabIndex = 0;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final state = context.read<AppState>();
    try {
      final fetched = await state.api.fetchTeamProfile(widget.teamName);
      if (mounted) setState(() => _data = fetched);
    } catch (_) {
      if (mounted) {
        setState(() {
          _data = TeamProfileData(
            name: widget.teamName,
            shortName: widget.teamName.substring(0, widget.teamName.length.clamp(0, 3)).toUpperCase(),
            wins: 28,
            losses: 7,
            noResult: 2,
            recentForm: const ['W', 'W', 'W', 'L', 'W'],
            fixtures: const [],
            hasArchiveData: false,
          );
        });
      }
    }
    if (mounted) setState(() => _loading = false);
  }

  @override
  Widget build(BuildContext context) {
    final data = _data;
    return Scaffold(
      appBar: AppBar(title: Text(widget.teamName)),
      body: _loading || data == null
          ? const Center(child: CircularProgressIndicator(color: CrickColors.crimson))
          : ListView(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              children: [
                Center(
                  child: Column(
                    children: [
                      TeamBadge(
                        teamName: data.name,
                        shortName: data.shortName,
                        size: 76,
                        highlightCrimson: true,
                      ),
                      const SizedBox(height: CrickSpacing.md),
                      Text(
                        data.hasArchiveData ? 'Archived CrickBro Team' : 'Sample Team Summary',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: CrickSpacing.xl),
                Row(
                  children: [
                    _RecordBox(label: 'Wins', value: '${data.wins}'),
                    const SizedBox(width: 8),
                    _RecordBox(label: 'Losses', value: '${data.losses}'),
                    const SizedBox(width: 8),
                    _RecordBox(label: 'No result', value: '${data.noResult}'),
                  ],
                ),
                const SizedBox(height: CrickSpacing.xl),
                SegmentedTabs(
                  tabs: const ['Overview', 'Squad', 'Results'],
                  selectedIndex: _tabIndex,
                  onChanged: (i) => setState(() => _tabIndex = i),
                ),
                const SizedBox(height: CrickSpacing.lg),
                if (_tabIndex == 0)
                  CrickCard(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text('Recent form', style: Theme.of(context).textTheme.titleMedium),
                        const SizedBox(height: CrickSpacing.md),
                        Wrap(
                          spacing: 8,
                          children: (data.recentForm.isEmpty
                                  ? const ['W', 'W', 'L', 'W', 'W']
                                  : data.recentForm)
                              .map(
                                (r) => CircleAvatar(
                                  radius: 17,
                                  backgroundColor: r == 'W'
                                      ? CrickColors.crimsonTint
                                      : CrickColors.secondarySurface,
                                  child: Text(
                                    r,
                                    style: TextStyle(
                                      fontSize: 13,
                                      fontWeight: FontWeight.w600,
                                      color: r == 'W'
                                          ? CrickColors.crimsonTintText
                                          : CrickColors.inkMuted,
                                    ),
                                  ),
                                ),
                              )
                              .toList(),
                        ),
                      ],
                    ),
                  )
                else if (_tabIndex == 1)
                  CrickCard(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: Text(
                      'Import Cricsheet matches or open a live Match Centre for full ${data.name} playing XI.',
                      style: Theme.of(context).textTheme.bodyMedium,
                    ),
                  )
                else ...[
                  if (data.fixtures.isEmpty)
                    const CrickCard(
                      padding: EdgeInsets.all(CrickSpacing.lg),
                      child: Text('No completed fixtures stored in archive yet.'),
                    )
                  else
                    ...data.fixtures.map(
                      (f) => Padding(
                        padding: const EdgeInsets.only(bottom: 10),
                        child: CrickCard(
                          padding: const EdgeInsets.all(CrickSpacing.lg),
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(f.title, style: Theme.of(context).textTheme.titleMedium),
                              const SizedBox(height: 4),
                              Text('${f.format} · ${f.statusText}'),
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
