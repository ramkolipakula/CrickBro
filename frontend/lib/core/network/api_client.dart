import 'dart:async';
import 'dart:convert';
import 'dart:io';

import 'package:crickbro/core/config/api_config.dart';
import 'package:http/http.dart' as http;

class ApiException implements Exception {
  final int? statusCode;
  final String message;
  final bool isNetworkError;

  const ApiException({
    this.statusCode,
    required this.message,
    this.isNetworkError = false,
  });

  @override
  String toString() => message;
}

class ApiClient {
  final ApiConfig config;
  final http.Client _http;

  ApiClient({
    required this.config,
    http.Client? httpClient,
  }) : _http = httpClient ?? http.Client();

  Future<dynamic> getJson(String path, {Map<String, String>? query}) async {
    return _send(() => _http.get(
          config.uri(path, query),
          headers: const {'Accept': 'application/json'},
        ));
  }

  Future<dynamic> postJson(
    String path, {
    Object? body,
    Map<String, String>? query,
    Map<String, String>? headers,
  }) async {
    return _send(() => _http.post(
          config.uri(path, query),
          headers: {
            'Content-Type': 'application/json',
            'Accept': 'application/json',
            ...?headers,
          },
          body: body != null ? jsonEncode(body) : null,
        ));
  }

  Future<dynamic> putJson(
    String path, {
    Object? body,
    Map<String, String>? query,
  }) async {
    return _send(() => _http.put(
          config.uri(path, query),
          headers: const {
            'Content-Type': 'application/json',
            'Accept': 'application/json',
          },
          body: body != null ? jsonEncode(body) : null,
        ));
  }

  Future<dynamic> _send(Future<http.Response> Function() requestFn) async {
    try {
      final response = await requestFn().timeout(config.requestTimeout);
      final bodyText = utf8.decode(response.bodyBytes);
      if (response.statusCode >= 200 && response.statusCode < 300) {
        if (bodyText.trim().isEmpty) return null;
        return jsonDecode(bodyText);
      }
      String msg = 'Server responded with ${response.statusCode}';
      try {
        final parsed = jsonDecode(bodyText);
        if (parsed is Map && parsed['message'] is String) {
          msg = parsed['message'] as String;
        }
      } catch (_) {}
      throw ApiException(statusCode: response.statusCode, message: msg);
    } on TimeoutException {
      throw const ApiException(
        message: 'Request timed out connecting to CrickBro server',
        isNetworkError: true,
      );
    } on SocketException catch (e) {
      throw ApiException(
        message: 'Unable to reach CrickBro server (${e.message})',
        isNetworkError: true,
      );
    } on http.ClientException catch (e) {
      throw ApiException(
        message: 'Connection error (${e.message})',
        isNetworkError: true,
      );
    }
  }
}
