import 'package:crickbro/core/utils/cricket_math.dart';
import 'package:crickbro/data/mock/sample_data_repository.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:flutter/foundation.dart';

enum DataFeedStatus {
  loading,
  liveBackend,
  unconfiguredBackend,
  offlineSample,
  error,
}

class AppState extends ChangeNotifier {
  final CrickbroApiService api;
  final String clientId;

  AppState({
    required this.api,
    this.clientId = 'crickbro-flutter-client',
  });

  DataFeedStatus feedStatus = DataFeedStatus.loading;
  String? statusNotice;
  String freshnessStatus = 'LOADING';
  int? hitsToday;
  int? hitsLimit;

  List<MatchSummaryModel> liveMatches = [];
  List<MatchSummaryModel> upcomingMatches = [];
  List<MatchSummaryModel> completedMatches = [];
  List<MatchSummaryModel> localArchiveMatches = [];

  List<ReelModel> reels = [];
  bool reelsLoading = false;
  String reelsTab = 'for_you';
  String reelsCategory = 'ALL';
  String reelsQuery = '';

  List<AiConversationSummaryModel> aiConversations = [];
  String? activeConversationId;
  List<AiMessageModel> activeChatMessages = [];
  bool aiBusy = false;
  String? aiHonestyNote;

  StreamingHubModel? streamingHub;
  FanSessionModel? fanSession;
  bool fanConnecting = false;
  bool fanMicOn = true;
  bool fanCameraOn = true;

  List<NotificationItemModel> notifications = [];
  UserPreferenceModel preferences = const UserPreferenceModel(
    clientId: 'crickbro-flutter-client',
    displayName: 'Arjun Kapoor',
    email: 'arjun.k@email.com',
    favoriteTeams: ['India'],
    favoritePlayers: ['Virat Kohli'],
    notificationsEnabled: true,
    streamingQuality: 'Auto HD',
    dataSaver: false,
  );

  bool _initialized = false;

  Future<void> initialize() async {
    if (_initialized) return;
    _initialized = true;
    await Future.wait([
      refreshHomeDashboard(),
      loadReels(),
      loadStreamingHub(),
      loadPreferences(),
      loadNotifications(),
      loadAiConversations(),
    ]);
  }

  List<MatchSummaryModel> get allMatches => [
        ...liveMatches,
        ...upcomingMatches,
        ...completedMatches,
        ...localArchiveMatches,
      ];

  Future<void> refreshHomeDashboard({bool forceRefresh = false}) async {
    feedStatus = DataFeedStatus.loading;
    notifyListeners();

    try {
      final results = await Future.wait([
        api.fetchLiveDashboard(refresh: forceRefresh),
        api.fetchLocalMatches(),
      ]);
      final dash = results[0] as LiveDashboardModel;
      final locals = results[1] as List<MatchSummaryModel>;

      liveMatches = dash.liveMatches;
      upcomingMatches = dash.upcomingMatches;
      completedMatches = dash.recentMatches;
      localArchiveMatches = locals;
      freshnessStatus = dash.freshnessStatus;
      hitsToday = dash.hitsToday;
      hitsLimit = dash.hitsLimit;
      statusNotice = dash.providerNotice;
      feedStatus = dash.configured
          ? DataFeedStatus.liveBackend
          : DataFeedStatus.unconfiguredBackend;
    } catch (e) {
      // Backend unreachable -> fall back cleanly to explicitly labeled sample dataset
      final samples = SampleDataRepository.sampleMatches();
      liveMatches = samples.where((m) => m.category == 'LIVE').toList();
      upcomingMatches = samples.where((m) => m.category == 'UPCOMING').toList();
      completedMatches = samples.where((m) => m.category == 'COMPLETED').toList();
      localArchiveMatches = [];
      freshnessStatus = 'OFFLINE_SAMPLE';
      statusNotice =
          'Backend unreachable; showing explicitly labeled sample matches ($e).';
      feedStatus = DataFeedStatus.offlineSample;
    }
    notifyListeners();
  }

  Future<MatchCentreLoadResult> loadMatchCentre({
    required String matchId,
    required bool isLocal,
    bool forceRefresh = false,
  }) async {
    if (matchId.startsWith('sample-')) {
      final centre = SampleDataRepository.sampleMatchCentre(matchId);
      return MatchCentreLoadResult(
        centre: centre,
        allDeliveries: centre.recentDeliveries,
        intelligence: SampleDataRepository.sampleIntelligence(),
        ballInsight: SampleDataRepository.sampleBallInsight(),
        isSample: true,
      );
    }

    try {
      final centre = isLocal
          ? await api.fetchLocalMatchCentre(matchId)
          : await api.fetchLiveMatchCentre(matchId, refresh: forceRefresh);
      List<BallEntryModel> deliveries = centre.recentDeliveries;
      if (isLocal && deliveries.isEmpty) {
        try {
          deliveries = await api.fetchLocalMatchEvents(matchId);
        } catch (_) {}
      }

      TacticalIntelligenceReportModel? intel;
      try {
        intel = await api.fetchIntelligence(matchId: matchId, isLocal: isLocal);
      } catch (_) {}

      BallInsightReportModel? insight;
      try {
        insight = await api.fetchBallInsights(matchId: matchId, isLocal: isLocal);
      } catch (_) {}

      return MatchCentreLoadResult(
        centre: centre,
        allDeliveries: deliveries,
        intelligence: intel,
        ballInsight: insight ?? _fallbackBallInsight(centre),
        isSample: false,
      );
    } catch (e) {
      final sampleCentre = SampleDataRepository.sampleMatchCentre(matchId);
      return MatchCentreLoadResult(
        centre: sampleCentre,
        allDeliveries: sampleCentre.recentDeliveries,
        intelligence: SampleDataRepository.sampleIntelligence(),
        ballInsight: SampleDataRepository.sampleBallInsight(),
        isSample: true,
        notice: 'Could not reach backend for match $matchId ($e). Showing sample preview.',
      );
    }
  }

  BallInsightReportModel _fallbackBallInsight(MatchCentreModel centre) {
    final striker = centre.currentBatters.isNotEmpty
        ? centre.currentBatters.first.name
        : 'Striker';
    final bowler = centre.currentBowler?.name ?? 'Current bowler';
    return BallInsightReportModel(
      matchId: centre.summary.matchId,
      inningsNumber: centre.currentInningsNumber,
      overNumber: centre.legalBalls ~/ 6,
      ballNumber: centre.legalBalls % 6,
      overLabel: centre.overs,
      runs: centre.runs,
      wickets: centre.wickets,
      target: centre.target,
      runsRequired: centre.runsRequired,
      ballsRemaining: centre.ballsRemaining,
      currentRunRate: centre.currentRunRate,
      requiredRunRate: centre.requiredRunRate,
      battingWinProbability: 50.0,
      bowlingWinProbability: 50.0,
      boundaryWinProbDelta: 1.8,
      dotWinProbDelta: -0.9,
      wicketWinProbDelta: -7.5,
      headline: '${centre.battingTeam} ${centre.runs}/${centre.wickets}',
      whyThisBallMatters: CricketMath.buildBallImportanceSummary(
        battingTeam: centre.battingTeam,
        bowlingTeam: centre.bowlingTeam,
        runs: centre.runs,
        wickets: centre.wickets,
        legalBalls: centre.legalBalls,
        maxOvers: centre.maxOvers,
        target: centre.target,
        striker: striker,
        bowler: bowler,
      ),
      mostProbableMoves: const [],
      partnerships: const [],
      fallOfWickets: const [],
      modelDisclaimer: 'Calculated from live scoreboard totals.',
    );
  }

  Future<void> loadReels({String? tab, String? category, String? query}) async {
    if (tab != null) reelsTab = tab;
    if (category != null) reelsCategory = category;
    if (query != null) reelsQuery = query;
    reelsLoading = true;
    notifyListeners();
    try {
      reels = await api.fetchReels(
        tab: reelsTab,
        category: reelsCategory == 'ALL' ? null : reelsCategory,
        query: reelsQuery,
        clientId: clientId,
      );
    } catch (_) {
      final base = SampleDataRepository.sampleReels();
      reels = base.where((r) {
        if (reelsTab == 'following' && !r.followingCreator) return false;
        if (reelsCategory != 'ALL' && r.category != reelsCategory) return false;
        if (reelsQuery.isNotEmpty &&
            !r.title.toLowerCase().contains(reelsQuery.toLowerCase()) &&
            !r.creatorName.toLowerCase().contains(reelsQuery.toLowerCase())) {
          return false;
        }
        return true;
      }).toList();
    }
    reelsLoading = false;
    notifyListeners();
  }

  Future<void> toggleLikeReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    final optimistic = reel.copyWith(
      liked: !reel.liked,
      likesCount: (reel.likesCount + (!reel.liked ? 1 : -1)).clamp(0, 99999999),
    );
    reels[idx] = optimistic;
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.toggleLikeReel(reel.id, clientId);
        notifyListeners();
      } catch (_) {}
    }
  }

  Future<void> toggleSaveReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    reels[idx] = reel.copyWith(saved: !reel.saved);
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.toggleSaveReel(reel.id, clientId);
        notifyListeners();
      } catch (_) {}
    }
  }

  Future<void> shareReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    reels[idx] = reel.copyWith(sharesCount: reel.sharesCount + 1);
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.shareReel(reel.id, clientId);
        notifyListeners();
      } catch (_) {}
    }
  }

  Future<void> publishReel({
    required String title,
    required String caption,
    required String matchTag,
    required String category,
  }) async {
    try {
      final created = await api.createReel(
        title: title,
        caption: caption,
        matchTag: matchTag,
        category: category,
        creatorName: preferences.displayName,
      );
      reels = [created, ...reels];
    } catch (_) {
      reels = [
        ReelModel(
          id: 'sample-local-${DateTime.now().millisecondsSinceEpoch}',
          creatorName: preferences.displayName,
          creatorHandle: 'arjun_cricket',
          creatorInitials: 'AK',
          title: title,
          caption: caption,
          matchTag: matchTag,
          category: category,
          durationSeconds: 24,
          thumbnailKey: 'batsman_action',
          likesCount: 1,
          commentsCount: 0,
          sharesCount: 0,
          viewsCount: 1,
          liked: false,
          saved: false,
          followingCreator: true,
        ),
        ...reels,
      ];
    }
    notifyListeners();
  }

  Future<void> loadAiConversations() async {
    try {
      aiConversations = await api.fetchAiConversations();
      notifyListeners();
    } catch (_) {}
  }

  Future<void> openAiConversation(String conversationId) async {
    activeConversationId = conversationId;
    aiBusy = true;
    notifyListeners();
    try {
      activeChatMessages = await api.fetchAiMessages(conversationId);
    } catch (_) {}
    aiBusy = false;
    notifyListeners();
  }

  void startNewAiConversation() {
    activeConversationId = null;
    activeChatMessages = [];
    notifyListeners();
  }

  Future<AiChatResponseModel> sendAiMessage({
    required String prompt,
    String? matchId,
    String? matchSource,
    String? playerName,
    String? bowlerName,
  }) async {
    aiBusy = true;
    activeChatMessages = [
      ...activeChatMessages,
      AiMessageModel(
        id: 'u-${DateTime.now().millisecondsSinceEpoch}',
        role: 'USER',
        content: prompt,
        evidenceBullets: const [],
        responseMode: 'USER',
      ),
    ];
    notifyListeners();

    try {
      final effectiveMatchId =
          (matchId != null && !matchId.startsWith('sample-')) ? matchId : null;
      final resp = await api.sendAiPrompt(
        conversationId: activeConversationId,
        prompt: prompt,
        matchId: effectiveMatchId,
        matchSource: matchSource,
        playerName: playerName,
        bowlerName: bowlerName,
      );
      activeConversationId = resp.conversationId;
      aiHonestyNote = resp.honestyNote;
      activeChatMessages = [
        ...activeChatMessages,
        AiMessageModel(
          id: 'a-${DateTime.now().millisecondsSinceEpoch}',
          role: 'ASSISTANT',
          headline: resp.headline,
          content: resp.answer,
          keyFactor: resp.keyFactor,
          evidenceBullets: resp.evidenceBullets,
          responseMode: resp.responseMode,
        ),
      ];
      await loadAiConversations();
      aiBusy = false;
      notifyListeners();
      return resp;
    } catch (_) {
      final fallback = _buildOfflineAiResponse(prompt, playerName);
      aiHonestyNote = fallback.honestyNote;
      activeChatMessages = [
        ...activeChatMessages,
        AiMessageModel(
          id: 'a-${DateTime.now().millisecondsSinceEpoch}',
          role: 'ASSISTANT',
          headline: fallback.headline,
          content: fallback.answer,
          keyFactor: fallback.keyFactor,
          evidenceBullets: fallback.evidenceBullets,
          responseMode: fallback.responseMode,
        ),
      ];
      aiBusy = false;
      notifyListeners();
      return fallback;
    }
  }

  AiChatResponseModel _buildOfflineAiResponse(String prompt, String? playerName) {
    final lower = prompt.toLowerCase();
    if (lower.contains('why') || lower.contains('ball')) {
      return const AiChatResponseModel(
        conversationId: 'offline-demo',
        title: 'Chase momentum breakdown',
        headline: 'Keep the required rate under control',
        answer:
            'India need 97 runs from 104 balls (RRR 5.60 vs CRR 6.49) with 7 wickets in hand. A boundary eases pressure below 5.4 RPO while protecting against Australia holding Starc and Hazlewood for the death.',
        keyFactor: 'Key factor · Kohli 54* (47) and Rahul 31* (28) add 68 for the 4th wicket.',
        evidenceBullets: [
          'Score: 212/3 in 32.4 overs',
          'Target: 309 (Need 97 off 104 balls)',
          'Win probability estimate: India 68% · Australia 32%',
        ],
        responseMode: 'OFFLINE_SAMPLE',
        honestyNote: 'Offline sample preview; connect to Spring Boot backend for live engine analysis.',
      );
    }
    return AiChatResponseModel(
      conversationId: 'offline-demo',
      title: 'Cricket tactical brief',
      headline: playerName != null && playerName.isNotEmpty
          ? '$playerName tactical overview'
          : 'CrickBro match overview',
      answer:
          'When connected to the CrickBro Spring Boot backend, this companion queries live match states, WinProbabilityService, BowlingAllocationPredictor, and Cricsheet H2H archives.',
      keyFactor: 'Sample context · India vs Australia 2nd ODI.',
      evidenceBullets: const [
        'RRR 5.60 vs CRR 6.49',
        '7 wickets remaining',
      ],
      responseMode: 'OFFLINE_SAMPLE',
      honestyNote: 'Offline sample preview; not generated by an external LLM.',
    );
  }

  Future<void> loadStreamingHub() async {
    try {
      streamingHub = await api.fetchStreamingHub();
    } catch (_) {
      streamingHub = StreamingHubModel(
        liveStreams: const [
          WatchAlongStreamModel(
            matchId: SampleDataRepository.sampleMatchId,
            title: 'India vs Australia',
            subtitle: 'ODI · Watch the chase',
            statusText: 'LIVE · 2nd ODI',
            live: true,
            qualityLabel: 'HD',
            thumbnailKey: 'stadium_night',
          ),
        ],
        upcomingMatches: SampleDataRepository.sampleMatches()
            .where((m) => m.category == 'UPCOMING')
            .toList(),
        highlights: const [
          HighlightClipModel(
            id: 'hl-1',
            title: "Gill's fluent 90",
            category: 'Batting',
            duration: '4:12',
            viewsLabel: '1.8M views',
            thumbnailKey: 'batsman_action',
          ),
          HighlightClipModel(
            id: 'hl-2',
            title: "Maxwell's big hit",
            category: 'Batting',
            duration: '3:48',
            viewsLabel: '521K views',
            thumbnailKey: 'batsman_field',
          ),
        ],
        infrastructureNote:
            'Offline demonstration mode; connect backend + LiveKit SFU for live broadcast streams.',
      );
    }
    notifyListeners();
  }

  Future<void> startFanConnect({
    required String favoriteTeam,
    required String favoriteFormat,
    String? matchId,
    required String topic,
    required String mode,
  }) async {
    fanConnecting = true;
    fanSession = FanSessionModel(
      sessionId: 'searching',
      status: 'SEARCHING',
      peerAlias: 'Searching...',
      sharedInterests: '$favoriteTeam · $favoriteFormat · $topic',
      mode: mode,
      privacyNotice:
          'Other fans do not see your name, email, or profile. Ephemeral session metadata and abuse reports are logged for moderation safety.',
      transportNotice: 'Matching via CrickBro signaling queue...',
      messages: const [],
    );
    notifyListeners();

    try {
      final joined = await api.joinFanConnect(
        clientId: clientId,
        favoriteTeam: favoriteTeam,
        favoriteFormat: favoriteFormat,
        matchId: matchId,
        topic: topic,
        mode: mode,
      );
      fanSession = joined;
      notifyListeners();
      await Future<void>.delayed(const Duration(milliseconds: 900));
      fanSession = await api.fetchFanSession(joined.sessionId);
    } catch (_) {
      await Future<void>.delayed(const Duration(milliseconds: 700));
      fanSession = FanSessionModel(
        sessionId: 'sample-fan-${DateTime.now().millisecondsSinceEpoch}',
        status: 'CONNECTED',
        peerAlias: 'Fan #4821 · $favoriteTeam · $favoriteFormat',
        sharedInterests: '$favoriteTeam · $favoriteFormat · $topic',
        mode: mode,
        privacyNotice:
            'Other fans do not see your name, email, or profile. Ephemeral session metadata and safety reports may be reviewed for moderation.',
        transportNotice:
            'Simulated local peer connection (configure LiveKit/TURN on backend for live WebRTC media).',
        messages: [
          FanChatMessageModel(
            id: 'm1',
            senderAlias: 'Fan #4821',
            body: 'Great chase building up — think India wrap this inside 48 overs?',
            fromPeer: true,
            sentAt: DateTime.now(),
          ),
        ],
      );
    }
    fanConnecting = false;
    notifyListeners();
  }

  Future<void> sendFanConnectMessage(String body) async {
    final s = fanSession;
    if (s == null || body.trim().isEmpty) return;
    if (!s.sessionId.startsWith('sample-')) {
      try {
        fanSession = await api.sendFanMessage(s.sessionId, body.trim());
        notifyListeners();
        return;
      } catch (_) {}
    }
    fanSession = FanSessionModel(
      sessionId: s.sessionId,
      status: s.status,
      peerAlias: s.peerAlias,
      sharedInterests: s.sharedInterests,
      mode: s.mode,
      privacyNotice: s.privacyNotice,
      transportNotice: s.transportNotice,
      messages: [
        ...s.messages,
        FanChatMessageModel(
          id: 'u-${DateTime.now().millisecondsSinceEpoch}',
          senderAlias: 'You',
          body: body.trim(),
          fromPeer: false,
          sentAt: DateTime.now(),
        ),
      ],
    );
    notifyListeners();
  }

  Future<void> nextFanConnection() async {
    final s = fanSession;
    if (s == null) return;
    if (!s.sessionId.startsWith('sample-')) {
      try {
        fanSession = await api.nextFanConnection(s.sessionId);
        notifyListeners();
        return;
      } catch (_) {}
    }
    fanSession = FanSessionModel(
      sessionId: 'sample-fan-${DateTime.now().millisecondsSinceEpoch}',
      status: 'CONNECTED',
      peerAlias: 'Fan #5190 · Cricket Tactician',
      sharedInterests: s.sharedInterests,
      mode: s.mode,
      privacyNotice: s.privacyNotice,
      transportNotice: s.transportNotice,
      messages: [
        FanChatMessageModel(
          id: 'm-next',
          senderAlias: 'Fan #5190',
          body: 'Switched in! Which bowler should bowl the 35th over?',
          fromPeer: true,
          sentAt: DateTime.now(),
        ),
      ],
    );
    notifyListeners();
  }

  Future<void> endFanConnection() async {
    final s = fanSession;
    if (s != null && !s.sessionId.startsWith('sample-')) {
      try {
        await api.leaveFanConnection(s.sessionId);
      } catch (_) {}
    }
    fanSession = null;
    fanConnecting = false;
    notifyListeners();
  }

  Future<void> reportOrBlockFanPeer({
    required bool block,
    required String reason,
  }) async {
    final s = fanSession;
    if (s != null && !s.sessionId.startsWith('sample-')) {
      try {
        if (block) {
          await api.blockFanPeer(s.sessionId, reason);
        } else {
          await api.reportFanPeer(s.sessionId, reason);
        }
      } catch (_) {}
    }
    if (block) {
      fanSession = null;
    }
    notifyListeners();
  }

  void toggleFanMic() {
    fanMicOn = !fanMicOn;
    notifyListeners();
  }

  void toggleFanCamera() {
    fanCameraOn = !fanCameraOn;
    notifyListeners();
  }

  Future<void> loadPreferences() async {
    try {
      preferences = await api.fetchPreferences(clientId);
      notifyListeners();
    } catch (_) {}
  }

  Future<void> updatePreferences(UserPreferenceModel updated) async {
    preferences = updated;
    notifyListeners();
    try {
      preferences = await api.savePreferences(updated);
      notifyListeners();
    } catch (_) {}
  }

  Future<void> loadNotifications() async {
    try {
      notifications = await api.fetchNotifications();
    } catch (_) {
      notifications = const [
        NotificationItemModel(
          id: 'n1',
          title: 'India vs Australia',
          subtitle: 'Kohli brings up his fifty',
          timeLabel: '2 min ago',
          type: 'LIVE',
          matchId: SampleDataRepository.sampleMatchId,
        ),
        NotificationItemModel(
          id: 'n2',
          title: 'Pakistan vs England',
          subtitle: 'Starts in 1 hour',
          timeLabel: '1 hour',
          type: 'FIXTURE',
        ),
        NotificationItemModel(
          id: 'n3',
          title: 'Match intelligence',
          subtitle: 'India win probability is now 68%',
          timeLabel: 'Today',
          type: 'INSIGHT',
          matchId: SampleDataRepository.sampleMatchId,
        ),
      ];
    }
    notifyListeners();
  }

  void markAllNotificationsRead() {
    notifications = notifications.map((n) => n.copyWith(read: true)).toList();
    notifyListeners();
  }
}

class MatchCentreLoadResult {
  final MatchCentreModel centre;
  final List<BallEntryModel> allDeliveries;
  final TacticalIntelligenceReportModel? intelligence;
  final BallInsightReportModel ballInsight;
  final bool isSample;
  final String? notice;

  const MatchCentreLoadResult({
    required this.centre,
    this.allDeliveries = const [],
    this.intelligence,
    required this.ballInsight,
    required this.isSample,
    this.notice,
  });
}
