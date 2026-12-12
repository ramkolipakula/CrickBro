import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:flutter/material.dart';

class ScorecardTab extends StatefulWidget {
  final MatchCentreModel centre;
  final BallInsightReportModel insight;
  final ValueChanged<String> onOpenPlayer;

  const ScorecardTab({
    super.key,
    required this.centre,
    required this.insight,
    required this.onOpenPlayer,
  });

  @override
  State<ScorecardTab> createState() => _ScorecardTabState();
}

class _ScorecardTabState extends State<ScorecardTab> {
  int _selectedInningsIndex = 0;

  @override
  Widget build(BuildContext context) {
    final inningsList = widget.centre.innings;
    if (inningsList.isEmpty) {
      return CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Text(
          'Full innings scorecard is not yet available for this match.',
          style: Theme.of(context).textTheme.bodyMedium,
        ),
      );
    }

    final safeIdx = _selectedInningsIndex.clamp(0, inningsList.length - 1);
    final inn = inningsList[safeIdx];
    final fows = inn.fallOfWickets.isNotEmpty
        ? inn.fallOfWickets
        : (inn.inningsNumber == widget.insight.inningsNumber
            ? widget.insight.fallOfWickets
            : const <FallOfWicketModel>[]);
    final partnerships = inn.inningsNumber == widget.insight.inningsNumber
        ? widget.insight.partnerships
        : const <PartnershipModel>[];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (inningsList.length > 1) ...[
          SegmentedTabs(
            tabs: inningsList
                .map((i) => inningsList.length > 2
                    ? 'Inn ${i.inningsNumber}'
                    : i.battingTeam)
                .toList(),
            selectedIndex: safeIdx,
            onChanged: (idx) => setState(() => _selectedInningsIndex = idx),
          ),
          const SizedBox(height: CrickSpacing.lg),
        ],
        Text(
          '${inn.battingTeam} · Innings ${inn.inningsNumber}',
          style: Theme.of(context).textTheme.labelMedium,
        ),
        const SizedBox(height: CrickSpacing.sm),
        CrickCard(
          child: Column(
            children: [
              const _BatRow(
                isHeader: true,
                name: 'Batter',
                r: 'R',
                b: 'B',
                fours: '4s',
                sixes: '6s',
                sr: 'SR',
              ),
              const Divider(),
              ...inn.batting.map(
                (b) => Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    InkWell(
                      onTap: () => widget.onOpenPlayer(b.name),
                      child: _BatRow(
                        name: b.name,
                        r: '${b.runs}${b.out ? '' : '*'}',
                        b: '${b.balls}',
                        fours: '${b.fours}',
                        sixes: '${b.sixes}',
                        sr: b.strikeRate.toStringAsFixed(2),
                      ),
                    ),
                    if (b.out && b.dismissalText.isNotEmpty)
                      Padding(
                        padding: const EdgeInsets.fromLTRB(12, 0, 12, 8),
                        child: Text(
                          b.dismissalText,
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ),
                    const Divider(),
                  ],
                ),
              ),
              Padding(
                padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
                child: Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    const Text(
                      'Total',
                      style: TextStyle(fontWeight: FontWeight.w600, fontSize: 13),
                    ),
                    Text(
                      '${inn.runs}/${inn.wickets} (${inn.overs} ov)',
                      style: CrickTextStyles.tabularStyle(
                        const TextStyle(fontWeight: FontWeight.w600, fontSize: 13),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.xl),
        Text('Bowling', style: Theme.of(context).textTheme.labelMedium),
        const SizedBox(height: CrickSpacing.sm),
        CrickCard(
          child: Column(
            children: [
              const _BowlRow(
                isHeader: true,
                name: 'Bowler',
                o: 'O',
                m: 'M',
                r: 'R',
                w: 'W',
                econ: 'Econ',
              ),
              const Divider(),
              ...List.generate(inn.bowling.length, (i) {
                final bw = inn.bowling[i];
                return Column(
                  children: [
                    InkWell(
                      onTap: () => widget.onOpenPlayer(bw.name),
                      child: _BowlRow(
                        name: bw.name,
                        o: bw.overs,
                        m: '${bw.maidens}',
                        r: '${bw.runsConceded}',
                        w: '${bw.wickets}',
                        econ: bw.economy.toStringAsFixed(2),
                      ),
                    ),
                    if (i < inn.bowling.length - 1) const Divider(),
                  ],
                );
              }),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.xl),
        Text('Partnerships', style: Theme.of(context).textTheme.labelMedium),
        const SizedBox(height: CrickSpacing.sm),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: partnerships.isEmpty
              ? const Text('Partnerships unavailable for this innings.')
              : Column(
                  children: partnerships
                      .map((p) => Padding(
                            padding: const EdgeInsets.only(bottom: 10),
                            child: Row(
                              mainAxisAlignment: MainAxisAlignment.spaceBetween,
                              children: [
                                Expanded(
                                  child: Text(
                                    '${p.wicketNumber}. ${p.batterA} & ${p.batterB}${p.unbroken ? ' *' : ''}',
                                    style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w500),
                                  ),
                                ),
                                Text(
                                  '${p.runs} (${p.balls})',
                                  style: CrickTextStyles.tabularStyle(
                                    const TextStyle(fontSize: 13, fontWeight: FontWeight.w600),
                                  ),
                                ),
                              ],
                            ),
                          ))
                      .toList(),
                ),
        ),
        const SizedBox(height: CrickSpacing.xl),
        Text('Fall of wickets', style: Theme.of(context).textTheme.labelMedium),
        const SizedBox(height: CrickSpacing.sm),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: fows.isEmpty
              ? const Text('No wickets fallen yet in this innings.')
              : Wrap(
                  spacing: 10,
                  runSpacing: 8,
                  children: fows
                      .map(
                        (f) => Container(
                          padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 6),
                          decoration: BoxDecoration(
                            color: CrickColors.secondarySurface,
                            borderRadius: BorderRadius.circular(6),
                            border: Border.all(color: CrickColors.border),
                          ),
                          child: Text(
                            '${f.score}/${f.wicketNumber} (${f.batter}, ${f.overs})',
                            style: CrickTextStyles.tabularStyle(
                              const TextStyle(fontSize: 12),
                            ),
                          ),
                        ),
                      )
                      .toList(),
                ),
        ),
        if (widget.centre.superOvers.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.xl),
          Text('Super Over', style: Theme.of(context).textTheme.labelMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...widget.centre.superOvers.map(
            (so) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.md),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.lg),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      mainAxisAlignment: MainAxisAlignment.spaceBetween,
                      children: [
                        Expanded(
                          child: Text(
                            'Round ${so.superOverRound} · ${so.battingTeam}',
                            style: const TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                        Text(
                          '${so.totalRuns}/${so.wickets} (${so.overs})${so.targetRuns != null ? ' · Target ${so.targetRuns}' : ''}',
                          style: CrickTextStyles.tabularStyle(
                            const TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w600,
                            ),
                          ),
                        ),
                      ],
                    ),
                    if (so.deliveries.isNotEmpty) ...[
                      const SizedBox(height: CrickSpacing.sm),
                      Wrap(
                        spacing: 6,
                        runSpacing: 6,
                        children: so.deliveries
                            .map(
                              (d) => Container(
                                padding: const EdgeInsets.symmetric(
                                  horizontal: 8,
                                  vertical: 4,
                                ),
                                decoration: BoxDecoration(
                                  color: d.wicket
                                      ? CrickColors.crimsonTint
                                      : CrickColors.secondarySurface,
                                  borderRadius: BorderRadius.circular(6),
                                  border: Border.all(color: CrickColors.border),
                                ),
                                child: Text(
                                  '${d.overBallLabel} ${d.outcomeLabel}',
                                  style: CrickTextStyles.tabularStyle(
                                    TextStyle(
                                      fontSize: 12,
                                      fontWeight: FontWeight.w500,
                                      color: d.wicket
                                          ? CrickColors.crimsonTintText
                                          : CrickColors.inkPrimary,
                                    ),
                                  ),
                                ),
                              ),
                            )
                            .toList(),
                      ),
                    ],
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

class _BatRow extends StatelessWidget {
  final bool isHeader;
  final String name;
  final String r;
  final String b;
  final String fours;
  final String sixes;
  final String sr;

  const _BatRow({
    this.isHeader = false,
    required this.name,
    required this.r,
    required this.b,
    required this.fours,
    required this.sixes,
    required this.sr,
  });

  @override
  Widget build(BuildContext context) {
    final style = CrickTextStyles.tabularStyle(
      TextStyle(
        fontSize: 12,
        fontWeight: isHeader ? FontWeight.w600 : FontWeight.w500,
        color: isHeader ? CrickColors.inkMuted : CrickColors.inkPrimary,
      ),
    );
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      child: Row(
        children: [
          Expanded(
            flex: 4,
            child: Text(name, style: style, overflow: TextOverflow.ellipsis),
          ),
          SizedBox(width: 34, child: Text(r, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 30, child: Text(b, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 26, child: Text(fours, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 26, child: Text(sixes, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 50, child: Text(sr, textAlign: TextAlign.right, style: style)),
        ],
      ),
    );
  }
}

class _BowlRow extends StatelessWidget {
  final bool isHeader;
  final String name;
  final String o;
  final String m;
  final String r;
  final String w;
  final String econ;

  const _BowlRow({
    this.isHeader = false,
    required this.name,
    required this.o,
    required this.m,
    required this.r,
    required this.w,
    required this.econ,
  });

  @override
  Widget build(BuildContext context) {
    final style = CrickTextStyles.tabularStyle(
      TextStyle(
        fontSize: 12,
        fontWeight: isHeader ? FontWeight.w600 : FontWeight.w500,
        color: isHeader ? CrickColors.inkMuted : CrickColors.inkPrimary,
      ),
    );
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
      child: Row(
        children: [
          Expanded(
            flex: 4,
            child: Text(name, style: style, overflow: TextOverflow.ellipsis),
          ),
          SizedBox(width: 34, child: Text(o, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 24, child: Text(m, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 32, child: Text(r, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 26, child: Text(w, textAlign: TextAlign.right, style: style)),
          SizedBox(width: 46, child: Text(econ, textAlign: TextAlign.right, style: style)),
        ],
      ),
    );
  }
}
