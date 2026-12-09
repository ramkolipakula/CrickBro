import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/features/opening/opening_screen.dart';
import 'package:crickbro/widgets/crick_shell.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('OpeningScreen', () {
    testWidgets('renders white background, CrickBro brand reveal, and triggers completion', (tester) async {
      var completed = false;

      await tester.pumpWidget(
        MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: OpeningScreen(
            autoAdvanceDuration: const Duration(milliseconds: 1400),
            onFinished: () => completed = true,
          ),
        ),
      );

      final scaffold = tester.widget<Scaffold>(find.byType(Scaffold));
      expect(scaffold.backgroundColor, CrickColors.white);
      expect(find.byType(CustomPaint), findsWidgets);

      await tester.pump(const Duration(milliseconds: 900));
      expect(find.text('CrickBro'), findsOneWidget);

      await tester.pump(const Duration(milliseconds: 800));
      expect(completed, isTrue);
    });

    testWidgets('skip button immediately completes opening animation', (tester) async {
      var completed = false;

      await tester.pumpWidget(
        MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: OpeningScreen(
            autoAdvanceDuration: const Duration(seconds: 5),
            onFinished: () => completed = true,
          ),
        ),
      );

      await tester.tap(find.text('Skip'));
      await tester.pump();
      expect(completed, isTrue);
    });
  });

  group('CrickShell', () {
    testWidgets('displays strictly four primary destinations on mobile and tablet', (tester) async {
      var selected = 0;

      // Mobile viewport
      tester.view.physicalSize = const Size(390, 844);
      tester.view.devicePixelRatio = 1.0;
      addTearDown(tester.view.resetPhysicalSize);

      await tester.pumpWidget(
        MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: CrickShellScaffold(
            currentIndex: selected,
            onDestinationSelected: (idx) => selected = idx,
            child: const Center(child: Text('Body')),
          ),
        ),
      );

      expect(find.text('Home'), findsOneWidget);
      expect(find.text('Reels'), findsOneWidget);
      expect(find.text('AI Chat'), findsOneWidget);
      expect(find.text('Streaming'), findsOneWidget);
      expect(find.byType(NavigationRail), findsNothing);

      await tester.tap(find.text('AI Chat'));
      await tester.pump();
      expect(selected, 2);

      // Desktop/tablet viewport uses NavigationRail with same 4 destinations
      tester.view.physicalSize = const Size(1200, 800);
      await tester.pumpWidget(
        MaterialApp(
          theme: CrickTheme.buildLightTheme(),
          home: CrickShellScaffold(
            currentIndex: selected,
            onDestinationSelected: (idx) => selected = idx,
            child: const Center(child: Text('Body')),
          ),
        ),
      );
      expect(find.byType(NavigationRail), findsOneWidget);
      expect(find.text('Home'), findsOneWidget);
      expect(find.text('Reels'), findsOneWidget);
      expect(find.text('AI Chat'), findsOneWidget);
      expect(find.text('Streaming'), findsOneWidget);
    });
  });
}
