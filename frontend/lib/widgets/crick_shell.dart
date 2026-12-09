import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class CrickShellScaffold extends StatelessWidget {
  final int currentIndex;
  final ValueChanged<int> onDestinationSelected;
  final Widget child;

  const CrickShellScaffold({
    super.key,
    required this.currentIndex,
    required this.onDestinationSelected,
    required this.child,
  });

  static const _destinations = [
    (label: 'Home', icon: LucideIcons.house),
    (label: 'Reels', icon: LucideIcons.clapperboard),
    (label: 'AI Chat', icon: LucideIcons.messageCircle),
    (label: 'Streaming', icon: LucideIcons.squarePlay),
  ];

  @override
  Widget build(BuildContext context) {
    final width = MediaQuery.sizeOf(context).width;
    final isWide = width >= 720;

    if (isWide) {
      return Scaffold(
        backgroundColor: CrickColors.canvas,
        body: Row(
          children: [
            NavigationRail(
              selectedIndex: currentIndex,
              onDestinationSelected: onDestinationSelected,
              backgroundColor: CrickColors.white,
              indicatorColor: CrickColors.crimsonTint,
              labelType: NavigationRailLabelType.all,
              leading: Padding(
                padding: const EdgeInsets.only(
                  top: CrickSpacing.lg,
                  bottom: CrickSpacing.xxl,
                ),
                child: Column(
                  children: const [
                    CircleAvatar(
                      radius: 18,
                      backgroundColor: CrickColors.crimson,
                      child: Text(
                        'CB',
                        style: TextStyle(
                          color: CrickColors.white,
                          fontSize: 12,
                          fontWeight: FontWeight.w600,
                        ),
                      ),
                    ),
                    SizedBox(height: 6),
                    Text(
                      'CrickBro',
                      style: TextStyle(
                        fontSize: 11,
                        fontWeight: FontWeight.w600,
                        color: CrickColors.inkPrimary,
                      ),
                    ),
                  ],
                ),
              ),
              destinations: _destinations
                  .map(
                    (d) => NavigationRailDestination(
                      icon: Icon(d.icon, size: 20, color: CrickColors.inkMuted),
                      selectedIcon: Icon(d.icon, size: 20, color: CrickColors.crimson),
                      label: Text(d.label),
                    ),
                  )
                  .toList(),
            ),
            const VerticalDivider(width: 1, thickness: 1, color: CrickColors.border),
            Expanded(
              child: Center(
                child: ConstrainedBox(
                  constraints: const BoxConstraints(maxWidth: 1080),
                  child: child,
                ),
              ),
            ),
          ],
        ),
      );
    }

    return Scaffold(
      backgroundColor: CrickColors.canvas,
      body: child,
      bottomNavigationBar: Container(
        decoration: BoxDecoration(
          color: CrickColors.white.withValues(alpha: 0.96),
          border: const Border(
            top: BorderSide(color: CrickColors.border, width: 1),
          ),
        ),
        child: SafeArea(
          top: false,
          child: SizedBox(
            height: 64,
            child: Row(
              children: List.generate(_destinations.length, (i) {
                final item = _destinations[i];
                final active = i == currentIndex;
                final color = active ? CrickColors.crimson : CrickColors.inkMuted;
                return Expanded(
                  child: InkWell(
                    onTap: () => onDestinationSelected(i),
                    child: Column(
                      mainAxisAlignment: MainAxisAlignment.center,
                      children: [
                        Icon(item.icon, size: 20, color: color),
                        const SizedBox(height: 4),
                        Text(
                          item.label,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: TextStyle(
                            fontSize: 12,
                            fontWeight: active ? FontWeight.w600 : FontWeight.w500,
                            color: color,
                          ),
                        ),
                      ],
                    ),
                  ),
                );
              }),
            ),
          ),
        ),
      ),
    );
  }
}
