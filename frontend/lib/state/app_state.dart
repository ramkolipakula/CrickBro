import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/mock/sample_data_repository.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/data/repositories/user_engagement_repository.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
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
  final SupabaseAuthService? authService;
  UserEngagementRepository? _engagementRepo;

  UserEngagementRepository get engagementRepo =>
      _engagementRepo ??= UserEngagementRepository(api.client);

  AuthSession? _authSession;
  bool authRequiredPrompt = false;
  int _sessionEpoch = 0;

  AppState({
    required this.api,
    this.authService,
  });

  bool get isAuthenticated => _authSession != null && _authSession!.accessToken.isNotEmpty;
  String? get accessToken => _authSession?.accessToken;
  String get clientId => _authSession?.userId ?? '';
  String? get currentUserEmail => _authSession?.email;

  void setAuthSession(AuthSession? session) {
    final prevUserId = _authSession?.userId;
    final nextUserId = session?.userId;
    _authSession = session;
    if (session != null) {
      authRequiredPrompt = false;
    }
    if (prevUserId != nextUserId) {
      _clearUserScopedState();
      if (session != null && session.accessToken.isNotEmpty) {
        loadPreferences();
        loadSavedEntities();
        loadNotifications();
        loadAiConversations();
      }
    }
    notifyListeners();
  }

  Future<void> handleUnauthorized() async {
    _authSession = null;
    authRequiredPrompt = true;
    _clearUserScopedState();
    await authService?.signOut();
    notifyListeners();
  }

  Future<void> signOut() async {
    _authSession = null;
    authRequiredPrompt = false;
    _clearUserScopedState();
    await authService?.signOut();
    notifyListeners();
  }

  void _clearUserScopedState() {
    ++_sessionEpoch;
    ++_savedSeq;
    ++_notificationsSeq;
    ++_preferencesSeq;
    ++_aiRequestSeq;
    preferences = const UserPreferenceModel(
      clientId: '',
      displayName: 'Guest',
      email: '',
      favoriteTeams: [],
      favoritePlayers: [],
      notificationsEnabled: true,
      streamingQuality: 'Auto HD',
      dataSaver: false,
    );
    preferencesError = null;
    savedMatches = [];
    savedPlayers = [];
    savedEntitiesLoading = false;
    savedEntitiesError = null;
    engagementActionError = null;
    notifications = [];
    notificationsLoading = false;
    notificationsError = null;
    notificationsUnauthorized = false;
    notificationsHasMore = false;
    _notificationsPage = 0;
    aiConversations = [];
    activeConversationId = null;
    activeChatMessages = [];
    aiError = null;
    aiErrorStatusCode = null;
    aiHistoryError = null;
    aiHonestyNote = null;
    aiBusy = false;
  }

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
  String? reelsError;
  String? lastActionError;
  String reelsTab = 'for_you';
  String reelsCategory = 'ALL';
  String reelsQuery = '';

  List<AiConversationSummaryModel> aiConversations = [];
  String? activeConversationId;
  List<AiMessageModel> activeChatMessages = [];
  bool aiBusy = false;
  String? aiHonestyNote;
  String? aiError;
  int? aiErrorStatusCode;
  String? aiHistoryError;
  int _aiRequestSeq = 0;
  String? _aiLastPrompt;
  String? _aiLastMatchId;
  String? _aiLastMatchSource;
  String? _aiLastPlayerName;
  String? _aiLastBowlerName;

  StreamingHubModel? streamingHub;
  bool streamingHubLoading = false;
  String? streamingHubError;
  FanSessionModel? fanSession;
  bool fanConnecting = false;
  bool fanMicOn = true;
  bool fanCameraOn = true;

  List<NotificationItemModel> notifications = [];
  String? notificationsError;
  bool notificationsLoading = false;
  bool notificationsUnauthorized = false;
  bool notificationsHasMore = false;
  int _notificationsPage = 0;
  int _notificationsSeq = 0;
  List<SavedMatchModel> savedMatches = [];
  List<SavedPlayerModel> savedPlayers = [];
  bool savedEntitiesLoading = false;
  String? savedEntitiesError;
  String? engagementActionError;
  int _savedSeq = 0;
  String? preferencesError;
  int _preferencesSeq = 0;
  String? streamingError;
  UserPreferenceModel preferences = const UserPreferenceModel(
    clientId: '',
    displayName: 'Guest',
    email: '',
    favoriteTeams: [],
    favoritePlayers: [],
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
      if (isAuthenticated) ...[
        loadPreferences(),
        loadSavedEntities(),
        loadNotifications(),
        loadAiConversations(),
      ],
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
      liveMatches = [];
      upcomingMatches = [];
      completedMatches = [];
      localArchiveMatches = [];
      freshnessStatus = 'ERROR';
      statusNotice = 'Unable to reach CrickBro backend: $e';
      feedStatus = DataFeedStatus.error;
    }
    notifyListeners();
  }

  void enterDemoPreviewMode() {
    final samples = SampleDataRepository.sampleMatches();
    liveMatches = samples.where((m) => m.category == 'LIVE').toList();
    upcomingMatches = samples.where((m) => m.category == 'UPCOMING').toList();
    completedMatches = samples.where((m) => m.category == 'COMPLETED').toList();
    localArchiveMatches = [];
    freshnessStatus = 'OFFLINE_SAMPLE';
    statusNotice = 'Demo Preview mode · Showing labeled sample matches.';
    feedStatus = DataFeedStatus.offlineSample;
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
        ballInsight: insight,
        isSample: false,
      );
    } catch (e) {
      return MatchCentreLoadResult(
        centre: null,
        allDeliveries: const [],
        intelligence: null,
        ballInsight: null,
        isSample: false,
        errorMessage: 'Unable to load match $matchId: $e',
      );
    }
  }

  Future<void> loadReels({String? tab, String? category, String? query}) async {
    if (tab != null) reelsTab = tab;
    if (category != null) reelsCategory = category;
    if (query != null) reelsQuery = query;
    reelsLoading = true;
    reelsError = null;
    notifyListeners();
    try {
      reels = await api.fetchReels(
        tab: reelsTab,
        category: reelsCategory == 'ALL' ? null : reelsCategory,
        query: reelsQuery,
        clientId: clientId,
      );
    } catch (e) {
      if (feedStatus == DataFeedStatus.offlineSample) {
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
      } else {
        reelsError = 'Unable to load reels: $e';
      }
    }
    reelsLoading = false;
    notifyListeners();
  }

  Future<void> toggleLikeReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    final previous = reels[idx];
    reels[idx] = reel.copyWith(
      liked: !reel.liked,
      likesCount: (reel.likesCount + (!reel.liked ? 1 : -1)).clamp(0, 99999999),
    );
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.toggleLikeReel(reel.id, clientId);
        lastActionError = null;
      } catch (e) {
        reels[idx] = previous;
        lastActionError = 'Could not update like: $e';
      }
      notifyListeners();
    }
  }

  Future<void> toggleSaveReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    final previous = reels[idx];
    reels[idx] = reel.copyWith(saved: !reel.saved);
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.toggleSaveReel(reel.id, clientId);
        lastActionError = null;
      } catch (e) {
        reels[idx] = previous;
        lastActionError = 'Could not update save: $e';
      }
      notifyListeners();
    }
  }

  Future<void> shareReel(ReelModel reel) async {
    final idx = reels.indexWhere((r) => r.id == reel.id);
    if (idx < 0) return;
    final previous = reels[idx];
    reels[idx] = reel.copyWith(sharesCount: reel.sharesCount + 1);
    notifyListeners();
    if (!reel.id.startsWith('sample-')) {
      try {
        reels[idx] = await api.shareReel(reel.id, clientId);
        lastActionError = null;
      } catch (e) {
        reels[idx] = previous;
        lastActionError = 'Could not share reel: $e';
      }
      notifyListeners();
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
      aiHistoryError = null;
      aiConversations = await api.fetchAiConversations();
      notifyListeners();
    } catch (ex) {
      aiHistoryError = _formatAiError(ex, forHistory: true);
      notifyListeners();
    }
  }

  Future<void> openAiConversation(String conversationId) async {
    final seq = ++_aiRequestSeq;
    activeConversationId = conversationId;
    aiError = null;
    aiErrorStatusCode = null;
    aiBusy = true;
    notifyListeners();
    try {
      final msgs = await api.fetchAiMessages(conversationId);
      if (seq != _aiRequestSeq) return;
      activeChatMessages = msgs;
    } catch (ex) {
      if (seq != _aiRequestSeq) return;
      aiError = _formatAiError(ex);
      aiErrorStatusCode = ex is ApiException ? ex.statusCode : null;
    }
    aiBusy = false;
    notifyListeners();
  }

  void startNewAiConversation() {
    ++_aiRequestSeq;
    activeConversationId = null;
    activeChatMessages = [];
    aiError = null;
    aiErrorStatusCode = null;
    aiHonestyNote = null;
    aiBusy = false;
    notifyListeners();
  }

  void clearAiError() {
    if (aiError == null && aiErrorStatusCode == null) return;
    aiError = null;
    aiErrorStatusCode = null;
    notifyListeners();
  }

  Future<AiChatResponseModel?> retryLastAiMessage() async {
    final prompt = _aiLastPrompt;
    if (prompt == null || prompt.trim().isEmpty) return null;
    return sendAiMessage(
      prompt: prompt,
      matchId: _aiLastMatchId,
      matchSource: _aiLastMatchSource,
      playerName: _aiLastPlayerName,
      bowlerName: _aiLastBowlerName,
      appendUserBubble: false,
    );
  }

  Future<AiChatResponseModel?> sendAiMessage({
    required String prompt,
    String? matchId,
    String? matchSource,
    String? playerName,
    String? bowlerName,
    bool appendUserBubble = true,
  }) async {
    final seq = ++_aiRequestSeq;
    _aiLastPrompt = prompt;
    _aiLastMatchId = matchId;
    _aiLastMatchSource = matchSource;
    _aiLastPlayerName = playerName;
    _aiLastBowlerName = bowlerName;

    aiBusy = true;
    aiError = null;
    aiErrorStatusCode = null;
    if (appendUserBubble) {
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
    }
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
      if (seq != _aiRequestSeq) return resp;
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
          citations: resp.citations,
          responseMode: resp.responseMode,
          isHistoricalMessage: false,
        ),
      ];
      await loadAiConversations();
      if (seq != _aiRequestSeq) return resp;
      aiBusy = false;
      notifyListeners();
      return resp;
    } catch (ex) {
      if (seq != _aiRequestSeq) return null;
      aiError = _formatAiError(ex);
      aiErrorStatusCode = ex is ApiException ? ex.statusCode : null;
      aiBusy = false;
      notifyListeners();
      return null;
    }
  }

  String _formatAiError(Object ex, {bool forHistory = false}) {
    if (ex is ApiException) {
      if (ex.statusCode == 401) {
        return 'Sign in required to access CrickBro AI.';
      }
      if (ex.statusCode == 403) {
        return 'Access denied for this conversation or private match.';
      }
      if (ex.statusCode == 429) {
        return 'Rate limit reached (HTTP 429). Please wait a moment and retry.';
      }
      if (ex.statusCode != null && ex.statusCode! >= 500) {
        return 'CrickBro AI service is temporarily unavailable (HTTP ${ex.statusCode}).';
      }
      if (ex.isNetworkError) {
        return 'Network error while contacting CrickBro AI. Check your connection and retry.';
      }
      return ex.message;
    }
    return forHistory
        ? 'Unable to load saved conversations. Retry shortly.'
        : 'Unable to reach CrickBro AI. Please retry.';
  }

  Future<void> loadStreamingHub() async {
    streamingHubLoading = true;
    streamingHubError = null;
    notifyListeners();
    try {
      streamingHub = await api.fetchStreamingHub();
    } catch (e) {
      if (feedStatus == DataFeedStatus.offlineSample) {
        streamingHub = StreamingHubModel(
          liveStreams: const [
            WatchAlongStreamModel(
              matchId: SampleDataRepository.sampleMatchId,
              title: 'India vs Australia (Sample)',
              subtitle: 'Demo Preview · Not a live broadcast',
              statusText: 'SAMPLE PREVIEW',
              live: false,
              qualityLabel: 'DEMO',
              thumbnailKey: 'stadium_night',
            ),
          ],
          upcomingMatches: SampleDataRepository.sampleMatches()
              .where((m) => m.category == 'UPCOMING')
              .toList(),
          highlights: const [
            HighlightClipModel(
              id: 'hl-1',
              title: "Sample batting highlight",
              category: 'Demo',
              duration: '4:12',
              viewsLabel: 'Demo preview',
              thumbnailKey: 'batsman_action',
            ),
          ],
          infrastructureNote:
              'Demo Preview mode · Labeled sample items only. Connect backend + LiveKit SFU for live streams.',
        );
      } else {
        streamingHub = null;
        streamingHubError = 'Unable to load streaming hub: $e';
      }
    }
    streamingHubLoading = false;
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
    final epoch = _sessionEpoch;
    final seq = ++_preferencesSeq;
    preferencesError = null;
    try {
      final loaded = await api.fetchPreferences(clientId);
      if (epoch != _sessionEpoch || seq != _preferencesSeq) return;
      preferences = loaded;
      notifyListeners();
    } catch (e) {
      if (epoch != _sessionEpoch || seq != _preferencesSeq) return;
      preferencesError = _formatEngagementError(e);
      notifyListeners();
    }
  }

  Future<bool> updatePreferences(UserPreferenceModel updated) async {
    final epoch = _sessionEpoch;
    final seq = ++_preferencesSeq;
    final previous = preferences;
    preferencesError = null;
    preferences = updated;
    notifyListeners();
    try {
      final saved = await api.savePreferences(updated);
      if (epoch != _sessionEpoch || seq != _preferencesSeq) return false;
      preferences = saved;
      notifyListeners();
      return true;
    } catch (e) {
      if (epoch != _sessionEpoch || seq != _preferencesSeq) return false;
      preferences = previous;
      preferencesError = _formatEngagementError(e);
      notifyListeners();
      return false;
    }
  }

  bool isMatchSaved(String matchId, String matchSource) {
    final normalizedSource = matchSource.trim().toUpperCase();
    return savedMatches.any(
      (m) => m.matchId == matchId && m.matchSource.toUpperCase() == normalizedSource,
    );
  }

  bool isPlayerFollowed(String playerName) {
    final normalized = playerName.trim().toLowerCase();
    if (normalized.isEmpty) return false;
    return savedPlayers.any((p) => p.playerName.trim().toLowerCase() == normalized);
  }

  Future<void> loadSavedEntities() async {
    final epoch = _sessionEpoch;
    final seq = ++_savedSeq;
    savedEntitiesLoading = true;
    savedEntitiesError = null;
    notifyListeners();
    try {
      final results = await Future.wait([
        engagementRepo.fetchSavedMatches(),
        engagementRepo.fetchSavedPlayers(),
      ]);
      if (epoch != _sessionEpoch || seq != _savedSeq) return;
      savedMatches = results[0] as List<SavedMatchModel>;
      savedPlayers = results[1] as List<SavedPlayerModel>;
    } catch (e) {
      if (epoch != _sessionEpoch || seq != _savedSeq) return;
      if (e is ApiException && e.statusCode == 401) {
        savedMatches = [];
        savedPlayers = [];
        savedEntitiesError = 'Sign in to sync saved matches and followed players.';
      } else {
        savedEntitiesError = _formatEngagementError(e);
      }
    }
    savedEntitiesLoading = false;
    notifyListeners();
  }

  Future<bool> toggleSaveMatch({
    required String matchId,
    required String matchSource,
    String? title,
  }) async {
    engagementActionError = null;
    final normalizedSource = matchSource.trim().toUpperCase();
    // Sample Demo Preview items must never persist into real user records or call authenticated APIs.
    if (matchId.startsWith('sample-') || normalizedSource == 'SAMPLE_DEMO') {
      engagementActionError = 'Sample demo matches cannot be saved to your account.';
      notifyListeners();
      return false;
    }
    final currentlySaved = isMatchSaved(matchId, normalizedSource);
    try {
      if (currentlySaved) {
        await engagementRepo.removeSavedMatch(
          matchId: matchId,
          matchSource: normalizedSource,
        );
        savedMatches = savedMatches
            .where((m) =>
                !(m.matchId == matchId &&
                    m.matchSource.toUpperCase() == normalizedSource))
            .toList();
      } else {
        final saved = await engagementRepo.saveMatch(
          matchId: matchId,
          matchSource: normalizedSource,
          title: title,
        );
        savedMatches = [
          saved,
          ...savedMatches.where((m) =>
              !(m.matchId == saved.matchId &&
                  m.matchSource.toUpperCase() == saved.matchSource.toUpperCase())),
        ];
      }
      notifyListeners();
      return true;
    } catch (e) {
      engagementActionError = _formatEngagementError(e);
      notifyListeners();
      return false;
    }
  }

  Future<bool> toggleFollowPlayer(String playerName) async {
    engagementActionError = null;
    final cleanName = playerName.trim();
    if (cleanName.isEmpty) return false;
    final currentlyFollowed = isPlayerFollowed(cleanName);
    try {
      if (currentlyFollowed) {
        await engagementRepo.removeSavedPlayer(cleanName);
        savedPlayers = savedPlayers
            .where((p) => p.playerName.trim().toLowerCase() != cleanName.toLowerCase())
            .toList();
      } else {
        final saved = await engagementRepo.savePlayer(cleanName);
        savedPlayers = [
          saved,
          ...savedPlayers.where(
              (p) => p.playerName.trim().toLowerCase() != cleanName.toLowerCase()),
        ];
      }
      notifyListeners();
      return true;
    } catch (e) {
      engagementActionError = _formatEngagementError(e);
      notifyListeners();
      return false;
    }
  }

  Future<void> loadNotifications({bool loadMore = false}) async {
    final epoch = _sessionEpoch;
    final seq = ++_notificationsSeq;
    final nextPage = loadMore ? _notificationsPage + 1 : 0;
    notificationsLoading = true;
    if (!loadMore) {
      notificationsError = null;
      notificationsUnauthorized = false;
    }
    notifyListeners();
    try {
      final res = await engagementRepo.fetchNotifications(page: nextPage, size: 20);
      if (epoch != _sessionEpoch || seq != _notificationsSeq) return;
      _notificationsPage = nextPage;
      if (loadMore) {
        final existingIds = notifications.map((n) => n.id).toSet();
        final fresh = res.items.where((n) => !existingIds.contains(n.id));
        notifications = [...notifications, ...fresh];
      } else {
        final seen = <String>{};
        notifications = res.items.where((n) => seen.add(n.id)).toList();
      }
      notificationsHasMore = res.hasMore;
      notificationsUnauthorized = false;
      notificationsError = null;
    } catch (e) {
      if (epoch != _sessionEpoch || seq != _notificationsSeq) return;
      if (e is ApiException && e.statusCode == 401) {
        notificationsUnauthorized = true;
        notificationsError = 'Sign in required to view your notifications.';
        if (!loadMore) {
          notifications = [];
          notificationsHasMore = false;
        }
      } else {
        notificationsError = _formatEngagementError(e);
      }
    }
    notificationsLoading = false;
    notifyListeners();
  }

  Future<bool> markAllNotificationsRead() async {
    engagementActionError = null;
    try {
      await engagementRepo.markAllNotificationsRead();
      notifications = notifications.map((n) => n.copyWith(read: true)).toList();
      notifyListeners();
      return true;
    } catch (e) {
      engagementActionError = _formatEngagementError(e);
      notifyListeners();
      return false;
    }
  }

  String _formatEngagementError(Object e) {
    if (e is ApiException) {
      if (e.statusCode == 401) {
        return 'Sign in required to save or manage this item.';
      }
      if (e.statusCode == 403) {
        return 'You do not have permission to access this item.';
      }
      if (e.statusCode == 429) {
        return 'Rate limit reached. Please wait a moment and retry.';
      }
      if (e.statusCode != null && e.statusCode! >= 500) {
        return 'Server error (HTTP ${e.statusCode}). Please retry.';
      }
      if (e.isNetworkError) {
        return 'Network error. Check your connection and retry.';
      }
      return e.message;
    }
    return 'Unable to complete request. Please retry.';
  }
}

class MatchCentreLoadResult {
  final MatchCentreModel? centre;
  final List<BallEntryModel> allDeliveries;
  final TacticalIntelligenceReportModel? intelligence;
  final BallInsightReportModel? ballInsight;
  final bool isSample;
  final String? notice;
  final String? errorMessage;

  const MatchCentreLoadResult({
    required this.centre,
    this.allDeliveries = const [],
    this.intelligence,
    this.ballInsight,
    required this.isSample,
    this.notice,
    this.errorMessage,
  });
}
