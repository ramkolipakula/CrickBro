import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/router/app_router.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  try {
    final config = ApiConfig.fromEnvironment();
    final apiService = CrickbroApiService(ApiClient(config: config));
    final appState = AppState(api: apiService)..initialize();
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
