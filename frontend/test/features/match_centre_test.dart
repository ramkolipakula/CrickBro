import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/mock/sample_data_repository.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/match_centre/match_centre_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

void main() {
  AppState buildTestState() {
    final mockClient = MockClient((_) async => http.Response('offline', 503));
    return AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );
  }

  testWidgets(
    'MatchCentreScreen displays Why This Ball Matters, Scorecard, Commentary selection, and Insights',
    (tester) async {
      tester.view.physicalSize = const Size(430, 1200);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.resetPhysicalSize);

      final state = buildTestState();

      await tester.pumpWidget(
        ChangeNotifierProvider.value(
          value: state,
          child: MaterialApp(
            theme: CrickTheme.buildLightTheme(),
            home: MatchCentreScreen(
              matchId: SampleDataRepository.sampleMatchId,
              isLocal: false,
              onOpenPlayer: (_) {},
              onOpenTeam: (_) {},
            ),
          ),
        ),
      );

      await tester.pumpAndSettle();

      // Match header & Why This Ball Matters visible immediately
      expect(find.text('India vs Australia'), findsWidgets);
      expect(find.text('212/3'), findsOneWidget);
      expect(find.text('Why This Ball Matters'), findsOneWidget);
      expect(find.textContaining('32.4'), findsWidgets);

      // Overview tab metrics
      await tester.drag(find.byType(ListView), const Offset(0, -350));
      await tester.pumpAndSettle();
      expect(find.text('Win probability'), findsOneWidget);
      expect(find.text('Pat Cummins'), findsWidgets);

      // Scroll back to tabs and switch to Scorecard tab
      await tester.drag(find.byType(ListView), const Offset(0, 350));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Scorecard'));
      await tester.pumpAndSettle();
      expect(find.text('Rohit Sharma'), findsWidgets);
      await tester.drag(find.byType(ListView), const Offset(0, -500));
      await tester.pumpAndSettle();
      expect(find.text('Partnerships'), findsOneWidget);
      expect(find.text('Fall of wickets'), findsOneWidget);

      // Scroll back to tabs and switch to Commentary tab
      await tester.ensureVisible(find.text('Commentary'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Commentary'));
      await tester.pumpAndSettle();
      await tester.ensureVisible(find.text('31.5'));
      await tester.pumpAndSettle();
      expect(find.text('31.5'), findsOneWidget);
      await tester.tap(find.text('31.5'));
      await tester.pumpAndSettle();
      expect(find.textContaining('31.5'), findsWidgets);

      // Scroll back up to tabs and switch to Insights tab
      await tester.ensureVisible(find.text('Insights'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Insights'));
      await tester.pumpAndSettle();
      expect(find.text('Batter vs Bowler'), findsOneWidget);
      await tester.drag(find.byType(ListView), const Offset(0, -550));
      await tester.pumpAndSettle();
      expect(find.text('Most probable moves'), findsOneWidget);
      await tester.drag(find.byType(ListView), const Offset(0, -550));
      await tester.pumpAndSettle();
      expect(find.text('Historical situation analysis'), findsOneWidget);
      expect(find.text('Wagon wheel'), findsOneWidget);
    },
  );
}
