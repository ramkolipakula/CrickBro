import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;

class AuthSession {
  final String accessToken;
  final String refreshToken;
  final String userId;
  final String email;

  const AuthSession({
    required this.accessToken,
    required this.refreshToken,
    required this.userId,
    required this.email,
  });
}

class AuthException implements Exception {
  final String message;
  const AuthException(this.message);

  @override
  String toString() => message;
}

/// Manages Supabase Auth sessions using public SUPABASE_URL + SUPABASE_ANON_KEY
/// (never service-role keys) and persists tokens via FlutterSecureStorage.
class SupabaseAuthService {
  static const _kAccessToken = 'crickbro_access_token';
  static const _kRefreshToken = 'crickbro_refresh_token';
  static const _kUserId = 'crickbro_user_id';
  static const _kEmail = 'crickbro_user_email';

  final ApiConfig config;
  final FlutterSecureStorage _storage;
  final http.Client _http;

  SupabaseAuthService({
    required this.config,
    FlutterSecureStorage? storage,
    http.Client? httpClient,
  })  : _storage = storage ?? const FlutterSecureStorage(),
        _http = httpClient ?? http.Client();

  Future<AuthSession?> restoreSession() async {
    final access = await _storage.read(key: _kAccessToken);
    final refresh = await _storage.read(key: _kRefreshToken);
    final uid = await _storage.read(key: _kUserId);
    final email = await _storage.read(key: _kEmail);
    if (access == null || access.isEmpty || uid == null || uid.isEmpty) {
      return null;
    }
    return AuthSession(
      accessToken: access,
      refreshToken: refresh ?? '',
      userId: uid,
      email: email ?? '',
    );
  }

  Future<AuthSession> signIn({
    required String email,
    required String password,
  }) async {
    _ensureConfigured();
    final uri = Uri.parse('${_cleanUrl()}/auth/v1/token?grant_type=password');
    final response = await _http.post(
      uri,
      headers: _headers(),
      body: jsonEncode({'email': email.trim(), 'password': password}),
    );
    return _parseAndPersist(response);
  }

  Future<AuthSession?> signUp({
    required String email,
    required String password,
    String? displayName,
  }) async {
    _ensureConfigured();
    final uri = Uri.parse('${_cleanUrl()}/auth/v1/signup');
    final response = await _http.post(
      uri,
      headers: _headers(),
      body: jsonEncode({
        'email': email.trim(),
        'password': password,
        if (displayName != null && displayName.trim().isNotEmpty)
          'data': {'full_name': displayName.trim()},
      }),
    );
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw AuthException(_extractError(response.body, response.statusCode));
    }
    final decoded = jsonDecode(response.body) as Map<String, dynamic>;
    if (decoded['access_token'] == null) {
      return null;
    }
    return _parseAndPersist(response);
  }

  Future<AuthSession> refreshSession(String refreshToken) async {
    _ensureConfigured();
    final trimmed = refreshToken.trim();
    if (trimmed.isEmpty) {
      throw const AuthException('Refresh token is missing.');
    }
    final uri = Uri.parse('${_cleanUrl()}/auth/v1/token?grant_type=refresh_token');
    final response = await _http.post(
      uri,
      headers: _headers(),
      body: jsonEncode({'refresh_token': trimmed}),
    );
    return _parseAndPersist(response);
  }

  Future<void> signOut() async {
    await _storage.delete(key: _kAccessToken);
    await _storage.delete(key: _kRefreshToken);
    await _storage.delete(key: _kUserId);
    await _storage.delete(key: _kEmail);
  }

  void _ensureConfigured() {
    if (!config.isSupabaseAuthConfigured) {
      throw const AuthException(
        'Supabase Auth is not configured. Pass --dart-define=SUPABASE_URL=... and --dart-define=SUPABASE_ANON_KEY=...',
      );
    }
  }

  String _cleanUrl() {
    var u = config.supabaseUrl.trim();
    while (u.endsWith('/')) {
      u = u.substring(0, u.length - 1);
    }
    return u;
  }

  Map<String, String> _headers() => {
        'Content-Type': 'application/json',
        'apikey': config.supabaseAnonKey,
      };

  Future<AuthSession> _parseAndPersist(http.Response response) async {
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw AuthException(_extractError(response.body, response.statusCode));
    }
    final map = jsonDecode(response.body) as Map<String, dynamic>;
    final access = (map['access_token'] ?? '').toString();
    final refresh = (map['refresh_token'] ?? '').toString();
    final user = map['user'] as Map<String, dynamic>? ?? const {};
    final uid = (user['id'] ?? '').toString();
    final email = (user['email'] ?? '').toString();
    if (access.isEmpty || uid.isEmpty) {
      throw const AuthException('Supabase Auth did not return a valid session.');
    }
    await _storage.write(key: _kAccessToken, value: access);
    await _storage.write(key: _kRefreshToken, value: refresh);
    await _storage.write(key: _kUserId, value: uid);
    await _storage.write(key: _kEmail, value: email);
    return AuthSession(
      accessToken: access,
      refreshToken: refresh,
      userId: uid,
      email: email,
    );
  }

  String _extractError(String body, int code) {
    try {
      final map = jsonDecode(body) as Map<String, dynamic>;
      return (map['error_description'] ?? map['msg'] ?? map['message'] ?? 'Auth failed ($code)').toString();
    } catch (_) {
      return 'Auth failed ($code)';
    }
  }
}
