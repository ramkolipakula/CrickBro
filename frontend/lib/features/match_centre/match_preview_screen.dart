import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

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
  bool _reminderSet = false;

  @override
  Widget build(BuildContext context) {
    final tA = widget.match.teams.isNotEmpty ? widget.match.teams[0].name : 'Team A';
    final tB = widget.match.teams.length > 1 ? widget.match.teams[1].name : 'Team B';

    return Scaffold(
      appBar: AppBar(title: const Text('Match Preview')),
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
                      const Positioned(
                        left: 16,
                        bottom: 12,
                        child: Text(
                          'Match preview',
                          style: TextStyle(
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
          Row(
            children: [
              Expanded(
                child: CrickCard(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(tA, style: Theme.of(context).textTheme.titleMedium),
                      const SizedBox(height: 6),
                      Text('W W L W W', style: Theme.of(context).textTheme.bodySmall),
                    ],
                  ),
                ),
              ),
              const SizedBox(width: CrickSpacing.md),
              Expanded(
                child: CrickCard(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(tB, style: Theme.of(context).textTheme.titleMedium),
                      const SizedBox(height: 6),
                      Text('W L W W L', style: Theme.of(context).textTheme.bodySmall),
                    ],
                  ),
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
                Text('Pre-match win outlook', style: Theme.of(context).textTheme.titleMedium),
                const SizedBox(height: CrickSpacing.md),
                Row(
                  mainAxisAlignment: MainAxisAlignment.spaceBetween,
                  children: [
                    Text('$tA 58%'),
                    Text('$tB 42%', style: Theme.of(context).textTheme.bodySmall),
                  ],
                ),
                const SizedBox(height: 8),
                ClipRRect(
                  borderRadius: BorderRadius.circular(6),
                  child: const LinearProgressIndicator(
                    value: 0.58,
                    minHeight: 10,
                    backgroundColor: CrickColors.secondarySurface,
                    valueColor: AlwaysStoppedAnimation<Color>(CrickColors.crimson),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.xl),
          FilledButton.icon(
            onPressed: () {
              setState(() => _reminderSet = !_reminderSet);
              ScaffoldMessenger.of(context).showSnackBar(
                SnackBar(
                  content: Text(
                    _reminderSet ? 'Match reminder enabled' : 'Match reminder removed',
                  ),
                ),
              );
            },
            icon: Icon(_reminderSet ? LucideIcons.check : LucideIcons.bell, size: 16),
            label: Text(_reminderSet ? 'Reminder set' : 'Set match reminder'),
          ),
          const SizedBox(height: CrickSpacing.md),
          OutlinedButton(
            onPressed: widget.onOpenMatchCentre,
            child: const Text('Open Match Centre'),
          ),
        ],
      ),
    );
  }
}
