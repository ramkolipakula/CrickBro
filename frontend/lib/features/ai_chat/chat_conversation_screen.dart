import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ChatConversationScreen extends StatelessWidget {
  final String conversationId;
  final String title;

  const ChatConversationScreen({
    super.key,
    required this.conversationId,
    required this.title,
  });

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    return Scaffold(
      appBar: AppBar(title: Text(title, overflow: TextOverflow.ellipsis)),
      body: state.aiBusy && state.activeChatMessages.isEmpty
          ? const Center(
              child: CircularProgressIndicator(color: CrickColors.crimson),
            )
          : ListView.separated(
              padding: const EdgeInsets.all(CrickSpacing.lg),
              itemCount: state.activeChatMessages.length,
              separatorBuilder: (_, _) => const SizedBox(height: CrickSpacing.md),
              itemBuilder: (_, i) {
                final m = state.activeChatMessages[i];
                final isUser = m.role == 'USER';
                return _MessageCard(
                  message: m,
                  isUser: isUser,
                  isSpeaking: false,
                  onToggleSpeak: () {},
                );
              },
            ),
    );
  }
}

class _MessageCard extends StatelessWidget {
  final AiMessageModel message;
  final bool isUser;
  final bool isSpeaking;
  final VoidCallback onToggleSpeak;

  const _MessageCard({
    required this.message,
    required this.isUser,
    required this.isSpeaking,
    required this.onToggleSpeak,
  });

  @override
  Widget build(BuildContext context) {
    if (isUser) {
      return Align(
        alignment: Alignment.centerRight,
        child: ConstrainedBox(
          constraints: const BoxConstraints(maxWidth: 320),
          child: Container(
            padding: const EdgeInsets.all(CrickSpacing.md),
            decoration: BoxDecoration(
              color: CrickColors.crimsonTint,
              borderRadius: BorderRadius.circular(CrickSpacing.radiusCard),
              border: Border.all(color: CrickColors.crimson.withValues(alpha: 0.25)),
            ),
            child: Text(
              message.content,
              style: Theme.of(context).textTheme.bodyLarge,
            ),
          ),
        ),
      );
    }

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              StatusPill(
                label: message.responseMode == 'GROUNDED_ENGINE'
                    ? 'Engine Analysis'
                    : 'Sample Preview',
                crimsonSoft: message.responseMode == 'GROUNDED_ENGINE',
              ),
              const Spacer(),
              IconButton(
                tooltip: 'Read answer aloud',
                onPressed: onToggleSpeak,
                icon: Icon(
                  isSpeaking ? LucideIcons.volumeX : LucideIcons.volume2,
                  size: 18,
                  color: isSpeaking ? CrickColors.crimson : CrickColors.inkSecondary,
                ),
              ),
            ],
          ),
          if (message.headline != null && message.headline!.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.xs),
            Text(
              message.headline!,
              style: Theme.of(context).textTheme.titleMedium,
            ),
          ],
          const SizedBox(height: CrickSpacing.xs),
          Text(
            message.content,
            style: Theme.of(context).textTheme.bodyLarge,
          ),
          if (message.keyFactor != null && message.keyFactor!.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.md),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(
                color: CrickColors.canvas,
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: CrickColors.border),
              ),
              child: Text(
                message.keyFactor!,
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w600,
                  color: CrickColors.crimson,
                ),
              ),
            ),
          ],
          if (message.evidenceBullets.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.sm),
            ...message.evidenceBullets.map(
              (b) => Padding(
                padding: const EdgeInsets.only(top: 4),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Text('· ', style: TextStyle(fontWeight: FontWeight.w700)),
                    Expanded(
                      child: Text(b, style: Theme.of(context).textTheme.bodySmall),
                    ),
                  ],
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class AiAssistantMessageBubble extends _MessageCard {
  const AiAssistantMessageBubble({
    required super.message,
    required super.isUser,
    required super.isSpeaking,
    required super.onToggleSpeak,
  });
}
