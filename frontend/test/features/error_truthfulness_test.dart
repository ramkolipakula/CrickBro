import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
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
}
