import 'dart:math' as math;

import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';

class ShotZonePoint {
  final String zone;
  final double angleRadians;
  final double distanceFraction;
  final int runs;

  const ShotZonePoint({
    required this.zone,
    required this.angleRadians,
    required this.distanceFraction,
    required this.runs,
  });
}

class WagonWheelAndShotMap extends StatelessWidget {
  final List<BallEntryModel> deliveries;

  const WagonWheelAndShotMap({
    super.key,
    required this.deliveries,
  });

  List<ShotZonePoint> _deriveZonesFromCommentary() {
    final points = <ShotZonePoint>[];
    for (final d in deliveries) {
      if (d.runs <= 0) continue;
      final lower = d.commentary.toLowerCase();
      double angle = -math.pi / 4;
      String zone = 'Cover';
      if (lower.contains('midwicket') || lower.contains('pull')) {
        angle = 2.35;
        zone = 'Midwicket';
      } else if (lower.contains('square leg') || lower.contains('fine')) {
        angle = 2.85;
        zone = 'Square leg';
      } else if (lower.contains('cover') || lower.contains('point')) {
        angle = -0.65;
        zone = 'Extra cover';
      } else if (lower.contains('straight') || lower.contains('long-on')) {
        angle = 1.55;
        zone = 'Straight';
      } else if (lower.contains('third')) {
        angle = -1.9;
        zone = 'Third man';
      } else {
        angle = ((d.over * 3 + d.ball) % 8) * (math.pi / 4) - math.pi;
        zone = 'Infield gap';
      }
      final dist = d.runs >= 6
          ? 0.96
          : d.runs >= 4
              ? 0.88
              : 0.48 + (d.runs * 0.08);
      points.add(ShotZonePoint(
        zone: zone,
        angleRadians: angle,
        distanceFraction: dist,
        runs: d.runs,
      ));
    }

    return points;
  }

  @override
  Widget build(BuildContext context) {
    final shots = _deriveZonesFromCommentary();
    if (shots.isEmpty) {
      return Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Wrap(
            alignment: WrapAlignment.spaceBetween,
            crossAxisAlignment: WrapCrossAlignment.center,
            spacing: CrickSpacing.sm,
            runSpacing: 4,
            children: [
              Text('Wagon wheel & shot map', style: Theme.of(context).textTheme.titleMedium),
              const StatusPill(label: 'Spatial data unavailable'),
            ],
          ),
          const SizedBox(height: CrickSpacing.sm),
          Text(
            'Spatial hawk-eye coordinates and scoring-zone deliveries are unavailable for this match.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ],
      );
    }

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Wrap(
          alignment: WrapAlignment.spaceBetween,
          crossAxisAlignment: WrapCrossAlignment.center,
          spacing: CrickSpacing.sm,
          runSpacing: 4,
          children: [
            Text('Wagon wheel & shot map', style: Theme.of(context).textTheme.titleMedium),
            const StatusPill(label: 'Illustrative projection'),
          ],
        ),
        const SizedBox(height: CrickSpacing.md),
        Row(
          children: [
            Expanded(
              child: Column(
                children: [
                  Text(
                    'Wagon wheel',
                    style: Theme.of(context).textTheme.labelMedium,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  SizedBox(
                    width: 152,
                    height: 152,
                    child: CustomPaint(
                      painter: _WagonWheelPainter(shots: shots),
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: CrickSpacing.md),
            Expanded(
              child: Column(
                children: [
                  Text(
                    'Pitch shot map',
                    style: Theme.of(context).textTheme.labelMedium,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  SizedBox(
                    width: 128,
                    height: 152,
                    child: CustomPaint(
                      painter: _PitchMapPainter(shots: shots),
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: CrickSpacing.md),
        Container(
          padding: const EdgeInsets.all(10),
          decoration: BoxDecoration(
            color: CrickColors.secondarySurface,
            borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          ),
          child: Text(
            'Illustrative shot projection inferred from ball commentary; exact hawk-eye coordinates are unavailable from the live feed.',
            style: Theme.of(context).textTheme.bodySmall,
          ),
        ),
      ],
    );
  }
}

class _WagonWheelPainter extends CustomPainter {
  final List<ShotZonePoint> shots;

  _WagonWheelPainter({required this.shots});

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = math.min(size.width, size.height) * 0.46;

    final fieldFill = Paint()
      ..color = CrickColors.secondarySurface
      ..style = PaintingStyle.fill;
    final boundaryStroke = Paint()
      ..color = CrickColors.border
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.4;
    final ringStroke = Paint()
      ..color = CrickColors.border.withValues(alpha: 0.7)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1.0;

    canvas.drawCircle(center, radius, fieldFill);
    canvas.drawCircle(center, radius, boundaryStroke);
    canvas.drawCircle(center, radius * 0.52, ringStroke);

    // Pitch rectangle at center
    final pitchRect = Rect.fromCenter(center: center, width: 10, height: 26);
    canvas.drawRRect(
      RRect.fromRectAndRadius(pitchRect, const Radius.circular(2)),
      Paint()..color = CrickColors.white,
    );

    for (final s in shots) {
      final isBoundary = s.runs >= 4;
      final rayPaint = Paint()
        ..color = isBoundary
            ? CrickColors.crimson
            : CrickColors.inkSecondary.withValues(alpha: 0.6)
        ..strokeWidth = isBoundary ? 2.0 : 1.3
        ..strokeCap = StrokeCap.round;
      final dx = center.dx + math.cos(s.angleRadians) * radius * s.distanceFraction;
      final dy = center.dy + math.sin(s.angleRadians) * radius * s.distanceFraction;
      canvas.drawLine(center, Offset(dx, dy), rayPaint);
      canvas.drawCircle(
        Offset(dx, dy),
        isBoundary ? 3.0 : 2.0,
        Paint()..color = isBoundary ? CrickColors.crimson : CrickColors.inkSecondary,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _WagonWheelPainter oldDelegate) =>
      oldDelegate.shots != shots;
}

class _PitchMapPainter extends CustomPainter {
  final List<ShotZonePoint> shots;

  _PitchMapPainter({required this.shots});

  @override
  void paint(Canvas canvas, Size size) {
    final pitchRect = RRect.fromRectAndRadius(
      Rect.fromLTWH(size.width * 0.18, 6, size.width * 0.64, size.height - 12),
      const Radius.circular(6),
    );
    canvas.drawRRect(pitchRect, Paint()..color = CrickColors.secondarySurface);
    canvas.drawRRect(
      pitchRect,
      Paint()
        ..color = CrickColors.border
        ..style = PaintingStyle.stroke
        ..strokeWidth = 1.2,
    );

    // Crease & length bands (Yorker, Full, Good, Short)
    final bandPaint = Paint()
      ..color = CrickColors.border
      ..strokeWidth = 1;
    for (final frac in [0.16, 0.34, 0.56, 0.78]) {
      final y = 6 + (size.height - 12) * frac;
      canvas.drawLine(
        Offset(size.width * 0.22, y),
        Offset(size.width * 0.78, y),
        bandPaint,
      );
    }

    for (var i = 0; i < shots.length; i++) {
      final s = shots[i];
      final xFrac = 0.32 + ((i * 19 + s.runs * 11) % 36) / 100.0;
      final yFrac = s.runs >= 6 ? 0.42 : (s.runs >= 4 ? 0.28 : 0.58);
      final pt = Offset(size.width * xFrac, size.height * yFrac);
      canvas.drawCircle(
        pt,
        s.runs >= 4 ? 4.5 : 3.5,
        Paint()
          ..color = s.runs >= 4 ? CrickColors.crimson : CrickColors.inkSecondary,
      );
    }
  }

  @override
  bool shouldRepaint(covariant _PitchMapPainter oldDelegate) =>
      oldDelegate.shots != shots;
}
