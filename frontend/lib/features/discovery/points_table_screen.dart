import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:flutter/material.dart';

class PointsTableScreen extends StatefulWidget {
  const PointsTableScreen({super.key});

  @override
  State<PointsTableScreen> createState() => _PointsTableScreenState();
}

class _PointsTableScreenState extends State<PointsTableScreen> {
  int _groupIndex = 0;

  static const _groupA = [
    (pos: 1, team: 'India', p: 3, w: 3, l: 0, nrr: '+1.82', pts: 6),
    (pos: 2, team: 'Pakistan', p: 3, w: 2, l: 1, nrr: '+0.74', pts: 4),
    (pos: 3, team: 'New Zealand', p: 3, w: 1, l: 2, nrr: '-0.18', pts: 2),
    (pos: 4, team: 'Bangladesh', p: 3, w: 0, l: 3, nrr: '-2.36', pts: 0),
  ];

  static const _groupB = [
    (pos: 1, team: 'Australia', p: 3, w: 3, l: 0, nrr: '+1.44', pts: 6),
    (pos: 2, team: 'South Africa', p: 3, w: 2, l: 1, nrr: '+0.52', pts: 4),
    (pos: 3, team: 'England', p: 3, w: 1, l: 2, nrr: '-0.41', pts: 2),
    (pos: 4, team: 'Afghanistan', p: 3, w: 0, l: 3, nrr: '-1.60', pts: 0),
  ];

  @override
  Widget build(BuildContext context) {
    final rows = _groupIndex == 0 ? _groupA : _groupB;

    return Scaffold(
      appBar: AppBar(title: const Text('Points Table')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          Text(
            'ICC Champions Trophy · ${_groupIndex == 0 ? 'Group A' : 'Group B'} (Sample Standings)',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: CrickSpacing.md),
          SegmentedTabs(
            tabs: const ['Group A', 'Group B'],
            selectedIndex: _groupIndex,
            onChanged: (idx) => setState(() => _groupIndex = idx),
          ),
          const SizedBox(height: CrickSpacing.lg),
          CrickCard(
            child: Column(
              children: [
                _StandingRow(
                  isHeader: true,
                  pos: 'Pos',
                  team: 'Team',
                  p: 'P',
                  w: 'W',
                  l: 'L',
                  nrr: 'NRR',
                  pts: 'Pts',
                ),
                const Divider(),
                ...rows.map((r) {
                  final leader = r.pos == 1;
                  return Column(
                    children: [
                      _StandingRow(
                        highlighted: leader,
                        pos: '${r.pos}',
                        team: r.team,
                        p: '${r.p}',
                        w: '${r.w}',
                        l: '${r.l}',
                        nrr: r.nrr,
                        pts: '${r.pts}',
                      ),
                      if (r.pos < rows.length) const Divider(),
                    ],
                  );
                }),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
          Text(
            'Top two advance to semi-finals',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      ),
    );
  }
}

class _StandingRow extends StatelessWidget {
  final bool isHeader;
  final bool highlighted;
  final String pos;
  final String team;
  final String p;
  final String w;
  final String l;
  final String nrr;
  final String pts;

  const _StandingRow({
    this.isHeader = false,
    this.highlighted = false,
    required this.pos,
    required this.team,
    required this.p,
    required this.w,
    required this.l,
    required this.nrr,
    required this.pts,
  });

  @override
  Widget build(BuildContext context) {
    final textColor = highlighted
        ? CrickColors.crimsonTintText
        : isHeader
            ? CrickColors.inkMuted
            : CrickColors.inkPrimary;
    final style = CrickTextStyles.tabularStyle(
      TextStyle(
        fontSize: isHeader ? 12 : 14,
        fontWeight: (isHeader || highlighted) ? FontWeight.w600 : FontWeight.w400,
        color: textColor,
      ),
    );

    return Container(
      color: highlighted ? CrickColors.crimsonTint : null,
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 12),
      child: Row(
        children: [
          SizedBox(width: 28, child: Text(pos, style: style)),
          Expanded(
            flex: 3,
            child: Text(team, style: style, overflow: TextOverflow.ellipsis),
          ),
          SizedBox(width: 26, child: Text(p, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 26, child: Text(w, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 26, child: Text(l, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 54, child: Text(nrr, textAlign: TextAlign.center, style: style)),
          SizedBox(width: 30, child: Text(pts, textAlign: TextAlign.center, style: style)),
        ],
      ),
    );
  }
}
