import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:flutter/material.dart';

class TeamBadge extends StatelessWidget {
  final String teamName;
  final String? shortName;
  final String? logoUrl;
  final double size;
  final bool highlightCrimson;

  const TeamBadge({
    super.key,
    required this.teamName,
    this.shortName,
    this.logoUrl,
    this.size = 36,
    this.highlightCrimson = false,
  });

  @override
  Widget build(BuildContext context) {
    final abbr = (shortName != null && shortName!.trim().isNotEmpty)
        ? shortName!.trim()
        : CricketMath.abbreviateTeam(teamName);

    final fallback = Container(
      width: size,
      height: size,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        color: highlightCrimson ? CrickColors.crimsonTint : CrickColors.secondarySurface,
        shape: BoxShape.circle,
        border: Border.all(
          color: highlightCrimson ? CrickColors.crimson.withValues(alpha: 0.25) : CrickColors.border,
          width: 1,
        ),
      ),
      child: Text(
        abbr.length > 4 ? abbr.substring(0, 4) : abbr,
        style: TextStyle(
          fontSize: size * 0.30,
          fontWeight: FontWeight.w600,
          color: highlightCrimson ? CrickColors.crimsonTintText : CrickColors.inkPrimary,
        ),
      ),
    );

    if (logoUrl == null || logoUrl!.trim().isEmpty) {
      return fallback;
    }

    return ClipOval(
      child: SizedBox(
        width: size,
        height: size,
        child: Image.network(
          logoUrl!,
          fit: BoxFit.cover,
          errorBuilder: (_, _, _) => fallback,
        ),
      ),
    );
  }
}
