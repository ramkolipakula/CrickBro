import 'dart:async';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:http/http.dart' as http;
import 'package:provider/provider.dart';

/// Constructs [AppState] with Supabase Auth (when configured) and wires
/// [ApiClient.accessTokenProvider] and [ApiClient.onUnauthorized] (DEF-018).
AppState createAppState(ApiConfig config, {http.Client? httpClient}) {
  final apiClient = ApiClient(config: config, httpClient: httpClient);
  final apiService = CrickbroApiService(apiClient);
  final authService = config.isSupabaseAuthConfigured
      ? SupabaseAuthService(config: config, httpClient: httpClient)
      : null;
  final appState = AppState(api: apiService, authService: authService);
  apiClient.accessTokenProvider = () => appState.accessToken;
  apiClient.onUnauthorized = () {
    if (appState.isAuthenticated) {
      unawaited(appState.handleUnauthorized());
    }
  };
  return appState;
}

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  try {
    final config = ApiConfig.fromEnvironment();
    final appState = createAppState(config);
    final auth = appState.authService;
    if (auth != null) {
      try {
        final restored = await auth.restoreSession().timeout(const Duration(seconds: 2));
        if (restored != null) {
          appState.setAuthSession(restored);
        }
      } catch (_) {
        // Storage unavailable or blocked; continue safely as guest.
      }
    }
    unawaited(appState.initialize());
    runApp(CrickBroApp(appState: appState));
  } on StateError catch (err) {
    runApp(
      MaterialApp(
        debugShowCheckedModeBanner: false,
        home: Scaffold(
          body: Center(
            child: Padding(
              padding: const EdgeInsets.all(24),
              child: Text(
                'Configuration Error: ${err.message}',
                textAlign: TextAlign.center,
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class CrickBroApp extends StatefulWidget {
  final AppState appState;
  final String initialLocation;

  const CrickBroApp({
    super.key,
    required this.appState,
    this.initialLocation = '/opening',
  });

  @override
  State<CrickBroApp> createState() => _CrickBroAppState();
}

class _CrickBroAppState extends State<CrickBroApp> {
  late final GoRouter _router;

  @override
  void initState() {
    super.initState();
    _router = createCrickBroRouter(initialLocation: widget.initialLocation);
  }

  @override
  void dispose() {
    _router.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    return ChangeNotifierProvider<AppState>.value(
      value: widget.appState,
      child: MaterialApp.router(
        title: 'CrickBro',
        debugShowCheckedModeBanner: false,
        theme: CrickTheme.buildLightTheme(),
        routerConfig: _router,
      ),
    );
  }
}
