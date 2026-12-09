import 'dart:math' as math;

abstract final class CricketMath {
  static String formatOvers(int legalBalls) {
    final safe = math.max(0, legalBalls);
    return '${safe ~/ 6}.${safe % 6}';
  }

  static int parseOversToLegalBalls(String? oversText) {
    if (oversText == null || oversText.trim().isEmpty) return 0;
    final clean = oversText.trim();
    final parts = clean.split('.');
    final completed = int.tryParse(parts[0]) ?? 0;
    final balls = parts.length > 1 ? (int.tryParse(parts[1]) ?? 0) : 0;
    return math.max(0, completed * 6 + math.min(5, math.max(0, balls)));
  }

  static double computeCurrentRunRate(int runs, int legalBalls) {
    if (legalBalls <= 0) return 0.0;
    return ((runs * 600.0) / legalBalls).round() / 100.0;
  }

  static int? computeRunsRequired({required int? target, required int runs}) {
    if (target == null) return null;
    return math.max(0, target - runs);
  }

  static int? computeBallsRemaining({
    required int? maxOvers,
    required int legalBalls,
  }) {
    if (maxOvers == null) return null;
    return math.max(0, (maxOvers * 6) - legalBalls);
  }

  static double? computeRequiredRunRate({
    required int? runsRequired,
    required int? ballsRemaining,
  }) {
    if (runsRequired == null || ballsRemaining == null || ballsRemaining <= 0) {
      return null;
    }
    if (runsRequired <= 0) return 0.0;
    return ((runsRequired * 600.0) / ballsRemaining).round() / 100.0;
  }

  static String abbreviateTeam(String name) {
    final trimmed = name.trim();
    if (trimmed.isEmpty) return 'TM';
    final parts = trimmed.split(RegExp(r'\s+'));
    if (parts.length == 1) {
      return trimmed.substring(0, math.min(3, trimmed.length)).toUpperCase();
    }
    final buf = StringBuffer();
    for (final p in parts) {
      if (p.isNotEmpty && buf.length < 4) {
        buf.write(p[0].toUpperCase());
      }
    }
    return buf.toString();
  }

  static String buildBallImportanceSummary({
    required String battingTeam,
    required String bowlingTeam,
    required int runs,
    required int wickets,
    required int legalBalls,
    required int? maxOvers,
    required int? target,
    required String striker,
    required String bowler,
  }) {
    final overStr = formatOvers(legalBalls);
    final crr = computeCurrentRunRate(runs, legalBalls);
    final runsReq = computeRunsRequired(target: target, runs: runs);
    final ballsRem = computeBallsRemaining(maxOvers: maxOvers, legalBalls: legalBalls);
    final rrr = computeRequiredRunRate(runsRequired: runsReq, ballsRemaining: ballsRem);
    final wicketsInHand = math.max(0, 10 - wickets);

    if (runsReq != null && ballsRem != null && ballsRem > 0 && rrr != null) {
      final rrrIfFour = computeRequiredRunRate(
            runsRequired: math.max(0, runsReq - 4),
            ballsRemaining: math.max(1, ballsRem - 1),
          ) ??
          0.0;
      final rrrIfDot = computeRequiredRunRate(
            runsRequired: runsReq,
            ballsRemaining: math.max(1, ballsRem - 1),
          ) ??
          0.0;
      return '$overStr — $battingTeam need $runsReq runs from $ballsRem balls '
          '(RRR ${rrr.toStringAsFixed(2)} vs CRR ${crr.toStringAsFixed(2)}) with '
          '$wicketsInHand wickets remaining. Against $bowler, a boundary for $striker '
          'eases the required rate to ${rrrIfFour.toStringAsFixed(2)}, while a dot shifts '
          'it to ${rrrIfDot.toStringAsFixed(2)}.';
    }

    return '$overStr — $battingTeam are $runs/$wickets (CRR ${crr.toStringAsFixed(2)}) '
        'with $wicketsInHand wickets in hand. $striker facing $bowler sets the scoring '
        'tempo against $bowlingTeam for the upcoming phase.';
  }
}
