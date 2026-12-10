import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class NotificationsScreen extends StatelessWidget {
  final ValueChanged<String>? onOpenMatch;

  const NotificationsScreen({super.key, this.onOpenMatch});

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final items = state.notifications;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Notifications'),
        actions: [
          TextButton(
            onPressed: state.markAllNotificationsRead,
            style: TextButton.styleFrom(foregroundColor: CrickColors.crimson),
            child: const Text('Mark all read'),
          ),
        ],
      ),
      body: state.notificationsError != null && items.isEmpty
          ? Center(
              child: Padding(
                padding: const EdgeInsets.all(CrickSpacing.xl),
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(state.notificationsError!, textAlign: TextAlign.center),
                    const SizedBox(height: CrickSpacing.md),
                    ElevatedButton(onPressed: state.loadNotifications, child: const Text('Retry')),
                  ],
                ),
              ),
            )
          : items.isEmpty
              ? const Center(child: Text('No notifications yet'))
          : ListView.separated(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              itemCount: items.length,
              separatorBuilder: (_, _) => const Divider(),
              itemBuilder: (context, index) {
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
                  onTap: item.matchId != null && onOpenMatch != null
                      ? () => onOpenMatch!(item.matchId!)
                      : null,
                );
              },
            ),
    );
  }
}
