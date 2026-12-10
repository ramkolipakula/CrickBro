import 'package:flutter/foundation.dart';

/// Centralized environment-based API configuration.
///
/// Override at build/run time via:
/// `--dart-define=CRICKBRO_API_BASE_URL=https://your-backend.example.com`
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

  factory ApiConfig.fromEnvironment() {
    final resolvedBase = _envBaseUrl.trim().isNotEmpty
        ? _envBaseUrl.trim()
        : (!kIsWeb && defaultTargetPlatform == TargetPlatform.android
            ? 'http://10.0.2.2:8080'
            : 'http://localhost:8080');
    return ApiConfig(
      baseUrl: resolvedBase,
      supabaseUrl: _envSupabaseUrl.trim(),
      supabaseAnonKey: _envSupabaseAnonKey.trim(),
    );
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
