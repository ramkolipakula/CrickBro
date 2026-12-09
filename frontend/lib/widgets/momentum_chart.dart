import 'dart:math' as math;

import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:flutter/material.dart';

class MomentumTrendChart extends StatelessWidget {
  final List<WinProbabilityTrendPointModel> points;
  final double height;

  const MomentumTrendChart({
    super.key,
    required this.points,
    this.height = 76,
  });

  @override
  Widget build(BuildContext context) {
    if (points.isEmpty) {
      return const SizedBox.shrink();
    }
    final firstLabel = points.first.label;
    final lastLabel = points.last.label;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SizedBox(
          width: double.infinity,
          height: height,
          child: CustomPaint(
            painter: _MomentumPainter(points: points),
          ),
        ),
        const SizedBox(height: 8),
        Row(
          mainAxisAlignment: MainAxisAlignment.spaceBetween,
          children: [
            Text(
              firstLabel,
              style: CrickTextStyles.tabularStyle(
                Theme.of(context).textTheme.bodySmall!,
              ),
            ),
            Text(
              lastLabel,
              style: CrickTextStyles.tabularStyle(
                Theme.of(context).textTheme.bodySmall!,
              ),
            ),
          ],
        ),
      ],
    );
  }
}

class _MomentumPainter extends CustomPainter {
  final List<WinProbabilityTrendPointModel> points;

  _MomentumPainter({required this.points});

  @override
  void paint(Canvas canvas, Size size) {
    // Baseline 50% gridline
    final gridPaint = Paint()
      ..color = CrickColors.border
      ..strokeWidth = 1;
    canvas.drawLine(
      Offset(0, size.height / 2),
      Offset(size.width, size.height / 2),
      gridPaint,
    );

    final linePaint = Paint()
      ..color = CrickColors.crimson
      ..strokeWidth = 2.2
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;

    final dotPaint = Paint()
      ..color = CrickColors.crimson
      ..style = PaintingStyle.fill;

    final path = Path();
    final coords = <Offset>[];
    final count = points.length;
    const padX = 8.0;
    const padY = 10.0;
    final usableW = math.max(1.0, size.width - padX * 2);
    final usableH = math.max(1.0, size.height - padY * 2);

    for (var i = 0; i < count; i++) {
      final p = points[i];
      final x = count == 1 ? size.width / 2 : padX + (usableW * i / (count - 1));
      final prob = p.battingWinProbability.clamp(5.0, 95.0);
      final y = padY + usableH * (1.0 - (prob / 100.0));
      final pt = Offset(x, y);
      coords.add(pt);
      if (i == 0) {
        path.moveTo(pt.dx, pt.dy);
      } else {
        path.lineTo(pt.dx, pt.dy);
      }
    }

    if (coords.length > 1) {
      canvas.drawPath(path, linePaint);
    }
    for (final pt in coords) {
      canvas.drawCircle(pt, 3.5, dotPaint);
    }
  }

  @override
  bool shouldRepaint(covariant _MomentumPainter oldDelegate) =>
      oldDelegate.points != points;
}
