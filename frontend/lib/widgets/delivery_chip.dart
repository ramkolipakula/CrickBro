import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:flutter/material.dart';

class DeliveryChip extends StatelessWidget {
  final String label;
  final bool isWicket;
  final bool selected;
  final VoidCallback? onTap;

  const DeliveryChip({
    super.key,
    required this.label,
    this.isWicket = false,
    this.selected = false,
    this.onTap,
  });

  @override
  Widget build(BuildContext context) {
    final isBoundary = label == '4' || label == '6';
    final bg = isWicket
        ? CrickColors.crimson
        : isBoundary
            ? CrickColors.crimsonTint
            : CrickColors.secondarySurface;
    final fg = isWicket
        ? CrickColors.white
        : isBoundary
            ? CrickColors.crimson
            : CrickColors.inkPrimary;

    return InkWell(
      onTap: onTap,
      borderRadius: BorderRadius.circular(6),
      child: Container(
        constraints: const BoxConstraints(minWidth: 32, minHeight: 32),
        padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
        alignment: Alignment.center,
        decoration: BoxDecoration(
          color: bg,
          borderRadius: BorderRadius.circular(6),
          border: Border.all(
            color: selected
                ? CrickColors.crimson
                : isBoundary
                    ? CrickColors.crimson.withValues(alpha: 0.25)
                    : CrickColors.border,
            width: selected ? 1.5 : 1,
          ),
        ),
        child: Text(
          label,
          style: CrickTextStyles.tabularStyle(
            TextStyle(
              fontSize: 13,
              fontWeight: FontWeight.w600,
              color: fg,
            ),
          ),
        ),
      ),
    );
  }
}
