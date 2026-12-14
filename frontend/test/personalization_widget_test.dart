import 'dart:async';
import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/features/discovery/notifications_screen.dart';
import 'package:crickbro/features/discovery/player_profile_screen.dart';
import 'package:crickbro/features/discovery/settings_screen.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/features/match_centre/match_centre_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  const jsonHeaders = {'content-type': 'application/json; charset=utf-8'};

  AppState buildState(Future<http.Response> Function(http.Request) handler) {
    return AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: MockClient(handler),
        ),
      ),
    );
  }

  Widget wrap(AppState state, Widget child) {
    return ChangeNotifierProvider.value(
      value: state,
      child: MaterialApp(
        theme: CrickTheme.buildLightTheme(),
        home: Scaffold(body: child),
      ),
    );
  }

  testWidgets('PlayerProfileScreen persists Follow/Unfollow and handles 401 honestly',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    var saved = false;
    var rejectNext = false;
    final state = buildState((req) async {
      if (req.url.path == '/api/discovery/players/Virat%20Kohli') {
        return http.Response(
          jsonEncode({
            'name': 'Virat Kohli',
            'canonicalName': 'Virat Kohli',
            'roleSummary': 'Top-order batter',
            'hasArchiveData': true,
            'matches': 10,
            'runs': 400,
            'ballsFaced': 300,
            'average': 50.0,
            'strikeRate': 133.3,
            'fours': 30,
            'sixes': 10,
            'highestScore': 95,
            'wickets': 0,
            'bowlingEconomy': 0.0,
            'recentScores': [],
            'dataSource': 'CRICSHEET_ARCHIVE',
            'status': 'VERIFIED',
            'statusMessage': 'Verified',
            'matchCount': 10,
          }),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/users/saved-players' && req.method == 'POST') {
        if (rejectNext) return http.Response('{"message":"Unauthorized"}', 401);
        saved = true;
        return http.Response(
          jsonEncode({'id': 'sp-1', 'playerName': 'Virat Kohli'}),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path.startsWith('/api/users/saved-players/') && req.method == 'DELETE') {
        saved = false;
        return http.Response('', 204);
      }
      return http.Response('[]', 200, headers: jsonHeaders);
    });

    await tester.pumpWidget(
      wrap(
        state,
        const PlayerProfileScreen(playerName: 'Virat Kohli'),
      ),
    );
    await tester.pumpAndSettle();

    await tester.scrollUntilVisible(
      find.byKey(const Key('follow_player_btn')),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    expect(find.text('Follow player'), findsOneWidget);
    await tester.tap(find.byKey(const Key('follow_player_btn')));
    await tester.pumpAndSettle();
    expect(saved, isTrue);
    expect(find.text('Following player'), findsOneWidget);

    await tester.tap(find.byKey(const Key('follow_player_btn')));
    await tester.pumpAndSettle();
    expect(saved, isFalse);
    await tester.scrollUntilVisible(
      find.byKey(const Key('follow_player_btn')),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
    expect(find.text('Follow player'), findsOneWidget);

    rejectNext = true;
    await tester.tap(find.byKey(const Key('follow_player_btn')));
    await tester.pumpAndSettle();
    expect(find.textContaining('Sign in required'), findsOneWidget);
  });

  testWidgets('MatchCentreScreen persists Save/Unsave with exact source identity',
      (tester) async {
    tester.view.physicalSize = const Size(500, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    String? lastSavedSource;
    String? lastDeletedQuery;
    final state = buildState((req) async {
      if (req.url.path == '/api/replays/m-1') {
        return http.Response('{"message":"Not found"}', 404, headers: jsonHeaders);
      }
      if (req.url.path == '/api/matches/m-1') {
        return http.Response(
          jsonEncode({
            'summary': {
              'matchId': 'm-1',
              'name': 'India vs Australia',
              'format': 'T20',
              'seriesName': 'Local',
              'category': 'LIVE',
              'statusText': 'In Progress',
              'source': 'LOCAL',
              'isLocal': true,
              'teams': [],
            },
            'currentInningsNumber': 1,
            'battingTeam': 'India',
            'bowlingTeam': 'Australia',
            'runs': 50,
            'wickets': 1,
            'legalBalls': 30,
            'overs': '5.0',
            'currentRunRate': 10.0,
            'wicketsRemaining': 9,
            'status': 'LIVE',
            'canModify': false,
            'recentBalls': [],
            'battingCard': [],
            'bowlingCard': [],
          }),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/users/saved-matches' && req.method == 'POST') {
        final body = jsonDecode(req.body) as Map<String, dynamic>;
        lastSavedSource = body['matchSource'] as String?;
        return http.Response(
          jsonEncode({
            'id': 'sm-1',
            'matchId': 'm-1',
            'matchSource': lastSavedSource,
            'title': 'India vs Australia',
          }),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/users/saved-matches/m-1' && req.method == 'DELETE') {
        lastDeletedQuery = req.url.queryParameters['matchSource'];
        return http.Response('', 204);
      }
      return http.Response('{}', 200, headers: jsonHeaders);
    });

    // Pre-populate a LIVE match with the same ID m-1 to verify LOCAL vs LIVE do not merge!
    state.savedMatches = [
      const SavedMatchModel(id: 'sm-live', matchId: 'm-1', matchSource: 'LIVE', title: 'Live M1'),
    ];
    expect(state.isMatchSaved('m-1', 'LIVE'), isTrue);
    expect(state.isMatchSaved('m-1', 'LOCAL'), isFalse);

    await tester.pumpWidget(
      wrap(
        state,
        MatchCentreScreen(
          matchId: 'm-1',
          isLocal: true,
          onOpenPlayer: (_) {},
          onOpenTeam: (_) {},
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.byKey(const Key('match_save_btn')));
    await tester.pumpAndSettle();
    expect(lastSavedSource, 'LOCAL');
    expect(state.isMatchSaved('m-1', 'LOCAL'), isTrue);

    await tester.tap(find.byKey(const Key('match_save_btn')));
    await tester.pumpAndSettle();
    expect(lastDeletedQuery, 'LOCAL');
    expect(state.isMatchSaved('m-1', 'LOCAL'), isFalse);
    expect(state.isMatchSaved('m-1', 'LIVE'), isTrue);
  });

  testWidgets('NotificationsScreen handles 401, pagination, mark-all-read, and stale ordering',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    var mode = '401';
    var markReadCalled = false;
    final state = buildState((req) async {
      if (req.url.path == '/api/discovery/notifications') {
        if (mode == '401') return http.Response('{"message":"Unauthorized"}', 401);
        final page = req.url.queryParameters['page'] ?? '0';
        if (page == '0') {
          return http.Response(
            jsonEncode([
              {
                'id': 'n-1',
                'title': 'Match Alert',
                'body': 'Powerplay complete',
                'category': 'LIVE',
                'read': false,
              }
            ]),
            200,
            headers: {...jsonHeaders, 'X-Page': '0', 'X-Total-Pages': '2'},
          );
        }
        return http.Response(
          jsonEncode([
            {
              'id': 'n-2',
              'title': 'Archive Sync',
              'body': 'Import finished',
              'category': 'INFO',
              'read': true,
            }
          ]),
          200,
          headers: {...jsonHeaders, 'X-Page': '1', 'X-Total-Pages': '2'},
        );
      }
      if (req.url.path == '/api/discovery/notifications/read-all' && req.method == 'PATCH') {
        markReadCalled = true;
        return http.Response(jsonEncode({'updatedCount': 1}), 200, headers: jsonHeaders);
      }
      return http.Response('[]', 200, headers: jsonHeaders);
    });

    await state.loadNotifications();
    await tester.pumpWidget(wrap(state, const NotificationsScreen()));
    await tester.pumpAndSettle();

    expect(find.text('Sign in required to view your notifications.'), findsOneWidget);
    expect(find.text('Sign In'), findsOneWidget);

    mode = '200';
    await tester.tap(find.text('Retry'));
    await tester.pumpAndSettle();

    expect(find.text('Match Alert'), findsOneWidget);
    expect(find.byKey(const Key('notifications_load_more_btn')), findsOneWidget);

    await tester.tap(find.byKey(const Key('notifications_load_more_btn')));
    await tester.pumpAndSettle();
    expect(find.text('Archive Sync'), findsOneWidget);

    await tester.tap(find.byKey(const Key('mark_all_read_btn')));
    await tester.pumpAndSettle();
    expect(markReadCalled, isTrue);
    expect(state.notifications.every((n) => n.read), isTrue);

    // Stale ordering guard test
    final slowFirst = Completer<http.Response>();
    var call = 0;
    final seqState = buildState((req) async {
      call++;
      if (call == 1) return slowFirst.future;
      return http.Response(
        jsonEncode([
          {'id': 'fresh', 'title': 'Fresh', 'body': 'New', 'category': 'INFO', 'read': false}
        ]),
        200,
        headers: jsonHeaders,
      );
    });
    final f1 = seqState.loadNotifications();
    final f2 = seqState.loadNotifications();
    await f2;
    slowFirst.complete(
      http.Response(
        jsonEncode([
          {'id': 'stale', 'title': 'Stale', 'body': 'Old', 'category': 'INFO', 'read': false}
        ]),
        200,
        headers: jsonHeaders,
      ),
    );
    await f1;
    expect(seqState.notifications.length, 1);
    expect(seqState.notifications.first.id, 'fresh');
  });

  testWidgets('HomeScreen Personalized section renders empty state and populated preferences/saved items',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildState((_) async => http.Response('{}', 200, headers: jsonHeaders));
    state.feedStatus = DataFeedStatus.offlineSample;

    await tester.pumpWidget(
      wrap(
        state,
        HomeScreen(
          onOpenMatchCentre: (_) {},
          onOpenMatchPreview: (_) {},
          onOpenSearch: () {},
          onOpenNotifications: () {},
          onOpenSettings: () {},
          onOpenFixtures: () {},
          onOpenSeriesHub: () {},
          onOpenPointsTable: () {},
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.drag(find.byType(ListView).first, const Offset(0, -250));
    await tester.pumpAndSettle();
    expect(find.text('Personalized for you'), findsOneWidget);
    expect(find.byKey(const Key('personalized_empty_card'), skipOffstage: false), findsOneWidget);
    expect(find.text('Set your favorites in Settings', skipOffstage: false), findsOneWidget);

    state.preferences = state.preferences.copyWith(favoriteTeams: ['India']);
    state.savedPlayers = [const SavedPlayerModel(id: 'sp-1', playerName: 'Jasprit Bumrah')];
    state.savedMatches = [
      const SavedMatchModel(id: 'sm-1', matchId: 'm-1', matchSource: 'LOCAL', title: 'IND vs AUS'),
    ];
    state.notifyListeners();
    await tester.pumpAndSettle();

    expect(find.byKey(const Key('personalized_content_card'), skipOffstage: false), findsOneWidget);
    expect(find.text('IND vs AUS', skipOffstage: false), findsOneWidget);
    expect(find.text('Jasprit Bumrah', skipOffstage: false), findsOneWidget);
  });

  testWidgets('SettingsScreen uses searchable canonical picker backed by /api/discovery/search',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    String? searchedQuery;
    final state = buildState((req) async {
      if (req.url.path == '/api/discovery/search') {
        searchedQuery = req.url.queryParameters['q'];
        return http.Response(
          jsonEncode({
            'query': searchedQuery,
            'matches': [],
            'players': [
              {'displayName': 'Shubman Gill'}
            ],
            'teams': ['Gujarat Titans'],
          }),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/preferences' && req.method == 'PUT') {
        return http.Response(req.body, 200, headers: jsonHeaders);
      }
      return http.Response('{}', 200, headers: jsonHeaders);
    });

    await tester.pumpWidget(wrap(state, const SettingsScreen()));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Favorite teams'));
    await tester.pumpAndSettle();

    await tester.enterText(find.byKey(const Key('favorite_search_input')), 'Gujarat');
    await tester.tap(find.byKey(const Key('favorite_search_submit')));
    await tester.pumpAndSettle();

    expect(searchedQuery, 'Gujarat');
    expect(find.text('Gujarat Titans'), findsOneWidget);
    await tester.tap(find.text('Gujarat Titans'));
    await tester.pumpAndSettle();

    expect(state.preferences.favoriteTeams, contains('Gujarat Titans'));
  });

  test('M1: Notification pagination uses X-Page/X-Total-Pages, deduplicates IDs, and preserves unread on mark-all-read failure',
      () async {
    List<Map<String, dynamic>> pageItems(int count, int offset) => List.generate(
          count,
          (i) => {
            'id': 'n-${i + offset}',
            'title': 'Title ${i + offset}',
            'body': 'Body ${i + offset}',
            'category': 'INFO',
            'read': false,
          },
        );

    var totalPagesHeader = '2';
    final state = buildState((req) async {
      if (req.url.path == '/api/discovery/notifications') {
        final page = int.parse(req.url.queryParameters['page'] ?? '0');
        if (page == 0) {
          return http.Response(
            jsonEncode(pageItems(20, 0)),
            200,
            headers: {...jsonHeaders, 'X-Page': '0', 'X-Total-Pages': totalPagesHeader},
          );
        }
        // Page 1 overlaps n-19 as a duplicate ID
        return http.Response(
          jsonEncode(pageItems(2, 19)),
          200,
          headers: {...jsonHeaders, 'X-Page': '1', 'X-Total-Pages': '2'},
        );
      }
      if (req.url.path == '/api/discovery/notifications/read-all') {
        return http.Response('{"message":"Server error"}', 500);
      }
      return http.Response('[]', 200, headers: jsonHeaders);
    });

    // Exactly 20 items with X-Total-Pages: 1 -> hasMore == false (no unnecessary empty page request)
    totalPagesHeader = '1';
    await state.loadNotifications();
    expect(state.notifications.length, 20);
    expect(state.notificationsHasMore, isFalse);

    // Exactly 20 items with X-Total-Pages: 2 -> hasMore == true; page 1 deduplicates n-19
    totalPagesHeader = '2';
    await state.loadNotifications();
    expect(state.notificationsHasMore, isTrue);
    await state.loadNotifications(loadMore: true);
    expect(state.notifications.length, 21);
    expect(state.notifications.map((n) => n.id).toSet().length, 21);
    expect(state.notificationsHasMore, isFalse);

    // Mark-all-read failure leaves notifications unread
    final ok = await state.markAllNotificationsRead();
    expect(ok, isFalse);
    expect(state.engagementActionError, isNotNull);
    expect(state.notifications.every((n) => !n.read), isTrue);
  });

  test('M2: signOut, handleUnauthorized, and account switch isolate user-scoped state and discard stale responses',
      () async {
    final savedCompleter = Completer<http.Response>();
    final notifCompleter = Completer<http.Response>();
    var activeUser = 'A';

    final state = buildState((req) async {
      if (req.url.path == '/api/users/saved-matches') {
        if (activeUser == 'A') return savedCompleter.future;
        return http.Response(
          jsonEncode([
            {'id': 'sm-b', 'matchId': 'm-b', 'matchSource': 'LIVE', 'title': 'User B Match'}
          ]),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/users/saved-players') {
        if (activeUser == 'A') {
          return http.Response(
            jsonEncode([
              {'id': 'sp-a', 'playerName': 'User A Player'}
            ]),
            200,
            headers: jsonHeaders,
          );
        }
        return http.Response(
          jsonEncode([
            {'id': 'sp-b', 'playerName': 'User B Player'}
          ]),
          200,
          headers: jsonHeaders,
        );
      }
      if (req.url.path == '/api/discovery/notifications') {
        if (activeUser == 'A') return notifCompleter.future;
        return http.Response(
          jsonEncode([
            {'id': 'n-b', 'title': 'User B Alert', 'body': 'B', 'category': 'INFO', 'read': false}
          ]),
          200,
          headers: {...jsonHeaders, 'X-Page': '0', 'X-Total-Pages': '1'},
        );
      }
      if (req.url.path == '/api/preferences') {
        return http.Response(
          jsonEncode({
            'clientId': activeUser,
            'displayName': 'User $activeUser',
            'email': '$activeUser@test.app',
            'favoriteTeams': activeUser == 'A' ? ['Team A'] : ['Team B'],
            'favoritePlayers': [],
            'notificationsEnabled': true,
            'streamingQuality': 'Auto HD',
            'dataSaver': false,
          }),
          200,
          headers: jsonHeaders,
        );
      }
      return http.Response('[]', 200, headers: jsonHeaders);
    });

    // 1 & 2: Pending saved-entity and notification requests under User A, then signOut before completion
    state.setAuthSession(const AuthSession(
      accessToken: 'tok-a',
      refreshToken: 'ref-a',
      userId: 'user-a',
      email: 'a@test.app',
    ));
    await state.signOut();
    savedCompleter.complete(
      http.Response(
        jsonEncode([
          {'id': 'sm-a', 'matchId': 'm-a', 'matchSource': 'LIVE', 'title': 'User A Match'}
        ]),
        200,
        headers: jsonHeaders,
      ),
    );
    notifCompleter.complete(
      http.Response(
        jsonEncode([
          {'id': 'n-a', 'title': 'User A Alert', 'body': 'A', 'category': 'INFO', 'read': false}
        ]),
        200,
        headers: {...jsonHeaders, 'X-Page': '0', 'X-Total-Pages': '1'},
      ),
    );
    await Future<void>.delayed(Duration.zero);
    expect(state.savedMatches, isEmpty);
    expect(state.savedPlayers, isEmpty);
    expect(state.notifications, isEmpty);
    expect(state.preferences.favoriteTeams, isEmpty);

    // 3: Account A -> Account B switch clears A's data and loads B's data
    activeUser = 'B';
    state.savedMatches = [
      const SavedMatchModel(id: 'sm-a', matchId: 'm-a', matchSource: 'LIVE', title: 'User A Match')
    ];
    state.setAuthSession(const AuthSession(
      accessToken: 'tok-b',
      refreshToken: 'ref-b',
      userId: 'user-b',
      email: 'b@test.app',
    ));
    await Future<void>.delayed(const Duration(milliseconds: 50));
    expect(state.savedMatches.map((m) => m.matchId), ['m-b']);
    expect(state.savedPlayers.map((p) => p.playerName), ['User B Player']);
    expect(state.notifications.map((n) => n.id), ['n-b']);
    expect(state.preferences.favoriteTeams, ['Team B']);

    // 4: handleUnauthorized clears all user-scoped state
    await state.handleUnauthorized();
    expect(state.isAuthenticated, isFalse);
    expect(state.authRequiredPrompt, isTrue);
    expect(state.savedMatches, isEmpty);
    expect(state.savedPlayers, isEmpty);
    expect(state.notifications, isEmpty);
    expect(state.preferences.favoriteTeams, isEmpty);
  });
}
