import 'dart:typed_data';

import 'package:crickbro/data/models/match_models.dart';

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

class PlayerMatchupReportModel {
  final String resolvedBatterName;
  final String resolvedBowlerName;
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
  final int matchesCount;
  final String filterDescription;

  const PlayerMatchupReportModel({
    required this.resolvedBatterName,
    required this.resolvedBowlerName,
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
    required this.matchesCount,
    required this.filterDescription,
  });

  double get boundaryPercentage =>
      ballsFaced > 0 ? (((fours + sixes) * 1000.0) / ballsFaced).round() / 10.0 : 0.0;

  factory PlayerMatchupReportModel.fromJson(Map<String, dynamic> json) {
    final coverage = json['coverage'] as Map<String, dynamic>?;
    return PlayerMatchupReportModel(
      resolvedBatterName: (json['resolvedBatterName'] ?? '').toString(),
      resolvedBowlerName: (json['resolvedBowlerName'] ?? '').toString(),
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
      matchesCount: (json['matchesCount'] as num?)?.toInt() ?? 0,
      filterDescription:
          (coverage?['appliedFiltersDescription'] ?? 'Cricsheet Archive').toString(),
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
