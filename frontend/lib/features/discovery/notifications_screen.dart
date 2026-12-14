import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/features/auth/auth_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class NotificationsScreen extends StatefulWidget {
  final ValueChanged<String>? onOpenMatch;

  const NotificationsScreen({super.key, this.onOpenMatch});

  @override
  State<NotificationsScreen> createState() => _NotificationsScreenState();
}

class _NotificationsScreenState extends State<NotificationsScreen> {
  bool _markingRead = false;

  Future<void> _handleMarkAllRead(AppState state) async {
    setState(() => _markingRead = true);
    final ok = await state.markAllNotificationsRead();
    if (!mounted) return;
    setState(() => _markingRead = false);
    if (!ok && state.engagementActionError != null) {
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text(state.engagementActionError!)),
      );
    }
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final items = state.notifications;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Notifications'),
        actions: [
          TextButton(
            key: const Key('mark_all_read_btn'),
            onPressed: (_markingRead || items.isEmpty || items.every((n) => n.read))
                ? null
                : () => _handleMarkAllRead(state),
            style: TextButton.styleFrom(foregroundColor: CrickColors.crimson),
            child: _markingRead
                ? const SizedBox(
                    width: 14,
                    height: 14,
                    child: CircularProgressIndicator(strokeWidth: 2),
                  )
                : const Text('Mark all read'),
          ),
        ],
      ),
      body: state.notificationsLoading && items.isEmpty
          ? const Center(
              child: CircularProgressIndicator(color: CrickColors.crimson),
            )
          : state.notificationsError != null && items.isEmpty
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(CrickSpacing.xl),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      children: [
                        Text(state.notificationsError!, textAlign: TextAlign.center),
                        const SizedBox(height: CrickSpacing.md),
                        Wrap(
                          spacing: CrickSpacing.sm,
                          children: [
                            if (state.notificationsUnauthorized)
                              FilledButton(
                                onPressed: () => Navigator.of(context).push(
                                  MaterialPageRoute<void>(
                                    builder: (_) => const AuthScreen(),
                                  ),
                                ),
                                child: const Text('Sign In'),
                              ),
                            ElevatedButton(
                              onPressed: state.loadNotifications,
                              child: const Text('Retry'),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                )
              : items.isEmpty
                  ? const Center(child: Text('No notifications yet'))
                  : ListView.separated(
                      padding: const EdgeInsets.all(CrickSpacing.lg),
                      itemCount: items.length + (state.notificationsHasMore ? 1 : 0),
                      separatorBuilder: (_, _) => const Divider(),
                      itemBuilder: (context, index) {
                        if (index == items.length) {
                          return Padding(
                            padding: const EdgeInsets.symmetric(vertical: CrickSpacing.sm),
                            child: Center(
                              child: OutlinedButton(
                                key: const Key('notifications_load_more_btn'),
                                onPressed: state.notificationsLoading
                                    ? null
                                    : () => state.loadNotifications(loadMore: true),
                                child: state.notificationsLoading
                                    ? const SizedBox(
                                        width: 16,
                                        height: 16,
                                        child: CircularProgressIndicator(strokeWidth: 2),
                                      )
                                    : const Text('Load more'),
                              ),
                            ),
                          );
                        }
                        final item = items[index];
                        final icon = item.type == 'LIVE'
                            ? LucideIcons.activity
                            : item.type == 'INSIGHT'
                                ? LucideIcons.trendingUp
                                : LucideIcons.bell;
                        return ListTile(
                          contentPadding: const EdgeInsets.symmetric(vertical: 4),
                          leading: CircleAvatar(
                            backgroundColor: CrickColors.secondarySurface,
                            child: Icon(icon, size: 18, color: CrickColors.inkPrimary),
                          ),
                          title: Text(
                            item.title,
                            style: const TextStyle(fontWeight: FontWeight.w600, fontSize: 15),
                          ),
                          subtitle: Text(item.subtitle),
                          trailing: Row(
                            mainAxisSize: MainAxisSize.min,
                            children: [
                              Text(
                                item.timeLabel,
                                style: Theme.of(context).textTheme.bodySmall,
                              ),
                              if (!item.read) ...[
                                const SizedBox(width: 8),
                                Container(
                                  width: 8,
                                  height: 8,
                                  decoration: const BoxDecoration(
                                    color: CrickColors.crimson,
                                    shape: BoxShape.circle,
                                  ),
                                ),
                              ],
                            ],
                          ),
                          onTap: item.matchId != null && widget.onOpenMatch != null
                              ? () => widget.onOpenMatch!(item.matchId!)
                              : null,
                        );
                      },
                    ),
    );
  }
}
