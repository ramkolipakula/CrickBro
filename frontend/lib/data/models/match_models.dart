class TeamBadgeModel {
  final String name;
  final String shortName;
  final String? logoUrl;

  const TeamBadgeModel({
    required this.name,
    required this.shortName,
    this.logoUrl,
  });

  factory TeamBadgeModel.fromJson(Map<String, dynamic> json) {
    final name = (json['name'] ?? 'Team').toString();
    return TeamBadgeModel(
      name: name,
      shortName: (json['shortName'] ?? _abbreviate(name)).toString(),
      logoUrl: json['logoUrl'] as String?,
    );
  }

  static String _abbreviate(String name) {
    final parts = name.trim().split(RegExp(r'\s+'));
    if (parts.length == 1) {
      return name.substring(0, name.length.clamp(0, 3)).toUpperCase();
    }
    return parts
        .where((p) => p.isNotEmpty)
        .take(4)
        .map((p) => p[0].toUpperCase())
        .join();
  }
}

class InningsSummaryModel {
  final String inningLabel;
  final int inningsNumber;
  final String battingTeam;
  final int runs;
  final int wickets;
  final String overs;
  final int legalBalls;
  final bool declared;

  const InningsSummaryModel({
    required this.inningLabel,
    required this.inningsNumber,
    required this.battingTeam,
    required this.runs,
    required this.wickets,
    required this.overs,
    required this.legalBalls,
    required this.declared,
  });

  factory InningsSummaryModel.fromJson(Map<String, dynamic> json) {
    return InningsSummaryModel(
      inningLabel: (json['inningLabel'] ?? 'Innings').toString(),
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: (json['battingTeam'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      declared: json['declared'] as bool? ?? false,
    );
  }
}

class MatchSummaryModel {
  final String matchId;
  final String name;
  final String format;
  final String seriesName;
  final String? seriesId;
  final List<TeamBadgeModel> teams;
  final String? venue;
  final DateTime? startTimeUtc;
  final String statusText;
  final String category; // LIVE, UPCOMING, COMPLETED
  final List<InningsSummaryModel> scores;
  final bool matchStarted;
  final bool matchEnded;
  final String dataSource;
  final bool isLocal;
  final bool isSample;

  const MatchSummaryModel({
    required this.matchId,
    required this.name,
    required this.format,
    required this.seriesName,
    this.seriesId,
    required this.teams,
    this.venue,
    this.startTimeUtc,
    required this.statusText,
    required this.category,
    required this.scores,
    required this.matchStarted,
    required this.matchEnded,
    required this.dataSource,
    this.isLocal = false,
    this.isSample = false,
  });

  factory MatchSummaryModel.fromLiveJson(Map<String, dynamic> json) {
    return MatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      name: (json['name'] ?? 'Cricket Match').toString(),
      format: (json['format'] ?? 'T20').toString(),
      seriesName: (json['seriesName'] ?? 'Cricket Series').toString(),
      seriesId: json['seriesId'] as String?,
      teams: (json['teams'] as List<dynamic>? ?? const [])
          .map((e) => TeamBadgeModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      venue: json['venue'] as String?,
      startTimeUtc: json['startTimeUtc'] != null
          ? DateTime.tryParse(json['startTimeUtc'].toString())
          : null,
      statusText: (json['statusText'] ?? 'Scheduled').toString(),
      category: (json['category'] ?? 'UPCOMING').toString(),
      scores: (json['scores'] as List<dynamic>? ?? const [])
          .map((e) => InningsSummaryModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      matchStarted: json['matchStarted'] as bool? ?? false,
      matchEnded: json['matchEnded'] as bool? ?? false,
      dataSource: (json['dataSource'] ?? 'PROVIDER_LIVE').toString(),
      isLocal: false,
      isSample: false,
    );
  }

  factory MatchSummaryModel.fromLocalJson(Map<String, dynamic> json) {
    final teamA = (json['teamA'] ?? 'Team A').toString();
    final teamB = (json['teamB'] ?? 'Team B').toString();
    final battingFirst = (json['battingFirstTeam'] ?? teamA).toString();
    final bowlingFirst = battingFirst == teamA ? teamB : teamA;
    final status = (json['status'] ?? 'CREATED').toString();
    final outcome = (json['outcomeType'] ?? 'IN_PROGRESS').toString();
    final category = status == 'COMPLETED' || outcome != 'IN_PROGRESS'
        ? 'COMPLETED'
        : 'LIVE';
    final scores = <InningsSummaryModel>[];
    for (var i = 1; i <= 4; i++) {
      final raw = json['innings${i}Score'] as String?;
      if (raw != null && raw.trim().isNotEmpty) {
        final match = RegExp(r'^(\d+)/(\d+)\s*\(([\d.]+)').firstMatch(raw.trim());
        scores.add(InningsSummaryModel(
          inningLabel: 'Innings $i',
          inningsNumber: i,
          battingTeam: i.isOdd ? battingFirst : bowlingFirst,
          runs: match != null ? int.tryParse(match.group(1)!) ?? 0 : 0,
          wickets: match != null ? int.tryParse(match.group(2)!) ?? 0 : 0,
          overs: match != null ? match.group(3)! : '0.0',
          legalBalls: 0,
          declared: raw.contains('dec'),
        ));
      }
    }
    return MatchSummaryModel(
      matchId: (json['matchId'] ?? '').toString(),
      name: '$teamA vs $teamB',
      format: (json['format'] ?? 'T20').toString(),
      seriesName: (json['competition'] ?? 'CrickBro Archive').toString(),
      teams: [
        TeamBadgeModel.fromJson({'name': teamA}),
        TeamBadgeModel.fromJson({'name': teamB}),
      ],
      venue: json['venue'] as String?,
      startTimeUtc: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
      statusText: (json['resultSummary'] ??
              (category == 'LIVE' ? 'In progress (Local Engine)' : 'Completed'))
          .toString(),
      category: category,
      scores: scores,
      matchStarted: true,
      matchEnded: category == 'COMPLETED',
      dataSource: (json['source'] ?? 'LOCAL_ARCHIVE').toString(),
      isLocal: true,
      isSample: false,
    );
  }
}

class LiveDashboardModel {
  final bool configured;
  final String providerName;
  final String freshnessStatus;
  final DateTime? lastUpdatedAt;
  final String? providerNotice;
  final int? hitsToday;
  final int? hitsLimit;
  final List<MatchSummaryModel> liveMatches;
  final List<MatchSummaryModel> upcomingMatches;
  final List<MatchSummaryModel> recentMatches;

  const LiveDashboardModel({
    required this.configured,
    required this.providerName,
    required this.freshnessStatus,
    this.lastUpdatedAt,
    this.providerNotice,
    this.hitsToday,
    this.hitsLimit,
    required this.liveMatches,
    required this.upcomingMatches,
    required this.recentMatches,
  });

  factory LiveDashboardModel.fromJson(Map<String, dynamic> json) {
    return LiveDashboardModel(
      configured: json['configured'] as bool? ?? false,
      providerName: (json['providerName'] ?? 'cricketdata').toString(),
      freshnessStatus: (json['freshnessStatus'] ?? 'UNCONFIGURED').toString(),
      lastUpdatedAt: json['lastUpdatedAt'] != null
          ? DateTime.tryParse(json['lastUpdatedAt'].toString())
          : null,
      providerNotice: json['providerNotice'] as String?,
      hitsToday: (json['hitsToday'] as num?)?.toInt(),
      hitsLimit: (json['hitsLimit'] as num?)?.toInt(),
      liveMatches: (json['liveMatches'] as List<dynamic>? ?? const [])
          .map((e) => MatchSummaryModel.fromLiveJson(e as Map<String, dynamic>))
          .toList(),
      upcomingMatches: (json['upcomingMatches'] as List<dynamic>? ?? const [])
          .map((e) => MatchSummaryModel.fromLiveJson(e as Map<String, dynamic>))
          .toList(),
      recentMatches: (json['recentMatches'] as List<dynamic>? ?? const [])
          .map((e) => MatchSummaryModel.fromLiveJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class BatterLineModel {
  final String name;
  final String dismissalText;
  final int runs;
  final int balls;
  final int fours;
  final int sixes;
  final double strikeRate;
  final bool out;

  const BatterLineModel({
    required this.name,
    required this.dismissalText,
    required this.runs,
    required this.balls,
    required this.fours,
    required this.sixes,
    required this.strikeRate,
    required this.out,
  });

  factory BatterLineModel.fromJson(Map<String, dynamic> json) {
    final runs = (json['runs'] as num?)?.toInt() ?? 0;
    final balls = (json['balls'] as num?)?.toInt() ??
        (json['ballsFaced'] as num?)?.toInt() ??
        0;
    final sr = (json['strikeRate'] as num?)?.toDouble() ??
        (balls > 0 ? ((runs * 10000.0) / balls).round() / 100.0 : 0.0);
    return BatterLineModel(
      name: (json['name'] ?? 'Batter').toString(),
      dismissalText: (json['dismissalText'] ??
              (json['out'] == true ? (json['dismissalType'] ?? 'out') : 'not out'))
          .toString(),
      runs: runs,
      balls: balls,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      strikeRate: sr,
      out: json['out'] as bool? ?? false,
    );
  }
}

class BowlerLineModel {
  final String name;
  final String overs;
  final int legalBalls;
  final int maidens;
  final int runsConceded;
  final int wickets;
  final double economy;
  final int? maxOversAllowed;
  final int? legalBallsRemaining;
  final String? oversRemaining;

  const BowlerLineModel({
    required this.name,
    required this.overs,
    required this.legalBalls,
    required this.maidens,
    required this.runsConceded,
    required this.wickets,
    required this.economy,
    this.maxOversAllowed,
    this.legalBallsRemaining,
    this.oversRemaining,
  });

  factory BowlerLineModel.fromJson(Map<String, dynamic> json) {
    final legalBalls = (json['legalBalls'] as num?)?.toInt() ?? 0;
    final runs = (json['runsConceded'] as num?)?.toInt() ?? 0;
    final eco = (json['economy'] as num?)?.toDouble() ??
        (legalBalls > 0 ? ((runs * 600.0) / legalBalls).round() / 100.0 : 0.0);
    return BowlerLineModel(
      name: (json['name'] ?? 'Bowler').toString(),
      overs: (json['overs'] ?? '0.0').toString(),
      legalBalls: legalBalls,
      maidens: (json['maidens'] as num?)?.toInt() ?? 0,
      runsConceded: runs,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      economy: eco,
      maxOversAllowed: (json['maxOversAllowed'] as num?)?.toInt(),
      legalBallsRemaining: (json['legalBallsRemaining'] as num?)?.toInt(),
      oversRemaining: json['oversRemaining'] as String?,
    );
  }
}

class FallOfWicketModel {
  final int wicketNumber;
  final String batter;
  final int score;
  final String overs;

  const FallOfWicketModel({
    required this.wicketNumber,
    required this.batter,
    required this.score,
    required this.overs,
  });

  factory FallOfWicketModel.fromJson(Map<String, dynamic> json) {
    return FallOfWicketModel(
      wicketNumber: (json['wicketNumber'] as num?)?.toInt() ?? 1,
      batter: (json['batter'] ?? 'Batter').toString(),
      score: (json['score'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
    );
  }
}

class ScorecardInningsModel {
  final int inningsNumber;
  final String inningLabel;
  final String battingTeam;
  final String bowlingTeam;
  final int runs;
  final int wickets;
  final String overs;
  final int legalBalls;
  final List<BatterLineModel> batting;
  final List<BowlerLineModel> bowling;
  final List<FallOfWicketModel> fallOfWickets;

  const ScorecardInningsModel({
    required this.inningsNumber,
    required this.inningLabel,
    required this.battingTeam,
    required this.bowlingTeam,
    required this.runs,
    required this.wickets,
    required this.overs,
    required this.legalBalls,
    required this.batting,
    required this.bowling,
    required this.fallOfWickets,
  });

  factory ScorecardInningsModel.fromJson(Map<String, dynamic> json) {
    return ScorecardInningsModel(
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      inningLabel: (json['inningLabel'] ??
              '${json['battingTeam'] ?? 'Innings'} · Innings ${json['inningsNumber'] ?? 1}')
          .toString(),
      battingTeam: (json['battingTeam'] ?? '').toString(),
      bowlingTeam: (json['bowlingTeam'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ??
          (json['totalRuns'] as num?)?.toInt() ??
          0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      batting: ((json['batting'] ?? json['batters']) as List<dynamic>? ?? const [])
          .map((e) => BatterLineModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      bowling: ((json['bowling'] ?? json['bowlers']) as List<dynamic>? ?? const [])
          .map((e) => BowlerLineModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      fallOfWickets: (json['fallOfWickets'] as List<dynamic>? ?? const [])
          .map((e) => FallOfWicketModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class BallEntryModel {
  final int inningsNumber;
  final int over;
  final int ball;
  final int? eventSequence;
  final String batter;
  final String bowler;
  final int runs;
  final String outcomeLabel;
  final bool wicket;
  final String commentary;

  const BallEntryModel({
    required this.inningsNumber,
    required this.over,
    required this.ball,
    this.eventSequence,
    required this.batter,
    required this.bowler,
    required this.runs,
    required this.outcomeLabel,
    required this.wicket,
    required this.commentary,
  });

  String get overBallLabel => '$over.$ball';

  factory BallEntryModel.fromLiveJson(Map<String, dynamic> json) {
    return BallEntryModel(
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      over: (json['over'] as num?)?.toInt() ?? 0,
      ball: (json['ball'] as num?)?.toInt() ?? 1,
      batter: (json['batter'] ?? '').toString(),
      bowler: (json['bowler'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      outcomeLabel: (json['outcomeLabel'] ?? '0').toString(),
      wicket: json['wicket'] as bool? ?? false,
      commentary: (json['commentary'] ?? '').toString(),
    );
  }

  factory BallEntryModel.fromLocalEventJson(Map<String, dynamic> json) {
    final wicket = json['wicket'] as bool? ?? false;
    final totalRuns = (json['totalRuns'] as num?)?.toInt() ?? 0;
    final extraType = (json['extraType'] ?? 'NONE').toString();
    final batter = (json['batter'] ?? 'Batter').toString();
    final bowler = (json['bowler'] ?? 'Bowler').toString();
    final outcome = wicket
        ? 'W'
        : extraType == 'WIDE'
            ? '${totalRuns}wd'
            : extraType == 'NO_BALL'
                ? '${totalRuns}nb'
                : '$totalRuns';
    final comm = wicket
        ? '$bowler to $batter, OUT (${json['dismissalType'] ?? 'Wicket'})'
        : '$bowler to $batter, $totalRuns run${totalRuns == 1 ? '' : 's'}';
    return BallEntryModel(
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      over: (json['overNumber'] as num?)?.toInt() ?? 0,
      ball: (json['ballNumber'] as num?)?.toInt() ?? 1,
      eventSequence: (json['eventSequence'] as num?)?.toInt(),
      batter: batter,
      bowler: bowler,
      runs: totalRuns,
      outcomeLabel: outcome,
      wicket: wicket,
      commentary: comm,
    );
  }
}

class SuperOverRoundModel {
  final int superOverRound;
  final int inningsNumber;
  final String battingTeam;
  final String bowlingTeam;
  final int totalRuns;
  final int wickets;
  final int legalBalls;
  final String overs;
  final int? targetRuns;
  final List<BallEntryModel> deliveries;

  const SuperOverRoundModel({
    required this.superOverRound,
    required this.inningsNumber,
    required this.battingTeam,
    required this.bowlingTeam,
    required this.totalRuns,
    required this.wickets,
    required this.legalBalls,
    required this.overs,
    this.targetRuns,
    required this.deliveries,
  });

  factory SuperOverRoundModel.fromJson(Map<String, dynamic> json) {
    return SuperOverRoundModel(
      superOverRound: (json['superOverRound'] as num?)?.toInt() ?? 1,
      inningsNumber: (json['inningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: (json['battingTeam'] ?? '').toString(),
      bowlingTeam: (json['bowlingTeam'] ?? '').toString(),
      totalRuns: (json['totalRuns'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
      targetRuns: (json['targetRuns'] as num?)?.toInt(),
      deliveries: (json['deliveries'] as List<dynamic>? ?? const [])
          .map((e) => BallEntryModel.fromLocalEventJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class MatchCentreModel {
  final MatchSummaryModel summary;
  final int currentInningsNumber;
  final String battingTeam;
  final String bowlingTeam;
  final int runs;
  final int wickets;
  final int legalBalls;
  final String overs;
  final int? maxOvers;
  final int? ballsRemaining;
  final int? target;
  final int? runsRequired;
  final double currentRunRate;
  final double? requiredRunRate;
  final int wicketsRemaining;
  final List<BatterLineModel> currentBatters;
  final BowlerLineModel? currentBowler;
  final List<ScorecardInningsModel> innings;
  final List<BowlerLineModel> bowlingQuota;
  final List<BallEntryModel> recentDeliveries;
  final bool ballByBallAvailable;
  final String dataSource;
  final String freshnessStatus;
  final String? providerNotice;
  final String status;
  final String outcomeType;
  final bool followOnEnforced;
  final String visibility;
  final bool canModify;
  final List<SuperOverRoundModel> superOvers;

  const MatchCentreModel({
    required this.summary,
    required this.currentInningsNumber,
    required this.battingTeam,
    required this.bowlingTeam,
    required this.runs,
    required this.wickets,
    required this.legalBalls,
    required this.overs,
    this.maxOvers,
    this.ballsRemaining,
    this.target,
    this.runsRequired,
    required this.currentRunRate,
    this.requiredRunRate,
    required this.wicketsRemaining,
    required this.currentBatters,
    this.currentBowler,
    required this.innings,
    required this.bowlingQuota,
    required this.recentDeliveries,
    required this.ballByBallAvailable,
    required this.dataSource,
    required this.freshnessStatus,
    this.providerNotice,
    this.status = 'IN_PROGRESS',
    this.outcomeType = 'IN_PROGRESS',
    this.followOnEnforced = false,
    this.visibility = 'PUBLIC',
    this.canModify = false,
    this.superOvers = const [],
  });

  factory MatchCentreModel.fromLiveJson(Map<String, dynamic> json) {
    final summary = MatchSummaryModel.fromLiveJson(
      json['summary'] as Map<String, dynamic>,
    );
    return MatchCentreModel(
      summary: summary,
      currentInningsNumber: (json['currentInningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: (json['battingTeam'] ?? '').toString(),
      bowlingTeam: (json['bowlingTeam'] ?? '').toString(),
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      legalBalls: (json['legalBalls'] as num?)?.toInt() ?? 0,
      overs: (json['overs'] ?? '0.0').toString(),
      maxOvers: (json['maxOvers'] as num?)?.toInt(),
      ballsRemaining: (json['ballsRemaining'] as num?)?.toInt(),
      target: (json['target'] as num?)?.toInt(),
      runsRequired: (json['runsRequired'] as num?)?.toInt(),
      currentRunRate: (json['currentRunRate'] as num?)?.toDouble() ?? 0.0,
      requiredRunRate: (json['requiredRunRate'] as num?)?.toDouble(),
      wicketsRemaining: (json['wicketsRemaining'] as num?)?.toInt() ?? 10,
      currentBatters: (json['currentBatters'] as List<dynamic>? ?? const [])
          .map((e) => BatterLineModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      currentBowler: json['currentBowler'] != null
          ? BowlerLineModel.fromJson(
              json['currentBowler'] as Map<String, dynamic>,
            )
          : null,
      innings: (json['innings'] as List<dynamic>? ?? const [])
          .map((e) => ScorecardInningsModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      bowlingQuota: (json['bowlingQuota'] as List<dynamic>? ?? const [])
          .map((e) => BowlerLineModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      recentDeliveries: (json['recentDeliveries'] as List<dynamic>? ?? const [])
          .map((e) => BallEntryModel.fromLiveJson(e as Map<String, dynamic>))
          .toList(),
      ballByBallAvailable: json['ballByBallAvailable'] as bool? ?? false,
      dataSource: (json['dataSource'] ?? 'PROVIDER_LIVE').toString(),
      freshnessStatus: (json['freshnessStatus'] ?? 'FRESH').toString(),
      providerNotice: json['providerNotice'] as String?,
    );
  }

  factory MatchCentreModel.fromLocalDetailJson(Map<String, dynamic> json) {
    final summary = MatchSummaryModel.fromLocalJson(json);
    final rawInningsList = (json['innings'] as List<dynamic>? ?? const []);
    final inningsList = rawInningsList
        .map((e) => ScorecardInningsModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final curIdx = ((json['currentInningsNumber'] as num?)?.toInt() ?? 1) - 1;
    final clampedIdx = inningsList.isNotEmpty ? curIdx.clamp(0, inningsList.length - 1) : 0;
    final currentInn = inningsList.isNotEmpty ? inningsList[clampedIdx] : null;
    final currentRawInn = rawInningsList.isNotEmpty
        ? rawInningsList[clampedIdx] as Map<String, dynamic>
        : null;
    final maxOvers = (json['oversPerInnings'] as num?)?.toInt();
    final legalBalls = currentInn?.legalBalls ?? 0;
    final runs = currentInn?.runs ?? 0;
    final wickets = currentInn?.wickets ?? 0;
    final target = (json['target'] as num?)?.toInt();
    final runsReq = target != null ? (target - runs).clamp(0, 9999) : null;
    final ballsRem =
        maxOvers != null ? ((maxOvers * 6) - legalBalls).clamp(0, 6000) : null;
    final crr = legalBalls > 0 ? ((runs * 600.0) / legalBalls).round() / 100.0 : 0.0;
    final rrr = (runsReq != null && ballsRem != null && ballsRem > 0)
        ? ((runsReq * 600.0) / ballsRem).round() / 100.0
        : null;

    final strikerName = currentRawInn?['striker']?.toString();
    final nonStrikerName = currentRawInn?['nonStriker']?.toString();
    final currentBowlerName = currentRawInn?['currentBowler']?.toString();

    final List<BatterLineModel> currentBatters = [];
    if (currentInn != null) {
      for (final targetName in [strikerName, nonStrikerName]) {
        if (targetName != null && targetName.isNotEmpty) {
          final match = currentInn.batting.where((b) => b.name == targetName);
          if (match.isNotEmpty) {
            currentBatters.add(match.first);
          } else {
            currentBatters.add(BatterLineModel(
              name: targetName,
              runs: 0,
              balls: 0,
              fours: 0,
              sixes: 0,
              strikeRate: 0.0,
              out: false,
              dismissalText: 'not out',
            ));
          }
        }
      }
      if (currentBatters.isEmpty) {
        currentBatters.addAll(currentInn.batting.where((b) => !b.out).take(2));
      }
    }

    BowlerLineModel? currentBowler;
    if (currentInn != null && currentInn.bowling.isNotEmpty) {
      if (currentBowlerName != null && currentBowlerName.isNotEmpty) {
        final match = currentInn.bowling.where((b) => b.name == currentBowlerName);
        currentBowler = match.isNotEmpty ? match.first : currentInn.bowling.last;
      } else {
        currentBowler = currentInn.bowling.last;
      }
    }

    return MatchCentreModel(
      summary: summary,
      currentInningsNumber: (json['currentInningsNumber'] as num?)?.toInt() ?? 1,
      battingTeam: currentInn?.battingTeam ?? summary.teams.first.name,
      bowlingTeam: currentInn?.bowlingTeam ?? summary.teams.last.name,
      runs: runs,
      wickets: wickets,
      legalBalls: legalBalls,
      overs: currentInn?.overs ?? '0.0',
      maxOvers: maxOvers,
      ballsRemaining: ballsRem,
      target: target,
      runsRequired: runsReq,
      currentRunRate: crr,
      requiredRunRate: rrr,
      wicketsRemaining: (10 - wickets).clamp(0, 10),
      currentBatters: currentBatters,
      currentBowler: currentBowler,
      innings: inningsList,
      bowlingQuota: currentInn?.bowling ?? const [],
      recentDeliveries: (json['recentDeliveries'] as List<dynamic>? ?? const [])
          .map((e) => BallEntryModel.fromLocalEventJson(e as Map<String, dynamic>))
          .toList(),
      ballByBallAvailable: true,
      dataSource: (json['source'] ?? 'LOCAL_ARCHIVE').toString(),
      freshnessStatus: 'FRESH',
      providerNotice: null,
      status: (json['status'] ?? 'IN_PROGRESS').toString(),
      outcomeType: (json['outcomeType'] ?? 'IN_PROGRESS').toString(),
      followOnEnforced: json['followOnEnforced'] as bool? ?? false,
      visibility: (json['visibility'] ?? 'PRIVATE').toString(),
      canModify: json['canModify'] as bool? ?? false,
      superOvers: (json['superOvers'] as List<dynamic>? ?? const [])
          .map((e) => SuperOverRoundModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class TeamFormPreviewModel {
  final String teamName;
  final List<String> recentForm;
  final int wins;
  final int losses;
  final int drawsOrNoResult;
  final int matchesEvaluated;

  const TeamFormPreviewModel({
    required this.teamName,
    required this.recentForm,
    required this.wins,
    required this.losses,
    required this.drawsOrNoResult,
    required this.matchesEvaluated,
  });

  factory TeamFormPreviewModel.fromJson(Map<String, dynamic> json) {
    return TeamFormPreviewModel(
      teamName: (json['teamName'] ?? '').toString(),
      recentForm: (json['recentForm'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
      wins: (json['wins'] as num?)?.toInt() ?? 0,
      losses: (json['losses'] as num?)?.toInt() ?? 0,
      drawsOrNoResult: (json['drawsOrNoResult'] as num?)?.toInt() ?? 0,
      matchesEvaluated: (json['matchesEvaluated'] as num?)?.toInt() ?? 0,
    );
  }
}

class HeadToHeadPreviewModel {
  final int totalMatches;
  final int teamAWins;
  final int teamBWins;
  final int drawsOrNoResult;
  final String summary;

  const HeadToHeadPreviewModel({
    required this.totalMatches,
    required this.teamAWins,
    required this.teamBWins,
    required this.drawsOrNoResult,
    required this.summary,
  });

  factory HeadToHeadPreviewModel.fromJson(Map<String, dynamic> json) {
    return HeadToHeadPreviewModel(
      totalMatches: (json['totalMatches'] as num?)?.toInt() ?? 0,
      teamAWins: (json['teamAWins'] as num?)?.toInt() ?? 0,
      teamBWins: (json['teamBWins'] as num?)?.toInt() ?? 0,
      drawsOrNoResult: (json['drawsOrNoResult'] as num?)?.toInt() ?? 0,
      summary: (json['summary'] ?? '').toString(),
    );
  }
}

class VenuePreviewModel {
  final String venueName;
  final int archivedMatches;
  final int battingFirstWins;
  final int chasingWins;
  final String summary;

  const VenuePreviewModel({
    required this.venueName,
    required this.archivedMatches,
    required this.battingFirstWins,
    required this.chasingWins,
    required this.summary,
  });

  factory VenuePreviewModel.fromJson(Map<String, dynamic> json) {
    return VenuePreviewModel(
      venueName: (json['venueName'] ?? '').toString(),
      archivedMatches: (json['archivedMatches'] as num?)?.toInt() ?? 0,
      battingFirstWins: (json['battingFirstWins'] as num?)?.toInt() ?? 0,
      chasingWins: (json['chasingWins'] as num?)?.toInt() ?? 0,
      summary: (json['summary'] ?? '').toString(),
    );
  }
}

class MatchPreviewModel {
  final String matchId;
  final String matchSource;
  final String teamA;
  final String teamB;
  final String format;
  final String? venue;
  final bool hasArchiveData;
  final String status;
  final String statusMessage;
  final TeamFormPreviewModel teamAForm;
  final TeamFormPreviewModel teamBForm;
  final HeadToHeadPreviewModel headToHead;
  final VenuePreviewModel? venueSummary;
  final double? teamAWinOutlookPercent;
  final double? teamBWinOutlookPercent;
  final String outlookBasis;
  final String dataSource;

  const MatchPreviewModel({
    required this.matchId,
    required this.matchSource,
    required this.teamA,
    required this.teamB,
    required this.format,
    this.venue,
    required this.hasArchiveData,
    required this.status,
    required this.statusMessage,
    required this.teamAForm,
    required this.teamBForm,
    required this.headToHead,
    this.venueSummary,
    this.teamAWinOutlookPercent,
    this.teamBWinOutlookPercent,
    required this.outlookBasis,
    required this.dataSource,
  });

  bool get hasOutlook =>
      status == 'READY' &&
      teamAWinOutlookPercent != null &&
      teamBWinOutlookPercent != null;

  factory MatchPreviewModel.fromJson(Map<String, dynamic> json) {
    return MatchPreviewModel(
      matchId: (json['matchId'] ?? '').toString(),
      matchSource: (json['matchSource'] ?? 'LOCAL').toString(),
      teamA: (json['teamA'] ?? 'Team A').toString(),
      teamB: (json['teamB'] ?? 'Team B').toString(),
      format: (json['format'] ?? 'T20').toString(),
      venue: json['venue'] as String?,
      hasArchiveData: json['hasArchiveData'] as bool? ?? false,
      status: (json['status'] ?? 'INSUFFICIENT_DATA').toString(),
      statusMessage: (json['statusMessage'] ?? '').toString(),
      teamAForm: TeamFormPreviewModel.fromJson(
        (json['teamAForm'] as Map<String, dynamic>?) ?? const {},
      ),
      teamBForm: TeamFormPreviewModel.fromJson(
        (json['teamBForm'] as Map<String, dynamic>?) ?? const {},
      ),
      headToHead: HeadToHeadPreviewModel.fromJson(
        (json['headToHead'] as Map<String, dynamic>?) ?? const {},
      ),
      venueSummary: json['venueSummary'] != null
          ? VenuePreviewModel.fromJson(json['venueSummary'] as Map<String, dynamic>)
          : null,
      teamAWinOutlookPercent: (json['teamAWinOutlookPercent'] as num?)?.toDouble(),
      teamBWinOutlookPercent: (json['teamBWinOutlookPercent'] as num?)?.toDouble(),
      outlookBasis: (json['outlookBasis'] ?? '').toString(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
    );
  }
}
