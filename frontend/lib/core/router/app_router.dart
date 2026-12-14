import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/features/auth/auth_screen.dart';
import 'package:crickbro/features/ai_chat/ai_chat_screen.dart';
import 'package:crickbro/features/discovery/archive_explorer_screen.dart';
import 'package:crickbro/features/discovery/comparison_screen.dart';
import 'package:crickbro/features/discovery/matchup_explorer_screen.dart';
import 'package:crickbro/features/discovery/model_calibration_screen.dart';
import 'package:crickbro/features/discovery/notifications_screen.dart';
import 'package:crickbro/features/discovery/phase_partnership_screen.dart';
import 'package:crickbro/features/discovery/player_profile_screen.dart';
import 'package:crickbro/features/discovery/points_table_screen.dart';
import 'package:crickbro/features/discovery/search_screen.dart';
import 'package:crickbro/features/discovery/series_hub_screen.dart';
import 'package:crickbro/features/discovery/settings_screen.dart';
import 'package:crickbro/features/discovery/team_profile_screen.dart';
import 'package:crickbro/features/discovery/venue_profile_screen.dart';
import 'package:crickbro/features/home/fixtures_screen.dart';
import 'package:crickbro/features/home/home_screen.dart';
import 'package:crickbro/features/match_centre/match_centre_screen.dart';
import 'package:crickbro/features/match_centre/match_preview_screen.dart';
import 'package:crickbro/features/opening/opening_screen.dart';
import 'package:crickbro/features/reels/reels_screen.dart';
import 'package:crickbro/features/streaming/match_highlights_screen.dart';
import 'package:crickbro/features/streaming/stream_player_screen.dart';
import 'package:crickbro/features/streaming/streaming_screen.dart';
import 'package:crickbro/widgets/crick_shell.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';

GoRouter createCrickBroRouter({String initialLocation = '/opening'}) {
  final rootNavigatorKey = GlobalKey<NavigatorState>();

  void openMatchCentre(BuildContext context, String matchId, {bool isLocal = false}) {
    final encodedId = Uri.encodeComponent(matchId);
    context.push('/match/$encodedId?local=$isLocal');
  }

  return GoRouter(
    navigatorKey: rootNavigatorKey,
    initialLocation: initialLocation,
    routes: [
      GoRoute(
        path: '/opening',
        builder: (context, _) => OpeningScreen(
          onFinished: () => context.go('/home'),
        ),
      ),
      StatefulShellRoute.indexedStack(
        builder: (context, state, navigationShell) => CrickShellScaffold(
          currentIndex: navigationShell.currentIndex,
          onDestinationSelected: (idx) => navigationShell.goBranch(
            idx,
            initialLocation: idx == navigationShell.currentIndex,
          ),
          child: navigationShell,
        ),
        branches: [
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/home',
                builder: (context, _) => HomeScreen(
                  onOpenMatchCentre: (m) => openMatchCentre(
                    context,
                    m.matchId,
                    isLocal: m.isLocal,
                  ),
                  onOpenMatchPreview: (m) => context.push('/preview', extra: m),
                  onOpenSearch: () => context.push('/search'),
                  onOpenNotifications: () => context.push('/notifications'),
                  onOpenSettings: () => context.push('/settings'),
                  onOpenFixtures: () => context.push('/fixtures'),
                  onOpenSeriesHub: () => context.push('/series'),
                  onOpenPointsTable: () => context.push('/points-table'),
                  onOpenArchive: () => context.push('/archive'),
                  onOpenMatchups: () => context.push('/matchups'),
                  onOpenCompare: () => context.push('/compare'),
                  onOpenVenues: () => context.push('/venues'),
                  onOpenPhasePartnerships: () => context.push('/analytics/phases-partnerships'),
                ),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/reels',
                builder: (context, _) => const ReelsScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/ai-chat',
                builder: (context, _) => const AiChatScreen(),
              ),
            ],
          ),
          StatefulShellBranch(
            routes: [
              GoRoute(
                path: '/streaming',
                builder: (context, _) => StreamingScreen(
                  onOpenStreamPlayer: (stream) =>
                      context.push('/stream-player', extra: stream),
                  onOpenHighlights: () => context.push('/highlights'),
                ),
              ),
            ],
          ),
        ],
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/auth',
        builder: (context, _) => const AuthScreen(),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/match/:matchId',
        builder: (context, state) {
          final matchId = Uri.decodeComponent(state.pathParameters['matchId'] ?? '');
          final isLocal = state.uri.queryParameters['local'] == 'true';
          return MatchCentreScreen(
            matchId: matchId,
            isLocal: isLocal,
            onOpenPlayer: (name) =>
                context.push('/player/${Uri.encodeComponent(name)}'),
            onOpenTeam: (name) =>
                context.push('/team/${Uri.encodeComponent(name)}'),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/preview',
        builder: (context, state) {
          final match = state.extra as MatchSummaryModel;
          return MatchPreviewScreen(
            match: match,
            onOpenMatchCentre: () => openMatchCentre(
              context,
              match.matchId,
              isLocal: match.isLocal,
            ),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/search',
        builder: (context, _) => SearchScreen(
          onOpenMatch: (id, isLocal) =>
              openMatchCentre(context, id, isLocal: isLocal),
          onOpenPlayer: (name) =>
              context.push('/player/${Uri.encodeComponent(name)}'),
          onOpenTeam: (name) =>
              context.push('/team/${Uri.encodeComponent(name)}'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/notifications',
        builder: (context, _) => NotificationsScreen(
          onOpenMatch: (matchId) => openMatchCentre(context, matchId),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/settings',
        builder: (context, _) => SettingsScreen(
          onOpenArchive: () => context.push('/archive'),
          onOpenCalibration: () => context.push('/intelligence/calibration'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/archive',
        builder: (context, _) => ArchiveExplorerScreen(
          onOpenLocalMatch: (id) => openMatchCentre(context, id, isLocal: true),
          onOpenAuth: () => context.push('/auth'),
          onOpenMatchups: () => context.push('/matchups'),
          onOpenCompare: () => context.push('/compare'),
          onOpenVenues: () => context.push('/venues'),
          onOpenPhasePartnerships: () => context.push('/analytics/phases-partnerships'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/fixtures',
        builder: (context, _) => FixturesScreen(
          onOpenMatch: (m) => openMatchCentre(
            context,
            m.matchId,
            isLocal: m.isLocal,
          ),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/series',
        builder: (context, state) => SeriesHubScreen(
          initialSeriesId: state.uri.queryParameters['seriesId'],
          onOpenPointsTable: (seriesId) => context.push(
            seriesId != null && seriesId.isNotEmpty
                ? '/points-table?seriesId=${Uri.encodeComponent(seriesId)}'
                : '/points-table',
          ),
          onOpenMatchCentre: (matchId) =>
              openMatchCentre(context, matchId, isLocal: true),
          onOpenPlayer: (name) =>
              context.push('/player/${Uri.encodeComponent(name)}'),
          onOpenTeam: (name) =>
              context.push('/team/${Uri.encodeComponent(name)}'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/points-table',
        builder: (context, state) => PointsTableScreen(
          seriesId: state.uri.queryParameters['seriesId'],
          onOpenTeam: (name) =>
              context.push('/team/${Uri.encodeComponent(name)}'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/player/:name',
        builder: (context, state) {
          final name = Uri.decodeComponent(state.pathParameters['name'] ?? '');
          return PlayerProfileScreen(
            playerName: name,
            onSelectPlayer: (selected) =>
                context.push('/player/${Uri.encodeComponent(selected)}'),
            onExploreMatchups: (batter) =>
                context.push('/matchups?batter=${Uri.encodeComponent(batter)}'),
            onComparePlayer: (player) =>
                context.push('/compare?tab=players&a=${Uri.encodeComponent(player)}'),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/team/:name',
        builder: (context, state) {
          final name = Uri.decodeComponent(state.pathParameters['name'] ?? '');
          return TeamProfileScreen(
            teamName: name,
            onSelectTeam: (selected) =>
                context.push('/team/${Uri.encodeComponent(selected)}'),
            onOpenPlayer: (player) =>
                context.push('/player/${Uri.encodeComponent(player)}'),
            onOpenMatch: (matchId, isLocal) =>
                openMatchCentre(context, matchId, isLocal: isLocal),
            onCompareTeam: (team) =>
                context.push('/compare?tab=teams&a=${Uri.encodeComponent(team)}'),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/matchups',
        builder: (context, state) => MatchupExplorerScreen(
          initialBatter: state.uri.queryParameters['batter'],
          initialBowler: state.uri.queryParameters['bowler'],
          onOpenMatch: (matchId, isLocal) =>
              openMatchCentre(context, matchId, isLocal: isLocal),
          onOpenPlayer: (player) =>
              context.push('/player/${Uri.encodeComponent(player)}'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/compare',
        builder: (context, state) {
          final tabStr = state.uri.queryParameters['tab'];
          final initialTab = tabStr == 'teams' ? 1 : 0;
          return ComparisonScreen(
            initialTab: initialTab,
            initialFirst: state.uri.queryParameters['a'],
            initialSecond: state.uri.queryParameters['b'],
            onOpenMatch: (matchId, isLocal) =>
                openMatchCentre(context, matchId, isLocal: isLocal),
            onExploreMatchup: (batter, bowler) => context.push(
              '/matchups?batter=${Uri.encodeComponent(batter)}&bowler=${Uri.encodeComponent(bowler)}',
            ),
            onOpenPlayer: (player) =>
                context.push('/player/${Uri.encodeComponent(player)}'),
            onOpenTeam: (team) =>
                context.push('/team/${Uri.encodeComponent(team)}'),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/stream-player',
        builder: (context, state) {
          final stream = state.extra as WatchAlongStreamModel;
          return StreamPlayerScreen(stream: stream);
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/highlights',
        builder: (context, _) => const MatchHighlightsScreen(),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/venues',
        builder: (context, _) => VenueProfileScreen(
          onOpenMatch: (matchId, isLocal) =>
              openMatchCentre(context, matchId, isLocal: isLocal),
          onOpenPlayer: (player) =>
              context.push('/player/${Uri.encodeComponent(player)}'),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/venues/:venueKey',
        builder: (context, state) {
          final key = Uri.decodeComponent(state.pathParameters['venueKey'] ?? '');
          return VenueProfileScreen(
            initialVenueKey: key,
            onOpenMatch: (matchId, isLocal) =>
                openMatchCentre(context, matchId, isLocal: isLocal),
            onOpenPlayer: (player) =>
                context.push('/player/${Uri.encodeComponent(player)}'),
          );
        },
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/analytics/phases-partnerships',
        builder: (context, _) => PhaseAndPartnershipExplorerScreen(
          onOpenMatch: (matchId, isLocal) =>
              openMatchCentre(context, matchId, isLocal: isLocal),
        ),
      ),
      GoRoute(
        parentNavigatorKey: rootNavigatorKey,
        path: '/intelligence/calibration',
        builder: (context, _) => const ModelCalibrationScreen(),
      ),
    ],
  );
}
