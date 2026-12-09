import 'package:crickbro/core/config/api_config.dart';
import 'package:flutter_test/flutter_test.dart';

void main() {
  group('ApiConfig', () {
    test('normalizes trailing slashes on baseUrl and constructs API URIs', () {
      const config = ApiConfig(baseUrl: 'https://api.crickbro.example/');
      expect(config.normalizedBaseUrl, 'https://api.crickbro.example');
      expect(
        config.uri('/api/live-matches/dashboard', {'refresh': 'true'}).toString(),
        'https://api.crickbro.example/api/live-matches/dashboard?refresh=true',
      );
    });

    test('uses sensible timeout and non-empty default base URL', () {
      final config = ApiConfig.fromEnvironment();
      expect(config.normalizedBaseUrl, isNotEmpty);
      expect(config.requestTimeout.inSeconds, greaterThanOrEqualTo(5));
    });
  });
}
