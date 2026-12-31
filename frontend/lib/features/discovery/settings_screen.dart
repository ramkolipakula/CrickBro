import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/features/auth/auth_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class SettingsScreen extends StatelessWidget {
  final VoidCallback? onOpenArchive;
  final VoidCallback? onOpenCalibration;

  const SettingsScreen({
    super.key,
    this.onOpenArchive,
    this.onOpenCalibration,
  });

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final prefs = state.preferences;

    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Row(
              children: [
                CircleAvatar(
                  radius: 22,
                  backgroundColor: CrickColors.secondarySurface,
                  child: Text(
                    _initials(prefs.displayName),
                    style: const TextStyle(
                      fontWeight: FontWeight.w600,
                      color: CrickColors.inkPrimary,
                    ),
                  ),
                ),
                const SizedBox(width: CrickSpacing.lg),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        prefs.displayName,
                        style: Theme.of(context).textTheme.titleMedium,
                      ),
                      Text(
                        state.isAuthenticated
                            ? (state.currentUserEmail?.isNotEmpty == true ? state.currentUserEmail! : prefs.email)
                            : 'Not signed in',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                TextButton(
                  onPressed: () {
                    if (state.isAuthenticated) {
                      state.signOut();
                    } else {
                      Navigator.of(context).push(
                        MaterialPageRoute<void>(builder: (_) => const AuthScreen()),
                      );
                    }
                  },
                  child: Text(state.isAuthenticated ? 'Sign Out' : 'Sign In'),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.lg),
          CrickCard(
            child: Column(
              children: [
                ListTile(
                  title: const Text('Favorite teams'),
                  subtitle: prefs.favoriteTeams.isEmpty
                      ? null
                      : Padding(
                          padding: const EdgeInsets.only(top: 6),
                          child: Wrap(
                            spacing: 6,
                            runSpacing: 4,
                            children: prefs.favoriteTeams
                                .map(
                                  (t) => InputChip(
                                    label: Text(t),
                                    onDeleted: () => _savePrefs(
                                      context,
                                      state,
                                      prefs.copyWith(
                                        favoriteTeams: prefs.favoriteTeams
                                            .where((x) => x != t)
                                            .toList(),
                                      ),
                                    ),
                                  ),
                                )
                                .toList(),
                          ),
                        ),
                  trailing: const Icon(LucideIcons.chevronRight, size: 16),
                  onTap: () => _pickFavoriteTeam(context, state),
                ),
                const Divider(),
                ListTile(
                  title: const Text('Favorite players'),
                  subtitle: prefs.favoritePlayers.isEmpty
                      ? null
                      : Padding(
                          padding: const EdgeInsets.only(top: 6),
                          child: Wrap(
                            spacing: 6,
                            runSpacing: 4,
                            children: prefs.favoritePlayers
                                .map(
                                  (p) => InputChip(
                                    label: Text(p),
                                    onDeleted: () => _savePrefs(
                                      context,
                                      state,
                                      prefs.copyWith(
                                        favoritePlayers: prefs.favoritePlayers
                                            .where((x) => x != p)
                                            .toList(),
                                      ),
                                    ),
                                  ),
                                )
                                .toList(),
                          ),
                        ),
                  trailing: const Icon(LucideIcons.chevronRight, size: 16),
                  onTap: () => _pickFavoritePlayer(context, state),
                ),
                const Divider(),
                SwitchListTile(
                  title: const Text('Notifications'),
                  value: prefs.notificationsEnabled,
                  activeThumbColor: CrickColors.crimson,
                  onChanged: (v) => state.updatePreferences(
                    prefs.copyWith(notificationsEnabled: v),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.lg),
          CrickCard(
            child: Column(
              children: [
                ListTile(
                  title: const Text('Streaming quality'),
                  trailing: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        prefs.streamingQuality,
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                      const SizedBox(width: 6),
                      const Icon(LucideIcons.chevronRight, size: 16),
                    ],
                  ),
                  onTap: () => _pickQuality(context, state),
                ),
                const Divider(),
                SwitchListTile(
                  title: const Text('Data saver'),
                  value: prefs.dataSaver,
                  activeThumbColor: CrickColors.crimson,
                  onChanged: (v) => state.updatePreferences(
                    prefs.copyWith(dataSaver: v),
                  ),
                ),
                const Divider(),
                const ListTile(
                  title: Text('Appearance'),
                  trailing: Text(
                    'Light Editorial',
                    style: TextStyle(fontSize: 12, color: CrickColors.inkMuted),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.lg),
          CrickCard(
            child: Column(
              children: [
                if (onOpenArchive != null) ...[
                  ListTile(
                    title: const Text('Cricsheet archive & scenario search'),
                    trailing: const Icon(LucideIcons.chevronRight, size: 16),
                    onTap: onOpenArchive,
                  ),
                  const Divider(),
                ],
                if (onOpenCalibration != null) ...[
                  ListTile(
                    title: const Text('Model calibration & reliability'),
                    trailing: const Icon(LucideIcons.chevronRight, size: 16),
                    onTap: onOpenCalibration,
                  ),
                  const Divider(),
                ],
                ListTile(
                  title: const Text('About'),
                  trailing: Text(
                    'CrickBro · v1.0.0+1',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  String _initials(String name) {
    final parts = name.trim().split(RegExp(r'\s+'));
    if (parts.isEmpty || parts.first.isEmpty) return 'AK';
    if (parts.length == 1) return parts.first[0].toUpperCase();
    return '${parts.first[0]}${parts[1][0]}'.toUpperCase();
  }

  Future<void> _pickFavoriteTeam(BuildContext context, AppState state) async {
    final chosen = await showDialog<String>(
      context: context,
      builder: (_) => _CanonicalSearchPickerDialog(
        title: 'Search canonical teams',
        hintText: 'Type team name (e.g. India)',
        searchFn: (q) async {
          final res = await state.api.searchDiscovery(q);
          return res.teams;
        },
      ),
    );
    if (chosen != null && context.mounted) {
      final next = <String>{...state.preferences.favoriteTeams, chosen}.toList();
      await _savePrefs(context, state, state.preferences.copyWith(favoriteTeams: next));
    }
  }

  Future<void> _pickFavoritePlayer(BuildContext context, AppState state) async {
    final chosen = await showDialog<String>(
      context: context,
      builder: (_) => _CanonicalSearchPickerDialog(
        title: 'Search canonical players',
        hintText: 'Type player name (e.g. Kohli)',
        searchFn: (q) async {
          final res = await state.api.searchDiscovery(q);
          return res.players;
        },
      ),
    );
    if (chosen != null && context.mounted) {
      final next = <String>{...state.preferences.favoritePlayers, chosen}.toList();
      await _savePrefs(context, state, state.preferences.copyWith(favoritePlayers: next));
    }
  }

  Future<void> _savePrefs(
    BuildContext context,
    AppState state,
    UserPreferenceModel updated,
  ) async {
    final ok = await state.updatePreferences(updated);
    if (!ok && context.mounted && state.preferencesError != null) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(state.preferencesError!)),
      );
    }
  }

  Future<void> _pickQuality(BuildContext context, AppState state) async {
    const options = ['Auto HD', '720p', '480p (Data Saver)'];
    final chosen = await showDialog<String>(
      context: context,
      builder: (_) => SimpleDialog(
        title: const Text('Streaming quality'),
        children: options
            .map((o) => SimpleDialogOption(
                  onPressed: () => Navigator.pop(context, o),
                  child: Text(o),
                ))
            .toList(),
      ),
    );
    if (chosen != null) {
      await state.updatePreferences(state.preferences.copyWith(streamingQuality: chosen));
    }
  }
}

class _CanonicalSearchPickerDialog extends StatefulWidget {
  final String title;
  final String hintText;
  final Future<List<String>> Function(String query) searchFn;

  const _CanonicalSearchPickerDialog({
    required this.title,
    required this.hintText,
    required this.searchFn,
  });

  @override
  State<_CanonicalSearchPickerDialog> createState() =>
      _CanonicalSearchPickerDialogState();
}

class _CanonicalSearchPickerDialogState
    extends State<_CanonicalSearchPickerDialog> {
  final _controller = TextEditingController();
  List<String> _results = [];
  bool _loading = false;
  String? _error;
  bool _searched = false;
  int _seq = 0;

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  Future<void> _runSearch(String raw) async {
    final q = raw.trim();
    if (q.isEmpty) {
      setState(() {
        _results = [];
        _error = null;
        _searched = false;
      });
      return;
    }
    final seq = ++_seq;
    setState(() {
      _loading = true;
      _error = null;
      _searched = true;
    });
    try {
      final items = await widget.searchFn(q);
      if (!mounted || seq != _seq) return;
      setState(() {
        _results = items;
        _loading = false;
      });
    } catch (_) {
      if (!mounted || seq != _seq) return;
      setState(() {
        _error = 'Search failed. Please retry.';
        _loading = false;
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    return AlertDialog(
      title: Text(widget.title),
      content: SizedBox(
        width: 340,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              key: const Key('favorite_search_input'),
              controller: _controller,
              decoration: InputDecoration(
                hintText: widget.hintText,
                suffixIcon: IconButton(
                  key: const Key('favorite_search_submit'),
                  icon: const Icon(LucideIcons.search, size: 18),
                  onPressed: () => _runSearch(_controller.text),
                ),
              ),
              onSubmitted: _runSearch,
            ),
            const SizedBox(height: CrickSpacing.md),
            if (_loading)
              const Padding(
                padding: EdgeInsets.all(CrickSpacing.md),
                child: CircularProgressIndicator(color: CrickColors.crimson),
              )
            else if (_error != null)
              Column(
                children: [
                  Text(_error!, style: Theme.of(context).textTheme.bodySmall),
                  const SizedBox(height: CrickSpacing.sm),
                  TextButton(
                    onPressed: () => _runSearch(_controller.text),
                    child: const Text('Retry'),
                  ),
                ],
              )
            else if (_searched && _results.isEmpty)
              Text(
                'No matching canonical entries found.',
                style: Theme.of(context).textTheme.bodySmall,
              )
            else if (_results.isNotEmpty)
              ConstrainedBox(
                constraints: const BoxConstraints(maxHeight: 240),
                child: ListView.builder(
                  shrinkWrap: true,
                  itemCount: _results.length,
                  itemBuilder: (_, i) => ListTile(
                    dense: true,
                    title: Text(_results[i]),
                    onTap: () => Navigator.of(context).pop(_results[i]),
                  ),
                ),
              ),
          ],
        ),
      ),
      actions: [
        TextButton(
          onPressed: () => Navigator.of(context).pop(),
          child: const Text('Cancel'),
        ),
      ],
    );
  }
}
