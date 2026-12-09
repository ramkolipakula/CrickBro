import 'dart:math' as math;

import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:flutter/material.dart';

class OpeningScreen extends StatefulWidget {
  final VoidCallback onFinished;
  final Duration autoAdvanceDuration;

  const OpeningScreen({
    super.key,
    required this.onFinished,
    this.autoAdvanceDuration = const Duration(milliseconds: 2200),
  });

  @override
  State<OpeningScreen> createState() => _OpeningScreenState();
}

class _OpeningScreenState extends State<OpeningScreen>
    with SingleTickerProviderStateMixin {
  late final AnimationController _controller;
  late final Animation<double> _seamProgress;
  late final Animation<double> _ballOpacity;
  late final Animation<double> _brandOpacity;
  late final Animation<Offset> _brandSlide;
  late final Animation<double> _exitOpacity;
  bool _completed = false;
  bool _started = false;

  @override
  void initState() {
    super.initState();
    _controller = AnimationController(
      vsync: this,
      duration: widget.autoAdvanceDuration,
    );

    _seamProgress = CurvedAnimation(
      parent: _controller,
      curve: const Interval(0.0, 0.55, curve: Curves.easeOutCubic),
    );
    _ballOpacity = CurvedAnimation(
      parent: _controller,
      curve: const Interval(0.0, 0.30, curve: Curves.easeOut),
    );
    _brandOpacity = CurvedAnimation(
      parent: _controller,
      curve: const Interval(0.38, 0.72, curve: Curves.easeOutCubic),
    );
    _brandSlide = Tween<Offset>(
      begin: const Offset(0, 0.14),
      end: Offset.zero,
    ).animate(CurvedAnimation(
      parent: _controller,
      curve: const Interval(0.38, 0.72, curve: Curves.easeOutCubic),
    ));
    _exitOpacity = Tween<double>(begin: 1.0, end: 0.0).animate(
      CurvedAnimation(
        parent: _controller,
        curve: const Interval(0.84, 1.0, curve: Curves.easeInOut),
      ),
    );

    _controller.addStatusListener((status) {
      if (status == AnimationStatus.completed) {
        _finish();
      }
    });
  }

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    final disableMotion = MediaQuery.maybeDisableAnimationsOf(context) ?? false;
    if (disableMotion) {
      _controller.value = 0.75;
      Future<void>.delayed(const Duration(milliseconds: 350), _finish);
    } else {
      _controller.forward();
    }
  }

  void _finish() {
    if (_completed || !mounted) return;
    _completed = true;
    widget.onFinished();
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      backgroundColor: CrickColors.white,
      body: SafeArea(
        child: Stack(
          children: [
            Center(
              child: AnimatedBuilder(
                animation: _controller,
                builder: (context, _) {
                  return Opacity(
                    opacity: _exitOpacity.value,
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        FadeTransition(
                          opacity: _ballOpacity,
                          child: SizedBox(
                            width: 108,
                            height: 108,
                            child: CustomPaint(
                              painter: _CricketSeamEmblemPainter(
                                progress: _seamProgress.value,
                              ),
                            ),
                          ),
                        ),
                        const SizedBox(height: CrickSpacing.xxl),
                        FadeTransition(
                          opacity: _brandOpacity,
                          child: SlideTransition(
                            position: _brandSlide,
                            child: Column(
                              children: const [
                                Text(
                                  'CrickBro',
                                  style: TextStyle(
                                    fontSize: 32,
                                    fontWeight: FontWeight.w600,
                                    letterSpacing: -0.6,
                                    color: CrickColors.inkPrimary,
                                  ),
                                ),
                                SizedBox(height: CrickSpacing.sm),
                                Text(
                                  'Live cricket intelligence',
                                  style: TextStyle(
                                    fontSize: 14,
                                    fontWeight: FontWeight.w400,
                                    color: CrickColors.inkMuted,
                                  ),
                                ),
                              ],
                            ),
                          ),
                        ),
                      ],
                    ),
                  );
                },
              ),
            ),
            Positioned(
              top: CrickSpacing.lg,
              right: CrickSpacing.lg,
              child: TextButton(
                onPressed: _finish,
                style: TextButton.styleFrom(
                  foregroundColor: CrickColors.inkMuted,
                ),
                child: const Text('Skip'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _CricketSeamEmblemPainter extends CustomPainter {
  final double progress;

  _CricketSeamEmblemPainter({required this.progress});

  @override
  void paint(Canvas canvas, Size size) {
    final center = Offset(size.width / 2, size.height / 2);
    final radius = size.width * 0.36;

    // Subtle pitch crease horizon line beneath emblem
    final creasePaint = Paint()
      ..color = CrickColors.border
      ..strokeWidth = 1.5
      ..strokeCap = StrokeCap.round;
    final creaseHalfWidth = (size.width * 0.42) * progress;
    canvas.drawLine(
      Offset(center.dx - creaseHalfWidth, center.dy + radius + 14),
      Offset(center.dx + creaseHalfWidth, center.dy + radius + 14),
      creasePaint,
    );

    // Outer crimson ball contour drawing smoothly
    final arcPaint = Paint()
      ..color = CrickColors.crimson
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.4
      ..strokeCap = StrokeCap.round;

    final sweep = 2 * math.pi * progress;
    canvas.drawArc(
      Rect.fromCircle(center: center, radius: radius),
      -math.pi / 2,
      sweep,
      false,
      arcPaint,
    );

    // Crimson stitched seam arc sweeping across the ball
    if (progress > 0.18) {
      final seamFraction = ((progress - 0.18) / 0.82).clamp(0.0, 1.0);
      final seamPath = Path();
      final start = Offset(center.dx - radius * 0.62, center.dy - radius * 0.56);
      final ctrl = Offset(center.dx + radius * 0.12, center.dy);
      final end = Offset(center.dx + radius * 0.62, center.dy + radius * 0.56);
      seamPath.moveTo(start.dx, start.dy);
      seamPath.quadraticBezierTo(ctrl.dx, ctrl.dy, end.dx, end.dy);

      final metrics = seamPath.computeMetrics().toList();
      if (metrics.isNotEmpty) {
        final metric = metrics.first;
        final partial = metric.extractPath(0, metric.length * seamFraction);
        final seamPaint = Paint()
          ..color = CrickColors.crimson
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2.0
          ..strokeCap = StrokeCap.round;
        canvas.drawPath(partial, seamPaint);

        // Stitched tick marks along the seam
        const stitchCount = 7;
        for (var i = 1; i <= stitchCount; i++) {
          final dist = (metric.length * i) / (stitchCount + 1);
          if (dist > metric.length * seamFraction) break;
          final tangent = metric.getTangentForOffset(dist);
          if (tangent != null) {
            final normal = Offset(-tangent.vector.dy, tangent.vector.dx);
            final p1 = tangent.position - normal * 4.5;
            final p2 = tangent.position + normal * 4.5;
            canvas.drawLine(p1, p2, seamPaint);
          }
        }
      }
    }
  }

  @override
  bool shouldRepaint(covariant _CricketSeamEmblemPainter oldDelegate) =>
      oldDelegate.progress != progress;
}
