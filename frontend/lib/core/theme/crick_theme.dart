import 'package:flutter/material.dart';

/// CrickBro Editorial Light Design System Tokens.
/// Strictly light theme: #FFFFFF & #FBFBFD dominant, #CA023A selective crimson accent.
abstract final class CrickColors {
  static const Color crimson = Color(0xFFCA023A);
  static const Color crimsonDark = Color(0xFF9E022D);
  static const Color crimsonTint = Color(0xFFFBF0F3);
  static const Color crimsonTintText = Color(0xFF6E1228);

  static const Color white = Color(0xFFFFFFFF);
  static const Color canvas = Color(0xFFFBFBFD);
  static const Color secondarySurface = Color(0xFFF3F4F8);
  static const Color border = Color(0xFFE5E7EE);

  static const Color inkPrimary = Color(0xFF181A20);
  static const Color inkSecondary = Color(0xFF4B5162);
  static const Color inkMuted = Color(0xFF6B7280);

  static const Color positive = Color(0xFF16A34A);
  static const Color warning = Color(0xFFB45309);
  static const Color warningBg = Color(0xFFFEF3C7);

  static const Color chartPrimary = crimson;
  static const Color chartBlue = Color(0xFF2563EB);
  static const Color chartGreen = Color(0xFF16A34A);
  static const Color chartAmber = Color(0xFFD97706);
}

abstract final class CrickSpacing {
  static const double xs = 4;
  static const double sm = 8;
  static const double md = 12;
  static const double lg = 16;
  static const double xl = 20;
  static const double xxl = 24;
  static const double xxxl = 32;

  static const double radiusControl = 8;
  static const double radiusCard = 12;
  static const double radiusHero = 16;
}

abstract final class CrickTextStyles {
  static const List<FontFeature> tabular = [FontFeature.tabularFigures()];

  static TextStyle tabularStyle(TextStyle base) =>
      base.copyWith(fontFeatures: tabular);
}

abstract final class CrickTheme {
  static ThemeData buildLightTheme() {
    final scheme = ColorScheme.fromSeed(
      seedColor: CrickColors.crimson,
      brightness: Brightness.light,
      primary: CrickColors.crimson,
      onPrimary: CrickColors.white,
      secondary: CrickColors.secondarySurface,
      onSecondary: CrickColors.inkPrimary,
      surface: CrickColors.white,
      onSurface: CrickColors.inkPrimary,
      error: CrickColors.crimsonDark,
      onError: CrickColors.white,
      outline: CrickColors.border,
    );

    const baseTextTheme = TextTheme(
      headlineLarge: TextStyle(
        fontSize: 28,
        height: 1.2,
        fontWeight: FontWeight.w600,
        letterSpacing: -0.4,
        color: CrickColors.inkPrimary,
      ),
      headlineMedium: TextStyle(
        fontSize: 22,
        height: 1.25,
        fontWeight: FontWeight.w600,
        letterSpacing: -0.2,
        color: CrickColors.inkPrimary,
      ),
      titleLarge: TextStyle(
        fontSize: 18,
        height: 1.3,
        fontWeight: FontWeight.w600,
        color: CrickColors.inkPrimary,
      ),
      titleMedium: TextStyle(
        fontSize: 16,
        height: 1.35,
        fontWeight: FontWeight.w600,
        color: CrickColors.inkPrimary,
      ),
      bodyLarge: TextStyle(
        fontSize: 15,
        height: 1.5,
        fontWeight: FontWeight.w400,
        color: CrickColors.inkPrimary,
      ),
      bodyMedium: TextStyle(
        fontSize: 14,
        height: 1.5,
        fontWeight: FontWeight.w400,
        color: CrickColors.inkSecondary,
      ),
      bodySmall: TextStyle(
        fontSize: 12,
        height: 1.4,
        fontWeight: FontWeight.w400,
        color: CrickColors.inkMuted,
      ),
      labelLarge: TextStyle(
        fontSize: 14,
        height: 1.2,
        fontWeight: FontWeight.w600,
        color: CrickColors.inkPrimary,
      ),
      labelMedium: TextStyle(
        fontSize: 12,
        height: 1.2,
        fontWeight: FontWeight.w500,
        color: CrickColors.inkSecondary,
      ),
    );

    return ThemeData(
      useMaterial3: true,
      brightness: Brightness.light,
      colorScheme: scheme,
      scaffoldBackgroundColor: CrickColors.canvas,
      fontFamily: 'Inter',
      textTheme: baseTextTheme,
      dividerTheme: const DividerThemeData(
        color: CrickColors.border,
        thickness: 1,
        space: 1,
      ),
      appBarTheme: const AppBarTheme(
        backgroundColor: CrickColors.canvas,
        foregroundColor: CrickColors.inkPrimary,
        elevation: 0,
        scrolledUnderElevation: 0,
        centerTitle: true,
        titleTextStyle: TextStyle(
          fontFamily: 'Inter',
          fontSize: 17,
          fontWeight: FontWeight.w600,
          color: CrickColors.inkPrimary,
        ),
      ),
      cardTheme: CardThemeData(
        color: CrickColors.white,
        elevation: 0,
        margin: EdgeInsets.zero,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
          side: const BorderSide(color: CrickColors.border, width: 1),
        ),
      ),
      filledButtonTheme: FilledButtonThemeData(
        style: FilledButton.styleFrom(
          backgroundColor: CrickColors.crimson,
          foregroundColor: CrickColors.white,
          elevation: 0,
          minimumSize: const Size(0, 44),
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          ),
          textStyle: const TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.w600,
          ),
        ),
      ),
      outlinedButtonTheme: OutlinedButtonThemeData(
        style: OutlinedButton.styleFrom(
          foregroundColor: CrickColors.inkPrimary,
          backgroundColor: CrickColors.white,
          side: const BorderSide(color: CrickColors.border, width: 1),
          minimumSize: const Size(0, 44),
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          ),
          textStyle: const TextStyle(
            fontSize: 14,
            fontWeight: FontWeight.w500,
          ),
        ),
      ),
      inputDecorationTheme: InputDecorationTheme(
        filled: true,
        fillColor: CrickColors.white,
        contentPadding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
        hintStyle: const TextStyle(color: CrickColors.inkMuted, fontSize: 14),
        border: OutlineInputBorder(
          borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          borderSide: const BorderSide(color: CrickColors.border),
        ),
        enabledBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          borderSide: const BorderSide(color: CrickColors.border),
        ),
        focusedBorder: OutlineInputBorder(
          borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
          borderSide: const BorderSide(color: CrickColors.crimson, width: 1.5),
        ),
      ),
    );
  }
}
