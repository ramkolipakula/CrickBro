import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('CricketMath', () {
    test('formats legal balls as overs using exact base-6 arithmetic', () {
      expect(CricketMath.formatOvers(0), '0.0');
      expect(CricketMath.formatOvers(17), '2.5');
      expect(CricketMath.formatOvers(196), '32.4');
      expect(CricketMath.parseOversToLegalBalls('32.4'), 196);
    });

    test('computes CRR and RRR accurately from runs and balls', () {
      expect(CricketMath.computeCurrentRunRate(212, 196), closeTo(6.49, 0.01));
      // Target 309, current 212 => 97 runs needed. 50 overs (300 balls) - 196 = 104 balls.
      expect(CricketMath.computeRunsRequired(target: 309, runs: 212), 97);
      expect(CricketMath.computeBallsRemaining(maxOvers: 50, legalBalls: 196), 104);
      expect(
        CricketMath.computeRequiredRunRate(runsRequired: 97, ballsRemaining: 104),
        closeTo(5.60, 0.01),
      );
    });

    test('returns null RRR when no target or no balls remaining', () {
      expect(CricketMath.computeRequiredRunRate(runsRequired: null, ballsRemaining: 60), isNull);
      expect(CricketMath.computeRequiredRunRate(runsRequired: 12, ballsRemaining: 0), isNull);
      expect(CricketMath.computeRequiredRunRate(runsRequired: 0, ballsRemaining: 18), 0.0);
    });

    test('builds consistent fallback Why This Ball Matters narrative matching chase math', () {
      final insight = CricketMath.buildBallImportanceSummary(
        battingTeam: 'India',
        bowlingTeam: 'Australia',
        runs: 212,
        wickets: 3,
        legalBalls: 196,
        maxOvers: 50,
        target: 309,
        striker: 'Virat Kohli',
        bowler: 'Pat Cummins',
      );
      expect(insight, contains('97 runs'));
      expect(insight, contains('104 balls'));
      expect(insight, contains('5.60'));
      expect(insight, contains('Pat Cummins'));
    });
  });
}
