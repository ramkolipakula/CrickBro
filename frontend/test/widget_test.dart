import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/main.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_shell.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

void main() {
  testWidgets('CrickBroApp transitions from Opening animation through all 4 primary tabs',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final mockClient = MockClient((_) async => http.Response('offline', 503));
    final appState = AppState(
      api: CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      ),
    );
    await appState.initialize();

    await tester.pumpWidget(CrickBroApp(appState: appState));
    await tester.pump();

    // Opening screen visible on white background
    expect(find.text('Skip'), findsOneWidget);
    await tester.tap(find.text('Skip'));
    await tester.pumpAndSettle();

    // Arrived at Home with strictly 4 destinations in CrickShellScaffold
    expect(find.byType(CrickShellScaffold), findsOneWidget);
    expect(find.text('Home'), findsOneWidget);
    expect(find.text('Reels'), findsOneWidget);
    expect(find.text('AI Chat'), findsOneWidget);
    expect(find.text('Streaming'), findsOneWidget);

    // Switch through all 4 primary tabs cleanly
    await tester.tap(find.text('Reels').last);
    await tester.pumpAndSettle();
    expect(find.text('For You'), findsOneWidget);

    await tester.tap(find.text('AI Chat').last);
    await tester.pumpAndSettle();
    expect(find.text('CrickBro AI'), findsOneWidget);

    await tester.tap(find.text('Streaming').last);
    await tester.pumpAndSettle();
    expect(find.text('Start Connection'), findsOneWidget);

    await tester.tap(find.text('Home').last);
    await tester.pumpAndSettle();
    expect(find.text('CrickBro'), findsWidgets);
  });
}
