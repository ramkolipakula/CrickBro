import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  test('ApiClient attaches Authorization Bearer token and triggers onUnauthorized on HTTP 401', () async {
    String? capturedAuth;
    var unauthorizedCalled = false;
    var callCount = 0;

    final mockClient = MockClient((request) async {
      capturedAuth = request.headers['Authorization'];
      callCount++;
      if (callCount == 1) {
        return http.Response(jsonEncode({'displayName': 'Test User'}), 200);
      }
      return http.Response(jsonEncode({'status': 401, 'message': 'Unauthorized'}), 401);
    });

    final client = ApiClient(
      config: const ApiConfig(baseUrl: 'http://localhost:8080'),
      httpClient: mockClient,
      accessTokenProvider: () => 'jwt-abc-123',
      onUnauthorized: () => unauthorizedCalled = true,
    );

    final ok = await client.getJson('/api/preferences');
    expect(ok['displayName'], 'Test User');
    expect(capturedAuth, 'Bearer jwt-abc-123');
    expect(unauthorizedCalled, isFalse);

    await expectLater(
      client.getJson('/api/preferences'),
      throwsA(isA<ApiException>().having((e) => e.statusCode, 'statusCode', 401)),
    );
    expect(unauthorizedCalled, isTrue);
  });

  testWidgets('HomeScreen renders live HTTP 200 JSON payload without SampleDataRepository', (tester) async {
    final mockClient = MockClient((request) async {
      if (request.url.path == '/api/live-matches/dashboard') {
        return http.Response(
          jsonEncode({
            'configured': true,
            'freshnessStatus': 'FRESH',
            'hitsToday': 5,
            'hitsLimit': 100,
            'liveMatches': [
              {
                'matchId': 'live-200',
                'name': 'England vs New Zealand',
                'format': 'T20',
                'seriesName': 'T20I Series',
                'teams': [
                  {'name': 'England', 'shortName': 'ENG'},
                  {'name': 'New Zealand', 'shortName': 'NZ'},
                ],
                'statusText': 'ENG 142/3 (15.0)',
                'category': 'LIVE',
                'scores': [
                  {'inning': 'England', 'inningsNumber': 1, 'battingTeam': 'England', 'runs': 142, 'wickets': 3, 'overs': '15.0', 'legalBalls': 90},
                ],
                'matchStarted': true,
                'matchEnded': false,
              },
            ],
            'upcomingMatches': [],
            'recentMatches': [],
          }),
          200,
        );
      }
      if (request.url.path == '/api/matches') {
        return http.Response('[]', 200);
      }
      return http.Response('{}', 200);
    });

    final api = CrickbroApiService(
      ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient),
    );
    final state = AppState(api: api);
    state.setAuthSession(const AuthSession(
      accessToken: 'jwt-live',
      refreshToken: 'ref',
      userId: '11111111-1111-1111-1111-111111111111',
      email: 'fan@crickbro.app',
    ));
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
    await tester.pumpAndSettle();

    expect(state.feedStatus, DataFeedStatus.liveBackend);
    expect(find.text('England vs New Zealand'), findsOneWidget);
  });
}
