import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/mock/sample_data_repository.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  AppState buildTestState() {
    final mockClient = MockClient((_) async => http.Response('offline', 503));
    final api = CrickbroApiService(
      ApiClient(
        config: const ApiConfig(baseUrl: 'http://localhost:8080'),
        httpClient: mockClient,
      ),
    );
    final state = AppState(api: api);
    final samples = SampleDataRepository.sampleMatches();
    state.liveMatches = samples.where((m) => m.category == 'LIVE').toList();
    state.upcomingMatches = samples.where((m) => m.category == 'UPCOMING').toList();
    state.completedMatches = samples.where((m) => m.category == 'COMPLETED').toList();
    state.feedStatus = DataFeedStatus.offlineSample;
    state.freshnessStatus = 'OFFLINE_SAMPLE';
    return state;
  }

  testWidgets('HomeScreen renders live match hero, filters, search, and filters matches', (tester) async {
    final state = buildTestState();
    String? openedMatchId;

    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: Scaffold(
            body: HomeScreen(
              onOpenMatchCentre: (m) => openedMatchId = m.matchId,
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

    expect(find.text('CrickBro'), findsOneWidget);
    expect(find.text('India vs Australia'), findsWidgets);
    expect(find.text('Follow live'), findsOneWidget);
    expect(find.text('Live'), findsOneWidget);
    expect(find.text('Upcoming'), findsOneWidget);
    expect(find.text('Completed'), findsOneWidget);
    expect(find.text('IPL'), findsOneWidget);
    expect(find.text('Test'), findsOneWidget);

    // Filter to IPL shows Mumbai Indians vs Chennai Super Kings
    await tester.tap(find.text('IPL'));
    await tester.pumpAndSettle();
    expect(find.text('Mumbai Indians vs Chennai Super Kings'), findsOneWidget);

    // Reset filter and open Match Centre
    await tester.tap(find.text('All'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Follow live'));
    await tester.pump();
    expect(openedMatchId, SampleDataRepository.sampleMatchId);
  });
}
