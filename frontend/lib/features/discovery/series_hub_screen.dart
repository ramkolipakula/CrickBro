import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class SeriesHubScreen extends StatefulWidget {
  final VoidCallback? onOpenPointsTable;

  const SeriesHubScreen({super.key, this.onOpenPointsTable});

  @override
  State<SeriesHubScreen> createState() => _SeriesHubScreenState();
}

class _SeriesHubScreenState extends State<SeriesHubScreen> {
  int _tabIndex = 0;

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final seriesMatches = state.allMatches;

    return Scaffold(
      appBar: AppBar(title: const Text('Border-Gavaskar Trophy')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          Text(
            'Australia Tour of India · Sample Series Hub',
            style: Theme.of(context).textTheme.bodySmall,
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
                    Text(
                      'India lead series',
                      style: Theme.of(context).textTheme.titleMedium,
                    ),
                    Text(
                      '1–0',
                      style: CrickTextStyles.tabularStyle(
                        Theme.of(context).textTheme.titleLarge!,
                      ),
                    ),
                  ],
                ),
                const SizedBox(height: CrickSpacing.sm),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('2 of 5 Tests', style: Theme.of(context).textTheme.bodySmall),
                    Text('Next match', style: Theme.of(context).textTheme.labelMedium),
                  ],
                ),
                const SizedBox(height: CrickSpacing.sm),
                Text('Adelaide Oval · Oct 18', style: Theme.of(context).textTheme.bodyMedium),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  children: List.generate(5, (i) {
                    return Expanded(
                      child: Container(
                        height: 6,
                        margin: EdgeInsets.only(right: i < 4 ? 6 : 0),
                        decoration: BoxDecoration(
                          color: i < 2 ? CrickColors.crimson : CrickColors.secondarySurface,
                          borderRadius: BorderRadius.circular(3),
                        ),
                      ),
                    );
                  }),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.lg),
          SegmentedTabs(
            tabs: const ['Overview', 'Fixtures', 'Standings'],
            selectedIndex: _tabIndex,
            onChanged: (i) => setState(() => _tabIndex = i),
          ),
          const SizedBox(height: CrickSpacing.xl),
          if (_tabIndex == 0) ...[
            Text('Recent results', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: CrickSpacing.sm),
            const ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text('1st Test'),
              trailing: Text(
                'India won by 6 wickets',
                style: TextStyle(fontWeight: FontWeight.w500),
              ),
            ),
            const Divider(),
            const ListTile(
              contentPadding: EdgeInsets.zero,
              title: Text('Warm-up'),
              trailing: Text(
                'Match drawn',
                style: TextStyle(fontWeight: FontWeight.w500),
              ),
            ),
            const SizedBox(height: CrickSpacing.xl),
            Text('Series leaders', style: Theme.of(context).textTheme.titleLarge),
            const SizedBox(height: CrickSpacing.sm),
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Virat Kohli'),
              subtitle: const Text('Most runs'),
              trailing: Text(
                '284',
                style: CrickTextStyles.tabularStyle(
                  const TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
                ),
              ),
            ),
            const Divider(),
            ListTile(
              contentPadding: EdgeInsets.zero,
              title: const Text('Jasprit Bumrah'),
              subtitle: const Text('Most wickets'),
              trailing: Text(
                '11',
                style: CrickTextStyles.tabularStyle(
                  const TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
                ),
              ),
            ),
          ] else if (_tabIndex == 1) ...[
            ...seriesMatches.map(
              (m) => Padding(
                padding: const EdgeInsets.only(bottom: CrickSpacing.md),
                child: CrickCard(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(m.name, style: Theme.of(context).textTheme.titleMedium),
                      const SizedBox(height: 4),
                      Text(
                        '${m.format} · ${m.statusText}',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ] else ...[
            CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text('Tournament standings', style: Theme.of(context).textTheme.titleMedium),
                  const SizedBox(height: 8),
                  const Text('Inspect group rankings, net run rate, and qualification slots.'),
                  if (widget.onOpenPointsTable != null) ...[
                    const SizedBox(height: CrickSpacing.md),
                    FilledButton(
                      onPressed: widget.onOpenPointsTable,
                      child: const Text('Open Points Table'),
                    ),
                  ],
                ],
              ),
            ),
          ],
        ],
      ),
    );
  }
}
