import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/features/ai_chat/chat_conversation_screen.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class AiAnswerScreen extends StatelessWidget {
  final AiChatResponseModel response;
  final VoidCallback? onOpenConversation;

  const AiAnswerScreen({
    super.key,
    required this.response,
    this.onOpenConversation,
  });

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Analysis Brief')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                StatusPill(
                  label: aiResponseModeLabel(response.responseMode),
                  crimsonSoft: response.responseMode == 'GROUNDED_ENGINE',
                ),
                if (aiResponseModeBanner(response.responseMode) case final banner?) ...[
                  const SizedBox(height: CrickSpacing.sm),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(CrickSpacing.sm),
                    decoration: BoxDecoration(
                      color: CrickColors.secondarySurface,
                      borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                      border: Border.all(color: CrickColors.border),
                    ),
                    child: Text(
                      banner,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                ],
                const SizedBox(height: CrickSpacing.md),
                Text(
                  response.headline,
                  style: Theme.of(context).textTheme.headlineMedium,
                ),
                const SizedBox(height: CrickSpacing.md),
                Text(
                  response.answer,
                  style: Theme.of(context).textTheme.bodyLarge,
                ),
                if (response.keyFactor.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.lg),
                  Container(
                    width: double.infinity,
                    padding: const EdgeInsets.all(CrickSpacing.md),
                    decoration: BoxDecoration(
                      color: CrickColors.crimsonTint,
                      borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                    ),
                    child: Text(
                      response.keyFactor,
                      style: const TextStyle(
                        color: CrickColors.crimsonTintText,
                        fontSize: 13,
                        fontWeight: FontWeight.w600,
                      ),
                    ),
                  ),
                ],
                if (response.evidenceBullets.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.lg),
                  Text(
                    'Supporting telemetry',
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  ...response.evidenceBullets.map(
                    (b) => Padding(
                      padding: const EdgeInsets.only(bottom: 8),
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          const Icon(
                            LucideIcons.check,
                            size: 16,
                            color: CrickColors.crimson,
                          ),
                          const SizedBox(width: 8),
                          Expanded(
                            child: Text(b, style: Theme.of(context).textTheme.bodyMedium),
                          ),
                        ],
                      ),
                    ),
                  ),
                ],
                if (response.citations.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.lg),
                  Text(
                    'Verified sources',
                    style: Theme.of(context).textTheme.titleMedium,
                  ),
                  const SizedBox(height: CrickSpacing.sm),
                  ...response.citations.map((c) => AiCitationTile(citation: c)),
                ],
                if (response.honestyNote.isNotEmpty) ...[
                  const SizedBox(height: CrickSpacing.md),
                  const Divider(),
                  const SizedBox(height: CrickSpacing.sm),
                  Text(
                    response.honestyNote,
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ],
              ],
            ),
          ),
          if (onOpenConversation != null) ...[
            const SizedBox(height: CrickSpacing.lg),
            FilledButton.icon(
              onPressed: onOpenConversation,
              icon: const Icon(LucideIcons.messageCircle, size: 17),
              label: const Text('Continue in Conversation'),
            ),
          ],
        ],
      ),
    );
  }
}
