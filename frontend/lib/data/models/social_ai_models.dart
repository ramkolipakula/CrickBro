import 'package:crickbro/data/models/match_models.dart';

class ReelModel {
  final String id;
  final String creatorName;
  final String creatorHandle;
  final String creatorInitials;
  final String title;
  final String caption;
  final String matchTag;
  final String category;
  final int durationSeconds;
  final String thumbnailKey;
  final int likesCount;
  final int commentsCount;
  final int sharesCount;
  final int viewsCount;
  final bool liked;
  final bool saved;
  final bool followingCreator;

  const ReelModel({
    required this.id,
    required this.creatorName,
    required this.creatorHandle,
    required this.creatorInitials,
    required this.title,
    required this.caption,
    required this.matchTag,
    required this.category,
    required this.durationSeconds,
    required this.thumbnailKey,
    required this.likesCount,
    required this.commentsCount,
    required this.sharesCount,
    required this.viewsCount,
    required this.liked,
    required this.saved,
    required this.followingCreator,
  });

  String get assetPath {
    switch (thumbnailKey) {
      case 'stadium_night':
        return 'assets/images/stadium_night.jpg';
      case 'stadium_day':
        return 'assets/images/stadium_day.jpg';
      case 'batsman_field':
        return 'assets/images/batsman_field.jpg';
      case 'batsman_action':
      default:
        return 'assets/images/batsman_action.jpg';
    }
  }

  ReelModel copyWith({
    int? likesCount,
    int? commentsCount,
    int? sharesCount,
    bool? liked,
    bool? saved,
    bool? followingCreator,
  }) {
    return ReelModel(
      id: id,
      creatorName: creatorName,
      creatorHandle: creatorHandle,
      creatorInitials: creatorInitials,
      title: title,
      caption: caption,
      matchTag: matchTag,
      category: category,
      durationSeconds: durationSeconds,
      thumbnailKey: thumbnailKey,
      likesCount: likesCount ?? this.likesCount,
      commentsCount: commentsCount ?? this.commentsCount,
      sharesCount: sharesCount ?? this.sharesCount,
      viewsCount: viewsCount,
      liked: liked ?? this.liked,
      saved: saved ?? this.saved,
      followingCreator: followingCreator ?? this.followingCreator,
    );
  }

  factory ReelModel.fromJson(Map<String, dynamic> json) {
    return ReelModel(
      id: (json['id'] ?? '').toString(),
      creatorName: (json['creatorName'] ?? '').toString(),
      creatorHandle: (json['creatorHandle'] ?? '').toString(),
      creatorInitials: (json['creatorInitials'] ?? 'CB').toString(),
      title: (json['title'] ?? '').toString(),
      caption: (json['caption'] ?? '').toString(),
      matchTag: (json['matchTag'] ?? '').toString(),
      category: (json['category'] ?? 'HIGHLIGHTS').toString(),
      durationSeconds: (json['durationSeconds'] as num?)?.toInt() ?? 18,
      thumbnailKey: (json['thumbnailKey'] ?? 'batsman_action').toString(),
      likesCount: (json['likesCount'] as num?)?.toInt() ?? 0,
      commentsCount: (json['commentsCount'] as num?)?.toInt() ?? 0,
      sharesCount: (json['sharesCount'] as num?)?.toInt() ?? 0,
      viewsCount: (json['viewsCount'] as num?)?.toInt() ?? 0,
      liked: json['liked'] as bool? ?? false,
      saved: json['saved'] as bool? ?? false,
      followingCreator: json['followingCreator'] as bool? ?? false,
    );
  }
}

class ReelCommentModel {
  final String id;
  final String authorName;
  final String body;
  final DateTime? createdAt;

  const ReelCommentModel({
    required this.id,
    required this.authorName,
    required this.body,
    this.createdAt,
  });

  factory ReelCommentModel.fromJson(Map<String, dynamic> json) {
    return ReelCommentModel(
      id: (json['id'] ?? '').toString(),
      authorName: (json['authorName'] ?? 'Fan').toString(),
      body: (json['body'] ?? '').toString(),
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
    );
  }
}

class CreatorProfileModel {
  final String name;
  final String handle;
  final String initials;
  final String bio;
  final int followersCount;
  final bool following;
  final List<ReelModel> reels;

  const CreatorProfileModel({
    required this.name,
    required this.handle,
    required this.initials,
    required this.bio,
    required this.followersCount,
    required this.following,
    required this.reels,
  });

  factory CreatorProfileModel.fromJson(Map<String, dynamic> json) {
    return CreatorProfileModel(
      name: (json['name'] ?? '').toString(),
      handle: (json['handle'] ?? '').toString(),
      initials: (json['initials'] ?? 'CB').toString(),
      bio: (json['bio'] ?? '').toString(),
      followersCount: (json['followersCount'] as num?)?.toInt() ?? 0,
      following: json['following'] as bool? ?? false,
      reels: (json['reels'] as List<dynamic>? ?? const [])
          .map((e) => ReelModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class AiCitationModel {
  final String dataSource;
  final String entityType;
  final String entityName;
  final int? sampleSize;
  final String? coverageNote;
  final String? modelSource;
  final String? modelVersion;
  final String? confidenceNote;

  const AiCitationModel({
    required this.dataSource,
    required this.entityType,
    required this.entityName,
    this.sampleSize,
    this.coverageNote,
    this.modelSource,
    this.modelVersion,
    this.confidenceNote,
  });

  factory AiCitationModel.fromJson(Map<String, dynamic> json) {
    return AiCitationModel(
      dataSource: (json['dataSource'] ?? '').toString(),
      entityType: (json['entityType'] ?? '').toString(),
      entityName: (json['entityName'] ?? '').toString(),
      sampleSize: (json['sampleSize'] as num?)?.toInt(),
      coverageNote: json['coverageNote'] as String?,
      modelSource: json['modelSource'] as String?,
      modelVersion: json['modelVersion'] as String?,
      confidenceNote: json['confidenceNote'] as String?,
    );
  }
}

class AiMessageModel {
  final String id;
  final String role;
  final String? headline;
  final String content;
  final String? keyFactor;
  final List<String> evidenceBullets;
  final List<AiCitationModel> citations;
  final String responseMode;
  final bool isHistoricalMessage;
  final DateTime? createdAt;

  const AiMessageModel({
    required this.id,
    required this.role,
    this.headline,
    required this.content,
    this.keyFactor,
    required this.evidenceBullets,
    this.citations = const [],
    required this.responseMode,
    this.isHistoricalMessage = false,
    this.createdAt,
  });

  factory AiMessageModel.fromJson(Map<String, dynamic> json) {
    return AiMessageModel(
      id: (json['id'] ?? '').toString(),
      role: (json['role'] ?? 'ASSISTANT').toString(),
      headline: json['headline'] as String?,
      content: (json['content'] ?? '').toString(),
      keyFactor: json['keyFactor'] as String?,
      evidenceBullets: (json['evidenceBullets'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
      citations: (json['citations'] as List<dynamic>? ?? const [])
          .whereType<Map<String, dynamic>>()
          .map(AiCitationModel.fromJson)
          .toList(),
      responseMode: (json['responseMode'] ?? 'GROUNDED_ENGINE').toString(),
      isHistoricalMessage: true,
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
    );
  }
}

class AiConversationSummaryModel {
  final String id;
  final String title;
  final String? matchId;
  final String? matchSource;
  final String? playerContext;
  final DateTime? updatedAt;

  const AiConversationSummaryModel({
    required this.id,
    required this.title,
    this.matchId,
    this.matchSource,
    this.playerContext,
    this.updatedAt,
  });

  factory AiConversationSummaryModel.fromJson(Map<String, dynamic> json) {
    return AiConversationSummaryModel(
      id: (json['id'] ?? '').toString(),
      title: (json['title'] ?? 'Cricket briefing').toString(),
      matchId: json['matchId'] as String?,
      matchSource: json['matchSource'] as String?,
      playerContext: json['playerContext'] as String?,
      updatedAt: json['updatedAt'] != null
          ? DateTime.tryParse(json['updatedAt'].toString())
          : null,
    );
  }
}

class AiChatResponseModel {
  final String conversationId;
  final String title;
  final String headline;
  final String answer;
  final String keyFactor;
  final List<String> evidenceBullets;
  final List<AiCitationModel> citations;
  final String responseMode;
  final String honestyNote;

  const AiChatResponseModel({
    required this.conversationId,
    required this.title,
    required this.headline,
    required this.answer,
    required this.keyFactor,
    required this.evidenceBullets,
    this.citations = const [],
    required this.responseMode,
    required this.honestyNote,
  });

  factory AiChatResponseModel.fromJson(Map<String, dynamic> json) {
    return AiChatResponseModel(
      conversationId: (json['conversationId'] ?? '').toString(),
      title: (json['title'] ?? '').toString(),
      headline: (json['headline'] ?? '').toString(),
      answer: (json['answer'] ?? '').toString(),
      keyFactor: (json['keyFactor'] ?? '').toString(),
      evidenceBullets: (json['evidenceBullets'] as List<dynamic>? ?? const [])
          .map((e) => e.toString())
          .toList(),
      citations: (json['citations'] as List<dynamic>? ?? const [])
          .whereType<Map<String, dynamic>>()
          .map(AiCitationModel.fromJson)
          .toList(),
      responseMode: (json['responseMode'] ?? 'GROUNDED_ENGINE').toString(),
      honestyNote: (json['honestyNote'] ?? '').toString(),
    );
  }
}

class FanChatMessageModel {
  final String id;
  final String senderAlias;
  final String body;
  final bool fromPeer;
  final DateTime? sentAt;

  const FanChatMessageModel({
    required this.id,
    required this.senderAlias,
    required this.body,
    required this.fromPeer,
    this.sentAt,
  });

  factory FanChatMessageModel.fromJson(Map<String, dynamic> json) {
    return FanChatMessageModel(
      id: (json['id'] ?? '').toString(),
      senderAlias: (json['senderAlias'] ?? 'Fan').toString(),
      body: (json['body'] ?? '').toString(),
      fromPeer: json['fromPeer'] as bool? ?? false,
      sentAt: json['sentAt'] != null
          ? DateTime.tryParse(json['sentAt'].toString())
          : null,
    );
  }
}

class FanSessionModel {
  final String sessionId;
  final String status; // SEARCHING, CONNECTED, ENDED
  final String peerAlias;
  final String sharedInterests;
  final String mode; // VIDEO, VOICE, TEXT
  final String privacyNotice;
  final String transportNotice;
  final List<FanChatMessageModel> messages;

  const FanSessionModel({
    required this.sessionId,
    required this.status,
    required this.peerAlias,
    required this.sharedInterests,
    required this.mode,
    required this.privacyNotice,
    required this.transportNotice,
    required this.messages,
  });

  factory FanSessionModel.fromJson(Map<String, dynamic> json) {
    return FanSessionModel(
      sessionId: (json['sessionId'] ?? '').toString(),
      status: (json['status'] ?? 'SEARCHING').toString(),
      peerAlias: (json['peerAlias'] ?? 'Cricket Fan').toString(),
      sharedInterests: (json['sharedInterests'] ?? '').toString(),
      mode: (json['mode'] ?? 'VIDEO').toString(),
      privacyNotice: (json['privacyNotice'] ?? '').toString(),
      transportNotice: (json['transportNotice'] ?? '').toString(),
      messages: (json['messages'] as List<dynamic>? ?? const [])
          .map((e) => FanChatMessageModel.fromJson(e as Map<String, dynamic>))
          .toList(),
    );
  }
}

class WatchAlongStreamModel {
  final String matchId;
  final String title;
  final String subtitle;
  final String statusText;
  final bool live;
  final String qualityLabel;
  final String thumbnailKey;

  const WatchAlongStreamModel({
    required this.matchId,
    required this.title,
    required this.subtitle,
    required this.statusText,
    required this.live,
    required this.qualityLabel,
    required this.thumbnailKey,
  });

  String get assetPath => thumbnailKey == 'stadium_day'
      ? 'assets/images/stadium_day.jpg'
      : 'assets/images/stadium_night.jpg';

  factory WatchAlongStreamModel.fromJson(Map<String, dynamic> json) {
    return WatchAlongStreamModel(
      matchId: (json['matchId'] ?? '').toString(),
      title: (json['title'] ?? '').toString(),
      subtitle: (json['subtitle'] ?? '').toString(),
      statusText: (json['statusText'] ?? '').toString(),
      live: json['live'] as bool? ?? false,
      qualityLabel: (json['qualityLabel'] ?? 'HD').toString(),
      thumbnailKey: (json['thumbnailKey'] ?? 'stadium_night').toString(),
    );
  }
}

class HighlightClipModel {
  final String id;
  final String title;
  final String category;
  final String duration;
  final String viewsLabel;
  final String thumbnailKey;

  const HighlightClipModel({
    required this.id,
    required this.title,
    required this.category,
    required this.duration,
    required this.viewsLabel,
    required this.thumbnailKey,
  });

  String get assetPath {
    switch (thumbnailKey) {
      case 'stadium_night':
        return 'assets/images/stadium_night.jpg';
      case 'stadium_day':
        return 'assets/images/stadium_day.jpg';
      case 'batsman_field':
        return 'assets/images/batsman_field.jpg';
      case 'batsman_action':
      default:
        return 'assets/images/batsman_action.jpg';
    }
  }

  factory HighlightClipModel.fromJson(Map<String, dynamic> json) {
    return HighlightClipModel(
      id: (json['id'] ?? '').toString(),
      title: (json['title'] ?? '').toString(),
      category: (json['category'] ?? 'Batting').toString(),
      duration: (json['duration'] ?? '3:00').toString(),
      viewsLabel: (json['viewsLabel'] ?? '').toString(),
      thumbnailKey: (json['thumbnailKey'] ?? 'batsman_action').toString(),
    );
  }
}

class StreamingHubModel {
  final List<WatchAlongStreamModel> liveStreams;
  final List<MatchSummaryModel> upcomingMatches;
  final List<HighlightClipModel> highlights;
  final String infrastructureNote;

  const StreamingHubModel({
    required this.liveStreams,
    required this.upcomingMatches,
    required this.highlights,
    required this.infrastructureNote,
  });

  factory StreamingHubModel.fromJson(Map<String, dynamic> json) {
    return StreamingHubModel(
      liveStreams: (json['liveStreams'] as List<dynamic>? ?? const [])
          .map((e) => WatchAlongStreamModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      upcomingMatches: (json['upcomingMatches'] as List<dynamic>? ?? const [])
          .map((e) => MatchSummaryModel.fromLiveJson(e as Map<String, dynamic>))
          .toList(),
      highlights: (json['highlights'] as List<dynamic>? ?? const [])
          .map((e) => HighlightClipModel.fromJson(e as Map<String, dynamic>))
          .toList(),
      infrastructureNote: (json['infrastructureNote'] ?? '').toString(),
    );
  }
}

class UserPreferenceModel {
  final String clientId;
  final String displayName;
  final String email;
  final List<String> favoriteTeams;
  final List<String> favoritePlayers;
  final bool notificationsEnabled;
  final String streamingQuality;
  final bool dataSaver;

  const UserPreferenceModel({
    required this.clientId,
    required this.displayName,
    required this.email,
    required this.favoriteTeams,
    required this.favoritePlayers,
    required this.notificationsEnabled,
    required this.streamingQuality,
    required this.dataSaver,
  });

  UserPreferenceModel copyWith({
    String? displayName,
    String? email,
    List<String>? favoriteTeams,
    List<String>? favoritePlayers,
    bool? notificationsEnabled,
    String? streamingQuality,
    bool? dataSaver,
  }) {
    return UserPreferenceModel(
      clientId: clientId,
      displayName: displayName ?? this.displayName,
      email: email ?? this.email,
      favoriteTeams: favoriteTeams ?? this.favoriteTeams,
      favoritePlayers: favoritePlayers ?? this.favoritePlayers,
      notificationsEnabled: notificationsEnabled ?? this.notificationsEnabled,
      streamingQuality: streamingQuality ?? this.streamingQuality,
      dataSaver: dataSaver ?? this.dataSaver,
    );
  }

  Map<String, dynamic> toJson() => {
        'clientId': clientId,
        'displayName': displayName,
        'email': email,
        'favoriteTeams': favoriteTeams,
        'favoritePlayers': favoritePlayers,
        'notificationsEnabled': notificationsEnabled,
        'streamingQuality': streamingQuality,
        'dataSaver': dataSaver,
      };

  factory UserPreferenceModel.fromJson(Map<String, dynamic> json) {
    return UserPreferenceModel(
      clientId: (json['clientId'] ?? 'default-client').toString(),
      displayName: (json['displayName'] ?? 'Arjun Kapoor').toString(),
      email: (json['email'] ?? 'arjun.k@email.com').toString(),
      favoriteTeams: (json['favoriteTeams'] as List<dynamic>? ?? const ['India'])
          .map((e) => e.toString())
          .toList(),
      favoritePlayers:
          (json['favoritePlayers'] as List<dynamic>? ?? const ['Virat Kohli'])
              .map((e) => e.toString())
              .toList(),
      notificationsEnabled: json['notificationsEnabled'] as bool? ?? true,
      streamingQuality: (json['streamingQuality'] ?? 'Auto HD').toString(),
      dataSaver: json['dataSaver'] as bool? ?? false,
    );
  }
}

class SearchHitModel {
  final String matchId;
  final String source;
  final String title;
  final String format;
  final String statusText;

  const SearchHitModel({
    required this.matchId,
    required this.source,
    required this.title,
    required this.format,
    required this.statusText,
  });

  factory SearchHitModel.fromJson(Map<String, dynamic> json) {
    return SearchHitModel(
      matchId: (json['matchId'] ?? '').toString(),
      source: (json['source'] ?? 'LOCAL').toString(),
      title: (json['title'] ?? '').toString(),
      format: (json['format'] ?? 'T20').toString(),
      statusText: (json['statusText'] ?? '').toString(),
    );
  }
}

class NotificationItemModel {
  final String id;
  final String title;
  final String subtitle;
  final String timeLabel;
  final String type;
  final String? matchId;
  final bool read;

  const NotificationItemModel({
    required this.id,
    required this.title,
    required this.subtitle,
    required this.timeLabel,
    required this.type,
    this.matchId,
    this.read = false,
  });

  NotificationItemModel copyWith({bool? read}) => NotificationItemModel(
        id: id,
        title: title,
        subtitle: subtitle,
        timeLabel: timeLabel,
        type: type,
        matchId: matchId,
        read: read ?? this.read,
      );

  factory NotificationItemModel.fromJson(Map<String, dynamic> json) {
    final createdAtRaw = json['createdAt']?.toString();
    final createdAt = createdAtRaw != null ? DateTime.tryParse(createdAtRaw) : null;
    final rawTime = (json['timeLabel'] ?? '').toString();
    final timeLabel = rawTime.isNotEmpty
        ? rawTime
        : (createdAt != null
            ? '${createdAt.month}/${createdAt.day} ${createdAt.hour.toString().padLeft(2, '0')}:${createdAt.minute.toString().padLeft(2, '0')}'
            : '');
    return NotificationItemModel(
      id: (json['id'] ?? '').toString(),
      title: (json['title'] ?? '').toString(),
      subtitle: (json['body'] ?? json['subtitle'] ?? '').toString(),
      timeLabel: timeLabel,
      type: (json['category'] ?? json['type'] ?? 'INFO').toString(),
      matchId: json['matchId'] as String?,
      read: json['read'] as bool? ?? false,
    );
  }
}

class SavedMatchModel {
  final String id;
  final String matchId;
  final String matchSource;
  final String? title;
  final DateTime? createdAt;

  const SavedMatchModel({
    required this.id,
    required this.matchId,
    required this.matchSource,
    this.title,
    this.createdAt,
  });

  factory SavedMatchModel.fromJson(Map<String, dynamic> json) {
    return SavedMatchModel(
      id: (json['id'] ?? '').toString(),
      matchId: (json['matchId'] ?? '').toString(),
      matchSource: (json['matchSource'] ?? 'LIVE').toString().toUpperCase(),
      title: json['title'] as String?,
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
    );
  }
}

class SavedPlayerModel {
  final String id;
  final String playerName;
  final DateTime? createdAt;

  const SavedPlayerModel({
    required this.id,
    required this.playerName,
    this.createdAt,
  });

  factory SavedPlayerModel.fromJson(Map<String, dynamic> json) {
    return SavedPlayerModel(
      id: (json['id'] ?? '').toString(),
      playerName: (json['playerName'] ?? '').toString(),
      createdAt: json['createdAt'] != null
          ? DateTime.tryParse(json['createdAt'].toString())
          : null,
    );
  }
}
