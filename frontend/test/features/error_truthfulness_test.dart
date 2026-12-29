import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/features/streaming/streaming_screen.dart';
import 'package:crickbro/main.dart' show createAppState;
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  test('AppState.refreshHomeDashboard sets DataFeedStatus.error on HTTP 503', () async {
    final mockClient = MockClient((_) async => http.Response('Service Unavailable', 503));
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    await state.refreshHomeDashboard();

    expect(state.feedStatus, DataFeedStatus.error);
    expect(state.allMatches, isEmpty);
    expect(state.statusNotice, contains('Unable to reach CrickBro backend'));

    state.enterDemoPreviewMode();
    expect(state.feedStatus, DataFeedStatus.offlineSample);
    expect(state.allMatches, isNotEmpty);
  });

  test('AppState.loadMatchCentre returns errorMessage on HTTP 503 for real match', () async {
    final mockClient = MockClient((_) async => http.Response('Service Unavailable', 503));
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    final result = await state.loadMatchCentre(matchId: 'live-1', isLocal: false);

    expect(result.centre, isNull);
    expect(result.isSample, isFalse);
    expect(result.errorMessage, isNotNull);
  });

  testWidgets('HomeScreen renders error banner and Demo Preview action on HTTP 503', (tester) async {
    final mockClient = MockClient((_) async => http.Response('Service Unavailable', 503));
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);
    await state.refreshHomeDashboard();

    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: Scaffold(
            body: HomeScreen(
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
        ),
      ),
    );
    await tester.pump();

    expect(find.text('Demo Preview'), findsOneWidget);
    expect(find.textContaining('Unable to reach CrickBro backend'), findsOneWidget);
  });

  test('AppState.loadStreamingHub surfaces error instead of fake live streams on HTTP 503', () async {
    final mockClient = MockClient((_) async => http.Response('Service Unavailable', 503));
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    await state.loadStreamingHub();

    expect(state.streamingHub, isNull);
    expect(state.streamingHubError, contains('Unable to load streaming hub'));
  });

  test('Guest AppState.initialize() does not call authenticated-only endpoints (AUD-H2)', () async {
    final requestedPaths = <String>[];
    final mockClient = MockClient((req) async {
      requestedPaths.add(req.url.path);
      return http.Response('{"configured":false,"providerName":"cricketdata","freshnessStatus":"UNCONFIGURED","liveMatches":[],"upcomingMatches":[],"recentMatches":[]}', 200);
    });
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    await state.initialize();

    expect(requestedPaths, isNot(contains('/api/preferences')));
    expect(requestedPaths, isNot(contains('/api/users/saved-matches')));
    expect(requestedPaths, isNot(contains('/api/users/saved-players')));
    expect(requestedPaths, isNot(contains('/api/discovery/notifications')));
    expect(requestedPaths, isNot(contains('/api/ai/conversations')));
  });

  test('Authenticated setAuthSession() loads preferences, saved entities, notifications, and AI conversations (AUD-H2)', () async {
    final requestedPaths = <String>[];
    final mockClient = MockClient((req) async {
      requestedPaths.add(req.url.path);
      if (req.url.path == '/api/preferences') {
        return http.Response('{"clientId":"u1","displayName":"Tester","favoriteTeams":[],"favoritePlayers":[],"notificationsEnabled":true,"streamingQuality":"Auto HD","dataSaver":false}', 200);
      }
      return http.Response('[]', 200);
    });
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    state.setAuthSession(const AuthSession(
      accessToken: 'test-token-only',
      refreshToken: 'refresh-token-only',
      userId: '00000000-0000-0000-0000-000000000099',
      email: 'tester@example.com',
    ));
    await Future<void>.delayed(const Duration(milliseconds: 50));

    expect(requestedPaths, contains('/api/preferences'));
    expect(requestedPaths, contains('/api/users/saved-matches'));
    expect(requestedPaths, contains('/api/users/saved-players'));
    expect(requestedPaths, contains('/api/discovery/notifications'));
    expect(requestedPaths, contains('/api/ai/conversations'));
  });

  testWidgets('StreamingScreen Watch Live renders honest empty state when highlights are empty (AUD-H2)', (tester) async {
    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/streaming/hub') {
        return http.Response(
          '{"liveStreams":[],"upcomingMatches":[],"highlights":[],"infrastructureNote":"LiveKit required"}',
          200,
        );
      }
      return http.Response('[]', 200);
    });
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);
    await state.loadStreamingHub();

    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: StreamingScreen(
            onOpenStreamPlayer: (_) {},
            onOpenHighlights: () {},
          ),
        ),
      ),
    );
    await tester.tap(find.text('Watch Live'));
    await tester.pumpAndSettle();

    expect(find.text('No match highlights published'), findsOneWidget);
    expect(find.textContaining('LiveKit'), findsWidgets);
  });

  test('createAppState wires SupabaseAuthService, Bearer header, and 401 handler (DEF-018)', () async {
    TestWidgetsFlutterBinding.ensureInitialized();
    FlutterSecureStorage.setMockInitialValues({});
    String? seenAuthHeader;
    var return401 = false;
    final mockClient = MockClient((req) async {
      seenAuthHeader = req.headers['Authorization'];
      if (return401) {
        return http.Response('{"message":"Expired"}', 401);
      }
      return http.Response('[]', 200);
    });

    final unconfigured = createAppState(
      const ApiConfig(baseUrl: 'http://localhost:8080'),
      httpClient: mockClient,
    );
    expect(unconfigured.authService, isNull);

    final configured = createAppState(
      const ApiConfig(
        baseUrl: 'http://localhost:8080',
        supabaseUrl: 'http://127.0.0.1:18082',
        supabaseAnonKey: 'local-test-anon-key',
      ),
      httpClient: mockClient,
    );
    expect(configured.authService, isNotNull);

    configured.setAuthSession(const AuthSession(
      accessToken: 'def018-jwt-token',
      refreshToken: 'def018-refresh',
      userId: '00000000-0000-0000-0000-000000000180',
      email: 'def018@example.com',
    ));
    await Future<void>.delayed(const Duration(milliseconds: 50));
    expect(seenAuthHeader, equals('Bearer def018-jwt-token'));

    return401 = true;
    await configured.loadNotifications();
    await Future<void>.delayed(const Duration(milliseconds: 50));
    expect(configured.isAuthenticated, isFalse);
    expect(configured.authRequiredPrompt, isTrue);
  });

  test('SupabaseAuthService.refreshSession rotates session and fails closed on HTTP 401', () async {
    TestWidgetsFlutterBinding.ensureInitialized();
    FlutterSecureStorage.setMockInitialValues({});
    var failRefresh = false;
    final mockClient = MockClient((req) async {
      expect(req.url.queryParameters['grant_type'], equals('refresh_token'));
      if (failRefresh) {
        return http.Response('{"error_description":"Invalid refresh token"}', 401);
      }
      return http.Response(
        '{"access_token":"rotated-jwt","refresh_token":"rotated-refresh","user":{"id":"u-1","email":"op@example.com"}}',
        200,
      );
    });
    final service = SupabaseAuthService(
      config: const ApiConfig(
        baseUrl: 'http://localhost:8080',
        supabaseUrl: 'http://127.0.0.1:18082',
        supabaseAnonKey: 'local-anon',
      ),
      httpClient: mockClient,
    );

    final refreshed = await service.refreshSession('old-refresh');
    expect(refreshed.accessToken, equals('rotated-jwt'));
    expect(refreshed.refreshToken, equals('rotated-refresh'));
    final restored = await service.restoreSession();
    expect(restored?.accessToken, equals('rotated-jwt'));

    failRefresh = true;
    await expectLater(
      () => service.refreshSession('bad-refresh'),
      throwsA(isA<AuthException>()),
    );
  });

  testWidgets('HomeScreen hides Demo Preview when live backend is connected', (tester) async {
    final mockClient = MockClient((req) async {
      if (req.url.path == '/api/live-matches/dashboard') {
        return http.Response(
          '{"configured":true,"providerName":"cricketdata","freshnessStatus":"FRESH","liveMatches":[],"upcomingMatches":[],"recentMatches":[]}',
          200,
        );
      }
      return http.Response('[]', 200);
    });
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);
    await state.refreshHomeDashboard();

    await tester.pumpWidget(
      ChangeNotifierProvider<AppState>.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: Scaffold(
            body: HomeScreen(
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
        ),
      ),
    );
    await tester.pump();

    expect(state.feedStatus, DataFeedStatus.liveBackend);
    expect(find.text('Demo Preview'), findsNothing);
  });

  test('Demo Preview loads labeled samples offline, makes zero backend calls for sample match, blocks save writes, and recovers on refresh', () async {
    var backendAvailable = false;
    final requests = <String>[];
    final mockClient = MockClient((req) async {
      requests.add('${req.method} ${req.url.path}');
      if (!backendAvailable) {
        return http.Response('Service Unavailable', 503);
      }
      if (req.url.path == '/api/live-matches/dashboard') {
        return http.Response(
          '{"configured":true,"providerName":"cricketdata","freshnessStatus":"FRESH","liveMatches":[],"upcomingMatches":[],"recentMatches":[]}',
          200,
        );
      }
      return http.Response('[]', 200);
    });
    final api = CrickbroApiService(ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient));
    final state = AppState(api: api);

    await state.refreshHomeDashboard();
    expect(state.feedStatus, DataFeedStatus.error);
    requests.clear();

    // Enter Demo Preview -> labeled sample matches only
    state.enterDemoPreviewMode();
    expect(state.feedStatus, DataFeedStatus.offlineSample);
    expect(state.localArchiveMatches, isEmpty);
    expect(state.allMatches, isNotEmpty);
    expect(state.allMatches.every((m) => m.isSample && m.dataSource == 'SAMPLE_DEMO'), isTrue);

    // Loading a sample match centre must NOT call the backend
    final mc = await state.loadMatchCentre(matchId: 'sample-ind-aus-odi2', isLocal: false);
    expect(mc.isSample, isTrue);
    expect(mc.centre, isNotNull);
    expect(requests, isEmpty);

    // Demo matches must NEVER persist to user account records (even if authenticated)
    final savedOk = await state.toggleSaveMatch(
      matchId: 'sample-ind-aus-odi2',
      matchSource: 'SAMPLE_DEMO',
      title: 'India vs Australia',
    );
    expect(savedOk, isFalse);
    expect(state.engagementActionError, contains('Sample demo matches cannot be saved'));
    expect(requests, isEmpty);

    // Refreshing when backend recovers exits Demo Preview back to liveBackend
    backendAvailable = true;
    await state.refreshHomeDashboard(forceRefresh: true);
    expect(state.feedStatus, DataFeedStatus.liveBackend);
    expect(state.allMatches, isEmpty);
  });
}
