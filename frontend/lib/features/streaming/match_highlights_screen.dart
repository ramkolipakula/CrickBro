import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class MatchHighlightsScreen extends StatefulWidget {
  const MatchHighlightsScreen({super.key});

  @override
  State<MatchHighlightsScreen> createState() => _MatchHighlightsScreenState();
}

class _MatchHighlightsScreenState extends State<MatchHighlightsScreen> {
  String _category = 'All';

  @override
  Widget build(BuildContext context) {
    final hub = context.watch<AppState>().streamingHub;
    final all = hub?.highlights ?? const [];
    final filtered = _category == 'All'
        ? all
        : all.where((h) => h.category.toLowerCase() == _category.toLowerCase()).toList();

    return Scaffold(
      appBar: AppBar(title: const Text('Match Highlights')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            child: Row(
              children: ['All', 'Batting', 'Bowling', 'Fielding'].map((c) {
                final selected = _category == c;
                return Padding(
                  padding: const EdgeInsets.only(right: 8),
                  child: ChoiceChip(
                    label: Text(c),
                    selected: selected,
                    showCheckmark: false,
                    selectedColor: CrickColors.crimsonTint,
                    side: BorderSide(
                      color: selected ? CrickColors.crimson : CrickColors.border,
                    ),
                    backgroundColor: CrickColors.white,
                    labelStyle: TextStyle(
                      fontWeight: selected ? FontWeight.w600 : FontWeight.w500,
                      color: selected ? CrickColors.crimson : CrickColors.inkSecondary,
                    ),
                    onSelected: (_) => setState(() => _category = c),
                  ),
                );
              }).toList(),
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
          if (filtered.isEmpty)
            const CrickCard(
              padding: EdgeInsets.all(CrickSpacing.lg),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'No match highlights published',
                    style: TextStyle(fontWeight: FontWeight.w600),
                  ),
                  SizedBox(height: 4),
                  Text(
                    'Video highlights require configured media storage / LiveKit credentials.',
                    style: TextStyle(fontSize: 13, color: CrickColors.inkSecondary),
                  ),
                ],
              ),
            ),
          ...filtered.map(
            (h) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.md),
              child: CrickCard(
                onTap: () {
                  ScaffoldMessenger.of(context).showSnackBar(
                    SnackBar(content: Text('Playing highlight: ${h.title}')),
                  );
                },
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SizedBox(
                      height: 170,
                      width: double.infinity,
                      child: Stack(
                        fit: StackFit.expand,
                        children: [
                          Image.asset(h.assetPath, fit: BoxFit.cover),
                          Center(
                            child: Container(
                              width: 48,
                              height: 48,
                              decoration: BoxDecoration(
                                color: CrickColors.white.withValues(alpha: 0.92),
                                shape: BoxShape.circle,
                              ),
                              child: const Icon(
                                LucideIcons.play,
                                size: 22,
                                color: CrickColors.crimson,
                              ),
                            ),
                          ),
                          Positioned(
                            right: 10,
                            bottom: 10,
                            child: Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 8,
                                vertical: 4,
                              ),
                              decoration: BoxDecoration(
                                color: CrickColors.inkPrimary.withValues(alpha: 0.85),
                                borderRadius: BorderRadius.circular(6),
                              ),
                              child: Text(
                                h.duration,
                                style: CrickTextStyles.tabularStyle(
                                  const TextStyle(
                                    color: CrickColors.white,
                                    fontSize: 11,
                                    fontWeight: FontWeight.w600,
                                  ),
                                ),
                              ),
                            ),
                          ),
                        ],
                      ),
                    ),
                    Padding(
                      padding: const EdgeInsets.all(CrickSpacing.md),
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(h.title, style: Theme.of(context).textTheme.titleMedium),
                          const SizedBox(height: 4),
                          Text(
                            '${h.category} · ${h.viewsLabel}',
                            style: Theme.of(context).textTheme.bodySmall,
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
