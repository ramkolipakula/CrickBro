import 'dart:math' as math;

import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:http/http.dart' as http;

class DiscoverySearchResult {
  final String query;
  final List<SearchHitModel> matches;
  final List<String> players;
  final List<String> teams;

  const DiscoverySearchResult({
    required this.query,
    required this.matches,
    required this.players,
    required this.teams,
  });
}

class PlayerProfileData {
  final String name;
  final String roleSummary;
  final bool hasArchiveData;
  final int matches;
  final int runs;
  final int ballsFaced;
  final double average;
  final double strikeRate;
  final int fours;
  final int sixes;
  final int highestScore;
  final int wickets;
  final double bowlingEconomy;
  final List<Map<String, dynamic>> recentScores;
  final String dataSource;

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
  });

  factory PlayerProfileData.fromJson(Map<String, dynamic> json) {
    return PlayerProfileData(
      name: (json['name'] ?? '').toString(),
      roleSummary: (json['roleSummary'] ?? '').toString(),
      hasArchiveData: json['hasArchiveData'] as bool? ?? false,
      matches: (json['matches'] as num?)?.toInt() ?? 0,
      runs: (json['runs'] as num?)?.toInt() ?? 0,
      ballsFaced: (json['ballsFaced'] as num?)?.toInt() ?? 0,
      average: (json['average'] as num?)?.toDouble() ?? 0.0,
      strikeRate: (json['strikeRate'] as num?)?.toDouble() ?? 0.0,
      fours: (json['fours'] as num?)?.toInt() ?? 0,
      sixes: (json['sixes'] as num?)?.toInt() ?? 0,
      highestScore: (json['highestScore'] as num?)?.toInt() ?? 0,
      wickets: (json['wickets'] as num?)?.toInt() ?? 0,
      bowlingEconomy: (json['bowlingEconomy'] as num?)?.toDouble() ?? 0.0,
      recentScores: (json['recentScores'] as List<dynamic>? ?? const [])
          .cast<Map<String, dynamic>>(),
      dataSource: (json['dataSource'] ?? 'NO_ARCHIVE_DATA').toString(),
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

  const TeamProfileData({
    required this.name,
    required this.shortName,
    required this.wins,
    required this.losses,
    required this.noResult,
    required this.recentForm,
    required this.fixtures,
    required this.hasArchiveData,
  });

  factory TeamProfileData.fromJson(Map<String, dynamic> json) {
    return TeamProfileData(
      name: (json['name'] ?? '').toString(),
      shortName: (json['shortName'] ?? 'TM').toString(),
      wins: (json['wins'] as num?)?.toInt() ?? 0,
      losses: (json['losses'] as num?)?.toInt() ?? 0,
      noResult: (json['noResult'] as num?)?.toInt() ?? 0,
      recentForm: (json['recentForm'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
      fixtures: (json['fixtures'] as List<dynamic>? ?? const [])
          .map((e) => SearchHitModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      hasArchiveData: json['hasArchiveData'] as bool? ?? false,
    );
  }
}

/// Production API client communicating exclusively with the Spring Boot backend.
class CrickbroApiService {
  final ApiClient _client;

  const CrickbroApiService(this._client);

  Future<LiveDashboardModel> fetchLiveDashboard({bool refresh = false}) async {
    final json = await _client.getJson(
      '/api/live-matches/dashboard',
      query: refresh ? const {'refresh': 'true'} : null,
    );
    return LiveDashboardModel.fromJson(json as Map<String, dynamic>);
  }

  Future<List<MatchSummaryModel>> fetchLocalMatches() async {
    final json = await _client.getJson('/api/matches');
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => MatchSummaryModel.fromLocalJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<PagedResult<MatchSummaryModel>> fetchLocalMatchesPaged({
    int page = 0,
    int size = 20,
  }) async {
    final res = await _client.getJsonWithHeaders(
      '/api/matches',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => MatchSummaryModel.fromLocalJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<MatchSummaryModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
  }

  Future<MatchCentreModel> fetchLiveMatchCentre(
    String matchId, {
    bool refresh = false,
  }) async {
    final json = await _client.getJson(
      '/api/live-matches/$matchId',
      query: refresh ? const {'refresh': 'true'} : null,
    );
    return MatchCentreModel.fromLiveJson(json as Map<String, dynamic>);
  }

  Future<MatchCentreModel> fetchLocalMatchCentre(String matchId) async {
    final json = await _client.getJson('/api/matches/$matchId');
    return MatchCentreModel.fromLocalDetailJson(json as Map<String, dynamic>);
  }

  Future<List<BallEntryModel>> fetchLocalMatchEvents(String matchId) async {
    final json = await _client.getJson('/api/matches/$matchId/events');
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => BallEntryModel.fromLocalEventJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<TacticalIntelligenceReportModel> fetchIntelligence({
    required String matchId,
    required bool isLocal,
  }) async {
    final path = isLocal
        ? '/api/matches/$matchId/intelligence'
        : '/api/live-matches/$matchId/intelligence';
    final json = await _client.getJson(path);
    return TacticalIntelligenceReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<BallInsightReportModel> fetchBallInsights({
    required String matchId,
    required bool isLocal,
    int? over,
    int? ball,
    int? innings,
    int? eventSequence,
  }) async {
    final path = isLocal
        ? '/api/matches/$matchId/ball-insights'
        : '/api/live-matches/$matchId/ball-insights';
    final query = <String, String>{};
    if (over != null) query['over'] = '$over';
    if (ball != null) query['ball'] = '$ball';
    if (innings != null) query['innings'] = '$innings';
    if (eventSequence != null) query['eventSequence'] = '$eventSequence';
    final json = await _client.getJson(path, query: query.isEmpty ? null : query);
    return BallInsightReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PlayerMatchupReportModel> fetchMatchup({
    required String batter,
    required String bowler,
    String? format,
  }) async {
    final query = <String, String>{'batter': batter, 'bowler': bowler};
    if (format != null && format.isNotEmpty) {
      query['format'] = format;
    }
    final json = await _client.getJson('/api/historical/matchups', query: query);
    return PlayerMatchupReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<HistoricalScenarioSearchResponseModel> fetchSimilarMatches({
    required String matchId,
    required bool isLocal,
  }) async {
    final path = isLocal
        ? '/api/matches/$matchId/similar-matches'
        : '/api/live-matches/$matchId/similar-matches';
    final json = await _client.getJson(path);
    return HistoricalScenarioSearchResponseModel.fromJson(
      json as Map<String, dynamic>,
    );
  }

  Future<Map<String, dynamic>> fetchArchiveFacets() async {
    final json = await _client.getJson('/api/historical/facets');
    return (json as Map<String, dynamic>?) ?? const {};
  }

  Future<ArchiveFacetsModel> fetchArchiveFacetsModel() async {
    final json = await _client.getJson('/api/historical/facets');
    return ArchiveFacetsModel.fromJson((json as Map<String, dynamic>?) ?? const {});
  }

  Future<PagedResult<HistoricalMatchSummaryModel>> fetchHistoricalMatches({
    String? query,
    String? format,
    String? team,
    String? venue,
    String? competition,
    String? season,
    String? fromDate,
    String? toDate,
    bool superOverOnly = false,
    String? outcomeType,
    int page = 0,
    int size = 20,
  }) async {
    final params = <String, String>{
      'page': '$page',
      'size': '$size',
    };
    if (query != null && query.trim().isNotEmpty) params['q'] = query.trim();
    if (format != null && format.isNotEmpty && format != 'ALL') {
      params['format'] = format;
    }
    if (team != null && team.isNotEmpty) params['team'] = team;
    if (venue != null && venue.isNotEmpty) params['venue'] = venue;
    if (competition != null && competition.isNotEmpty) {
      params['competition'] = competition;
    }
    if (season != null && season.isNotEmpty) params['season'] = season;
    if (fromDate != null && fromDate.trim().isNotEmpty) {
      params['fromDate'] = fromDate.trim();
    }
    if (toDate != null && toDate.trim().isNotEmpty) {
      params['toDate'] = toDate.trim();
    }
    if (superOverOnly) params['superOverOnly'] = 'true';
    if (outcomeType != null && outcomeType.isNotEmpty) {
      params['outcomeType'] = outcomeType;
    }

    final res = await _client.getJsonWithHeaders(
      '/api/historical/matches',
      query: params,
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => HistoricalMatchSummaryModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<HistoricalMatchSummaryModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
  }

  Future<PagedResult<DatasetVersionModel>> fetchDatasetVersions({
    int page = 0,
    int size = 20,
  }) async {
    final res = await _client.getJsonWithHeaders(
      '/api/historical/datasets',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => DatasetVersionModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<DatasetVersionModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
  }

  Future<PagedResult<IngestionJobModel>> fetchIngestionJobs({
    int page = 0,
    int size = 20,
  }) async {
    final res = await _client.getJsonWithHeaders(
      '/api/historical/ingestion-jobs',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => IngestionJobModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<IngestionJobModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
  }

  Future<IngestionJobModel> fetchIngestionJob(String jobId) async {
    final json = await _client.getJson('/api/historical/ingestion-jobs/$jobId');
    return IngestionJobModel.fromJson(json as Map<String, dynamic>);
  }

  Future<BatchImportResponseModel> uploadCricsheetBatch(
    List<SelectedArchiveFile> files,
  ) async {
    final multipartFiles = files
        .map(
          (f) => http.MultipartFile.fromBytes(
            'files',
            f.bytes,
            filename: f.name,
          ),
        )
        .toList();
    final json = await _client.postMultipart(
      '/api/historical/import/batch',
      files: multipartFiles,
      timeout: const Duration(seconds: 60),
    );
    return BatchImportResponseModel.fromJson(
      (json as Map<String, dynamic>?) ?? const {},
    );
  }

  Future<HistoricalScenarioSearchResponseModel> searchHistoricalScenarios({
    required String format,
    required int inningsNumber,
    required double oversRemaining,
    required int score,
    int? target,
    required int wicketsRemaining,
    double? requiredRunRate,
  }) async {
    final json = await _client.postJson(
      '/api/historical/scenarios/search',
      body: {
        'format': format,
        'inningsNumber': inningsNumber,
        'oversRemaining': oversRemaining,
        'score': score,
        'target': ?target,
        'wicketsRemaining': wicketsRemaining,
        'requiredRunRate': ?requiredRunRate,
        'limit': 8,
      },
    );
    return HistoricalScenarioSearchResponseModel.fromJson(
      json as Map<String, dynamic>,
    );
  }

  Future<List<ReelModel>> fetchReels({
    String tab = 'for_you',
    String? category,
    String? query,
    String clientId = 'default-client',
  }) async {
    final params = <String, String>{'tab': tab, 'clientId': clientId};
    if (category != null && category.isNotEmpty) params['category'] = category;
    if (query != null && query.isNotEmpty) params['q'] = query;
    final json = await _client.getJson('/api/reels', query: params);
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => ReelModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<ReelModel> createReel({
    required String title,
    required String caption,
    required String matchTag,
    required String category,
    String creatorName = 'Arjun Kapoor',
  }) async {
    final json = await _client.postJson(
      '/api/reels',
      body: {
        'title': title,
        'caption': caption,
        'matchTag': matchTag,
        'category': category,
        'creatorName': creatorName,
      },
    );
    return ReelModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ReelModel> toggleLikeReel(String reelId, String clientId) async {
    final json = await _client.postJson(
      '/api/reels/$reelId/like',
      query: {'clientId': clientId},
    );
    return ReelModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ReelModel> toggleSaveReel(String reelId, String clientId) async {
    final json = await _client.postJson(
      '/api/reels/$reelId/save',
      query: {'clientId': clientId},
    );
    return ReelModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ReelModel> shareReel(String reelId, String clientId) async {
    final json = await _client.postJson(
      '/api/reels/$reelId/share',
      query: {'clientId': clientId},
    );
    return ReelModel.fromJson(json as Map<String, dynamic>);
  }

  Future<List<ReelCommentModel>> fetchReelComments(String reelId) async {
    final json = await _client.getJson('/api/reels/$reelId/comments');
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => ReelCommentModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<ReelCommentModel> postReelComment(
    String reelId, {
    required String authorName,
    required String body,
  }) async {
    final json = await _client.postJson(
      '/api/reels/$reelId/comments',
      body: {'authorName': authorName, 'body': body},
    );
    return ReelCommentModel.fromJson(json as Map<String, dynamic>);
  }

  Future<void> reportReel(String reelId, String reason) async {
    await _client.postJson(
      '/api/reels/$reelId/report',
      body: {'reason': reason, 'details': 'Reported from CrickBro mobile UI'},
    );
  }

  Future<CreatorProfileModel> fetchCreator(String handle, String clientId) async {
    final json = await _client.getJson(
      '/api/creators/$handle',
      query: {'clientId': clientId},
    );
    return CreatorProfileModel.fromJson(json as Map<String, dynamic>);
  }

  Future<CreatorProfileModel> toggleFollowCreator(
    String handle,
    String clientId,
  ) async {
    final json = await _client.postJson(
      '/api/creators/$handle/follow',
      query: {'clientId': clientId},
    );
    return CreatorProfileModel.fromJson(json as Map<String, dynamic>);
  }

  Future<List<AiConversationSummaryModel>> fetchAiConversations() async {
    final json = await _client.getJson('/api/ai/conversations');
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => AiConversationSummaryModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<List<AiMessageModel>> fetchAiMessages(String conversationId) async {
    final json = await _client.getJson('/api/ai/conversations/$conversationId');
    final map = json as Map<String, dynamic>;
    final list = map['messages'] as List<dynamic>? ?? const [];
    return list
        .map((e) => AiMessageModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<AiChatResponseModel> sendAiPrompt({
    String? conversationId,
    required String prompt,
    String? matchId,
    String? matchSource,
    String? playerName,
    String? bowlerName,
  }) async {
    final json = await _client.postJson(
      '/api/ai/chat',
      body: {
        'conversationId': ?conversationId,
        'prompt': prompt,
        'matchId': ?matchId,
        'matchSource': ?matchSource,
        'playerName': ?playerName,
        'bowlerName': ?bowlerName,
      },
    );
    return AiChatResponseModel.fromJson(json as Map<String, dynamic>);
  }

  Future<StreamingHubModel> fetchStreamingHub() async {
    final json = await _client.getJson('/api/streaming/hub');
    return StreamingHubModel.fromJson(json as Map<String, dynamic>);
  }

  Future<FanSessionModel> joinFanConnect({
    required String clientId,
    required String favoriteTeam,
    required String favoriteFormat,
    String? matchId,
    required String topic,
    required String mode,
  }) async {
    final json = await _client.postJson(
      '/api/streaming/matchmaking/join',
      body: {
        'clientId': clientId,
        'favoriteTeam': favoriteTeam,
        'favoriteFormat': favoriteFormat,
        'matchId': ?matchId,
        'topic': topic,
        'mode': mode,
      },
    );
    return FanSessionModel.fromJson(json as Map<String, dynamic>);
  }

  Future<FanSessionModel> fetchFanSession(String sessionId) async {
    final json = await _client.getJson('/api/streaming/matchmaking/session/$sessionId');
    return FanSessionModel.fromJson(json as Map<String, dynamic>);
  }

  Future<FanSessionModel> sendFanMessage(String sessionId, String body) async {
    final json = await _client.postJson(
      '/api/streaming/matchmaking/session/$sessionId/message',
      body: {'senderAlias': 'You', 'body': body},
    );
    return FanSessionModel.fromJson(json as Map<String, dynamic>);
  }

  Future<FanSessionModel> nextFanConnection(String sessionId) async {
    final json = await _client.postJson(
      '/api/streaming/matchmaking/session/$sessionId/next',
    );
    return FanSessionModel.fromJson(json as Map<String, dynamic>);
  }

  Future<FanSessionModel> leaveFanConnection(String sessionId) async {
    final json = await _client.postJson(
      '/api/streaming/matchmaking/session/$sessionId/leave',
    );
    return FanSessionModel.fromJson(json as Map<String, dynamic>);
  }

  Future<void> reportFanPeer(String sessionId, String reason) async {
    await _client.postJson(
      '/api/streaming/matchmaking/report',
      body: {'sessionId': sessionId, 'reason': reason},
    );
  }

  Future<void> blockFanPeer(String sessionId, String reason) async {
    await _client.postJson(
      '/api/streaming/matchmaking/block',
      body: {'sessionId': sessionId, 'reason': reason},
    );
  }

  Future<DiscoverySearchResult> searchDiscovery(String query) async {
    final json = await _client.getJson(
      '/api/discovery/search',
      query: {'q': query},
    ) as Map<String, dynamic>;
    final matches = (json['matches'] as List<dynamic>? ?? const [])
        .map((e) => SearchHitModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final players = (json['players'] as List<dynamic>? ?? const [])
        .map((e) => ((e as Map<String, dynamic>)['displayName'] ?? '').toString())
        .where((s) => s.isNotEmpty)
        .toList();
    final teams = (json['teams'] as List<dynamic>? ?? const [])
        .map((e) => e.toString())
        .toList();
    return DiscoverySearchResult(
      query: (json['query'] ?? query).toString(),
      matches: matches,
      players: players,
      teams: teams,
    );
  }

  Future<PlayerProfileData> fetchPlayerProfile(String name) async {
    final encoded = Uri.encodeComponent(name);
    final json = await _client.getJson('/api/discovery/players/$encoded');
    return PlayerProfileData.fromJson(json as Map<String, dynamic>);
  }

  Future<TeamProfileData> fetchTeamProfile(String name) async {
    final encoded = Uri.encodeComponent(name);
    final json = await _client.getJson('/api/discovery/teams/$encoded');
    return TeamProfileData.fromJson(json as Map<String, dynamic>);
  }

  Future<List<NotificationItemModel>> fetchNotifications() async {
    final json = await _client.getJson('/api/discovery/notifications');
    final list = json as List<dynamic>? ?? const [];
    return list
        .map((e) => NotificationItemModel.fromJson(e as Map<String, dynamic>))
        .toList();
  }

  Future<UserPreferenceModel> fetchPreferences(String clientId) async {
    final json = await _client.getJson(
      '/api/preferences',
      query: {'clientId': clientId},
    );
    return UserPreferenceModel.fromJson(json as Map<String, dynamic>);
  }

  Future<UserPreferenceModel> savePreferences(UserPreferenceModel prefs) async {
    final json = await _client.putJson('/api/preferences', body: prefs.toJson());
    return UserPreferenceModel.fromJson(json as Map<String, dynamic>);
  }

  Future<MatchCentreModel> createMatch({
    required String teamA,
    required String teamB,
    required String battingFirstTeam,
    required String format,
    int? oversPerInnings,
    int? daysScheduled,
    String? venue,
    String? matchDate,
  }) async {
    final json = await _client.postJson(
      '/api/matches',
      body: {
        'teamA': teamA,
        'teamB': teamB,
        'battingFirstTeam': battingFirstTeam,
        'format': format,
        'oversPerInnings': ?oversPerInnings,
        'daysScheduled': ?daysScheduled,
        if (venue != null && venue.trim().isNotEmpty) 'venue': venue.trim(),
        if (matchDate != null && matchDate.trim().isNotEmpty) 'matchDate': matchDate.trim(),
      },
    );
    return MatchCentreModel.fromLocalDetailJson(json as Map<String, dynamic>);
  }

  Future<Map<String, dynamic>> submitBallEvent({
    required String matchId,
    required String batter,
    required String nonStriker,
    required String bowler,
    required int batterRuns,
    int extras = 0,
    String extraType = 'NONE',
    bool wicket = false,
    String? dismissalType,
    String? dismissedBatter,
    String? nextBatter,
    String? idempotencyKey,
  }) async {
    final key = (idempotencyKey != null && idempotencyKey.trim().isNotEmpty)
        ? idempotencyKey.trim()
        : newIdempotencyKey();
    final json = await _client.postJson(
      '/api/matches/$matchId/events',
      headers: {'X-Idempotency-Key': key},
      body: {
        'idempotencyKey': key,
        'batter': batter,
        'nonStriker': nonStriker,
        'bowler': bowler,
        'batterRuns': batterRuns,
        'extras': extras,
        'extraType': extraType,
        'wicket': wicket,
        if (dismissalType != null && dismissalType.isNotEmpty) 'dismissalType': dismissalType,
        if (dismissedBatter != null && dismissedBatter.isNotEmpty) 'dismissedBatter': dismissedBatter,
        if (nextBatter != null && nextBatter.isNotEmpty) 'nextBatter': nextBatter,
      },
    );
    return (json as Map<String, dynamic>?) ?? const {};
  }

  Future<Map<String, dynamic>> declareInnings(
    String matchId, {
    bool enforceFollowOn = false,
  }) async {
    final json = await _client.postJson(
      '/api/matches/$matchId/declare',
      query: {'enforceFollowOn': '$enforceFollowOn'},
    );
    return (json as Map<String, dynamic>?) ?? const {};
  }

  Future<Map<String, dynamic>> enforceFollowOn(String matchId) async {
    final json = await _client.postJson('/api/matches/$matchId/follow-on');
    return (json as Map<String, dynamic>?) ?? const {};
  }

  Future<Map<String, dynamic>> declareTestDraw(
    String matchId, {
    String? reason,
  }) async {
    final json = await _client.postJson(
      '/api/matches/$matchId/draw',
      query: reason != null && reason.trim().isNotEmpty ? {'reason': reason.trim()} : null,
    );
    return (json as Map<String, dynamic>?) ?? const {};
  }

  Future<MatchPreviewModel> fetchMatchPreview({
    required String matchId,
    required bool isLocal,
    String? teamA,
    String? teamB,
    String? format,
    String? venue,
  }) async {
    final path = isLocal
        ? '/api/matches/$matchId/preview'
        : '/api/live-matches/$matchId/preview';
    final query = <String, String>{};
    if (!isLocal) {
      if (teamA != null && teamA.isNotEmpty) query['teamA'] = teamA;
      if (teamB != null && teamB.isNotEmpty) query['teamB'] = teamB;
      if (format != null && format.isNotEmpty) query['format'] = format;
      if (venue != null && venue.isNotEmpty) query['venue'] = venue;
    }
    final json = await _client.getJson(path, query: query.isEmpty ? null : query);
    return MatchPreviewModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ReplayStatusModel?> fetchReplayStatus(String matchId) async {
    try {
      final json = await _client.getJson('/api/matches/$matchId/replay/status');
      return ReplayStatusModel.fromJson(json as Map<String, dynamic>);
    } on ApiException catch (e) {
      if (e.statusCode == 404) {
        return null;
      }
      rethrow;
    }
  }

  Future<ReplayStatusModel> controlReplay(
    String matchId, {
    required String action,
    String mode = 'STEP',
    int steps = 1,
    int speedMs = 0,
  }) async {
    final json = await _client.postJson(
      '/api/matches/$matchId/replay',
      body: {
        'mode': mode,
        'action': action,
        'steps': steps,
        'speedMs': speedMs,
      },
    );
    return ReplayStatusModel.fromJson(json as Map<String, dynamic>);
  }

  Future<TacticalPrecedentsResponseModel> fetchTacticalPrecedents({
    required String matchId,
    required bool isLocal,
  }) async {
    final path = isLocal
        ? '/api/matches/$matchId/tactical-precedents'
        : '/api/live-matches/$matchId/tactical-precedents';
    final json = await _client.getJson(path);
    return TacticalPrecedentsResponseModel.fromJson(json as Map<String, dynamic>);
  }

  static String newIdempotencyKey() {
    final rng = math.Random.secure();
    final bytes = List<int>.generate(16, (_) => rng.nextInt(256));
    bytes[6] = (bytes[6] & 0x0f) | 0x40;
    bytes[8] = (bytes[8] & 0x3f) | 0x80;
    String hex(int b) => b.toRadixString(16).padLeft(2, '0');
    final h = bytes.map(hex).join();
    return '${h.substring(0, 8)}-${h.substring(8, 12)}-${h.substring(12, 16)}-${h.substring(16, 20)}-${h.substring(20)}';
  }
}
