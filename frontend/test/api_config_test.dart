import 'package:crickbro/core/config/api_config.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('ApiConfig release-mode validation', () {
    test('preserves debug/test fallback behavior when releaseMode is false', () {
      final config = ApiConfig.fromEnvironment(releaseMode: false);
      expect(config.baseUrl, isNotEmpty);
      expect(() => config.validateForRelease(releaseMode: false), returnsNormally);
    });

    test('fails when releaseMode is true and URLs are missing', () {
      expect(
        () => ApiConfig.fromEnvironment(releaseMode: true),
        throwsA(isA<StateError>()),
      );
    });

    test('fails when releaseMode is true and API URL is non-HTTPS or localhost', () {
      const httpApi = ApiConfig(
        baseUrl: 'http://api.crickbro.example',
        supabaseUrl: 'https://proj.supabase.co',
        supabaseAnonKey: 'anon-key',
      );
      expect(
        () => httpApi.validateForRelease(releaseMode: true),
        throwsA(isA<StateError>()),
      );

      const localhostApi = ApiConfig(
        baseUrl: 'https://localhost:8080',
        supabaseUrl: 'https://proj.supabase.co',
        supabaseAnonKey: 'anon-key',
      );
      expect(
        () => localhostApi.validateForRelease(releaseMode: true),
        throwsA(isA<StateError>()),
      );
    });

    test('fails when releaseMode is true and Supabase URL is non-HTTPS or anon key missing', () {
      const badSupa = ApiConfig(
        baseUrl: 'https://api.crickbro.example',
        supabaseUrl: 'http://proj.supabase.co',
        supabaseAnonKey: 'anon-key',
      );
      expect(
        () => badSupa.validateForRelease(releaseMode: true),
        throwsA(isA<StateError>()),
      );

      const missingAnon = ApiConfig(
        baseUrl: 'https://api.crickbro.example',
        supabaseUrl: 'https://proj.supabase.co',
        supabaseAnonKey: '',
      );
      expect(
        () => missingAnon.validateForRelease(releaseMode: true),
        throwsA(isA<StateError>()),
      );
    });

    test('passes when releaseMode is true with valid HTTPS endpoints and anon key', () {
      const valid = ApiConfig(
        baseUrl: 'https://api.crickbro.example/',
        supabaseUrl: 'https://proj.supabase.co',
        supabaseAnonKey: 'public-anon-key',
      );
      expect(() => valid.validateForRelease(releaseMode: true), returnsNormally);
      expect(valid.normalizedBaseUrl, 'https://api.crickbro.example');
    });
  });
}
