import 'package:flutter/foundation.dart';

/// Centralized environment-based API configuration.
///
/// Override at build/run time via:
/// `--dart-define=CRICKBRO_API_BASE_URL=https://your-backend.example.com`
/// `--dart-define=SUPABASE_URL=https://your-project.supabase.co`
/// `--dart-define=SUPABASE_ANON_KEY=your-anon-key`
class ApiConfig {
  static const String _envBaseUrl = String.fromEnvironment(
    'CRICKBRO_API_BASE_URL',
    defaultValue: '',
  );
  static const String _envSupabaseUrl = String.fromEnvironment(
    'SUPABASE_URL',
    defaultValue: '',
  );
  static const String _envSupabaseAnonKey = String.fromEnvironment(
    'SUPABASE_ANON_KEY',
    defaultValue: '',
  );

  final String baseUrl;
  final String supabaseUrl;
  final String supabaseAnonKey;
  final Duration requestTimeout;

  const ApiConfig({
    required this.baseUrl,
    this.supabaseUrl = '',
    this.supabaseAnonKey = '',
    this.requestTimeout = const Duration(seconds: 12),
  });

  factory ApiConfig.fromEnvironment({bool releaseMode = kReleaseMode}) {
    final trimmedEnvBase = _envBaseUrl.trim();
    final resolvedBase = trimmedEnvBase.isNotEmpty
        ? trimmedEnvBase
        : (releaseMode
            ? ''
            : (!kIsWeb && defaultTargetPlatform == TargetPlatform.android
                ? 'http://10.0.2.2:8080'
                : 'http://localhost:8080'));
    final config = ApiConfig(
      baseUrl: resolvedBase,
      supabaseUrl: _envSupabaseUrl.trim(),
      supabaseAnonKey: _envSupabaseAnonKey.trim(),
    );
    config.validateForRelease(releaseMode: releaseMode);
    return config;
  }

  /// Runtime release-mode validation (never stripped by Dart release builds).
  /// Preserves debug/test defaults when [releaseMode] is false.
  void validateForRelease({bool releaseMode = kReleaseMode}) {
    if (!releaseMode) {
      return;
    }
    final cleanBase = baseUrl.trim();
    if (cleanBase.isEmpty) {
      throw StateError(
        'CRICKBRO_API_BASE_URL is required in release mode. '
        'Pass --dart-define=CRICKBRO_API_BASE_URL=https://...',
      );
    }
    final parsedBase = Uri.tryParse(cleanBase);
    if (parsedBase == null ||
        parsedBase.scheme.toLowerCase() != 'https' ||
        parsedBase.host.isEmpty) {
      throw StateError(
        'CRICKBRO_API_BASE_URL must be a valid https:// URL in release mode.',
      );
    }
    final lowerHost = parsedBase.host.toLowerCase();
    if (lowerHost == 'localhost' ||
        lowerHost == '127.0.0.1' ||
        lowerHost == '10.0.2.2') {
      throw StateError(
        'CRICKBRO_API_BASE_URL cannot point to localhost/loopback in release mode.',
      );
    }

    final cleanSupa = supabaseUrl.trim();
    final parsedSupa = Uri.tryParse(cleanSupa);
    if (cleanSupa.isEmpty ||
        parsedSupa == null ||
        parsedSupa.scheme.toLowerCase() != 'https' ||
        parsedSupa.host.isEmpty) {
      throw StateError(
        'SUPABASE_URL must be a valid https:// URL in release mode.',
      );
    }

    if (supabaseAnonKey.trim().isEmpty) {
      throw StateError(
        'SUPABASE_ANON_KEY is required in release mode.',
      );
    }
  }

  bool get isSupabaseAuthConfigured =>
      supabaseUrl.isNotEmpty && supabaseAnonKey.isNotEmpty;

  String get normalizedBaseUrl {
    var clean = baseUrl.trim();
    while (clean.endsWith('/')) {
      clean = clean.substring(0, clean.length - 1);
    }
    return clean;
  }

  Uri uri(String path, [Map<String, String>? queryParameters]) {
    final normalizedPath = path.startsWith('/') ? path : '/$path';
    final parsed = Uri.parse('$normalizedBaseUrl$normalizedPath');
    if (queryParameters == null || queryParameters.isEmpty) {
      return parsed;
    }
    final filtered = <String, String>{};
    queryParameters.forEach((key, value) {
      if (value.isNotEmpty) {
        filtered[key] = value;
      }
    });
    return parsed.replace(queryParameters: filtered.isEmpty ? null : filtered);
  }
}
