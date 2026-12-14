import 'package:crickbro/core/theme/crick_theme.dart';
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
                  trailing: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        prefs.favoriteTeams.join(', '),
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                      const SizedBox(width: 6),
                      const Icon(LucideIcons.chevronRight, size: 16),
                    ],
                  ),
                  onTap: () => _pickFavoriteTeam(context, state),
                ),
                const Divider(),
                ListTile(
                  title: const Text('Favorite players'),
                  trailing: Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      Text(
                        prefs.favoritePlayers.join(', '),
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                      const SizedBox(width: 6),
                      const Icon(LucideIcons.chevronRight, size: 16),
                    ],
                  ),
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
                    'CrickBro · v2.4.1',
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
    const teams = ['India', 'Australia', 'England', 'Pakistan', 'New Zealand', 'South Africa'];
    final chosen = await showDialog<String>(
      context: context,
      builder: (_) => SimpleDialog(
        title: const Text('Select favorite team'),
        children: teams
            .map((t) => SimpleDialogOption(
                  onPressed: () => Navigator.pop(context, t),
                  child: Text(t),
                ))
            .toList(),
      ),
    );
    if (chosen != null) {
      await state.updatePreferences(state.preferences.copyWith(favoriteTeams: [chosen]));
    }
  }

  Future<void> _pickFavoritePlayer(BuildContext context, AppState state) async {
    const players = ['Virat Kohli', 'Rohit Sharma', 'Jasprit Bumrah', 'Pat Cummins', 'Steve Smith'];
    final chosen = await showDialog<String>(
      context: context,
      builder: (_) => SimpleDialog(
        title: const Text('Select favorite player'),
        children: players
            .map((p) => SimpleDialogOption(
                  onPressed: () => Navigator.pop(context, p),
                  child: Text(p),
                ))
            .toList(),
      ),
    );
    if (chosen != null) {
      await state.updatePreferences(state.preferences.copyWith(favoritePlayers: [chosen]));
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
