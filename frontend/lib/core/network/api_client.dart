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

class PagedResult<T> {
  final List<T> items;
  final int page;
  final int size;
  final int totalElements;
  final int totalPages;

  const PagedResult({
    required this.items,
    required this.page,
    required this.size,
    required this.totalElements,
    required this.totalPages,
  });

  bool get hasMore => page + 1 < totalPages;
}

class JsonWithHeaders {
  final dynamic data;
  final Map<String, String> headers;

  const JsonWithHeaders(this.data, this.headers);
}

class ApiClient {
  final ApiConfig config;
  final http.Client _http;
  String? Function()? accessTokenProvider;
  void Function()? onUnauthorized;

  ApiClient({
    required this.config,
    http.Client? httpClient,
    this.accessTokenProvider,
    this.onUnauthorized,
  }) : _http = httpClient ?? http.Client();

  Map<String, String> _authHeaders([Map<String, String>? extra]) {
    final token = accessTokenProvider?.call();
    return {
      'Accept': 'application/json',
      if (token != null && token.isNotEmpty) 'Authorization': 'Bearer $token',
      ...?extra,
    };
  }

  Future<dynamic> getJson(String path, {Map<String, String>? query}) async {
    return _send(() => _http.get(
          config.uri(path, query),
          headers: _authHeaders(),
        ));
  }

  Future<JsonWithHeaders> getJsonWithHeaders(String path, {Map<String, String>? query}) async {
    try {
      final response = await _http
          .get(
            config.uri(path, query),
            headers: _authHeaders(),
          )
          .timeout(config.requestTimeout);
      if (response.statusCode >= 200 && response.statusCode < 300) {
        final bodyText = utf8.decode(response.bodyBytes);
        final decoded = bodyText.trim().isEmpty ? null : jsonDecode(bodyText);
        return JsonWithHeaders(decoded, response.headers);
      }
      final bodyText = utf8.decode(response.bodyBytes);
      if (response.statusCode == 401) {
        onUnauthorized?.call();
      }
      throw ApiException(
        statusCode: response.statusCode,
        message: _extractErrorMessage(response.statusCode, bodyText),
      );
    } on TimeoutException {
      throw const ApiException(message: 'Request timed out', isNetworkError: true);
    } on SocketException catch (e) {
      throw ApiException(message: 'Network error: ${e.message}', isNetworkError: true);
    } on http.ClientException catch (e) {
      throw ApiException(message: 'Network error: ${e.message}', isNetworkError: true);
    }
  }

  Future<dynamic> postJson(
    String path, {
    Object? body,
    Map<String, String>? query,
    Map<String, String>? headers,
  }) async {
    return _send(() => _http.post(
          config.uri(path, query),
          headers: _authHeaders({
            'Content-Type': 'application/json',
            ...?headers,
          }),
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
          headers: _authHeaders({'Content-Type': 'application/json'}),
          body: body != null ? jsonEncode(body) : null,
        ));
  }

  Future<dynamic> patchJson(
    String path, {
    Object? body,
    Map<String, String>? query,
  }) async {
    return _send(() => _http.patch(
          config.uri(path, query),
          headers: _authHeaders({'Content-Type': 'application/json'}),
          body: body != null ? jsonEncode(body) : null,
        ));
  }

  Future<dynamic> deleteJson(
    String path, {
    Map<String, String>? query,
  }) async {
    return _send(() => _http.delete(
          config.uri(path, query),
          headers: _authHeaders(),
        ));
  }

  Future<dynamic> postMultipart(
    String path, {
    required List<http.MultipartFile> files,
    Map<String, String>? query,
    Duration? timeout,
  }) async {
    try {
      final request = http.MultipartRequest('POST', config.uri(path, query));
      request.headers.addAll(_authHeaders());
      request.files.addAll(files);
      final streamed = await _http.send(request).timeout(timeout ?? config.requestTimeout);
      final response = await http.Response.fromStream(streamed);
      final bodyText = utf8.decode(response.bodyBytes);
      if (response.statusCode >= 200 && response.statusCode < 300) {
        if (bodyText.trim().isEmpty) return null;
        return jsonDecode(bodyText);
      }
      if (response.statusCode == 401) {
        onUnauthorized?.call();
      }
      throw ApiException(
        statusCode: response.statusCode,
        message: _extractErrorMessage(response.statusCode, bodyText),
      );
    } on TimeoutException {
      throw const ApiException(
        message: 'Upload timed out connecting to CrickBro server',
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

  String _extractErrorMessage(int statusCode, String bodyText) {
    try {
      final parsed = jsonDecode(bodyText);
      if (parsed is Map && parsed['message'] is String && (parsed['message'] as String).trim().isNotEmpty) {
        return parsed['message'] as String;
      }
    } catch (_) {}
    if (statusCode == 401) return 'Authentication required';
    if (statusCode == 403) return 'Operator authorization required for this action';
    if (statusCode == 413) return 'Uploaded archive exceeds the 25MB limit';
    if (statusCode == 429) return 'Rate limit exceeded. Please wait before retrying.';
    return 'Server responded with $statusCode';
  }

  Future<dynamic> _send(Future<http.Response> Function() requestFn) async {
    try {
      final response = await requestFn().timeout(config.requestTimeout);
      final bodyText = utf8.decode(response.bodyBytes);
      if (response.statusCode >= 200 && response.statusCode < 300) {
        if (bodyText.trim().isEmpty) return null;
        return jsonDecode(bodyText);
      }
      if (response.statusCode == 401) {
        onUnauthorized?.call();
      }
      throw ApiException(
        statusCode: response.statusCode,
        message: _extractErrorMessage(response.statusCode, bodyText),
      );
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
