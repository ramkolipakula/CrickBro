import 'dart:typed_data';

import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';

class BowlerQuotaStateModel {
  final String name;
  final int legalBallsBowled;
  final String oversBowled;
  final int? maxOversAllowed;
  final int legalBallsRemaining;
  final String oversRemaining;
  final int runsConceded;
  final int wickets;
  final double economy;
  final double bowlingQualityScore;
  final bool currentlyMidOver;

  const BowlerQuotaStateModel({
    required this.name,
    required this.legalBallsBowled,
    required this.oversBowled,
    this.maxOversAllowed,
    required this.legalBallsRemaining,
    required this.oversRemaining,
    required this.runsConceded,
    required this.wickets,
    required this.economy,
    required this.bowlingQualityScore,
    required this.currentlyMidOver,
  });

  factory BowlerQuotaStateModel.fromJson(Map<String, dynamic> json) {
    return BowlerQuotaStateModel(
      name: (json['name'] ?? '').toString(),
      legalBallsBowled: (json['legalBallsBowled'] as num?)?.toInt() ?? 0,
      oversBowled: (json['oversBowled'] ?? '0.0').toString(),
      maxOversAllowed: (json['maxOversAllowed'] as num?)?.toInt(),
      legalBallsRemaining: (json['legalBallsRemaining'] as num?)?.toInt() ?? 0,
      oversRemaining: (json['oversRemaining'] ?? '0.0').toString(),
      runsConceded: (json['runsConceded'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      economy: (json['economy'] as num?)?.toDouble() ?? 0.0,
      bowlingQualityScore: (json['bowlingQualityScore'] as num?)?.toDouble() ?? 0.0,
      currentlyMidOver: json['currentlyMidOver'] as bool? ?? false,
    );
  }
}

class OverBowlerAssignmentModel {
  final int overNumber;
  final String bowler;
  final double probability;

  const OverBowlerAssignmentModel({
    required this.overNumber,
    required this.bowler,
    required this.probability,
  });

  factory OverBowlerAssignmentModel.fromJson(Map<String, dynamic> json) {
    return OverBowlerAssignmentModel(
      overNumber: (json['overNumber'] as num?)?.toInt() ?? 1,
      bowler: (json['bowler'] ?? '').toString(),
      probability: (json['probability'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class BowlingAllocationOptionModel {
  final int rank;
  final double probability;
  final List<OverBowlerAssignmentModel> assignments;
  final String rationale;

  const BowlingAllocationOptionModel({
    required this.rank,
    required this.probability,
    required this.assignments,
    required this.rationale,
  });

  factory BowlingAllocationOptionModel.fromJson(Map<String, dynamic> json) {
    return BowlingAllocationOptionModel(
      rank: (json['rank'] as num?)?.toInt() ?? 1,
      probability: (json['probability'] as num?)?.toDouble() ?? 0.0,
      assignments: (json['assignments'] as List<dynamic>? ?? const [])
          .map((e) => OverBowlerAssignmentModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      rationale: (json['rationale'] ?? '').toString(),
    );
  }
}

class KeyOverProjectionModel {
  final int overNumber;
  final String projectedBowler;
  final double bowlerProbability;
  final double expectedRuns;
  final double expectedWickets;
  final double winProbabilitySwing;
  final double impactScore;
  final String opportunitySide;
  final String rationale;

  const KeyOverProjectionModel({
    required this.overNumber,
    required this.projectedBowler,
    required this.bowlerProbability,
    required this.expectedRuns,
    required this.expectedWickets,
    required this.winProbabilitySwing,
    required this.impactScore,
    required this.opportunitySide,
    required this.rationale,
  });

  factory KeyOverProjectionModel.fromJson(Map<String, dynamic> json) {
    return KeyOverProjectionModel(
      overNumber: (json['overNumber'] as num?)?.toInt() ?? 1,
      projectedBowler: (json['projectedBowler'] ?? '').toString(),
      bowlerProbability: (json['bowlerProbability'] as num?)?.toDouble() ?? 0.0,
      expectedRuns: (json['expectedRuns'] as num?)?.toDouble() ?? 0.0,
      expectedWickets: (json['expectedWickets'] as num?)?.toDouble() ?? 0.0,
      winProbabilitySwing: (json['winProbabilitySwing'] as num?)?.toDouble() ?? 0.0,
      impactScore: (json['impactScore'] as num?)?.toDouble() ?? 0.0,
      opportunitySide: (json['opportunitySide'] ?? 'BALANCED').toString(),
      rationale: (json['rationale'] ?? '').toString(),
    );
  }
}

class WinProbabilityTrendPointModel {
  final String label;
  final int overNumber;
  final int runs;
  final int wickets;
  final double battingWinProbability;
  final double bowlingWinProbability;

  const WinProbabilityTrendPointModel({
    required this.label,
    required this.overNumber,
    required this.runs,
    required this.wickets,
    required this.battingWinProbability,
    required this.bowlingWinProbability,
  });

  factory WinProbabilityTrendPointModel.fromJson(Map<String, dynamic> json) {
    return WinProbabilityTrendPointModel(
      label: (json['label'] ?? '').toString(),
      overNumber: (json['overNumber'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      battingWinProbability: (json['battingWinProbability'] as num?)?.toDouble() ?? 50.0,
      bowlingWinProbability: (json['bowlingWinProbability'] as num?)?.toDouble() ?? 50.0,
    );
  }
}

class TurningPointModel {
  final String overLabel;
  final String description;
  final double battingWinProbDelta;

  const TurningPointModel({
    required this.overLabel,
    required this.description,
    required this.battingWinProbDelta,
  });

  factory TurningPointModel.fromJson(Map<String, dynamic> json) {
    return TurningPointModel(
      overLabel: (json['overLabel'] ?? '').toString(),
      description: (json['description'] ?? '').toString(),
      battingWinProbDelta: (json['battingWinProbDelta'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class WinProbabilityReportModel {
  final double battingWinProbability;
  final double bowlingWinProbability;
  final double? drawProbability;
  final double pressureIndex;
  final List<WinProbabilityTrendPointModel> trend;
  final List<TurningPointModel> turningPoints;
  final String modelNote;
  final String dataLimitations;
  final String modelSource;
  final String? modelVersion;
  final bool fallbackUsed;
  final double? calibrationEce;
  final bool hasValidProbabilities;

  const WinProbabilityReportModel({
    required this.battingWinProbability,
    required this.bowlingWinProbability,
    this.drawProbability,
    required this.pressureIndex,
    required this.trend,
    required this.turningPoints,
    required this.modelNote,
    required this.dataLimitations,
    this.modelSource = 'HEURISTIC_FALLBACK',
    this.modelVersion,
    this.fallbackUsed = false,
    this.calibrationEce,
    this.hasValidProbabilities = true,
  });

  bool get hasPrediction =>
      hasValidProbabilities &&
      (modelSource == 'PYTHON_ML' || modelSource == 'HEURISTIC_FALLBACK');

  factory WinProbabilityReportModel.fromJson(Map<String, dynamic> json) {
    final source = (json['modelSource'] ?? 'HEURISTIC_FALLBACK').toString();
    final rawBat = (json['battingWinProbability'] as num?)?.toDouble();
    final rawBowl = (json['bowlingWinProbability'] as num?)?.toDouble();
    final rawDraw = (json['drawProbability'] as num?)?.toDouble();
    final validRange = rawBat != null &&
        rawBowl != null &&
        rawBat.isFinite &&
        rawBowl.isFinite &&
        rawBat >= 0.0 &&
        rawBat <= 100.0 &&
        rawBowl >= 0.0 &&
        rawBowl <= 100.0 &&
        (rawDraw == null || (rawDraw.isFinite && rawDraw >= 0.0 && rawDraw <= 100.0));
    return WinProbabilityReportModel(
      battingWinProbability: validRange ? rawBat : 0.0,
      bowlingWinProbability: validRange ? rawBowl : 0.0,
      drawProbability: validRange ? rawDraw : null,
      pressureIndex: (json['pressureIndex'] as num?)?.toDouble() ?? 0.0,
      trend: (json['trend'] as List<dynamic>? ?? const [])
          .map((e) => WinProbabilityTrendPointModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      turningPoints: (json['turningPoints'] as List<dynamic>? ?? const [])
          .map((e) => TurningPointModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      modelNote: (json['modelNote'] ?? '').toString(),
      dataLimitations: (json['dataLimitations'] ?? '').toString(),
      modelSource: source,
      modelVersion: json['modelVersion']?.toString(),
      fallbackUsed: json['fallbackUsed'] as bool? ?? false,
      calibrationEce: (json['calibrationEce'] as num?)?.toDouble(),
      hasValidProbabilities: validRange,
    );
  }
}

class TacticalIntelligenceReportModel {
  final String matchId;
  final String matchTitle;
  final String dataSource;
  final String confidence;
  final String confidenceReason;
  final WinProbabilityReportModel winProbability;
  final List<BowlerQuotaStateModel> bowlingQuotas;
  final List<BowlingAllocationOptionModel> predictedAllocations;
  final KeyOverProjectionModel? keyOver;
  final List<KeyOverProjectionModel> remainingOverProjections;
  final String tacticalExplanation;
  final String modelSource;
  final String? modelVersion;
  final bool fallbackUsed;

  const TacticalIntelligenceReportModel({
    required this.matchId,
    required this.matchTitle,
    required this.dataSource,
    required this.confidence,
    required this.confidenceReason,
    required this.winProbability,
    required this.bowlingQuotas,
    required this.predictedAllocations,
    this.keyOver,
    required this.remainingOverProjections,
    required this.tacticalExplanation,
    this.modelSource = 'HEURISTIC_FALLBACK',
    this.modelVersion,
    this.fallbackUsed = false,
  });

  factory TacticalIntelligenceReportModel.fromJson(Map<String, dynamic> json) {
    final wp = WinProbabilityReportModel.fromJson(
      json['winProbability'] as Map<String, dynamic>,
    );
    return TacticalIntelligenceReportModel(
      matchId: (json['matchId'] ?? '').toString(),
      matchTitle: (json['matchTitle'] ?? '').toString(),
      dataSource: (json['dataSource'] ?? '').toString(),
      confidence: (json['confidence'] ?? 'MEDIUM').toString(),
      confidenceReason: (json['confidenceReason'] ?? '').toString(),
      winProbability: wp,
      bowlingQuotas: (json['bowlingQuotas'] as List<dynamic>? ?? const [])
          .map((e) => BowlerQuotaStateModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      predictedAllocations: (json['predictedAllocations'] as List<dynamic>? ?? const [])
          .map((e) => BowlingAllocationOptionModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      keyOver: json['keyOver'] != null
          ? KeyOverProjectionModel.fromJson(json['keyOver'] as Map<String, dynamic>)
          : null,
      remainingOverProjections:
          (json['remainingOverProjections'] as List<dynamic>? ?? const [])
              .map((e) => KeyOverProjectionModel.fromJson(e as Map<String, dynamic>))
              .toList(),
      tacticalExplanation: (json['tacticalExplanation'] ?? '').toString(),
      modelSource: (json['modelSource'] ?? wp.modelSource).toString(),
      modelVersion: json['modelVersion']?.toString() ?? wp.modelVersion,
      fallbackUsed: json['fallbackUsed'] as bool? ?? wp.fallbackUsed,
    );
  }
}

class ProbableMoveModel {
  final String title;
  final String side;
  final int probabilityPercent;
  final String reasoning;

  const ProbableMoveModel({
    required this.title,
    required this.side,
    required this.probabilityPercent,
    required this.reasoning,
  });

  factory ProbableMoveModel.fromJson(Map<String, dynamic> json) {
    return ProbableMoveModel(
      title: (json['title'] ?? '').toString(),
      side: (json['side'] ?? 'BATTING').toString(),
      probabilityPercent: (json['probabilityPercent'] as num?)?.toInt() ?? 40,
      reasoning: (json['reasoning'] ?? '').toString(),
    );
  }
}

class PartnershipModel {
  final int wicketNumber;
  final String batterA;
  final String batterB;
  final int runs;
  final int balls;
  final bool unbroken;

  const PartnershipModel({
    required this.wicketNumber,
    required this.batterA,
    required this.batterB,
    required this.runs,
    required this.balls,
    required this.unbroken,
  });

  factory PartnershipModel.fromJson(Map<String, dynamic> json) {
    return PartnershipModel(
      wicketNumber: (json['wicketNumber'] as num?)?.toInt() ?? 1,
      batterA: (json['batterA'] ?? '').toString(),
      batterB: (json['batterB'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      balls: (json['balls'] as num?)?.toInt() ?? 0,
      unbroken: json['unbroken'] as bool? ?? false,
    );
  }
}

class BallInsightReportModel {
  final String matchId;
  final int inningsNumber;
  final int overNumber;
  final int ballNumber;
  final String overLabel;
  final int runs;
  final int wickets;
  final int? target;
  final int? runsRequired;
  final int? ballsRemaining;
  final double? currentRunRate;
  final double? requiredRunRate;
  final double battingWinProbability;
  final double bowlingWinProbability;
  final double? drawProbability;
  final double boundaryWinProbDelta;
  final double dotWinProbDelta;
  final double wicketWinProbDelta;
  final String headline;
  final String whyThisBallMatters;
  final List<ProbableMoveModel> mostProbableMoves;
  final List<PartnershipModel> partnerships;
  final List<FallOfWicketModel> fallOfWickets;
  final String modelDisclaimer;

  const BallInsightReportModel({
    required this.matchId,
    required this.inningsNumber,
    required this.overNumber,
    required this.ballNumber,
    required this.overLabel,
    required this.runs,
    required this.wickets,
    this.target,
    this.runsRequired,
    this.ballsRemaining,
    this.currentRunRate,
    this.requiredRunRate,
    required this.battingWinProbability,
    required this.bowlingWinProbability,
    this.drawProbability,
    required this.boundaryWinProbDelta,
    required this.dotWinProbDelta,
    required this.wicketWinProbDelta,
    required this.headline,
    required this.whyThisBallMatters,
    required this.mostProbableMoves,
    required this.partnerships,
    required this.fallOfWickets,
    required this.modelDisclaimer,
  });

  factory BallInsightReportModel.fromJson(Map<String, dynamic> json) {
    return BallInsightReportModel(
      matchId: (json['matchId'] ?? '').toString(),
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      overNumber: (json['overNumber'] as num?)?.toInt() ?? 0,
      ballNumber: (json['ballNumber'] as num?)?.toInt() ?? 0,
      overLabel: (json['overLabel'] ?? '0.0').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      target: (json['target'] as num?)?.toInt(),
      runsRequired: (json['runsRequired'] as num?)?.toInt(),
      ballsRemaining: (json['ballsRemaining'] as num?)?.toInt(),
      currentRunRate: (json['currentRunRate'] as num?)?.toDouble(),
      requiredRunRate: (json['requiredRunRate'] as num?)?.toDouble(),
      battingWinProbability: (json['battingWinProbability'] as num?)?.toDouble() ?? 50.0,
      bowlingWinProbability: (json['bowlingWinProbability'] as num?)?.toDouble() ?? 50.0,
      drawProbability: (json['drawProbability'] as num?)?.toDouble(),
      boundaryWinProbDelta: (json['boundaryWinProbDelta'] as num?)?.toDouble() ?? 0.0,
      dotWinProbDelta: (json['dotWinProbDelta'] as num?)?.toDouble() ?? 0.0,
      wicketWinProbDelta: (json['wicketWinProbDelta'] as num?)?.toDouble() ?? 0.0,
      headline: (json['headline'] ?? '').toString(),
      whyThisBallMatters: (json['whyThisBallMatters'] ?? '').toString(),
      mostProbableMoves: (json['mostProbableMoves'] as List<dynamic>? ?? const [])
          .map((e) => ProbableMoveModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      partnerships: (json['partnerships'] as List<dynamic>? ?? const [])
          .map((e) => PartnershipModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      fallOfWickets: (json['fallOfWickets'] as List<dynamic>? ?? const [])
          .map((e) => FallOfWicketModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      modelDisclaimer: (json['modelDisclaimer'] ?? '').toString(),
    );
  }
}

class PlayerCandidateModel {
  final String playerId;
  final String canonicalName;
  final String displayName;
  final String? cricsheetPersonId;

  const PlayerCandidateModel({
    required this.playerId,
    required this.canonicalName,
    required this.displayName,
    this.cricsheetPersonId,
  });

  String get bestName => displayName.isNotEmpty ? displayName : canonicalName;

  factory PlayerCandidateModel.fromJson(Map<String, dynamic> json) {
    return PlayerCandidateModel(
      playerId: (json['playerId'] ?? '').toString(),
      canonicalName: (json['canonicalName'] ?? '').toString(),
      displayName: (json['displayName'] ?? '').toString(),
      cricsheetPersonId: json['cricsheetPersonId']?.toString(),
    );
  }
}

class FormatMatchupBreakdownModel {
  final String format;
  final int matchesCount;
  final int runs;
  final int ballsFaced;
  final int legalBalls;
  final double strikeRate;
  final int fours;
  final int sixes;
  final int dismissals;
  final int nonBowlerDismissals;
  final int dotBalls;
  final double dotBallPercentage;
  final double? averageRunsPerDismissal;

  const FormatMatchupBreakdownModel({
    required this.format,
    required this.matchesCount,
    required this.runs,
    required this.ballsFaced,
    required this.legalBalls,
    required this.strikeRate,
    required this.fours,
    required this.sixes,
    required this.dismissals,
    required this.nonBowlerDismissals,
    required this.dotBalls,
    required this.dotBallPercentage,
    this.averageRunsPerDismissal,
  });

  factory FormatMatchupBreakdownModel.fromJson(Map<String, dynamic> json) {
    return FormatMatchupBreakdownModel(
      format: (json['format'] ?? 'T20').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      dismissals: (json['dismissals'] as num?)?.toInt() ?? 0,
      nonBowlerDismissals: (json['nonBowlerDismissals'] as num?)?.toInt() ?? 0,
      dotBalls: (json['dotBalls'] as num?)?.toInt() ?? 0,
      dotBallPercentage: (json['dotBallPercentage'] as num?)?.toDouble() ?? 0.0,
      averageRunsPerDismissal: (json['averageRunsPerDismissal'] as num?)?.toDouble(),
    );
  }
}

class MatchupDatasetCoverageModel {
  final int totalCanonicalMatches;
  final int filteredMatchesEvaluated;
  final int matchesWithPair;
  final String? earliestMatchDate;
  final String? latestMatchDate;
  final String appliedFiltersDescription;
  final String attribution;

  const MatchupDatasetCoverageModel({
    required this.totalCanonicalMatches,
    required this.filteredMatchesEvaluated,
    required this.matchesWithPair,
    this.earliestMatchDate,
    this.latestMatchDate,
    required this.appliedFiltersDescription,
    required this.attribution,
  });

  factory MatchupDatasetCoverageModel.fromJson(Map<String, dynamic> json) {
    return MatchupDatasetCoverageModel(
      totalCanonicalMatches: (json['totalCanonicalMatches'] as num?)?.toInt() ?? 0,
      filteredMatchesEvaluated: (json['filteredMatchesEvaluated'] as num?)?.toInt() ?? 0,
      matchesWithPair: (json['matchesWithPair'] as num?)?.toInt() ?? 0,
      earliestMatchDate: json['earliestMatchDate']?.toString(),
      latestMatchDate: json['latestMatchDate']?.toString(),
      appliedFiltersDescription: (json['appliedFiltersDescription'] ?? 'Cricsheet Archive').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class MatchupAppearanceSummaryModel {
  final String matchId;
  final String? matchDate;
  final String format;
  final String? competition;
  final String? season;
  final String fixture;
  final int runs;
  final int ballsFaced;
  final int legalBalls;
  final int fours;
  final int sixes;
  final int dismissals;

  const MatchupAppearanceSummaryModel({
    required this.matchId,
    this.matchDate,
    required this.format,
    this.competition,
    this.season,
    required this.fixture,
    required this.runs,
    required this.ballsFaced,
    required this.legalBalls,
    required this.fours,
    required this.sixes,
    required this.dismissals,
  });

  factory MatchupAppearanceSummaryModel.fromJson(Map<String, dynamic> json) {
    return MatchupAppearanceSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      matchDate: json['matchDate']?.toString(),
      format: (json['format'] ?? 'T20').toString(),
      competition: json['competition']?.toString(),
      season: json['season']?.toString(),
      fixture: (json['fixture'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      dismissals: (json['dismissals'] as num?)?.toInt() ?? 0,
    );
  }
}

class CompactMatchupSummaryModel {
  final String batterName;
  final String bowlerName;
  final bool hasHistoricalData;
  final bool zeroDismissalsInObservedData;
  final int runs;
  final int ballsFaced;
  final int legalBalls;
  final double strikeRate;
  final double dotBallPercentage;
  final int dismissals;
  final int fours;
  final int sixes;
  final String scopeLabel;

  const CompactMatchupSummaryModel({
    required this.batterName,
    required this.bowlerName,
    required this.hasHistoricalData,
    required this.zeroDismissalsInObservedData,
    required this.runs,
    required this.ballsFaced,
    required this.legalBalls,
    required this.strikeRate,
    required this.dotBallPercentage,
    required this.dismissals,
    required this.fours,
    required this.sixes,
    required this.scopeLabel,
  });

  factory CompactMatchupSummaryModel.fromJson(Map<String, dynamic> json) {
    return CompactMatchupSummaryModel(
      batterName: (json['batterName'] ?? '').toString(),
      bowlerName: (json['bowlerName'] ?? '').toString(),
      hasHistoricalData: json['hasHistoricalData'] as bool? ?? false,
      zeroDismissalsInObservedData: json['zeroDismissalsInObservedData'] as bool? ?? false,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      dotBallPercentage: (json['dotBallPercentage'] as num?)?.toDouble() ?? 0.0,
      dismissals: (json['dismissals'] as num?)?.toInt() ?? 0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      scopeLabel: (json['scopeLabel'] ?? '').toString(),
    );
  }
}

class PlayerMatchupReportModel {
  final String batterQuery;
  final String bowlerQuery;
  final String resolvedBatterName;
  final String resolvedBowlerName;
  final String? batterCricsheetPersonId;
  final String? bowlerCricsheetPersonId;
  final List<PlayerCandidateModel> ambiguousBatterCandidates;
  final List<PlayerCandidateModel> ambiguousBowlerCandidates;
  final bool hasHistoricalData;
  final bool zeroDismissalsInObservedData;
  final String statusMessage;
  final int runs;
  final int ballsFaced;
  final int legalBalls;
  final int dotBalls;
  final double strikeRate;
  final double dotBallPercentage;
  final int fours;
  final int sixes;
  final int dismissals;
  final int nonBowlerDismissals;
  final double? averageRunsPerDismissal;
  final Map<String, int> dismissalTypes;
  final int matchesCount;
  final List<FormatMatchupBreakdownModel> formatBreakdown;
  final MatchupDatasetCoverageModel? coverage;
  final List<MatchupAppearanceSummaryModel> matchHistory;
  final String filterDescription;

  const PlayerMatchupReportModel({
    this.batterQuery = '',
    this.bowlerQuery = '',
    required this.resolvedBatterName,
    required this.resolvedBowlerName,
    this.batterCricsheetPersonId,
    this.bowlerCricsheetPersonId,
    this.ambiguousBatterCandidates = const [],
    this.ambiguousBowlerCandidates = const [],
    required this.hasHistoricalData,
    required this.zeroDismissalsInObservedData,
    required this.statusMessage,
    required this.runs,
    required this.ballsFaced,
    required this.legalBalls,
    required this.dotBalls,
    required this.strikeRate,
    required this.dotBallPercentage,
    required this.fours,
    required this.sixes,
    required this.dismissals,
    this.nonBowlerDismissals = 0,
    this.averageRunsPerDismissal,
    this.dismissalTypes = const {},
    required this.matchesCount,
    this.formatBreakdown = const [],
    this.coverage,
    this.matchHistory = const [],
    required this.filterDescription,
  });

  bool get hasAmbiguousCandidates =>
      ambiguousBatterCandidates.isNotEmpty || ambiguousBowlerCandidates.isNotEmpty;

  double get boundaryPercentage =>
      ballsFaced > 0 ? (((fours + sixes) * 1000.0) / ballsFaced).round() / 10.0 : 0.0;

  factory PlayerMatchupReportModel.fromJson(Map<String, dynamic> json) {
    final coverageMap = json['coverage'] as Map<String, dynamic>?;
    final coverage = coverageMap != null
        ? MatchupDatasetCoverageModel.fromJson(coverageMap)
        : null;
    final rawDismissalTypes = json['dismissalTypes'] as Map<String, dynamic>? ?? const {};
    final parsedDismissalTypes = <String, int>{
      for (final entry in rawDismissalTypes.entries)
        entry.key: (entry.value as num?)?.toInt() ?? 0,
    };
    return PlayerMatchupReportModel(
      batterQuery: (json['batterQuery'] ?? '').toString(),
      bowlerQuery: (json['bowlerQuery'] ?? '').toString(),
      resolvedBatterName: (json['resolvedBatterName'] ?? '').toString(),
      resolvedBowlerName: (json['resolvedBowlerName'] ?? '').toString(),
      batterCricsheetPersonId: json['batterCricsheetPersonId']?.toString(),
      bowlerCricsheetPersonId: json['bowlerCricsheetPersonId']?.toString(),
      ambiguousBatterCandidates: (json['ambiguousBatterCandidates'] as List<dynamic>? ?? const [])
          .map((e) => PlayerCandidateModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      ambiguousBowlerCandidates: (json['ambiguousBowlerCandidates'] as List<dynamic>? ?? const [])
          .map((e) => PlayerCandidateModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      hasHistoricalData: json['hasHistoricalData'] as bool? ?? false,
      zeroDismissalsInObservedData:
          json['zeroDismissalsInObservedData'] as bool? ?? false,
      statusMessage: (json['statusMessage'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      dotBalls: (json['dotBalls'] as num?)?.toInt() ?? 0,
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      dotBallPercentage: (json['dotBallPercentage'] as num?)?.toDouble() ?? 0.0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      dismissals: (json['dismissals'] as num?)?.toInt() ?? 0,
      nonBowlerDismissals: (json['nonBowlerDismissals'] as num?)?.toInt() ?? 0,
      averageRunsPerDismissal: (json['averageRunsPerDismissal'] as num?)?.toDouble(),
      dismissalTypes: parsedDismissalTypes,
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      formatBreakdown: (json['formatBreakdown'] as List<dynamic>? ?? const [])
          .map((e) => FormatMatchupBreakdownModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      coverage: coverage,
      matchHistory: (json['matchHistory'] as List<dynamic>? ?? const [])
          .map((e) => MatchupAppearanceSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      filterDescription:
          (coverage?.appliedFiltersDescription ?? 'Cricsheet Archive'),
    );
  }
}

class HistoricalScenarioMatchModel {
  final String matchId;
  final String teams;
  final String venue;
  final String matchDate;
  final String format;
  final int inningsNumber;
  final String similarSituation;
  final int runsScoredInRemainingOvers;
  final int wicketsLostInRemainingOvers;
  final bool? chasingTeamWon;
  final String finalResult;
  final double similarityScore;
  final String confidence;
  final String dataSource;

  const HistoricalScenarioMatchModel({
    required this.matchId,
    required this.teams,
    required this.venue,
    required this.matchDate,
    required this.format,
    required this.inningsNumber,
    required this.similarSituation,
    required this.runsScoredInRemainingOvers,
    required this.wicketsLostInRemainingOvers,
    this.chasingTeamWon,
    required this.finalResult,
    required this.similarityScore,
    required this.confidence,
    required this.dataSource,
  });

  factory HistoricalScenarioMatchModel.fromJson(Map<String, dynamic> json) {
    return HistoricalScenarioMatchModel(
      matchId: (json['matchId'] ?? '').toString(),
      teams: (json['teams'] ?? '').toString(),
      venue: (json['venue'] ?? '').toString(),
      matchDate: (json['matchDate'] ?? '').toString(),
      format: (json['format'] ?? 'T20').toString(),
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      similarSituation: (json['similarSituation'] ?? '').toString(),
      runsScoredInRemainingOvers:
          (json['runsScoredInRemainingOvers'] as num?)?.toInt() ?? 0,
      wicketsLostInRemainingOvers:
          (json['wicketsLostInRemainingOvers'] as num?)?.toInt() ?? 0,
      chasingTeamWon: json['chasingTeamWon'] as bool?,
      finalResult: (json['finalResult'] ?? '').toString(),
      similarityScore: (json['similarityScore'] as num?)?.toDouble() ?? 0.0,
      confidence: (json['confidence'] ?? 'MEDIUM').toString(),
      dataSource: (json['dataSource'] ?? 'CRICSHEET').toString(),
    );
  }
}

class HistoricalScenarioSearchResponseModel {
  final int archivedMatchesCount;
  final int evaluatedSnapshotsCount;
  final String message;
  final List<HistoricalScenarioMatchModel> matches;

  const HistoricalScenarioSearchResponseModel({
    required this.archivedMatchesCount,
    required this.evaluatedSnapshotsCount,
    required this.message,
    required this.matches,
  });

  factory HistoricalScenarioSearchResponseModel.fromJson(Map<String, dynamic> json) {
    return HistoricalScenarioSearchResponseModel(
      archivedMatchesCount: (json['archivedMatchesCount'] as num?)?.toInt() ?? 0,
      evaluatedSnapshotsCount: (json['evaluatedSnapshotsCount'] as num?)?.toInt() ?? 0,
      message: (json['message'] ?? '').toString(),
      matches: (json['matches'] as List<dynamic>? ?? const [])
          .map((e) => HistoricalScenarioMatchModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class ReplayStatusModel {
  final String sessionId;
  final String matchId;
  final String status;
  final String mode;
  final int speedMs;
  final int currentPosition;
  final int totalEvents;
  final double progressPercent;
  final String? sourceName;
  final String? errorMessage;

  const ReplayStatusModel({
    required this.sessionId,
    required this.matchId,
    required this.status,
    required this.mode,
    required this.speedMs,
    required this.currentPosition,
    required this.totalEvents,
    required this.progressPercent,
    this.sourceName,
    this.errorMessage,
  });

  factory ReplayStatusModel.fromJson(Map<String, dynamic> json) {
    return ReplayStatusModel(
      sessionId: (json['sessionId'] ?? '').toString(),
      matchId: (json['matchId'] ?? '').toString(),
      status: (json['status'] ?? 'READY').toString(),
      mode: (json['mode'] ?? 'STEP').toString(),
      speedMs: (json['speedMs'] as num?)?.toInt() ?? 0,
      currentPosition: (json['currentPosition'] as num?)?.toInt() ?? 0,
      totalEvents: (json['totalEvents'] as num?)?.toInt() ?? 0,
      progressPercent: (json['progressPercent'] as num?)?.toDouble() ?? 0.0,
      sourceName: json['sourceName'] as String?,
      errorMessage: json['errorMessage'] as String?,
    );
  }
}

class DecisionPatternSummaryModel {
  final String category;
  final String label;
  final int count;
  final double sharePercent;
  final double avgOverRunsConceded;
  final double avgOverWicketsTaken;
  final double? chasingWinPercent;

  const DecisionPatternSummaryModel({
    required this.category,
    required this.label,
    required this.count,
    required this.sharePercent,
    required this.avgOverRunsConceded,
    required this.avgOverWicketsTaken,
    this.chasingWinPercent,
  });

  factory DecisionPatternSummaryModel.fromJson(Map<String, dynamic> json) {
    return DecisionPatternSummaryModel(
      category: (json['category'] ?? '').toString(),
      label: (json['label'] ?? '').toString(),
      count: (json['count'] as num?)?.toInt() ?? 0,
      sharePercent: (json['sharePercent'] as num?)?.toDouble() ?? 0.0,
      avgOverRunsConceded: (json['avgOverRunsConceded'] as num?)?.toDouble() ?? 0.0,
      avgOverWicketsTaken: (json['avgOverWicketsTaken'] as num?)?.toDouble() ?? 0.0,
      chasingWinPercent: (json['chasingWinPercent'] as num?)?.toDouble(),
    );
  }
}

class TacticalPrecedentItemModel {
  final String eventId;
  final String matchId;
  final String matchTitle;
  final String? matchDate;
  final String format;
  final int inningsNumber;
  final int overNumber;
  final String situationSummary;
  final String matchPhase;
  final String decisionCategory;
  final String bowlerChosen;
  final int overRunsConceded;
  final int overWicketsTaken;
  final String finalResult;
  final String evidenceSummary;
  final String confidence;
  final double similarityScore;

  const TacticalPrecedentItemModel({
    required this.eventId,
    required this.matchId,
    required this.matchTitle,
    this.matchDate,
    required this.format,
    required this.inningsNumber,
    required this.overNumber,
    required this.situationSummary,
    required this.matchPhase,
    required this.decisionCategory,
    required this.bowlerChosen,
    required this.overRunsConceded,
    required this.overWicketsTaken,
    required this.finalResult,
    required this.evidenceSummary,
    required this.confidence,
    required this.similarityScore,
  });

  factory TacticalPrecedentItemModel.fromJson(Map<String, dynamic> json) {
    return TacticalPrecedentItemModel(
      eventId: (json['eventId'] ?? '').toString(),
      matchId: (json['matchId'] ?? '').toString(),
      matchTitle: (json['matchTitle'] ?? '').toString(),
      matchDate: json['matchDate']?.toString(),
      format: (json['format'] ?? 'T20').toString(),
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      overNumber: (json['overNumber'] as num?)?.toInt() ?? 1,
      situationSummary: (json['situationSummary'] ?? '').toString(),
      matchPhase: (json['matchPhase'] ?? '').toString(),
      decisionCategory: (json['decisionCategory'] ?? '').toString(),
      bowlerChosen: (json['bowlerChosen'] ?? '').toString(),
      overRunsConceded: (json['overRunsConceded'] as num?)?.toInt() ?? 0,
      overWicketsTaken: (json['overWicketsTaken'] as num?)?.toInt() ?? 0,
      finalResult: (json['finalResult'] ?? '').toString(),
      evidenceSummary: (json['evidenceSummary'] ?? '').toString(),
      confidence: (json['confidence'] ?? 'MEDIUM').toString(),
      similarityScore: (json['similarityScore'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class TacticalPrecedentsResponseModel {
  final int evaluatedEventsCount;
  final String aggregateObservation;
  final List<DecisionPatternSummaryModel> decisionPatterns;
  final List<TacticalPrecedentItemModel> precedents;
  final String attribution;

  const TacticalPrecedentsResponseModel({
    required this.evaluatedEventsCount,
    required this.aggregateObservation,
    required this.decisionPatterns,
    required this.precedents,
    required this.attribution,
  });

  factory TacticalPrecedentsResponseModel.fromJson(Map<String, dynamic> json) {
    return TacticalPrecedentsResponseModel(
      evaluatedEventsCount: (json['evaluatedEventsCount'] as num?)?.toInt() ?? 0,
      aggregateObservation: (json['aggregateObservation'] ?? '').toString(),
      decisionPatterns: (json['decisionPatterns'] as List<dynamic>? ?? const [])
          .map((e) => DecisionPatternSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      precedents: (json['precedents'] as List<dynamic>? ?? const [])
          .map((e) => TacticalPrecedentItemModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class SelectedArchiveFile {
  final String name;
  final Uint8List bytes;

  const SelectedArchiveFile({
    required this.name,
    required this.bytes,
  });
}

class ArchiveFacetsModel {
  final List<String> formats;
  final List<String> competitions;
  final List<String> seasons;
  final List<String> teams;
  final List<String> venues;
  final int totalCanonicalMatches;
  final int playersCount;
  final String? earliestDate;
  final String? latestDate;
  final String attribution;

  const ArchiveFacetsModel({
    required this.formats,
    required this.competitions,
    required this.seasons,
    required this.teams,
    required this.venues,
    required this.totalCanonicalMatches,
    required this.playersCount,
    this.earliestDate,
    this.latestDate,
    required this.attribution,
  });

  factory ArchiveFacetsModel.fromJson(Map<String, dynamic> json) {
    List<String> strList(String key) =>
        (json[key] as List<dynamic>? ?? const []).map((e) => e.toString()).toList();
    return ArchiveFacetsModel(
      formats: strList('formats'),
      competitions: strList('competitions'),
      seasons: strList('seasons'),
      teams: strList('teams'),
      venues: strList('venues'),
      totalCanonicalMatches: (json['totalCanonicalMatches'] as num?)?.toInt() ?? 0,
      playersCount: (json['playersCount'] as num?)?.toInt() ?? 0,
      earliestDate: json['earliestDate']?.toString(),
      latestDate: json['latestDate']?.toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class HistoricalInningsScoreSummaryModel {
  final int inningsNumber;
  final String battingTeam;
  final int runs;
  final int wickets;
  final int legalBalls;
  final String overs;
  final bool declared;
  final bool superOver;
  final int superOverRound;

  const HistoricalInningsScoreSummaryModel({
    required this.inningsNumber,
    required this.battingTeam,
    required this.runs,
    required this.wickets,
    required this.legalBalls,
    required this.overs,
    required this.declared,
    required this.superOver,
    required this.superOverRound,
  });

  factory HistoricalInningsScoreSummaryModel.fromJson(Map<String, dynamic> json) {
    return HistoricalInningsScoreSummaryModel(
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: (json['battingTeam'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
      declared: json['declared'] as bool? ?? false,
      superOver: json['superOver'] as bool? ?? false,
      superOverRound: (json['superOverRound'] as num?)?.toInt() ?? 0,
    );
  }
}

class HistoricalMatchSummaryModel {
  final String matchId;
  final String teamA;
  final String teamB;
  final String format;
  final String? venue;
  final String? competition;
  final String? season;
  final String? matchDate;
  final String outcomeType;
  final String? winnerTeam;
  final String? resultSummary;
  final String? tossWinnerTeam;
  final String? tossDecision;
  final String? playerOfMatch;
  final bool hasSuperOver;
  final int superOverRounds;
  final List<HistoricalInningsScoreSummaryModel> inningsSummaries;
  final String dataSource;

  const HistoricalMatchSummaryModel({
    required this.matchId,
    required this.teamA,
    required this.teamB,
    required this.format,
    this.venue,
    this.competition,
    this.season,
    this.matchDate,
    required this.outcomeType,
    this.winnerTeam,
    this.resultSummary,
    this.tossWinnerTeam,
    this.tossDecision,
    this.playerOfMatch,
    required this.hasSuperOver,
    required this.superOverRounds,
    required this.inningsSummaries,
    required this.dataSource,
  });

  factory HistoricalMatchSummaryModel.fromJson(Map<String, dynamic> json) {
    return HistoricalMatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      teamA: (json['teamA'] ?? '').toString(),
      teamB: (json['teamB'] ?? '').toString(),
      format: (json['format'] ?? 'T20').toString(),
      venue: json['venue'] as String?,
      competition: json['competition'] as String?,
      season: json['season'] as String?,
      matchDate: json['matchDate']?.toString(),
      outcomeType: (json['outcomeType'] ?? 'IN_PROGRESS').toString(),
      winnerTeam: json['winnerTeam'] as String?,
      resultSummary: json['resultSummary'] as String?,
      tossWinnerTeam: json['tossWinnerTeam'] as String?,
      tossDecision: json['tossDecision'] as String?,
      playerOfMatch: json['playerOfMatch'] as String?,
      hasSuperOver: json['hasSuperOver'] as bool? ?? false,
      superOverRounds: (json['superOverRounds'] as num?)?.toInt() ?? 0,
      inningsSummaries: (json['inningsSummaries'] as List<dynamic>? ?? const [])
          .map((e) => HistoricalInningsScoreSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      dataSource: (json['dataSource'] ?? 'CRICSHEET_ARCHIVE').toString(),
    );
  }
}

class DatasetVersionModel {
  final String id;
  final String versionTag;
  final String sourceName;
  final String manifestSha256;
  final int matchesCount;
  final int ballEventsCount;
  final int superOverInningsCount;
  final Map<String, dynamic> coverage;
  final DateTime? createdAt;

  const DatasetVersionModel({
    required this.id,
    required this.versionTag,
    required this.sourceName,
    required this.manifestSha256,
    required this.matchesCount,
    required this.ballEventsCount,
    required this.superOverInningsCount,
    required this.coverage,
    this.createdAt,
  });

  factory DatasetVersionModel.fromJson(Map<String, dynamic> json) {
    return DatasetVersionModel(
      id: (json['id'] ?? '').toString(),
      versionTag: (json['versionTag'] ?? '').toString(),
      sourceName: (json['sourceName'] ?? 'CRICSHEET').toString(),
      manifestSha256: (json['manifestSha256'] ?? '').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      ballEventsCount: (json['ballEventsCount'] as num?)?.toInt() ?? 0,
      superOverInningsCount: (json['superOverInningsCount'] as num?)?.toInt() ?? 0,
      coverage: (json['coverage'] as Map<String, dynamic>?) ?? const {},
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
    );
  }
}

class IngestionJobModel {
  final String id;
  final String? datasetVersionId;
  final String status;
  final String sourceName;
  final int filesProcessed;
  final int matchesIngested;
  final int matchesSkipped;
  final String? errorMessage;
  final DateTime? startedAt;
  final DateTime? completedAt;

  const IngestionJobModel({
    required this.id,
    this.datasetVersionId,
    required this.status,
    required this.sourceName,
    required this.filesProcessed,
    required this.matchesIngested,
    required this.matchesSkipped,
    this.errorMessage,
    this.startedAt,
    this.completedAt,
  });

  factory IngestionJobModel.fromJson(Map<String, dynamic> json) {
    return IngestionJobModel(
      id: (json['id'] ?? '').toString(),
      datasetVersionId: json['datasetVersionId']?.toString(),
      status: (json['status'] ?? 'UNKNOWN').toString(),
      sourceName: (json['sourceName'] ?? 'CRICSHEET').toString(),
      filesProcessed: (json['filesProcessed'] as num?)?.toInt() ?? 0,
      matchesIngested: (json['matchesIngested'] as num?)?.toInt() ?? 0,
      matchesSkipped: (json['matchesSkipped'] as num?)?.toInt() ?? 0,
      errorMessage: json['errorMessage'] as String?,
      startedAt: json['startedAt'] != null
          ? DateTime.tryParse(json['startedAt'].toString())
          : null,
      completedAt: json['completedAt'] != null
          ? DateTime.tryParse(json['completedAt'].toString())
          : null,
    );
  }
}

class ImportedMatchSummaryModel {
  final String matchId;
  final String teams;
  final String format;
  final int deliveriesCount;
  final String? resultSummary;
  final int superOverInningsCount;

  const ImportedMatchSummaryModel({
    required this.matchId,
    required this.teams,
    required this.format,
    required this.deliveriesCount,
    this.resultSummary,
    required this.superOverInningsCount,
  });

  factory ImportedMatchSummaryModel.fromJson(Map<String, dynamic> json) {
    return ImportedMatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      teams: (json['teams'] ?? '').toString(),
      format: (json['format'] ?? 'T20').toString(),
      deliveriesCount: (json['deliveriesCount'] as num?)?.toInt() ?? 0,
      resultSummary: json['resultSummary'] as String?,
      superOverInningsCount: (json['superOverInningsCount'] as num?)?.toInt() ?? 0,
    );
  }
}

class BatchImportResponseModel {
  final String? jobId;
  final String jobStatus;
  final int importedCount;
  final int skippedDuplicateCount;
  final int failedCount;
  final List<ImportedMatchSummaryModel> importedMatches;
  final List<String> errors;

  const BatchImportResponseModel({
    this.jobId,
    required this.jobStatus,
    required this.importedCount,
    required this.skippedDuplicateCount,
    required this.failedCount,
    required this.importedMatches,
    required this.errors,
  });

  factory BatchImportResponseModel.fromJson(Map<String, dynamic> json) {
    return BatchImportResponseModel(
      jobId: json['jobId']?.toString(),
      jobStatus: (json['jobStatus'] ?? 'COMPLETED').toString(),
      importedCount: (json['importedCount'] as num?)?.toInt() ?? 0,
      skippedDuplicateCount: (json['skippedDuplicateCount'] as num?)?.toInt() ?? 0,
      failedCount: (json['failedCount'] as num?)?.toInt() ?? 0,
      importedMatches: (json['importedMatches'] as List<dynamic>? ?? const [])
          .map((e) => ImportedMatchSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      errors: (json['errors'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
    );
  }
}

class PlayerFormatStatsModel {
  final String format;
  final int matches;
  final int inningsBatted;
  final int runs;
  final int ballsFaced;
  final int notOuts;
  final double? average;
  final double strikeRate;
  final int fours;
  final int sixes;
  final int highestScore;
  final int fifties;
  final int hundreds;
  final int bowlingInnings;
  final int bowlingBalls;
  final int runsConceded;
  final int wickets;
  final double bowlingEconomy;
  final double? bowlingAverage;
  final double? bowlingStrikeRate;
  final String? bestBowling;
  final int fourWicketHauls;
  final int fiveWicketHauls;

  const PlayerFormatStatsModel({
    required this.format,
    required this.matches,
    required this.inningsBatted,
    required this.runs,
    required this.ballsFaced,
    required this.notOuts,
    this.average,
    required this.strikeRate,
    required this.fours,
    required this.sixes,
    required this.highestScore,
    required this.fifties,
    required this.hundreds,
    required this.bowlingInnings,
    required this.bowlingBalls,
    required this.runsConceded,
    required this.wickets,
    required this.bowlingEconomy,
    this.bowlingAverage,
    this.bowlingStrikeRate,
    this.bestBowling,
    required this.fourWicketHauls,
    required this.fiveWicketHauls,
  });

  factory PlayerFormatStatsModel.fromJson(Map<String, dynamic> json) {
    return PlayerFormatStatsModel(
      format: (json['format'] ?? '').toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      inningsBatted: (json['inningsBatted'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      notOuts: (json['notOuts'] as num?)?.toInt() ?? 0,
      average: (json['average'] as num?)?.toDouble(),
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      highestScore: (json['highestScore'] as num?)?.toInt() ?? 0,
      fifties: (json['fifties'] as num?)?.toInt() ?? 0,
      hundreds: (json['hundreds'] as num?)?.toInt() ?? 0,
      bowlingInnings: (json['bowlingInnings'] as num?)?.toInt() ?? 0,
      bowlingBalls: (json['bowlingBalls'] as num?)?.toInt() ?? 0,
      runsConceded: (json['runsConceded'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      bowlingEconomy: (json['bowlingEconomy'] as num?)?.toDouble() ?? 0.0,
      bowlingAverage: (json['bowlingAverage'] as num?)?.toDouble(),
      bowlingStrikeRate: (json['bowlingStrikeRate'] as num?)?.toDouble(),
      bestBowling: json['bestBowling']?.toString(),
      fourWicketHauls: (json['fourWicketHauls'] as num?)?.toInt() ?? 0,
      fiveWicketHauls: (json['fiveWicketHauls'] as num?)?.toInt() ?? 0,
    );
  }
}

class PlayerSeasonStatsModel {
  final String season;
  final int matches;
  final int inningsBatted;
  final int runs;
  final int ballsFaced;
  final int notOuts;
  final double? average;
  final double strikeRate;
  final int highestScore;
  final int wickets;
  final int bowlingBalls;
  final int runsConceded;
  final double bowlingEconomy;
  final String? bestBowling;

  const PlayerSeasonStatsModel({
    required this.season,
    required this.matches,
    required this.inningsBatted,
    required this.runs,
    required this.ballsFaced,
    required this.notOuts,
    this.average,
    required this.strikeRate,
    required this.highestScore,
    required this.wickets,
    required this.bowlingBalls,
    required this.runsConceded,
    required this.bowlingEconomy,
    this.bestBowling,
  });

  factory PlayerSeasonStatsModel.fromJson(Map<String, dynamic> json) {
    return PlayerSeasonStatsModel(
      season: (json['season'] ?? '').toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      inningsBatted: (json['inningsBatted'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      notOuts: (json['notOuts'] as num?)?.toInt() ?? 0,
      average: (json['average'] as num?)?.toDouble(),
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      highestScore: (json['highestScore'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      bowlingBalls: (json['bowlingBalls'] as num?)?.toInt() ?? 0,
      runsConceded: (json['runsConceded'] as num?)?.toInt() ?? 0,
      bowlingEconomy: (json['bowlingEconomy'] as num?)?.toDouble() ?? 0.0,
      bestBowling: json['bestBowling']?.toString(),
    );
  }
}

class PlayerProfileData {
  final String name;
  final String roleSummary;
  final bool hasArchiveData;
  final int matches;
  final int runs;
  final int ballsFaced;
  final double? average;
  final double strikeRate;
  final int fours;
  final int sixes;
  final int highestScore;
  final int wickets;
  final double bowlingEconomy;
  final List<Map<String, dynamic>> recentScores;
  final String dataSource;
  final String? resolvedPlayerId;
  final String? canonicalName;
  final String? cricsheetPersonId;
  final String status;
  final String? statusMessage;
  final List<PlayerCandidateModel> ambiguousCandidates;
  final int inningsBatted;
  final int notOuts;
  final int fifties;
  final int hundreds;
  final int bowlingInnings;
  final int bowlingBalls;
  final int runsConceded;
  final double? bowlingAverage;
  final double? bowlingStrikeRate;
  final String? bestBowling;
  final int matchCount;
  final List<PlayerFormatStatsModel> byFormat;
  final List<PlayerSeasonStatsModel> bySeason;
  final String attribution;

  const PlayerProfileData({
    required this.name,
    required this.roleSummary,
    required this.hasArchiveData,
    required this.matches,
    required this.runs,
    required this.ballsFaced,
    required this.average,
    required this.strikeRate,
    required this.fours,
    required this.sixes,
    required this.highestScore,
    required this.wickets,
    required this.bowlingEconomy,
    required this.recentScores,
    required this.dataSource,
    this.resolvedPlayerId,
    this.canonicalName,
    this.cricsheetPersonId,
    this.status = 'INSUFFICIENT_DATA',
    this.statusMessage,
    this.ambiguousCandidates = const [],
    this.inningsBatted = 0,
    this.notOuts = 0,
    this.fifties = 0,
    this.hundreds = 0,
    this.bowlingInnings = 0,
    this.bowlingBalls = 0,
    this.runsConceded = 0,
    this.bowlingAverage,
    this.bowlingStrikeRate,
    this.bestBowling,
    this.matchCount = 0,
    this.byFormat = const [],
    this.bySeason = const [],
    this.attribution = '',
  });

  bool get isAmbiguous => status == 'AMBIGUOUS' || ambiguousCandidates.isNotEmpty;

  factory PlayerProfileData.fromJson(Map<String, dynamic> json) {
    final hasArchive = json['hasArchiveData'] as bool? ?? false;
    final rawStatus = json['status']?.toString();
    return PlayerProfileData(
      name: (json['name'] ?? '').toString(),
      roleSummary: (json['roleSummary'] ?? '').toString(),
      hasArchiveData: hasArchive,
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      average: (json['average'] as num?)?.toDouble(),
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      highestScore: (json['highestScore'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      bowlingEconomy: (json['bowlingEconomy'] as num?)?.toDouble() ?? 0.0,
      recentScores: (json['recentScores'] as List<dynamic>? ?? const [])
          .map((e) => Map<String, dynamic>.from(e as Map))
          .toList(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      resolvedPlayerId: json['resolvedPlayerId']?.toString(),
      canonicalName: json['canonicalName']?.toString(),
      cricsheetPersonId: json['cricsheetPersonId']?.toString(),
      status: rawStatus ?? (hasArchive ? 'READY' : 'INSUFFICIENT_DATA'),
      statusMessage: json['statusMessage']?.toString(),
      ambiguousCandidates: (json['ambiguousCandidates'] as List<dynamic>? ?? const [])
          .map((e) => PlayerCandidateModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      inningsBatted: (json['inningsBatted'] as num?)?.toInt() ?? 0,
      notOuts: (json['notOuts'] as num?)?.toInt() ?? 0,
      fifties: (json['fifties'] as num?)?.toInt() ?? 0,
      hundreds: (json['hundreds'] as num?)?.toInt() ?? 0,
      bowlingInnings: (json['bowlingInnings'] as num?)?.toInt() ?? 0,
      bowlingBalls: (json['bowlingBalls'] as num?)?.toInt() ?? 0,
      runsConceded: (json['runsConceded'] as num?)?.toInt() ?? 0,
      bowlingAverage: (json['bowlingAverage'] as num?)?.toDouble(),
      bowlingStrikeRate: (json['bowlingStrikeRate'] as num?)?.toDouble(),
      bestBowling: json['bestBowling']?.toString(),
      matchCount: (json['matchCount'] as num?)?.toInt() ?? (json['matches'] as num?)?.toInt() ?? 0,
      byFormat: (json['byFormat'] as List<dynamic>? ?? const [])
          .map((e) => PlayerFormatStatsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      bySeason: (json['bySeason'] as List<dynamic>? ?? const [])
          .map((e) => PlayerSeasonStatsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class TeamFormatStatsModel {
  final String format;
  final int matches;
  final int wins;
  final int losses;
  final int ties;
  final int draws;
  final int noResult;
  final double? winPercentage;
  final double? avgRunsFor;
  final double? avgRunsAgainst;

  const TeamFormatStatsModel({
    required this.format,
    required this.matches,
    required this.wins,
    required this.losses,
    required this.ties,
    required this.draws,
    required this.noResult,
    this.winPercentage,
    this.avgRunsFor,
    this.avgRunsAgainst,
  });

  factory TeamFormatStatsModel.fromJson(Map<String, dynamic> json) {
    return TeamFormatStatsModel(
      format: (json['format'] ?? '').toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      wins: (json['wins'] as num?)?.toInt() ?? 0,
      losses: (json['losses'] as num?)?.toInt() ?? 0,
      ties: (json['ties'] as num?)?.toInt() ?? 0,
      draws: (json['draws'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
      winPercentage: (json['winPercentage'] as num?)?.toDouble(),
      avgRunsFor: (json['avgRunsFor'] as num?)?.toDouble(),
      avgRunsAgainst: (json['avgRunsAgainst'] as num?)?.toDouble(),
    );
  }
}

class TeamSeasonStatsModel {
  final String season;
  final int matches;
  final int wins;
  final int losses;
  final int ties;
  final int draws;
  final int noResult;
  final double? winPercentage;

  const TeamSeasonStatsModel({
    required this.season,
    required this.matches,
    required this.wins,
    required this.losses,
    required this.ties,
    required this.draws,
    required this.noResult,
    this.winPercentage,
  });

  factory TeamSeasonStatsModel.fromJson(Map<String, dynamic> json) {
    return TeamSeasonStatsModel(
      season: (json['season'] ?? '').toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      wins: (json['wins'] as num?)?.toInt() ?? 0,
      losses: (json['losses'] as num?)?.toInt() ?? 0,
      ties: (json['ties'] as num?)?.toInt() ?? 0,
      draws: (json['draws'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
      winPercentage: (json['winPercentage'] as num?)?.toDouble(),
    );
  }
}

class TeamPlayerLeaderModel {
  final String playerName;
  final int matches;
  final int primaryValue;
  final double secondaryMetric;

  const TeamPlayerLeaderModel({
    required this.playerName,
    required this.matches,
    required this.primaryValue,
    required this.secondaryMetric,
  });

  factory TeamPlayerLeaderModel.fromJson(Map<String, dynamic> json) {
    return TeamPlayerLeaderModel(
      playerName: (json['playerName'] ?? '').toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      primaryValue: (json['primaryValue'] as num?)?.toInt() ?? 0,
      secondaryMetric: (json['secondaryMetric'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class TeamProfileData {
  final String name;
  final String shortName;
  final int wins;
  final int losses;
  final int noResult;
  final List<String> recentForm;
  final List<SearchHitModel> fixtures;
  final bool hasArchiveData;
  final int ties;
  final int draws;
  final int matchesPlayed;
  final double? winPercentage;
  final int battingFirstMatches;
  final int battingFirstWins;
  final int chasingMatches;
  final int chasingWins;
  final int tossWins;
  final String? formatFilter;
  final String? seasonFilter;
  final String dataSource;
  final String status;
  final String? statusMessage;
  final String attribution;
  final List<TeamFormatStatsModel> byFormat;
  final List<TeamSeasonStatsModel> bySeason;
  final List<TeamPlayerLeaderModel> topBatters;
  final List<TeamPlayerLeaderModel> topBowlers;
  final List<String> ambiguousTeamCandidates;

  const TeamProfileData({
    required this.name,
    required this.shortName,
    required this.wins,
    required this.losses,
    required this.noResult,
    required this.recentForm,
    required this.fixtures,
    required this.hasArchiveData,
    this.ties = 0,
    this.draws = 0,
    this.matchesPlayed = 0,
    this.winPercentage,
    this.battingFirstMatches = 0,
    this.battingFirstWins = 0,
    this.chasingMatches = 0,
    this.chasingWins = 0,
    this.tossWins = 0,
    this.formatFilter,
    this.seasonFilter,
    this.dataSource = 'NO_ARCHIVE_DATA',
    this.status = 'INSUFFICIENT_DATA',
    this.statusMessage,
    this.attribution = '',
    this.byFormat = const [],
    this.bySeason = const [],
    this.topBatters = const [],
    this.topBowlers = const [],
    this.ambiguousTeamCandidates = const [],
  });

  bool get isAmbiguous =>
      status == 'AMBIGUOUS' || ambiguousTeamCandidates.isNotEmpty;

  factory TeamProfileData.fromJson(Map<String, dynamic> json) {
    final hasArchive = json['hasArchiveData'] as bool? ?? false;
    final rawStatus = json['status']?.toString();
    final wins = (json['wins'] as num?)?.toInt() ?? 0;
    final losses = (json['losses'] as num?)?.toInt() ?? 0;
    final noResult = (json['noResult'] as num?)?.toInt() ?? 0;
    final ties = (json['ties'] as num?)?.toInt() ?? 0;
    final draws = (json['draws'] as num?)?.toInt() ?? 0;
    return TeamProfileData(
      name: (json['name'] ?? '').toString(),
      shortName: (json['shortName'] ?? 'TM').toString(),
      wins: wins,
      losses: losses,
      noResult: noResult,
      recentForm: (json['recentForm'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
      fixtures: (json['fixtures'] as List<dynamic>? ?? const [])
          .map((e) => SearchHitModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      hasArchiveData: hasArchive,
      ties: ties,
      draws: draws,
      matchesPlayed: (json['matchesPlayed'] as num?)?.toInt() ??
          (wins + losses + ties + draws + noResult),
      winPercentage: (json['winPercentage'] as num?)?.toDouble(),
      battingFirstMatches: (json['battingFirstMatches'] as num?)?.toInt() ?? 0,
      battingFirstWins: (json['battingFirstWins'] as num?)?.toInt() ?? 0,
      chasingMatches: (json['chasingMatches'] as num?)?.toInt() ?? 0,
      chasingWins: (json['chasingWins'] as num?)?.toInt() ?? 0,
      tossWins: (json['tossWins'] as num?)?.toInt() ?? 0,
      formatFilter: json['formatFilter']?.toString(),
      seasonFilter: json['seasonFilter']?.toString(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      status: rawStatus ?? (hasArchive ? 'READY' : 'INSUFFICIENT_DATA'),
      statusMessage: json['statusMessage']?.toString(),
      attribution: (json['attribution'] ?? '').toString(),
      byFormat: (json['byFormat'] as List<dynamic>? ?? const [])
          .map((e) => TeamFormatStatsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      bySeason: (json['bySeason'] as List<dynamic>? ?? const [])
          .map((e) => TeamSeasonStatsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topBatters: (json['topBatters'] as List<dynamic>? ?? const [])
          .map((e) => TeamPlayerLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topBowlers: (json['topBowlers'] as List<dynamic>? ?? const [])
          .map((e) => TeamPlayerLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      ambiguousTeamCandidates:
          (json['ambiguousTeamCandidates'] as List<dynamic>? ?? const [])
              .map((e) => e.toString())
              .toList(),
    );
  }
}

class PlayerComparisonModel {
  final PlayerProfileData playerA;
  final PlayerProfileData playerB;
  final String mode;
  final String? formatFilter;
  final String? seasonFilter;
  final String status;
  final String statusMessage;
  final CompactMatchupSummaryModel? headToHeadMatchup;
  final String dataSource;
  final String attribution;

  const PlayerComparisonModel({
    required this.playerA,
    required this.playerB,
    required this.mode,
    this.formatFilter,
    this.seasonFilter,
    required this.status,
    required this.statusMessage,
    this.headToHeadMatchup,
    required this.dataSource,
    required this.attribution,
  });

  factory PlayerComparisonModel.fromJson(Map<String, dynamic> json) {
    final h2h = json['headToHeadMatchup'] as Map<String, dynamic>?;
    return PlayerComparisonModel(
      playerA: PlayerProfileData.fromJson((json['playerA'] as Map<String, dynamic>?) ?? const {}),
      playerB: PlayerProfileData.fromJson((json['playerB'] as Map<String, dynamic>?) ?? const {}),
      mode: (json['mode'] ?? 'ALL').toString(),
      formatFilter: json['formatFilter']?.toString(),
      seasonFilter: json['seasonFilter']?.toString(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      headToHeadMatchup: h2h != null ? CompactMatchupSummaryModel.fromJson(h2h) : null,
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class TeamH2hFormatRowModel {
  final String format;
  final int totalMatches;
  final int teamAWins;
  final int teamBWins;
  final int ties;
  final int draws;
  final int noResult;

  const TeamH2hFormatRowModel({
    required this.format,
    required this.totalMatches,
    required this.teamAWins,
    required this.teamBWins,
    required this.ties,
    required this.draws,
    required this.noResult,
  });

  factory TeamH2hFormatRowModel.fromJson(Map<String, dynamic> json) {
    return TeamH2hFormatRowModel(
      format: (json['format'] ?? '').toString(),
      totalMatches: (json['totalMatches'] as num?)?.toInt() ?? 0,
      teamAWins: (json['teamAWins'] as num?)?.toInt() ?? 0,
      teamBWins: (json['teamBWins'] as num?)?.toInt() ?? 0,
      ties: (json['ties'] as num?)?.toInt() ?? 0,
      draws: (json['draws'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
    );
  }
}

class TeamHeadToHeadModel {
  final int totalMatches;
  final int teamAWins;
  final int teamBWins;
  final int ties;
  final int draws;
  final int noResult;
  final String summary;
  final List<TeamH2hFormatRowModel> byFormat;

  const TeamHeadToHeadModel({
    required this.totalMatches,
    required this.teamAWins,
    required this.teamBWins,
    required this.ties,
    required this.draws,
    required this.noResult,
    required this.summary,
    required this.byFormat,
  });

  factory TeamHeadToHeadModel.fromJson(Map<String, dynamic> json) {
    return TeamHeadToHeadModel(
      totalMatches: (json['totalMatches'] as num?)?.toInt() ?? 0,
      teamAWins: (json['teamAWins'] as num?)?.toInt() ?? 0,
      teamBWins: (json['teamBWins'] as num?)?.toInt() ?? 0,
      ties: (json['ties'] as num?)?.toInt() ?? 0,
      draws: (json['draws'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
      summary: (json['summary'] ?? '').toString(),
      byFormat: (json['byFormat'] as List<dynamic>? ?? const [])
          .map((e) => TeamH2hFormatRowModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class TeamMeetingSummaryModel {
  final String matchId;
  final String? matchDate;
  final String format;
  final String? competition;
  final String? season;
  final String? venue;
  final String teamA;
  final String teamB;
  final String outcomeType;
  final String? winnerTeam;
  final String? resultSummary;

  const TeamMeetingSummaryModel({
    required this.matchId,
    this.matchDate,
    required this.format,
    this.competition,
    this.season,
    this.venue,
    required this.teamA,
    required this.teamB,
    required this.outcomeType,
    this.winnerTeam,
    this.resultSummary,
  });

  factory TeamMeetingSummaryModel.fromJson(Map<String, dynamic> json) {
    return TeamMeetingSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      matchDate: json['matchDate']?.toString(),
      format: (json['format'] ?? '').toString(),
      competition: json['competition']?.toString(),
      season: json['season']?.toString(),
      venue: json['venue']?.toString(),
      teamA: (json['teamA'] ?? '').toString(),
      teamB: (json['teamB'] ?? '').toString(),
      outcomeType: (json['outcomeType'] ?? '').toString(),
      winnerTeam: json['winnerTeam']?.toString(),
      resultSummary: json['resultSummary']?.toString(),
    );
  }
}

class TeamComparisonModel {
  final TeamProfileData teamA;
  final TeamProfileData teamB;
  final TeamHeadToHeadModel headToHead;
  final String? formatFilter;
  final String? seasonFilter;
  final List<TeamMeetingSummaryModel> recentMeetings;
  final String status;
  final String statusMessage;
  final String dataSource;
  final String attribution;

  const TeamComparisonModel({
    required this.teamA,
    required this.teamB,
    required this.headToHead,
    this.formatFilter,
    this.seasonFilter,
    required this.recentMeetings,
    required this.status,
    required this.statusMessage,
    required this.dataSource,
    required this.attribution,
  });

  factory TeamComparisonModel.fromJson(Map<String, dynamic> json) {
    return TeamComparisonModel(
      teamA: TeamProfileData.fromJson((json['teamA'] as Map<String, dynamic>?) ?? const {}),
      teamB: TeamProfileData.fromJson((json['teamB'] as Map<String, dynamic>?) ?? const {}),
      headToHead: TeamHeadToHeadModel.fromJson((json['headToHead'] as Map<String, dynamic>?) ?? const {}),
      formatFilter: json['formatFilter']?.toString(),
      seasonFilter: json['seasonFilter']?.toString(),
      recentMeetings: (json['recentMeetings'] as List<dynamic>? ?? const [])
          .map((e) => TeamMeetingSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class SeriesSummaryModel {
  final String seriesId;
  final String? competitionId;
  final String name;
  final String? season;
  final String format;
  final int matchesCount;
  final int completedMatchesCount;
  final int teamsCount;
  final String? earliestDate;
  final String? latestDate;
  final bool hasStandings;
  final String dataSource;

  const SeriesSummaryModel({
    required this.seriesId,
    this.competitionId,
    required this.name,
    this.season,
    required this.format,
    required this.matchesCount,
    required this.completedMatchesCount,
    required this.teamsCount,
    this.earliestDate,
    this.latestDate,
    required this.hasStandings,
    required this.dataSource,
  });

  String get displayTitle =>
      (season != null && season!.isNotEmpty) ? '$name ($season)' : name;

  factory SeriesSummaryModel.fromJson(Map<String, dynamic> json) {
    return SeriesSummaryModel(
      seriesId: (json['seriesId'] ?? '').toString(),
      competitionId: json['competitionId']?.toString(),
      name: (json['name'] ?? '').toString(),
      season: json['season']?.toString(),
      format: (json['format'] ?? '').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      completedMatchesCount: (json['completedMatchesCount'] as num?)?.toInt() ?? 0,
      teamsCount: (json['teamsCount'] as num?)?.toInt() ?? 0,
      earliestDate: json['earliestDate']?.toString(),
      latestDate: json['latestDate']?.toString(),
      hasStandings: json['hasStandings'] as bool? ?? false,
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
    );
  }
}

class TeamStandingRowModel {
  final int position;
  final String teamName;
  final String shortName;
  final int played;
  final int won;
  final int lost;
  final int tied;
  final int drawn;
  final int noResult;
  final int? points;
  final double? netRunRate;
  final String netRunRateFormatted;
  final int runsFor;
  final String oversFor;
  final int runsAgainst;
  final String oversAgainst;
  final List<String> recentForm;

  const TeamStandingRowModel({
    required this.position,
    required this.teamName,
    required this.shortName,
    required this.played,
    required this.won,
    required this.lost,
    required this.tied,
    required this.drawn,
    required this.noResult,
    this.points,
    this.netRunRate,
    required this.netRunRateFormatted,
    required this.runsFor,
    required this.oversFor,
    required this.runsAgainst,
    required this.oversAgainst,
    required this.recentForm,
  });

  factory TeamStandingRowModel.fromJson(Map<String, dynamic> json) {
    return TeamStandingRowModel(
      position: (json['position'] as num?)?.toInt() ?? 0,
      teamName: (json['teamName'] ?? '').toString(),
      shortName: (json['shortName'] ?? 'TM').toString(),
      played: (json['played'] as num?)?.toInt() ?? 0,
      won: (json['won'] as num?)?.toInt() ?? 0,
      lost: (json['lost'] as num?)?.toInt() ?? 0,
      tied: (json['tied'] as num?)?.toInt() ?? 0,
      drawn: (json['drawn'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
      points: (json['points'] as num?)?.toInt(),
      netRunRate: (json['netRunRate'] as num?)?.toDouble(),
      netRunRateFormatted: (json['netRunRateFormatted'] ?? 'N/A').toString(),
      runsFor: (json['runsFor'] as num?)?.toInt() ?? 0,
      oversFor: (json['oversFor'] ?? '0.0').toString(),
      runsAgainst: (json['runsAgainst'] as num?)?.toInt() ?? 0,
      oversAgainst: (json['oversAgainst'] ?? '0.0').toString(),
      recentForm: (json['recentForm'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
    );
  }
}

class SeriesLeaderModel {
  final String playerName;
  final String? teamName;
  final int matches;
  final int primaryValue;
  final double secondaryMetric;
  final String metricLabel;

  const SeriesLeaderModel({
    required this.playerName,
    this.teamName,
    required this.matches,
    required this.primaryValue,
    required this.secondaryMetric,
    required this.metricLabel,
  });

  factory SeriesLeaderModel.fromJson(Map<String, dynamic> json) {
    return SeriesLeaderModel(
      playerName: (json['playerName'] ?? '').toString(),
      teamName: json['teamName']?.toString(),
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      primaryValue: (json['primaryValue'] as num?)?.toInt() ?? 0,
      secondaryMetric: (json['secondaryMetric'] as num?)?.toDouble() ?? 0.0,
      metricLabel: (json['metricLabel'] ?? '').toString(),
    );
  }
}

class SeriesMatchSummaryModel {
  final String matchId;
  final String? matchNumber;
  final String? matchDate;
  final String format;
  final String? venue;
  final String teamA;
  final String teamB;
  final String outcomeType;
  final String? winnerTeam;
  final String? resultSummary;
  final List<String> inningsSummaries;

  const SeriesMatchSummaryModel({
    required this.matchId,
    this.matchNumber,
    this.matchDate,
    required this.format,
    this.venue,
    required this.teamA,
    required this.teamB,
    required this.outcomeType,
    this.winnerTeam,
    this.resultSummary,
    required this.inningsSummaries,
  });

  factory SeriesMatchSummaryModel.fromJson(Map<String, dynamic> json) {
    return SeriesMatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      matchNumber: json['matchNumber']?.toString(),
      matchDate: json['matchDate']?.toString(),
      format: (json['format'] ?? '').toString(),
      venue: json['venue']?.toString(),
      teamA: (json['teamA'] ?? '').toString(),
      teamB: (json['teamB'] ?? '').toString(),
      outcomeType: (json['outcomeType'] ?? '').toString(),
      winnerTeam: json['winnerTeam']?.toString(),
      resultSummary: json['resultSummary']?.toString(),
      inningsSummaries: (json['inningsSummaries'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
    );
  }
}

class SeriesStandingsModel {
  final SeriesSummaryModel series;
  final List<TeamStandingRowModel> standings;
  final List<SeriesMatchSummaryModel> fixtures;
  final List<SeriesLeaderModel> topRunScorers;
  final List<SeriesLeaderModel> topWicketTakers;
  final String status;
  final String statusMessage;
  final String pointsRuleBasis;
  final String pointsSystemNote;
  final bool pointsAvailable;
  final bool nrrAvailable;
  final String? seriesHeadline;
  final String attribution;

  const SeriesStandingsModel({
    required this.series,
    required this.standings,
    required this.fixtures,
    required this.topRunScorers,
    required this.topWicketTakers,
    required this.status,
    required this.statusMessage,
    required this.pointsRuleBasis,
    required this.pointsSystemNote,
    required this.pointsAvailable,
    required this.nrrAvailable,
    this.seriesHeadline,
    required this.attribution,
  });

  factory SeriesStandingsModel.fromJson(Map<String, dynamic> json) {
    return SeriesStandingsModel(
      series: SeriesSummaryModel.fromJson(
        (json['series'] as Map<String, dynamic>?) ?? const {},
      ),
      standings: (json['standings'] as List<dynamic>? ?? const [])
          .map((e) => TeamStandingRowModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      fixtures: (json['fixtures'] as List<dynamic>? ?? const [])
          .map((e) => SeriesMatchSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topRunScorers: (json['topRunScorers'] as List<dynamic>? ?? const [])
          .map((e) => SeriesLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topWicketTakers: (json['topWicketTakers'] as List<dynamic>? ?? const [])
          .map((e) => SeriesLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      pointsRuleBasis: (json['pointsRuleBasis'] ?? 'NO_RULES').toString(),
      pointsSystemNote: (json['pointsSystemNote'] ?? '').toString(),
      pointsAvailable: json['pointsAvailable'] as bool? ?? false,
      nrrAvailable: json['nrrAvailable'] as bool? ?? false,
      seriesHeadline: json['seriesHeadline']?.toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class PhaseBreakdownModel {
  final String phaseCode;
  final String phaseLabel;
  final String overRangeLabel;
  final int runs;
  final int wickets;
  final int legalBalls;
  final int ballsFaced;
  final String oversFormatted;
  final double runRate;
  final int boundaryCount;
  final double boundaryPercentage;
  final int dotBalls;
  final double dotBallPercentage;
  final int extras;
  final int wides;
  final int noBalls;

  const PhaseBreakdownModel({
    required this.phaseCode,
    required this.phaseLabel,
    required this.overRangeLabel,
    required this.runs,
    required this.wickets,
    required this.legalBalls,
    required this.ballsFaced,
    required this.oversFormatted,
    required this.runRate,
    required this.boundaryCount,
    required this.boundaryPercentage,
    required this.dotBalls,
    required this.dotBallPercentage,
    required this.extras,
    required this.wides,
    required this.noBalls,
  });

  factory PhaseBreakdownModel.fromJson(Map<String, dynamic> json) {
    return PhaseBreakdownModel(
      phaseCode: (json['phaseCode'] ?? '').toString(),
      phaseLabel: (json['phaseLabel'] ?? '').toString(),
      overRangeLabel: (json['overRangeLabel'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      oversFormatted: (json['oversFormatted'] ?? '0.0').toString(),
      runRate: (json['runRate'] as num?)?.toDouble() ?? 0.0,
      boundaryCount: (json['boundaryCount'] as num?)?.toInt() ?? 0,
      boundaryPercentage: (json['boundaryPercentage'] as num?)?.toDouble() ?? 0.0,
      dotBalls: (json['dotBalls'] as num?)?.toInt() ?? 0,
      dotBallPercentage: (json['dotBallPercentage'] as num?)?.toDouble() ?? 0.0,
      extras: (json['extras'] as num?)?.toInt() ?? 0,
      wides: (json['wides'] as num?)?.toInt() ?? 0,
      noBalls: (json['noBalls'] as num?)?.toInt() ?? 0,
    );
  }
}

class BattingBowlingComparisonModel {
  final int battingRuns;
  final int bowlingRunsConceded;
  final double battingStrikeRate;
  final double bowlingEconomy;
  final int wicketsTaken;

  const BattingBowlingComparisonModel({
    required this.battingRuns,
    required this.bowlingRunsConceded,
    required this.battingStrikeRate,
    required this.bowlingEconomy,
    required this.wicketsTaken,
  });

  factory BattingBowlingComparisonModel.fromJson(Map<String, dynamic> json) {
    return BattingBowlingComparisonModel(
      battingRuns: (json['battingRuns'] as num?)?.toInt() ?? 0,
      bowlingRunsConceded: (json['bowlingRunsConceded'] as num?)?.toInt() ?? 0,
      battingStrikeRate: (json['battingStrikeRate'] as num?)?.toDouble() ?? 0.0,
      bowlingEconomy: (json['bowlingEconomy'] as num?)?.toDouble() ?? 0.0,
      wicketsTaken: (json['wicketsTaken'] as num?)?.toInt() ?? 0,
    );
  }
}

class PhaseAnalyticsReportModel {
  final String status;
  final String statusMessage;
  final String scopeLabel;
  final int matchesEvaluated;
  final List<PhaseBreakdownModel> phases;
  final BattingBowlingComparisonModel? battingVsBowling;
  final bool sessionAnalyticsAvailable;
  final String sessionAnalyticsNote;
  final String testPhaseBasis;
  final bool superOversExcluded;
  final String dataSource;
  final String attribution;

  const PhaseAnalyticsReportModel({
    required this.status,
    required this.statusMessage,
    required this.scopeLabel,
    required this.matchesEvaluated,
    required this.phases,
    this.battingVsBowling,
    required this.sessionAnalyticsAvailable,
    required this.sessionAnalyticsNote,
    required this.testPhaseBasis,
    required this.superOversExcluded,
    required this.dataSource,
    required this.attribution,
  });

  factory PhaseAnalyticsReportModel.fromJson(Map<String, dynamic> json) {
    final compMap = json['battingVsBowling'] as Map<String, dynamic>?;
    return PhaseAnalyticsReportModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      scopeLabel: (json['scopeLabel'] ?? '').toString(),
      matchesEvaluated: (json['matchesEvaluated'] as num?)?.toInt() ?? 0,
      phases: (json['phases'] as List<dynamic>? ?? const [])
          .map((e) => PhaseBreakdownModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      battingVsBowling: compMap != null
          ? BattingBowlingComparisonModel.fromJson(compMap)
          : null,
      sessionAnalyticsAvailable: json['sessionAnalyticsAvailable'] as bool? ?? false,
      sessionAnalyticsNote: (json['sessionAnalyticsNote'] ?? '').toString(),
      testPhaseBasis: (json['testPhaseBasis'] ?? 'FORMAT_OVER_PHASES').toString(),
      superOversExcluded: json['superOversExcluded'] as bool? ?? true,
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class PartnershipDetailModel {
  final int wicketNumber;
  final String? batterA;
  final String? batterB;
  final int runs;
  final int legalBalls;
  final int ballsFaced;
  final double runRate;
  final int extras;
  final bool unbroken;
  final String endReason;

  const PartnershipDetailModel({
    required this.wicketNumber,
    this.batterA,
    this.batterB,
    required this.runs,
    required this.legalBalls,
    required this.ballsFaced,
    required this.runRate,
    required this.extras,
    required this.unbroken,
    required this.endReason,
  });

  String get displayPair =>
      '${batterA ?? 'Unknown batter'} & ${batterB ?? 'Unknown batter'}';

  factory PartnershipDetailModel.fromJson(Map<String, dynamic> json) {
    return PartnershipDetailModel(
      wicketNumber: (json['wicketNumber'] as num?)?.toInt() ?? 1,
      batterA: json['batterA']?.toString(),
      batterB: json['batterB']?.toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      runRate: (json['runRate'] as num?)?.toDouble() ?? 0.0,
      extras: (json['extras'] as num?)?.toInt() ?? 0,
      unbroken: json['unbroken'] as bool? ?? false,
      endReason: (json['endReason'] ?? 'WICKET').toString(),
    );
  }
}

class InningsPartnershipsModel {
  final int inningsNumber;
  final String battingTeam;
  final List<PartnershipDetailModel> partnerships;

  const InningsPartnershipsModel({
    required this.inningsNumber,
    required this.battingTeam,
    required this.partnerships,
  });

  factory InningsPartnershipsModel.fromJson(Map<String, dynamic> json) {
    return InningsPartnershipsModel(
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: (json['battingTeam'] ?? '').toString(),
      partnerships: (json['partnerships'] as List<dynamic>? ?? const [])
          .map((e) => PartnershipDetailModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class MatchPartnershipsReportModel {
  final String matchId;
  final String status;
  final String statusMessage;
  final List<InningsPartnershipsModel> innings;
  final String dataSource;
  final String attribution;

  const MatchPartnershipsReportModel({
    required this.matchId,
    required this.status,
    required this.statusMessage,
    required this.innings,
    required this.dataSource,
    required this.attribution,
  });

  factory MatchPartnershipsReportModel.fromJson(Map<String, dynamic> json) {
    return MatchPartnershipsReportModel(
      matchId: (json['matchId'] ?? '').toString(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      innings: (json['innings'] as List<dynamic>? ?? const [])
          .map((e) => InningsPartnershipsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class WicketWisePartnershipModel {
  final int wicketNumber;
  final int standsCount;
  final double averageRuns;
  final double averageBalls;
  final int highestRuns;

  const WicketWisePartnershipModel({
    required this.wicketNumber,
    required this.standsCount,
    required this.averageRuns,
    required this.averageBalls,
    required this.highestRuns,
  });

  factory WicketWisePartnershipModel.fromJson(Map<String, dynamic> json) {
    return WicketWisePartnershipModel(
      wicketNumber: (json['wicketNumber'] as num?)?.toInt() ?? 1,
      standsCount: (json['standsCount'] as num?)?.toInt() ?? 0,
      averageRuns: (json['averageRuns'] as num?)?.toDouble() ?? 0.0,
      averageBalls: (json['averageBalls'] as num?)?.toDouble() ?? 0.0,
      highestRuns: (json['highestRuns'] as num?)?.toInt() ?? 0,
    );
  }
}

class ArchivePartnershipRecordModel {
  final String matchId;
  final String format;
  final String fixture;
  final int inningsNumber;
  final int wicketNumber;
  final String? batterA;
  final String? batterB;
  final int runs;
  final int legalBalls;
  final int ballsFaced;
  final double runRate;
  final bool unbroken;

  const ArchivePartnershipRecordModel({
    required this.matchId,
    required this.format,
    required this.fixture,
    required this.inningsNumber,
    required this.wicketNumber,
    this.batterA,
    this.batterB,
    required this.runs,
    required this.legalBalls,
    required this.ballsFaced,
    required this.runRate,
    required this.unbroken,
  });

  factory ArchivePartnershipRecordModel.fromJson(Map<String, dynamic> json) {
    return ArchivePartnershipRecordModel(
      matchId: (json['matchId'] ?? '').toString(),
      format: (json['format'] ?? '').toString(),
      fixture: (json['fixture'] ?? '').toString(),
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      wicketNumber: (json['wicketNumber'] as num?)?.toInt() ?? 1,
      batterA: json['batterA']?.toString(),
      batterB: json['batterB']?.toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      runRate: (json['runRate'] as num?)?.toDouble() ?? 0.0,
      unbroken: json['unbroken'] as bool? ?? false,
    );
  }
}

class BatterPairComparisonModel {
  final String batterA;
  final String batterB;
  final int standsCount;
  final int totalRuns;
  final double averageRuns;
  final int highestStand;

  const BatterPairComparisonModel({
    required this.batterA,
    required this.batterB,
    required this.standsCount,
    required this.totalRuns,
    required this.averageRuns,
    required this.highestStand,
  });

  factory BatterPairComparisonModel.fromJson(Map<String, dynamic> json) {
    return BatterPairComparisonModel(
      batterA: (json['batterA'] ?? '').toString(),
      batterB: (json['batterB'] ?? '').toString(),
      standsCount: (json['standsCount'] as num?)?.toInt() ?? 0,
      totalRuns: (json['totalRuns'] as num?)?.toInt() ?? 0,
      averageRuns: (json['averageRuns'] as num?)?.toDouble() ?? 0.0,
      highestStand: (json['highestStand'] as num?)?.toInt() ?? 0,
    );
  }
}

class ArchivePartnershipsReportModel {
  final String status;
  final String statusMessage;
  final int matchesEvaluated;
  final int totalPartnerships;
  final double? averagePartnershipRuns;
  final double? averagePartnershipBalls;
  final List<WicketWisePartnershipModel> wicketWiseBreakdown;
  final List<ArchivePartnershipRecordModel> highestPartnerships;
  final List<BatterPairComparisonModel> topBatterPairs;
  final int page;
  final int size;
  final int totalElements;
  final int totalPages;
  final String dataSource;
  final String attribution;

  const ArchivePartnershipsReportModel({
    required this.status,
    required this.statusMessage,
    required this.matchesEvaluated,
    required this.totalPartnerships,
    this.averagePartnershipRuns,
    this.averagePartnershipBalls,
    required this.wicketWiseBreakdown,
    required this.highestPartnerships,
    required this.topBatterPairs,
    required this.page,
    required this.size,
    required this.totalElements,
    required this.totalPages,
    required this.dataSource,
    required this.attribution,
  });

  factory ArchivePartnershipsReportModel.fromJson(Map<String, dynamic> json) {
    return ArchivePartnershipsReportModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      matchesEvaluated: (json['matchesEvaluated'] as num?)?.toInt() ?? 0,
      totalPartnerships: (json['totalPartnerships'] as num?)?.toInt() ?? 0,
      averagePartnershipRuns: (json['averagePartnershipRuns'] as num?)?.toDouble(),
      averagePartnershipBalls: (json['averagePartnershipBalls'] as num?)?.toDouble(),
      wicketWiseBreakdown: (json['wicketWiseBreakdown'] as List<dynamic>? ?? const [])
          .map((e) => WicketWisePartnershipModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      highestPartnerships: (json['highestPartnerships'] as List<dynamic>? ?? const [])
          .map((e) => ArchivePartnershipRecordModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topBatterPairs: (json['topBatterPairs'] as List<dynamic>? ?? const [])
          .map((e) => BatterPairComparisonModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      page: (json['page'] as num?)?.toInt() ?? 0,
      size: (json['size'] as num?)?.toInt() ?? 20,
      totalElements: (json['totalElements'] as num?)?.toInt() ?? 0,
      totalPages: (json['totalPages'] as num?)?.toInt() ?? 0,
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class VenueDirectoryItemModel {
  final String venueId;
  final String name;
  final String normalizedName;
  final String? city;
  final String? country;
  final int matchesCount;
  final String? latestMatchDate;

  const VenueDirectoryItemModel({
    required this.venueId,
    required this.name,
    required this.normalizedName,
    this.city,
    this.country,
    required this.matchesCount,
    this.latestMatchDate,
  });

  factory VenueDirectoryItemModel.fromJson(Map<String, dynamic> json) {
    return VenueDirectoryItemModel(
      venueId: (json['venueId'] ?? '').toString(),
      name: (json['name'] ?? '').toString(),
      normalizedName: (json['normalizedName'] ?? '').toString(),
      city: json['city']?.toString(),
      country: json['country']?.toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      latestMatchDate: json['latestMatchDate']?.toString(),
    );
  }
}

class VenueCandidateModel {
  final String venueId;
  final String name;
  final String? city;
  final String? country;

  const VenueCandidateModel({
    required this.venueId,
    required this.name,
    this.city,
    this.country,
  });

  factory VenueCandidateModel.fromJson(Map<String, dynamic> json) {
    return VenueCandidateModel(
      venueId: (json['venueId'] ?? '').toString(),
      name: (json['name'] ?? '').toString(),
      city: json['city']?.toString(),
      country: json['country']?.toString(),
    );
  }
}

class TossImpactModel {
  final int tossWinsConverted;
  final int tossTotalWithMetadata;
  final int batFirstAfterTossCount;
  final int fieldFirstAfterTossCount;
  final int batFirstAfterTossWins;
  final int fieldFirstAfterTossWins;

  const TossImpactModel({
    required this.tossWinsConverted,
    required this.tossTotalWithMetadata,
    required this.batFirstAfterTossCount,
    required this.fieldFirstAfterTossCount,
    required this.batFirstAfterTossWins,
    required this.fieldFirstAfterTossWins,
  });

  factory TossImpactModel.fromJson(Map<String, dynamic> json) {
    return TossImpactModel(
      tossWinsConverted: (json['tossWinsConverted'] as num?)?.toInt() ?? 0,
      tossTotalWithMetadata: (json['tossTotalWithMetadata'] as num?)?.toInt() ?? 0,
      batFirstAfterTossCount: (json['batFirstAfterTossCount'] as num?)?.toInt() ?? 0,
      fieldFirstAfterTossCount: (json['fieldFirstAfterTossCount'] as num?)?.toInt() ?? 0,
      batFirstAfterTossWins: (json['batFirstAfterTossWins'] as num?)?.toInt() ?? 0,
      fieldFirstAfterTossWins: (json['fieldFirstAfterTossWins'] as num?)?.toInt() ?? 0,
    );
  }
}

class VenueLeaderModel {
  final String playerName;
  final int primaryValue;
  final int matches;

  const VenueLeaderModel({
    required this.playerName,
    required this.primaryValue,
    required this.matches,
  });

  factory VenueLeaderModel.fromJson(Map<String, dynamic> json) {
    return VenueLeaderModel(
      playerName: (json['playerName'] ?? '').toString(),
      primaryValue: (json['primaryValue'] as num?)?.toInt() ?? 0,
      matches: (json['matches'] as num?)?.toInt() ?? 0,
    );
  }
}

class VenueFormatSplitModel {
  final String format;
  final int matchesCount;

  const VenueFormatSplitModel({required this.format, required this.matchesCount});

  factory VenueFormatSplitModel.fromJson(Map<String, dynamic> json) {
    return VenueFormatSplitModel(
      format: (json['format'] ?? '').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
    );
  }
}

class VenueSeasonSplitModel {
  final String season;
  final int matchesCount;

  const VenueSeasonSplitModel({required this.season, required this.matchesCount});

  factory VenueSeasonSplitModel.fromJson(Map<String, dynamic> json) {
    return VenueSeasonSplitModel(
      season: (json['season'] ?? '').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
    );
  }
}

class VenueMatchSummaryModel {
  final String matchId;
  final String format;
  final String? matchDate;
  final String teamA;
  final String teamB;
  final String outcomeType;
  final String? winnerTeam;
  final String? resultSummary;

  const VenueMatchSummaryModel({
    required this.matchId,
    required this.format,
    this.matchDate,
    required this.teamA,
    required this.teamB,
    required this.outcomeType,
    this.winnerTeam,
    this.resultSummary,
  });

  factory VenueMatchSummaryModel.fromJson(Map<String, dynamic> json) {
    return VenueMatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      format: (json['format'] ?? '').toString(),
      matchDate: json['matchDate']?.toString(),
      teamA: (json['teamA'] ?? '').toString(),
      teamB: (json['teamB'] ?? '').toString(),
      outcomeType: (json['outcomeType'] ?? '').toString(),
      winnerTeam: json['winnerTeam']?.toString(),
      resultSummary: json['resultSummary']?.toString(),
    );
  }
}

class VenueAnalyticsReportModel {
  final String? venueId;
  final String name;
  final String? city;
  final String? country;
  final String status;
  final String statusMessage;
  final int earlyDescriptiveThreshold;
  final int comparativeThreshold;
  final int matchesEvaluated;
  final int decidedMatches;
  final int completedNonDecidedMatches;
  final String coverageSummary;
  final double? avgFirstInningsScore;
  final double? avgSecondInningsScore;
  final int? highestTeamTotal;
  final int? lowestTeamTotal;
  final int battingFirstWins;
  final int chasingWins;
  final int ties;
  final int draws;
  final int noResults;
  final TossImpactModel? tossImpact;
  final String venueCharacterLabel;
  final bool paceVsSpinAvailable;
  final String paceVsSpinNote;
  final List<VenueLeaderModel> topBatters;
  final List<VenueLeaderModel> topBowlers;
  final List<VenueFormatSplitModel> byFormat;
  final List<VenueSeasonSplitModel> bySeason;
  final List<VenueMatchSummaryModel> recentMatches;
  final List<VenueCandidateModel> ambiguousVenueCandidates;
  final String dataSource;
  final String attribution;

  const VenueAnalyticsReportModel({
    this.venueId,
    required this.name,
    this.city,
    this.country,
    required this.status,
    required this.statusMessage,
    required this.earlyDescriptiveThreshold,
    required this.comparativeThreshold,
    required this.matchesEvaluated,
    required this.decidedMatches,
    required this.completedNonDecidedMatches,
    required this.coverageSummary,
    this.avgFirstInningsScore,
    this.avgSecondInningsScore,
    this.highestTeamTotal,
    this.lowestTeamTotal,
    required this.battingFirstWins,
    required this.chasingWins,
    required this.ties,
    required this.draws,
    required this.noResults,
    this.tossImpact,
    required this.venueCharacterLabel,
    required this.paceVsSpinAvailable,
    required this.paceVsSpinNote,
    required this.topBatters,
    required this.topBowlers,
    required this.byFormat,
    required this.bySeason,
    required this.recentMatches,
    required this.ambiguousVenueCandidates,
    required this.dataSource,
    required this.attribution,
  });

  factory VenueAnalyticsReportModel.fromJson(Map<String, dynamic> json) {
    final tossMap = json['tossImpact'] as Map<String, dynamic>?;
    return VenueAnalyticsReportModel(
      venueId: json['venueId']?.toString(),
      name: (json['name'] ?? '').toString(),
      city: json['city']?.toString(),
      country: json['country']?.toString(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      earlyDescriptiveThreshold: (json['earlyDescriptiveThreshold'] as num?)?.toInt() ?? 5,
      comparativeThreshold: (json['comparativeThreshold'] as num?)?.toInt() ?? 15,
      matchesEvaluated: (json['matchesEvaluated'] as num?)?.toInt() ?? 0,
      decidedMatches: (json['decidedMatches'] as num?)?.toInt() ?? 0,
      completedNonDecidedMatches: (json['completedNonDecidedMatches'] as num?)?.toInt() ?? 0,
      coverageSummary: (json['coverageSummary'] ?? '').toString(),
      avgFirstInningsScore: (json['avgFirstInningsScore'] as num?)?.toDouble(),
      avgSecondInningsScore: (json['avgSecondInningsScore'] as num?)?.toDouble(),
      highestTeamTotal: (json['highestTeamTotal'] as num?)?.toInt(),
      lowestTeamTotal: (json['lowestTeamTotal'] as num?)?.toInt(),
      battingFirstWins: (json['battingFirstWins'] as num?)?.toInt() ?? 0,
      chasingWins: (json['chasingWins'] as num?)?.toInt() ?? 0,
      ties: (json['ties'] as num?)?.toInt() ?? 0,
      draws: (json['draws'] as num?)?.toInt() ?? 0,
      noResults: (json['noResults'] as num?)?.toInt() ?? 0,
      tossImpact: tossMap != null ? TossImpactModel.fromJson(tossMap) : null,
      venueCharacterLabel: (json['venueCharacterLabel'] ?? '').toString(),
      paceVsSpinAvailable: json['paceVsSpinAvailable'] as bool? ?? false,
      paceVsSpinNote: (json['paceVsSpinNote'] ?? '').toString(),
      topBatters: (json['topBatters'] as List<dynamic>? ?? const [])
          .map((e) => VenueLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      topBowlers: (json['topBowlers'] as List<dynamic>? ?? const [])
          .map((e) => VenueLeaderModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      byFormat: (json['byFormat'] as List<dynamic>? ?? const [])
          .map((e) => VenueFormatSplitModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      bySeason: (json['bySeason'] as List<dynamic>? ?? const [])
          .map((e) => VenueSeasonSplitModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      recentMatches: (json['recentMatches'] as List<dynamic>? ?? const [])
          .map((e) => VenueMatchSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      ambiguousVenueCandidates: (json['ambiguousVenueCandidates'] as List<dynamic>? ?? const [])
          .map((e) => VenueCandidateModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
      attribution: (json['attribution'] ?? '').toString(),
    );
  }
}

class PredictionCoverageModel {
  final int totalDecidedCanonicalMatches;
  final int matchesWithPredictions;
  final int totalPredictions;
  final double coveragePercentage;

  const PredictionCoverageModel({
    required this.totalDecidedCanonicalMatches,
    required this.matchesWithPredictions,
    required this.totalPredictions,
    required this.coveragePercentage,
  });

  factory PredictionCoverageModel.fromJson(Map<String, dynamic> json) {
    return PredictionCoverageModel(
      totalDecidedCanonicalMatches: (json['totalDecidedCanonicalMatches'] as num?)?.toInt() ?? 0,
      matchesWithPredictions: (json['matchesWithPredictions'] as num?)?.toInt() ?? 0,
      totalPredictions: (json['totalPredictions'] as num?)?.toInt() ?? 0,
      coveragePercentage: (json['coveragePercentage'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class ExclusionBreakdownModel {
  final int totalExamined;
  final int eligibleSnapshots;
  final int distinctMatches;
  final int excludedSnapshots;
  final int missingProbability;
  final int invalidProbability;
  final int unsupportedOutcome;
  final int missingActualResult;

  const ExclusionBreakdownModel({
    required this.totalExamined,
    required this.eligibleSnapshots,
    required this.distinctMatches,
    required this.excludedSnapshots,
    required this.missingProbability,
    required this.invalidProbability,
    required this.unsupportedOutcome,
    required this.missingActualResult,
  });

  factory ExclusionBreakdownModel.fromJson(Map<String, dynamic> json) {
    return ExclusionBreakdownModel(
      totalExamined: (json['totalExamined'] as num?)?.toInt() ?? 0,
      eligibleSnapshots: (json['eligibleSnapshots'] as num?)?.toInt() ?? 0,
      distinctMatches: (json['distinctMatches'] as num?)?.toInt() ?? 0,
      excludedSnapshots: (json['excludedSnapshots'] as num?)?.toInt() ?? 0,
      missingProbability: (json['missingProbability'] as num?)?.toInt() ?? 0,
      invalidProbability: (json['invalidProbability'] as num?)?.toInt() ?? 0,
      unsupportedOutcome: (json['unsupportedOutcome'] as num?)?.toInt() ?? 0,
      missingActualResult: (json['missingActualResult'] as num?)?.toInt() ?? 0,
    );
  }
}

class CalibrationBinModel {
  final String rangeLabel;
  final double lowerBound;
  final double upperBound;
  final int count;
  final double meanPredictedProbability;
  final double actualWinRate;

  const CalibrationBinModel({
    required this.rangeLabel,
    required this.lowerBound,
    required this.upperBound,
    required this.count,
    required this.meanPredictedProbability,
    required this.actualWinRate,
  });

  factory CalibrationBinModel.fromJson(Map<String, dynamic> json) {
    return CalibrationBinModel(
      rangeLabel: (json['rangeLabel'] ?? '').toString(),
      lowerBound: (json['lowerBound'] as num?)?.toDouble() ?? 0.0,
      upperBound: (json['upperBound'] as num?)?.toDouble() ?? 0.0,
      count: (json['count'] as num?)?.toInt() ?? 0,
      meanPredictedProbability: (json['meanPredictedProbability'] as num?)?.toDouble() ?? 0.0,
      actualWinRate: (json['actualWinRate'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class CalibrationSliceModel {
  final String key;
  final int matchesCount;
  final int predictionsCount;
  final double brierScore;
  final double logLoss;

  const CalibrationSliceModel({
    required this.key,
    required this.matchesCount,
    required this.predictionsCount,
    required this.brierScore,
    required this.logLoss,
  });

  factory CalibrationSliceModel.fromJson(Map<String, dynamic> json) {
    return CalibrationSliceModel(
      key: (json['key'] ?? '').toString(),
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      predictionsCount: (json['predictionsCount'] as num?)?.toInt() ?? 0,
      brierScore: (json['brierScore'] as num?)?.toDouble() ?? 0.0,
      logLoss: (json['logLoss'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class PersistedCalibrationMetricsModel {
  final String weightingMethodology;
  final int distinctMatches;
  final int eligibleSnapshots;
  final double brierScore;
  final double logLoss;
  final double expectedCalibrationError;
  final double accuracyAt50Percent;
  final double snapshotWeightedBrierScore;
  final double snapshotWeightedLogLoss;
  final List<CalibrationBinModel> calibrationBins;
  final List<CalibrationSliceModel> byModelSource;
  final List<CalibrationSliceModel> byFormat;

  const PersistedCalibrationMetricsModel({
    required this.weightingMethodology,
    required this.distinctMatches,
    required this.eligibleSnapshots,
    required this.brierScore,
    required this.logLoss,
    required this.expectedCalibrationError,
    required this.accuracyAt50Percent,
    required this.snapshotWeightedBrierScore,
    required this.snapshotWeightedLogLoss,
    required this.calibrationBins,
    required this.byModelSource,
    required this.byFormat,
  });

  factory PersistedCalibrationMetricsModel.fromJson(Map<String, dynamic> json) {
    return PersistedCalibrationMetricsModel(
      weightingMethodology: (json['weightingMethodology'] ?? 'EQUAL_PER_MATCH').toString(),
      distinctMatches: (json['distinctMatches'] as num?)?.toInt() ?? 0,
      eligibleSnapshots: (json['eligibleSnapshots'] as num?)?.toInt() ?? 0,
      brierScore: (json['brierScore'] as num?)?.toDouble() ?? 0.0,
      logLoss: (json['logLoss'] as num?)?.toDouble() ?? 0.0,
      expectedCalibrationError: (json['expectedCalibrationError'] as num?)?.toDouble() ?? 0.0,
      accuracyAt50Percent: (json['accuracyAt50Percent'] as num?)?.toDouble() ?? 0.0,
      snapshotWeightedBrierScore: (json['snapshotWeightedBrierScore'] as num?)?.toDouble() ?? 0.0,
      snapshotWeightedLogLoss: (json['snapshotWeightedLogLoss'] as num?)?.toDouble() ?? 0.0,
      calibrationBins: (json['calibrationBins'] as List<dynamic>? ?? const [])
          .map((e) => CalibrationBinModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      byModelSource: (json['byModelSource'] as List<dynamic>? ?? const [])
          .map((e) => CalibrationSliceModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      byFormat: (json['byFormat'] as List<dynamic>? ?? const [])
          .map((e) => CalibrationSliceModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class HeuristicBacktestSummaryModel {
  final int totalMatchesEvaluated;
  final int totalSnapshotsEvaluated;
  final double brierScore;
  final double logLoss;
  final double accuracyAt50Percent;
  final double expectedCalibrationError;
  final List<CalibrationBinModel> calibrationBins;
  final String datasetSource;
  final String honestyDisclaimer;

  const HeuristicBacktestSummaryModel({
    required this.totalMatchesEvaluated,
    required this.totalSnapshotsEvaluated,
    required this.brierScore,
    required this.logLoss,
    required this.accuracyAt50Percent,
    required this.expectedCalibrationError,
    required this.calibrationBins,
    required this.datasetSource,
    required this.honestyDisclaimer,
  });

  factory HeuristicBacktestSummaryModel.fromJson(Map<String, dynamic> json) {
    return HeuristicBacktestSummaryModel(
      totalMatchesEvaluated: (json['totalMatchesEvaluated'] as num?)?.toInt() ?? 0,
      totalSnapshotsEvaluated: (json['totalSnapshotsEvaluated'] as num?)?.toInt() ?? 0,
      brierScore: (json['brierScore'] as num?)?.toDouble() ?? 0.0,
      logLoss: (json['logLoss'] as num?)?.toDouble() ?? 0.0,
      accuracyAt50Percent: (json['accuracyAt50Percent'] as num?)?.toDouble() ?? 0.0,
      expectedCalibrationError: (json['expectedCalibrationError'] as num?)?.toDouble() ?? 0.0,
      calibrationBins: (json['calibrationBins'] as List<dynamic>? ?? const [])
          .map((e) => CalibrationBinModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      datasetSource: (json['datasetSource'] ?? '').toString(),
      honestyDisclaimer: (json['honestyDisclaimer'] ?? '').toString(),
    );
  }
}

class ModelCalibrationReportModel {
  final String status;
  final String statusMessage;
  final bool predictionTimingVerified;
  final String predictionTimingStatus;
  final String predictionTimingNote;
  final bool mlEnabled;
  final int promotedModelCount;
  final String? promotedModelVersion;
  final PredictionCoverageModel persistedPredictionCoverage;
  final ExclusionBreakdownModel exclusionBreakdown;
  final PersistedCalibrationMetricsModel? persistedCalibration;
  final List<Map<String, dynamic>> offlineEvaluations;
  final HeuristicBacktestSummaryModel? heuristicBacktest;
  final String honestyDisclaimer;

  const ModelCalibrationReportModel({
    required this.status,
    required this.statusMessage,
    required this.predictionTimingVerified,
    required this.predictionTimingStatus,
    required this.predictionTimingNote,
    required this.mlEnabled,
    required this.promotedModelCount,
    this.promotedModelVersion,
    required this.persistedPredictionCoverage,
    required this.exclusionBreakdown,
    this.persistedCalibration,
    required this.offlineEvaluations,
    this.heuristicBacktest,
    required this.honestyDisclaimer,
  });

  factory ModelCalibrationReportModel.fromJson(Map<String, dynamic> json) {
    final calMap = json['persistedCalibration'] as Map<String, dynamic>?;
    final heurMap = json['heuristicBacktest'] as Map<String, dynamic>?;
    return ModelCalibrationReportModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      predictionTimingVerified: json['predictionTimingVerified'] as bool? ?? false,
      predictionTimingStatus: (json['predictionTimingStatus'] ?? 'NOT_VERIFIABLE').toString(),
      predictionTimingNote: (json['predictionTimingNote'] ?? '').toString(),
      mlEnabled: json['mlEnabled'] as bool? ?? false,
      promotedModelCount: (json['promotedModelCount'] as num?)?.toInt() ?? 0,
      promotedModelVersion: json['promotedModelVersion']?.toString(),
      persistedPredictionCoverage: PredictionCoverageModel.fromJson(
        (json['persistedPredictionCoverage'] as Map<String, dynamic>?) ?? const {},
      ),
      exclusionBreakdown: ExclusionBreakdownModel.fromJson(
        (json['exclusionBreakdown'] as Map<String, dynamic>?) ?? const {},
      ),
      persistedCalibration: calMap != null ? PersistedCalibrationMetricsModel.fromJson(calMap) : null,
      offlineEvaluations: (json['offlineEvaluations'] as List<dynamic>? ?? const [])
          .map((e) => Map<String, dynamic>.from(e as Map))
          .toList(),
      heuristicBacktest: heurMap != null ? HeuristicBacktestSummaryModel.fromJson(heurMap) : null,
      honestyDisclaimer: (json['honestyDisclaimer'] ?? '').toString(),
    );
  }
}

class PlayerForecastModel {
  final String status;
  final String source;
  final String playerId;
  final String format;
  final String task;
  final String horizon;
  final int inningsCount;
  final int ballsCount;
  final double? pointEstimate;
  final double? intervalLow;
  final double? intervalHigh;
  final String? modelVersion;
  final bool fallbackUsed;
  final String? reason;
  final String disclaimer;

  const PlayerForecastModel({
    required this.status,
    required this.source,
    required this.playerId,
    required this.format,
    required this.task,
    required this.horizon,
    required this.inningsCount,
    required this.ballsCount,
    this.pointEstimate,
    this.intervalLow,
    this.intervalHigh,
    this.modelVersion,
    this.fallbackUsed = false,
    this.reason,
    required this.disclaimer,
  });

  bool get isMlPrediction =>
      status == 'OK' && source == 'ML_MODEL' && pointEstimate != null;

  bool get isDeterministicFallback =>
      status == 'OK' &&
      source == 'STAGE1_DETERMINISTIC_FALLBACK' &&
      pointEstimate != null;

  bool get isInsufficientData =>
      status == 'INSUFFICIENT_DATA' || source == 'INSUFFICIENT_DATA';

  bool get isUnavailable =>
      status == 'UNAVAILABLE' || source == 'UNAVAILABLE';

  bool get hasInterval =>
      isMlPrediction &&
      intervalLow != null &&
      intervalHigh != null &&
      intervalLow!.isFinite &&
      intervalHigh!.isFinite &&
      intervalLow! <= intervalHigh!;

  factory PlayerForecastModel.fromJson(Map<String, dynamic> json) {
    final point = (json['pointEstimate'] as num?)?.toDouble();
    final low = (json['intervalLow'] as num?)?.toDouble();
    final high = (json['intervalHigh'] as num?)?.toDouble();
    return PlayerForecastModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      source: (json['source'] ?? 'INSUFFICIENT_DATA').toString(),
      playerId: (json['playerId'] ?? '').toString(),
      format: (json['format'] ?? 'T20').toString(),
      task: (json['task'] ?? 'BATTING').toString(),
      horizon: (json['horizon'] ?? 'NEXT_1_MATCH').toString(),
      inningsCount: (json['inningsCount'] as num?)?.toInt() ?? 0,
      ballsCount: (json['ballsCount'] as num?)?.toInt() ?? 0,
      pointEstimate: point != null && point.isFinite ? point : null,
      intervalLow: low != null && low.isFinite ? low : null,
      intervalHigh: high != null && high.isFinite ? high : null,
      modelVersion: json['modelVersion']?.toString(),
      fallbackUsed: json['fallbackUsed'] as bool? ?? false,
      reason: json['reason']?.toString(),
      disclaimer: (json['disclaimer'] ??
              'Probabilistic out-of-sample projection; not a causal explanation or guarantee.')
          .toString(),
    );
  }
}

class TournamentQualificationProjectionModel {
  final String team;
  final int currentPoints;
  final double currentNrr;
  final double qualificationProbability;
  final double uncertaintyCiLow;
  final double uncertaintyCiHigh;

  const TournamentQualificationProjectionModel({
    required this.team,
    required this.currentPoints,
    required this.currentNrr,
    required this.qualificationProbability,
    required this.uncertaintyCiLow,
    required this.uncertaintyCiHigh,
  });

  factory TournamentQualificationProjectionModel.fromJson(
    Map<String, dynamic> json,
  ) {
    return TournamentQualificationProjectionModel(
      team: (json['team'] ?? '').toString(),
      currentPoints: (json['currentPoints'] as num?)?.toInt() ?? 0,
      currentNrr: (json['currentNrr'] as num?)?.toDouble() ?? 0.0,
      qualificationProbability:
          (json['qualificationProbability'] as num?)?.toDouble() ?? 0.0,
      uncertaintyCiLow:
          (json['uncertaintyCiLow'] as num?)?.toDouble() ?? 0.0,
      uncertaintyCiHigh:
          (json['uncertaintyCiHigh'] as num?)?.toDouble() ?? 0.0,
    );
  }
}

class TournamentLeaderProjectionModel {
  final String playerId;
  final String team;
  final String status;
  final double? expectedRemainingTotal;
  final double? intervalLow;
  final double? intervalHigh;
  final bool isGuaranteedRanking;

  const TournamentLeaderProjectionModel({
    required this.playerId,
    required this.team,
    required this.status,
    this.expectedRemainingTotal,
    this.intervalLow,
    this.intervalHigh,
    this.isGuaranteedRanking = false,
  });

  factory TournamentLeaderProjectionModel.fromJson(
    Map<String, dynamic> json,
  ) {
    return TournamentLeaderProjectionModel(
      playerId: (json['playerId'] ?? '').toString(),
      team: (json['team'] ?? '').toString(),
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      expectedRemainingTotal:
          (json['expectedRemainingTotal'] as num?)?.toDouble(),
      intervalLow: (json['intervalLow'] as num?)?.toDouble(),
      intervalHigh: (json['intervalHigh'] as num?)?.toDouble(),
      isGuaranteedRanking: json['isGuaranteedRanking'] as bool? ?? false,
    );
  }
}

class TournamentIntelligenceModel {
  final String status;
  final String source;
  final String? competitionId;
  final String? seriesName;
  final String? format;
  final List<TeamStandingRowModel> standings;
  final bool pointsAvailable;
  final bool nrrAvailable;
  final String? pointsRuleBasis;
  final String? standingsNote;
  final String probabilisticStatus;
  final String probabilisticSource;
  final String? probabilisticReason;
  final int? nSimulations;
  final int? seed;
  final List<TournamentQualificationProjectionModel> qualificationProjections;
  final List<TournamentLeaderProjectionModel> leaderProjections;
  final bool fallbackUsed;
  final String disclaimer;

  const TournamentIntelligenceModel({
    required this.status,
    required this.source,
    this.competitionId,
    this.seriesName,
    this.format,
    required this.standings,
    this.pointsAvailable = false,
    this.nrrAvailable = false,
    this.pointsRuleBasis,
    this.standingsNote,
    required this.probabilisticStatus,
    required this.probabilisticSource,
    this.probabilisticReason,
    this.nSimulations,
    this.seed,
    this.qualificationProjections = const [],
    this.leaderProjections = const [],
    this.fallbackUsed = true,
    required this.disclaimer,
  });

  bool get hasProbabilisticProjections =>
      probabilisticStatus == 'OK' &&
      probabilisticSource == 'ML_MODEL' &&
      qualificationProjections.isNotEmpty;

  bool get isProbabilisticUnavailable =>
      probabilisticStatus == 'UNAVAILABLE' ||
      probabilisticSource == 'UNAVAILABLE';

  bool get isProbabilisticInsufficientData =>
      probabilisticStatus == 'INSUFFICIENT_DATA' ||
      probabilisticSource == 'INSUFFICIENT_DATA';

  factory TournamentIntelligenceModel.fromJson(Map<String, dynamic> json) {
    return TournamentIntelligenceModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      source: (json['source'] ?? 'STAGE1_DETERMINISTIC_STANDINGS').toString(),
      competitionId: json['competitionId']?.toString(),
      seriesName: json['seriesName']?.toString(),
      format: json['format']?.toString(),
      standings: (json['standings'] as List<dynamic>? ?? const [])
          .map((e) => TeamStandingRowModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      pointsAvailable: json['pointsAvailable'] as bool? ?? false,
      nrrAvailable: json['nrrAvailable'] as bool? ?? false,
      pointsRuleBasis: json['pointsRuleBasis']?.toString(),
      standingsNote: json['standingsNote']?.toString(),
      probabilisticStatus:
          (json['probabilisticStatus'] ?? 'UNAVAILABLE').toString(),
      probabilisticSource:
          (json['probabilisticSource'] ?? 'UNAVAILABLE').toString(),
      probabilisticReason: json['probabilisticReason']?.toString(),
      nSimulations: (json['nSimulations'] as num?)?.toInt(),
      seed: (json['seed'] as num?)?.toInt(),
      qualificationProjections:
          (json['qualificationProjections'] as List<dynamic>? ?? const [])
              .map(
                (e) => TournamentQualificationProjectionModel.fromJson(
                  e as Map<String, dynamic>,
                ),
              )
              .toList(),
      leaderProjections:
          (json['leaderProjections'] as List<dynamic>? ?? const [])
              .map(
                (e) => TournamentLeaderProjectionModel.fromJson(
                  e as Map<String, dynamic>,
                ),
              )
              .toList(),
      fallbackUsed: json['fallbackUsed'] as bool? ?? true,
      disclaimer: (json['disclaimer'] ??
              'Stage 1 standings reflect completed matches only. Probabilistic qualification projections require verified competition rules, remaining fixtures, and enabled ML.')
          .toString(),
    );
  }
}

class RegistrySlotSummaryModel {
  final String slotKey;
  final String? version;
  final bool promoted;
  final bool gatesPassed;
  final String integrityStatus;

  const RegistrySlotSummaryModel({
    required this.slotKey,
    this.version,
    this.promoted = false,
    this.gatesPassed = false,
    this.integrityStatus = 'OK',
  });

  factory RegistrySlotSummaryModel.fromJson(Map<String, dynamic> json) {
    return RegistrySlotSummaryModel(
      slotKey: (json['slotKey'] ?? '').toString(),
      version: json['version']?.toString(),
      promoted: json['promoted'] as bool? ?? false,
      gatesPassed: json['gatesPassed'] as bool? ?? false,
      integrityStatus: (json['integrityStatus'] ?? 'OK').toString(),
    );
  }
}

class ModelDriftStatusModel {
  final String status;
  final String slotKey;
  final String? modelVersion;
  final bool mlEnabled;
  final String integrityStatus;
  final int registryGeneration;
  final bool investigationRequired;
  final bool autoDemote;
  final int sampleCount;
  final int minSampleCount;
  final double? maxPsi;
  final String predictionTimingStatus;
  final String predictionTimingNote;
  final List<RegistrySlotSummaryModel> slots;
  final String? reason;
  final String honestyNote;

  const ModelDriftStatusModel({
    required this.status,
    required this.slotKey,
    this.modelVersion,
    this.mlEnabled = false,
    this.integrityStatus = 'OK',
    this.registryGeneration = 0,
    this.investigationRequired = false,
    this.autoDemote = false,
    this.sampleCount = 0,
    this.minSampleCount = 100,
    this.maxPsi,
    this.predictionTimingStatus = 'NOT_VERIFIABLE',
    this.predictionTimingNote = '',
    this.slots = const [],
    this.reason,
    this.honestyNote = '',
  });

  factory ModelDriftStatusModel.fromJson(Map<String, dynamic> json) {
    return ModelDriftStatusModel(
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      slotKey: (json['slotKey'] ?? '').toString(),
      modelVersion: json['modelVersion']?.toString(),
      mlEnabled: json['mlEnabled'] as bool? ?? false,
      integrityStatus: (json['integrityStatus'] ?? 'OK').toString(),
      registryGeneration: (json['registryGeneration'] as num?)?.toInt() ?? 0,
      investigationRequired: json['investigationRequired'] as bool? ?? false,
      autoDemote: json['autoDemote'] as bool? ?? false,
      sampleCount: (json['sampleCount'] as num?)?.toInt() ?? 0,
      minSampleCount: (json['minSampleCount'] as num?)?.toInt() ?? 100,
      maxPsi: (json['maxPsi'] as num?)?.toDouble(),
      predictionTimingStatus:
          (json['predictionTimingStatus'] ?? 'NOT_VERIFIABLE').toString(),
      predictionTimingNote: (json['predictionTimingNote'] ?? '').toString(),
      slots: (json['slots'] as List<dynamic>? ?? const [])
          .whereType<Map<String, dynamic>>()
          .map(RegistrySlotSummaryModel.fromJson)
          .toList(),
      reason: json['reason']?.toString(),
      honestyNote: (json['honestyNote'] ?? '').toString(),
    );
  }
}
