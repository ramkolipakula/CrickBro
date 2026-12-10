import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/features/ai_chat/ai_chat_screen.dart';
import 'package:crickbro/features/reels/reels_screen.dart';
import 'package:crickbro/features/streaming/streaming_screen.dart';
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

  testWidgets('ReelsScreen supports feed tabs, swipe, like, save, comment, and creator sheet',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildTestState();
    state.enterDemoPreviewMode();
    await state.loadReels();

    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: const Scaffold(body: ReelsScreen()),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('For You'), findsOneWidget);
    expect(find.text('Following'), findsWidgets);
    expect(find.text('Trending'), findsOneWidget);
    expect(find.text('That pull shot. That sound.'), findsOneWidget);
    expect(find.text('Rohit Sharma'), findsWidgets);

    // Like & Save first reel
    final beforeLikes = state.reels.first.likesCount;
    await tester.tap(find.byTooltip('Like reel').first);
    await tester.pumpAndSettle();
    expect(state.reels.first.liked, isTrue);
    expect(state.reels.first.likesCount, beforeLikes + 1);

    await tester.tap(find.byTooltip('Save reel').first);
    await tester.pumpAndSettle();
    expect(state.reels.first.saved, isTrue);

    // Open comments sheet
    await tester.tap(find.byTooltip('Comments').first);
    await tester.pumpAndSettle();
    expect(find.text('Comments'), findsOneWidget);
    await tester.enterText(find.byKey(const Key('reel_comment_input')), 'What a timing!');
    await tester.tap(find.byKey(const Key('reel_comment_submit')));
    await tester.pumpAndSettle();
    expect(find.text('What a timing!'), findsOneWidget);
    Navigator.of(tester.element(find.text('Comments'))).pop();
    await tester.pumpAndSettle();

    // Open creator profile sheet
    await tester.tap(find.text('Rohit Sharma').first);
    await tester.pumpAndSettle();
    expect(find.text('@rohit_sharma'), findsOneWidget);
    Navigator.of(tester.element(find.text('@rohit_sharma'))).pop();
    await tester.pumpAndSettle();

    // Vertical swipe to second reel
    await tester.drag(find.byType(PageView), const Offset(0, -500));
    await tester.pumpAndSettle();
    expect(find.text('The perfect cover drive, frame by frame'), findsOneWidget);
  });

  testWidgets('AiChatScreen supports context selectors, prompt submit, voice mic, and TTS toggle',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildTestState();
    await state.refreshHomeDashboard();

    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: const Scaffold(body: AiChatScreen()),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('CrickBro AI'), findsOneWidget);
    expect(find.text('Why does this ball matter?'), findsOneWidget);

    // Toggle voice microphone interface
    await tester.tap(find.byTooltip('Voice input'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Listening'), findsOneWidget);
    await tester.tap(find.byTooltip('Voice input'));
    await tester.pumpAndSettle();

    // Submit suggested prompt
    await tester.tap(find.text('Why does this ball matter?'));
    await tester.pumpAndSettle();

    expect(find.text('Keep the required rate under control'), findsOneWidget);
    expect(find.byTooltip('Read answer aloud'), findsWidgets);

    // Toggle voice playback state on answer
    await tester.tap(find.byTooltip('Read answer aloud').first);
    await tester.pumpAndSettle();
    expect(find.textContaining('Speaking'), findsOneWidget);
  });

  testWidgets('StreamingScreen supports Anonymous Fan Connect lifecycle and Watch Live tab',
      (tester) async {
    tester.view.physicalSize = const Size(430, 932);
    tester.view.devicePixelRatio = 1.0;
    addTearDown(tester.view.resetPhysicalSize);

    final state = buildTestState();
    await state.loadStreamingHub();

    var openedPlayer = false;
    var openedHighlights = false;

    await tester.pumpWidget(
      ChangeNotifierProvider.value(
        value: state,
        child: MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: Scaffold(
            body: StreamingScreen(
              onOpenStreamPlayer: (_) => openedPlayer = true,
              onOpenHighlights: () => openedHighlights = true,
            ),
          ),
        ),
      ),
    );
    await tester.pumpAndSettle();

    expect(find.text('Fan Connect'), findsOneWidget);
    expect(find.text('Watch Live'), findsOneWidget);
    expect(find.text('Start Connection'), findsOneWidget);

    // Start anonymous fan connection -> searching -> connected
    await tester.tap(find.text('Start Connection'));
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.textContaining('Searching'), findsWidgets);
    await tester.pumpAndSettle(const Duration(seconds: 2));

    expect(find.textContaining('Fan #4821'), findsWidgets);
    expect(find.byTooltip('Toggle microphone'), findsOneWidget);
    expect(find.byTooltip('Toggle camera'), findsOneWidget);

    // Toggle mic & camera
    await tester.tap(find.byTooltip('Toggle microphone'));
    await tester.pumpAndSettle();
    expect(state.fanMicOn, isFalse);

    await tester.tap(find.byTooltip('Toggle camera'));
    await tester.pumpAndSettle();
    expect(state.fanCameraOn, isFalse);

    // Send chat message
    await tester.enterText(find.byKey(const Key('fan_chat_input')), 'Great spell by Zampa');
    await tester.tap(find.byKey(const Key('fan_chat_send')));
    await tester.pumpAndSettle();
    expect(find.text('Great spell by Zampa'), findsOneWidget);

    // Switch to Watch Live tab
    await tester.tap(find.text('Watch Live'));
    await tester.pumpAndSettle();
    expect(find.text('Watch Along Live'), findsOneWidget);
    expect(find.text("Gill's fluent 90"), findsOneWidget);

    await tester.tap(find.text('Watch Now').first);
    await tester.pumpAndSettle();
    expect(openedPlayer, isTrue);

    await tester.tap(find.text('View all'));
    await tester.pumpAndSettle();
    expect(openedHighlights, isTrue);
  });
}
