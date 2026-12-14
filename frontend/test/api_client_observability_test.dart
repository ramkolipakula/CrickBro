import 'dart:convert';
import 'dart:io';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

void main() {
  group('ApiClient 429 Retry-After & Observability', () {
    test('parses integer Retry-After header on 429 response', () async {
      final mockClient = MockClient((request) async {
        return http.Response(
          jsonEncode({'message': 'AI chat rate limit exceeded'}),
          429,
          headers: {'Retry-After': '15', 'content-type': 'application/json'},
        );
      });
      final client = ApiClient(
        config: const ApiConfig(baseUrl: 'http://localhost:8080'),
        httpClient: mockClient,
      );

      await expectLater(
        () => client.postJson('/api/ai/chat', body: {'message': 'hi'}),
        throwsA(
          isA<ApiException>()
              .having((e) => e.statusCode, 'statusCode', 429)
              .having((e) => e.retryAfter, 'retryAfter', const Duration(seconds: 15))
              .having((e) => e.message, 'message', contains('retry in 15s')),
        ),
      );
    });

    test('parses HTTP-date Retry-After header safely', () {
      final futureDate = HttpDate.format(DateTime.now().toUtc().add(const Duration(seconds: 30)));
      final parsed = ApiClient.parseRetryAfter({'retry-after': futureDate});
      expect(parsed, isNotNull);
      expect(parsed!.inSeconds, greaterThanOrEqualTo(25));
      expect(parsed.inSeconds, lessThanOrEqualTo(35));
    });

    test('handles missing or malformed Retry-After without throwing', () async {
      expect(ApiClient.parseRetryAfter({}), isNull);
      expect(ApiClient.parseRetryAfter({'Retry-After': 'not-a-number-or-date'}), isNull);
      expect(ApiClient.parseRetryAfter({'Retry-After': '-5'}), Duration.zero);

      final mockClient = MockClient((request) async {
        return http.Response(
          '',
          429,
          headers: {'Retry-After': 'invalid-header'},
        );
      });
      final client = ApiClient(
        config: const ApiConfig(baseUrl: 'http://localhost:8080'),
        httpClient: mockClient,
      );

      await expectLater(
        () => client.getJson('/api/historical/matches'),
        throwsA(
          isA<ApiException>()
              .having((e) => e.statusCode, 'statusCode', 429)
              .having((e) => e.retryAfter, 'retryAfter', isNull)
              .having((e) => e.message, 'message', 'Rate limit exceeded. Please wait before retrying.'),
        ),
      );
    });

    test('returns Duration.zero for past HTTP-date and caps excessively large Retry-After', () {
      final pastDate = HttpDate.format(DateTime.now().toUtc().subtract(const Duration(seconds: 60)));
      expect(ApiClient.parseRetryAfter({'Retry-After': pastDate}), Duration.zero);

      expect(
        ApiClient.parseRetryAfter({'Retry-After': '99999999'}),
        ApiClient.maxRetryAfter,
      );

      final farFutureDate = HttpDate.format(DateTime.now().toUtc().add(const Duration(hours: 2)));
      expect(
        ApiClient.parseRetryAfter({'Retry-After': farFutureDate}),
        ApiClient.maxRetryAfter,
      );
    });
  });
}
