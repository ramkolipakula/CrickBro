import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/social_ai_models.dart';

class PaginatedNotificationsResult {
  final List<NotificationItemModel> items;
  final bool hasMore;

  const PaginatedNotificationsResult({
    required this.items,
    required this.hasMore,
  });
}

class UserEngagementRepository {
  final ApiClient _client;

  const UserEngagementRepository(this._client);

  Future<List<SavedMatchModel>> fetchSavedMatches({int page = 0, int size = 50}) async {
    final res = await _client.getJsonWithHeaders(
      '/api/users/saved-matches',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    return list
        .whereType<Map<String, dynamic>>()
        .map(SavedMatchModel.fromJson)
        .toList();
  }

  Future<SavedMatchModel> saveMatch({
    required String matchId,
    required String matchSource,
    String? title,
  }) async {
    final json = await _client.postJson(
      '/api/users/saved-matches',
      body: {
        'matchId': matchId,
        'matchSource': matchSource.toUpperCase(),
        'title': ?title,
      },
    ) as Map<String, dynamic>;
    return SavedMatchModel.fromJson(json);
  }

  Future<void> removeSavedMatch({
    required String matchId,
    required String matchSource,
  }) async {
    await _client.deleteJson(
      '/api/users/saved-matches/${Uri.encodeComponent(matchId)}',
      query: {'matchSource': matchSource.toUpperCase()},
    );
  }

  Future<List<SavedPlayerModel>> fetchSavedPlayers({int page = 0, int size = 50}) async {
    final res = await _client.getJsonWithHeaders(
      '/api/users/saved-players',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    return list
        .whereType<Map<String, dynamic>>()
        .map(SavedPlayerModel.fromJson)
        .toList();
  }

  Future<SavedPlayerModel> savePlayer(String playerName) async {
    final json = await _client.postJson(
      '/api/users/saved-players',
      body: {'playerName': playerName.trim()},
    ) as Map<String, dynamic>;
    return SavedPlayerModel.fromJson(json);
  }

  Future<void> removeSavedPlayer(String playerName) async {
    await _client.deleteJson(
      '/api/users/saved-players/${Uri.encodeComponent(playerName.trim())}',
    );
  }

  Future<PaginatedNotificationsResult> fetchNotifications({int page = 0, int size = 20}) async {
    final res = await _client.getJsonWithHeaders(
      '/api/discovery/notifications',
      query: {'page': '$page', 'size': '$size'},
    );
    final list = res.data as List<dynamic>? ?? const [];
    final items = list
        .whereType<Map<String, dynamic>>()
        .map(NotificationItemModel.fromJson)
        .toList();
    final rawPage = res.headers['x-page'] ?? res.headers['X-Page'];
    final rawTotalPages = res.headers['x-total-pages'] ?? res.headers['X-Total-Pages'];
    final parsedPage = rawPage != null ? int.tryParse(rawPage.trim()) : null;
    final parsedTotalPages =
        rawTotalPages != null ? int.tryParse(rawTotalPages.trim()) : null;
    final hasMore = (parsedPage != null && parsedTotalPages != null)
        ? (parsedPage + 1) < parsedTotalPages
        : false;
    return PaginatedNotificationsResult(items: items, hasMore: hasMore);
  }

  Future<int> markAllNotificationsRead() async {
    final json = await _client.patchJson('/api/discovery/notifications/read-all')
        as Map<String, dynamic>?;
    return (json?['updatedCount'] as num?)?.toInt() ?? 0;
  }
}
