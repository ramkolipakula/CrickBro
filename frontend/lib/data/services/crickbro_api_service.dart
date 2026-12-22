import 'dart:math' as math;

import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:http/http.dart' as http;

export 'package:crickbro/data/models/intelligence_models.dart'
    show PlayerProfileData, TeamProfileData;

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

/// Production API client communicating exclusively with the Spring Boot backend.
class CrickbroApiService {
  final ApiClient _client;

  const CrickbroApiService(this._client);

  ApiClient get client => _client;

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
    String? competition,
    String? season,
    String? fromDate,
    String? toDate,
  }) async {
    final query = <String, String>{
      'batter': batter.trim(),
      'bowler': bowler.trim(),
    };
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (competition != null && competition.trim().isNotEmpty) {
      query['competition'] = competition.trim();
    }
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    if (fromDate != null && fromDate.trim().isNotEmpty) {
      query['fromDate'] = fromDate.trim();
    }
    if (toDate != null && toDate.trim().isNotEmpty) {
      query['toDate'] = toDate.trim();
    }
    final json = await _client.getJson('/api/historical/matchups', query: query);
    return PlayerMatchupReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PagedResult<PlayerCandidateModel>> searchHistoricalPlayers({
    String query = '',
    int page = 0,
    int size = 25,
  }) async {
    final res = await _client.getJsonWithHeaders(
      '/api/historical/players',
      query: {
        if (query.trim().isNotEmpty) 'q': query.trim(),
        'page': '$page',
        'size': '$size',
      },
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => PlayerCandidateModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<PlayerCandidateModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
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

  Future<PlayerProfileData> fetchPlayerProfile(
    String name, {
    String? format,
    String? season,
  }) async {
    final encoded = Uri.encodeComponent(name);
    final query = <String, String>{};
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson(
      '/api/discovery/players/$encoded',
      query: query.isEmpty ? null : query,
    );
    return PlayerProfileData.fromJson(json as Map<String, dynamic>);
  }

  Future<TeamProfileData> fetchTeamProfile(
    String name, {
    String? format,
    String? season,
  }) async {
    final encoded = Uri.encodeComponent(name);
    final query = <String, String>{};
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson(
      '/api/discovery/teams/$encoded',
      query: query.isEmpty ? null : query,
    );
    return TeamProfileData.fromJson(json as Map<String, dynamic>);
  }

  Future<PlayerComparisonModel> fetchPlayerComparison({
    required String playerA,
    required String playerB,
    String mode = 'ALL',
    String? format,
    String? season,
  }) async {
    final query = <String, String>{
      'playerA': playerA.trim(),
      'playerB': playerB.trim(),
      'mode': mode,
    };
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson('/api/discovery/compare/players', query: query);
    return PlayerComparisonModel.fromJson(json as Map<String, dynamic>);
  }

  Future<TeamComparisonModel> fetchTeamComparison({
    required String teamA,
    required String teamB,
    String? format,
    String? season,
  }) async {
    final query = <String, String>{
      'teamA': teamA.trim(),
      'teamB': teamB.trim(),
    };
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson('/api/discovery/compare/teams', query: query);
    return TeamComparisonModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PagedResult<SeriesSummaryModel>> fetchSeries({
    String? query,
    String? format,
    String? season,
    int page = 0,
    int size = 20,
  }) async {
    final params = <String, String>{
      'page': '$page',
      'size': '$size',
    };
    if (query != null && query.trim().isNotEmpty) {
      params['q'] = query.trim();
    }
    if (format != null && format.isNotEmpty && format != 'ALL') {
      params['format'] = format;
    }
    if (season != null && season.trim().isNotEmpty) {
      params['season'] = season.trim();
    }
    final res = await _client.getJsonWithHeaders(
      '/api/discovery/series',
      query: params,
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .map((e) => SeriesSummaryModel.fromJson(e as Map<String, dynamic>))
        .toList();
    final h = res.headers;
    return PagedResult<SeriesSummaryModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? 1,
    );
  }

  Future<SeriesStandingsModel> fetchSeriesStandings(
    String seriesId, {
    String? season,
  }) async {
    final encoded = Uri.encodeComponent(seriesId);
    final query = <String, String>{};
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson(
      '/api/discovery/series/$encoded/standings',
      query: query.isEmpty ? null : query,
    );
    return SeriesStandingsModel.fromJson(json as Map<String, dynamic>);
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

  Future<PhaseAnalyticsReportModel> fetchPhaseAnalytics({
    String? format,
    String? season,
    String? team,
    String? player,
    int? ppEndOver,
    int? middleEndOver,
  }) async {
    final query = <String, String>{};
    if (format != null && format.isNotEmpty && format != 'ALL') query['format'] = format;
    if (season != null && season.trim().isNotEmpty) query['season'] = season.trim();
    if (team != null && team.trim().isNotEmpty) query['team'] = team.trim();
    if (player != null && player.trim().isNotEmpty) query['player'] = player.trim();
    if (ppEndOver != null) query['ppEndOver'] = '$ppEndOver';
    if (middleEndOver != null) query['middleEndOver'] = '$middleEndOver';
    final json = await _client.getJson('/api/analytics/phases', query: query.isEmpty ? null : query);
    return PhaseAnalyticsReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PhaseAnalyticsReportModel> fetchMatchPhases({
    required String matchId,
    required bool isLocal,
    int? ppEndOver,
    int? middleEndOver,
  }) async {
    final path = isLocal
        ? '/api/matches/${Uri.encodeComponent(matchId)}/phases'
        : '/api/live-matches/${Uri.encodeComponent(matchId)}/phases';
    final query = <String, String>{};
    if (ppEndOver != null) query['ppEndOver'] = '$ppEndOver';
    if (middleEndOver != null) query['middleEndOver'] = '$middleEndOver';
    final json = await _client.getJson(path, query: query.isEmpty ? null : query);
    return PhaseAnalyticsReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<MatchPartnershipsReportModel> fetchMatchPartnerships({
    required String matchId,
    required bool isLocal,
  }) async {
    final path = isLocal
        ? '/api/matches/${Uri.encodeComponent(matchId)}/partnerships'
        : '/api/live-matches/${Uri.encodeComponent(matchId)}/partnerships';
    final json = await _client.getJson(path);
    return MatchPartnershipsReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ArchivePartnershipsReportModel> fetchArchivePartnerships({
    String? format,
    String? season,
    String? team,
    String? player,
    int? wicketNumber,
    int page = 0,
    int size = 20,
  }) async {
    final query = <String, String>{'page': '$page', 'size': '$size'};
    if (format != null && format.isNotEmpty && format != 'ALL') query['format'] = format;
    if (season != null && season.trim().isNotEmpty) query['season'] = season.trim();
    if (team != null && team.trim().isNotEmpty) query['team'] = team.trim();
    if (player != null && player.trim().isNotEmpty) query['player'] = player.trim();
    if (wicketNumber != null) query['wicketNumber'] = '$wicketNumber';
    final json = await _client.getJson('/api/analytics/partnerships', query: query);
    return ArchivePartnershipsReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PagedResult<VenueDirectoryItemModel>> fetchVenues({
    String? query,
    String? format,
    int page = 0,
    int size = 20,
  }) async {
    final params = <String, String>{'page': '$page', 'size': '$size'};
    if (query != null && query.trim().isNotEmpty) params['q'] = query.trim();
    if (format != null && format.isNotEmpty && format != 'ALL') params['format'] = format;
    final res = await _client.getJsonWithHeaders('/api/historical/venues', query: params);
    final body = res.data as Map<String, dynamic>? ?? const {};
    final list = body['items'] as List<dynamic>? ?? const [];
    final items = list.map((e) => VenueDirectoryItemModel.fromJson(e as Map<String, dynamic>)).toList();
    final h = res.headers;
    return PagedResult<VenueDirectoryItemModel>(
      items: items,
      page: int.tryParse(h['x-page'] ?? '') ?? (body['page'] as num?)?.toInt() ?? page,
      size: int.tryParse(h['x-size'] ?? '') ?? (body['size'] as num?)?.toInt() ?? size,
      totalElements: int.tryParse(h['x-total-elements'] ?? '') ?? (body['totalElements'] as num?)?.toInt() ?? items.length,
      totalPages: int.tryParse(h['x-total-pages'] ?? '') ?? (body['totalPages'] as num?)?.toInt() ?? 1,
    );
  }

  Future<VenueAnalyticsReportModel> fetchVenueAnalytics(
    String venueKey, {
    String? format,
    String? season,
    int matchLimit = 10,
  }) async {
    final encoded = Uri.encodeComponent(venueKey.trim());
    final query = <String, String>{'matchLimit': '$matchLimit'};
    if (format != null && format.isNotEmpty && format != 'ALL') query['format'] = format;
    if (season != null && season.trim().isNotEmpty) query['season'] = season.trim();
    final json = await _client.getJson('/api/historical/venues/$encoded/analytics', query: query);
    return VenueAnalyticsReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ModelCalibrationReportModel> fetchModelCalibration({
    String? format,
    bool includeHeuristicBacktest = false,
  }) async {
    final query = <String, String>{
      'includeHeuristicBacktest': '$includeHeuristicBacktest',
    };
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    final json = await _client.getJson('/api/intelligence/calibration', query: query);
    return ModelCalibrationReportModel.fromJson(json as Map<String, dynamic>);
  }

  Future<ModelDriftStatusModel> fetchModelDriftStatus({
    String? modelFamily,
    String? format,
    String? task,
    String? horizon,
  }) async {
    final query = <String, String>{};
    if (modelFamily != null && modelFamily.isNotEmpty) {
      query['modelFamily'] = modelFamily;
    }
    if (format != null && format.isNotEmpty && format != 'ALL') {
      query['format'] = format;
    }
    if (task != null && task.isNotEmpty) {
      query['task'] = task;
    }
    if (horizon != null && horizon.isNotEmpty) {
      query['horizon'] = horizon;
    }
    final json = await _client.getJson(
      '/api/intelligence/ml/drift',
      query: query.isEmpty ? null : query,
    );
    return ModelDriftStatusModel.fromJson(json as Map<String, dynamic>);
  }

  Future<PlayerForecastModel> fetchPlayerForecast({
    required String playerName,
    String format = 'T20',
    String task = 'BATTING',
    String horizon = 'NEXT_1_MATCH',
  }) async {
    final json = await _client.getJson(
      '/api/intelligence/player-forecast',
      query: {
        'playerName': playerName.trim(),
        'format': format,
        'task': task,
        'horizon': horizon,
      },
    );
    return PlayerForecastModel.fromJson(json as Map<String, dynamic>);
  }

  Future<TournamentIntelligenceModel> fetchTournamentIntelligence(
    String seriesId, {
    String? season,
  }) async {
    final encoded = Uri.encodeComponent(seriesId.trim());
    final query = <String, String>{};
    if (season != null && season.trim().isNotEmpty) {
      query['season'] = season.trim();
    }
    final json = await _client.getJson(
      '/api/intelligence/tournament/$encoded',
      query: query.isEmpty ? null : query,
    );
    return TournamentIntelligenceModel.fromJson(json as Map<String, dynamic>);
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
