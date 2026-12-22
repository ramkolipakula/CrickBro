import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

String aiResponseModeLabel(String mode) {
  return switch (mode) {
    'GROUNDED_ENGINE' => 'Grounded Engine',
    'GROUNDED_DEGRADED' => 'Degraded Mode',
    'INSUFFICIENT_DATA' => 'Insufficient Data',
    'UNSUPPORTED_QUESTION' => 'Unsupported Question',
    _ => mode,
  };
}

String? aiResponseModeBanner(String mode) {
  return switch (mode) {
    'GROUNDED_DEGRADED' =>
      'A backend cricket service was temporarily unavailable. No statistics were fabricated.',
    'INSUFFICIENT_DATA' =>
      'Insufficient verified CrickBro data for this query. Zero statistics were fabricated.',
    'UNSUPPORTED_QUESTION' =>
      'This question is outside CrickBro\'s grounded cricket analytics scope.',
    _ => null,
  };
}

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
          : state.aiError != null && state.activeChatMessages.isEmpty
              ? Center(
                  child: Padding(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    child: CrickCard(
                      padding: const EdgeInsets.all(CrickSpacing.lg),
                      child: Column(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          Text(
                            state.aiError!,
                            textAlign: TextAlign.center,
                            style: Theme.of(context).textTheme.bodyMedium,
                          ),
                          const SizedBox(height: CrickSpacing.md),
                          FilledButton(
                            onPressed: () =>
                                state.openAiConversation(conversationId),
                            child: const Text('Retry'),
                          ),
                        ],
                      ),
                    ),
                  ),
                )
              : state.activeChatMessages.isEmpty
                  ? Center(
                      child: Text(
                        'No messages in this conversation yet.',
                        style: Theme.of(context).textTheme.bodyMedium,
                      ),
                    )
                  : Column(
                      children: [
                        Expanded(
                          child: ListView.separated(
                            padding: const EdgeInsets.all(CrickSpacing.lg),
                            itemCount: state.activeChatMessages.length,
                            separatorBuilder: (_, _) =>
                                const SizedBox(height: CrickSpacing.md),
                            itemBuilder: (_, i) {
                              final m = state.activeChatMessages[i];
                              return AiAssistantMessageBubble(
                                message: m,
                                isUser: m.role == 'USER',
                              );
                            },
                          ),
                        ),
                        if (state.aiHonestyNote != null &&
                            state.aiHonestyNote!.isNotEmpty)
                          Container(
                            width: double.infinity,
                            padding: const EdgeInsets.symmetric(
                              horizontal: CrickSpacing.lg,
                              vertical: 6,
                            ),
                            color: CrickColors.secondarySurface,
                            child: Text(
                              state.aiHonestyNote!,
                              style: Theme.of(context).textTheme.bodySmall,
                            ),
                          ),
                      ],
                    ),
    );
  }
}

class _MessageCard extends StatelessWidget {
  final AiMessageModel message;
  final bool isUser;

  const _MessageCard({
    super.key,
    required this.message,
    required this.isUser,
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
              border: Border.all(
                color: CrickColors.crimson.withValues(alpha: 0.25),
              ),
            ),
            child: Text(
              message.content,
              style: Theme.of(context).textTheme.bodyLarge,
            ),
          ),
        ),
      );
    }

    final isGrounded = message.responseMode == 'GROUNDED_ENGINE';
    final modeBanner = aiResponseModeBanner(message.responseMode);

    return CrickCard(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              StatusPill(
                label: aiResponseModeLabel(message.responseMode),
                crimsonSoft: isGrounded,
              ),
            ],
          ),
          if (modeBanner != null) ...[
            const SizedBox(height: CrickSpacing.sm),
            Container(
              width: double.infinity,
              padding: const EdgeInsets.all(10),
              decoration: BoxDecoration(
                color: CrickColors.secondarySurface,
                borderRadius: BorderRadius.circular(8),
                border: Border.all(color: CrickColors.border),
              ),
              child: Text(
                modeBanner,
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ),
          ],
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
          if (message.citations.isNotEmpty) ...[
            const SizedBox(height: CrickSpacing.md),
            Text(
              'Verified sources',
              style: Theme.of(context).textTheme.titleSmall,
            ),
            const SizedBox(height: 6),
            ...message.citations.map((c) => AiCitationTile(citation: c)),
          ] else if (message.isHistoricalMessage) ...[
            const SizedBox(height: CrickSpacing.sm),
            Text(
              'Saved conversation message · Detailed citations are not retained in conversation history.',
              style: Theme.of(context).textTheme.bodySmall?.copyWith(
                    color: CrickColors.inkMuted,
                    fontStyle: FontStyle.italic,
                  ),
            ),
          ],
        ],
      ),
    );
  }
}

class AiCitationTile extends StatelessWidget {
  final AiCitationModel citation;

  const AiCitationTile({super.key, required this.citation});

  @override
  Widget build(BuildContext context) {
    final sampleText =
        citation.sampleSize != null ? ' · n=${citation.sampleSize}' : '';
    return Container(
      width: double.infinity,
      margin: const EdgeInsets.only(bottom: 6),
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 8),
      decoration: BoxDecoration(
        color: CrickColors.secondarySurface,
        borderRadius: BorderRadius.circular(8),
        border: Border.all(color: CrickColors.border),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Icon(LucideIcons.shieldCheck, size: 14, color: CrickColors.crimson),
          const SizedBox(width: 8),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  '${citation.dataSource} · ${citation.entityType}: ${citation.entityName}$sampleText',
                  style: const TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w600,
                    color: CrickColors.inkPrimary,
                  ),
                ),
                if (citation.coverageNote != null &&
                    citation.coverageNote!.isNotEmpty) ...[
                  const SizedBox(height: 2),
                  Text(
                    citation.coverageNote!,
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
                if (_hasProvenance(citation)) ...[
                  const SizedBox(height: 4),
                  Wrap(
                    spacing: 6,
                    runSpacing: 4,
                    children: [
                      if (citation.modelSource != null &&
                          citation.modelSource!.isNotEmpty)
                        _ProvenanceTag(
                          label: _formatModelSource(citation.modelSource!),
                          isFallback: citation.modelSource ==
                                  'STAGE1_DETERMINISTIC_FALLBACK' ||
                              citation.modelSource ==
                                  'STAGE1_DETERMINISTIC_STANDINGS' ||
                              citation.modelSource == 'HEURISTIC_FALLBACK',
                          isInsufficient:
                              citation.modelSource == 'INSUFFICIENT_DATA' ||
                                  citation.modelSource == 'UNAVAILABLE',
                        ),
                      if (citation.modelVersion != null &&
                          citation.modelVersion!.isNotEmpty)
                        _ProvenanceTag(label: 'v: ${citation.modelVersion!}'),
                      if (citation.confidenceNote != null &&
                          citation.confidenceNote!.isNotEmpty)
                        _ProvenanceTag(label: citation.confidenceNote!),
                    ],
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }

  static bool _hasProvenance(AiCitationModel c) {
    return (c.modelSource != null && c.modelSource!.isNotEmpty) ||
        (c.modelVersion != null && c.modelVersion!.isNotEmpty) ||
        (c.confidenceNote != null && c.confidenceNote!.isNotEmpty);
  }

  static String _formatModelSource(String raw) {
    return switch (raw) {
      'ML_MODEL' => 'ML Model',
      'STAGE1_DETERMINISTIC_FALLBACK' => 'Stage 1 Fallback (Non-ML)',
      'STAGE1_DETERMINISTIC_STANDINGS' => 'Stage 1 Standings',
      'HEURISTIC_FALLBACK' => 'Stage 1 Heuristic Fallback',
      'INSUFFICIENT_DATA' => 'Insufficient Data',
      'UNAVAILABLE' => 'Unavailable',
      _ => raw,
    };
  }
}

class _ProvenanceTag extends StatelessWidget {
  final String label;
  final bool isFallback;
  final bool isInsufficient;

  const _ProvenanceTag({
    required this.label,
    this.isFallback = false,
    this.isInsufficient = false,
  });

  @override
  Widget build(BuildContext context) {
    final Color bg = isInsufficient
        ? CrickColors.warningBg
        : (isFallback ? CrickColors.canvas : CrickColors.white);
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 6, vertical: 2),
      decoration: BoxDecoration(
        color: bg,
        borderRadius: BorderRadius.circular(6),
        border: Border.all(color: CrickColors.border),
      ),
      child: Text(
        label,
        style: const TextStyle(
          fontSize: 11,
          fontWeight: FontWeight.w500,
          color: CrickColors.inkSecondary,
        ),
      ),
    );
  }
}

class AiAssistantMessageBubble extends _MessageCard {
  const AiAssistantMessageBubble({
    super.key,
    required super.message,
    required super.isUser,
  });
}
