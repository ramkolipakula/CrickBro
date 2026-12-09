import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/features/ai_chat/ask_ai_analysis_screen.dart';
import 'package:crickbro/features/ai_chat/chat_conversation_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class AiChatScreen extends StatefulWidget {
  const AiChatScreen({super.key});

  @override
  State<AiChatScreen> createState() => _AiChatScreenState();
}

enum _VoicePhase { idle, listening, speaking }

class _AiChatScreenState extends State<AiChatScreen> {
  final _inputController = TextEditingController();
  final _scrollController = ScrollController();

  String? _selectedMatchId;
  String? _selectedPlayer;
  _VoicePhase _voicePhase = _VoicePhase.idle;
  String? _speakingMessageId;

  static const _suggestedPrompts = [
    'Why does this ball matter?',
    'Compare Kohli vs Zampa matchup',
    'Who should bowl the next over?',
    'Explain current chase momentum & RRR',
  ];

  static const _quickPlayers = [
    'Virat Kohli',
    'KL Rahul',
    'Rohit Sharma',
    'Jasprit Bumrah',
    'Pat Cummins',
    'Adam Zampa',
  ];

  @override
  void dispose() {
    _inputController.dispose();
    _scrollController.dispose();
    super.dispose();
  }

  Future<void> _send(String raw) async {
    final text = raw.trim();
    if (text.isEmpty) return;
    _inputController.clear();
    final state = context.read<AppState>();
    String? source;
    if (_selectedMatchId != null) {
      final matches = state.allMatches.where((m) => m.matchId == _selectedMatchId);
      if (matches.isNotEmpty) {
        source = matches.first.isLocal ? 'LOCAL' : 'LIVE';
      }
    }
    setState(() => _voicePhase = _VoicePhase.idle);
    await state.sendAiMessage(
      prompt: text,
      matchId: _selectedMatchId,
      matchSource: source,
      playerName: _selectedPlayer,
    );
    if (mounted && _scrollController.hasClients) {
      _scrollController.animateTo(
        _scrollController.position.maxScrollExtent + 160,
        duration: const Duration(milliseconds: 240),
        curve: Curves.easeOut,
      );
    }
  }

  void _toggleMic() {
    setState(() {
      if (_voicePhase == _VoicePhase.listening) {
        _voicePhase = _VoicePhase.idle;
      } else {
        _voicePhase = _VoicePhase.listening;
        _speakingMessageId = null;
      }
    });
  }

  void _toggleSpeakMessage(String id) {
    setState(() {
      if (_voicePhase == _VoicePhase.speaking && _speakingMessageId == id) {
        _voicePhase = _VoicePhase.idle;
        _speakingMessageId = null;
      } else {
        _voicePhase = _VoicePhase.speaking;
        _speakingMessageId = id;
      }
    });
  }

  Future<void> _openHistorySheet() async {
    final state = context.read<AppState>();
    await state.loadAiConversations();
    if (!mounted) return;
    await showModalBottomSheet<void>(
      context: context,
      backgroundColor: CrickColors.white,
      builder: (ctx) => SafeArea(
        child: Padding(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text('Chat history', style: Theme.of(context).textTheme.titleMedium),
                  TextButton(
                    onPressed: () {
                      state.startNewAiConversation();
                      Navigator.of(ctx).pop();
                    },
                    child: const Text('New chat'),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.sm),
              if (state.aiConversations.isEmpty)
                Padding(
                  padding: const EdgeInsets.symmetric(vertical: CrickSpacing.lg),
                  child: Text(
                    'No saved conversations yet. Send a question to begin.',
                    style: Theme.of(context).textTheme.bodyMedium,
                  ),
                )
              else
                ConstrainedBox(
                  constraints: const BoxConstraints(maxHeight: 320),
                  child: ListView.separated(
                    shrinkWrap: true,
                    itemCount: state.aiConversations.length,
                    separatorBuilder: (_, _) => const Divider(),
                    itemBuilder: (_, i) {
                      final conv = state.aiConversations[i];
                      return ListTile(
                        contentPadding: EdgeInsets.zero,
                        title: Text(
                          conv.title,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                        ),
                        subtitle: conv.playerContext != null
                            ? Text('Player: ${conv.playerContext}')
                            : null,
                        trailing: const Icon(LucideIcons.chevronRight, size: 16),
                        onTap: () {
                          Navigator.of(ctx).pop();
                          state.openAiConversation(conv.id);
                          Navigator.of(context).push(
                            MaterialPageRoute<void>(
                              builder: (_) => ChatConversationScreen(
                                conversationId: conv.id,
                                title: conv.title,
                              ),
                            ),
                          );
                        },
                      );
                    },
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final matches = state.allMatches;
    final matchIds = matches.map((m) => m.matchId).toSet();
    final safeMatchId =
        (_selectedMatchId != null && matchIds.contains(_selectedMatchId))
            ? _selectedMatchId
            : null;
    final messages = state.activeChatMessages;

    return SafeArea(
      child: Column(
        children: [
          Container(
            padding: const EdgeInsets.fromLTRB(
              CrickSpacing.lg,
              CrickSpacing.md,
              CrickSpacing.md,
              CrickSpacing.sm,
            ),
            decoration: const BoxDecoration(
              color: CrickColors.canvas,
              border: Border(bottom: BorderSide(color: CrickColors.border)),
            ),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SizedBox(
                  width: double.infinity,
                  child: Wrap(
                    alignment: WrapAlignment.spaceBetween,
                    crossAxisAlignment: WrapCrossAlignment.center,
                    spacing: 4,
                    runSpacing: 4,
                    children: [
                      Container(
                        padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 5),
                        decoration: BoxDecoration(
                          color: CrickColors.crimsonTint,
                          borderRadius: BorderRadius.circular(8),
                        ),
                        child: const Row(
                          mainAxisSize: MainAxisSize.min,
                          children: [
                            Icon(LucideIcons.activity, size: 14, color: CrickColors.crimson),
                            SizedBox(width: 6),
                            Text(
                              'CrickBro AI',
                              style: TextStyle(
                                fontSize: 13,
                                fontWeight: FontWeight.w600,
                                color: CrickColors.crimson,
                              ),
                            ),
                          ],
                        ),
                      ),
                      Row(
                        mainAxisSize: MainAxisSize.min,
                        children: [
                          TextButton(
                            onPressed: () {
                              Navigator.of(context).push(
                                MaterialPageRoute<void>(
                                  builder: (_) => AskAiAnalysisScreen(
                                    initialMatchId: safeMatchId,
                                    initialPlayerName: _selectedPlayer,
                                  ),
                                ),
                              );
                            },
                            child: const Text('Deep Analysis'),
                          ),
                          IconButton(
                            tooltip: 'Chat history',
                            onPressed: _openHistorySheet,
                            icon: const Icon(LucideIcons.messageCircle, size: 19),
                          ),
                          IconButton(
                            tooltip: 'New conversation',
                            onPressed: state.startNewAiConversation,
                            icon: const Icon(LucideIcons.plus, size: 19),
                          ),
                        ],
                      ),
                    ],
                  ),
                ),
                const SizedBox(height: CrickSpacing.sm),
                Row(
                  children: [
                    Expanded(
                      child: DropdownButtonFormField<String?>(
                        initialValue: safeMatchId,
                        isExpanded: true,
                        decoration: const InputDecoration(
                          labelText: 'Match context',
                          contentPadding: EdgeInsets.symmetric(
                            horizontal: 10,
                            vertical: 8,
                          ),
                        ),
                        items: [
                          const DropdownMenuItem<String?>(
                            value: null,
                            child: Text('Auto · Top match', overflow: TextOverflow.ellipsis),
                          ),
                          ...matches.map(
                            (m) => DropdownMenuItem<String?>(
                              value: m.matchId,
                              child: Text(
                                m.name,
                                overflow: TextOverflow.ellipsis,
                              ),
                            ),
                          ),
                        ],
                        onChanged: (v) => setState(() => _selectedMatchId = v),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: DropdownButtonFormField<String?>(
                        initialValue: _selectedPlayer,
                        isExpanded: true,
                        decoration: const InputDecoration(
                          labelText: 'Player context',
                          contentPadding: EdgeInsets.symmetric(
                            horizontal: 10,
                            vertical: 8,
                          ),
                        ),
                        items: [
                          const DropdownMenuItem<String?>(
                            value: null,
                            child: Text('Any player'),
                          ),
                          ..._quickPlayers.map(
                            (p) => DropdownMenuItem<String?>(
                              value: p,
                              child: Text(p, overflow: TextOverflow.ellipsis),
                            ),
                          ),
                        ],
                        onChanged: (v) => setState(() => _selectedPlayer = v),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
          if (_voicePhase != _VoicePhase.idle)
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(
                horizontal: CrickSpacing.lg,
                vertical: CrickSpacing.sm,
              ),
              color: CrickColors.crimsonTint,
              child: Row(
                children: [
                  Icon(
                    _voicePhase == _VoicePhase.listening
                        ? LucideIcons.mic
                        : LucideIcons.volume2,
                    size: 16,
                    color: CrickColors.crimson,
                  ),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      _voicePhase == _VoicePhase.listening
                          ? 'Listening for voice query... tap Send or pick a prompt.'
                          : 'Speaking voice summary... tap Stop anytime.',
                      style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w600,
                        color: CrickColors.crimsonTintText,
                      ),
                    ),
                  ),
                  if (_voicePhase == _VoicePhase.listening)
                    TextButton(
                      onPressed: () => _send('Why does this ball matter?'),
                      child: const Text('Use sample voice'),
                    )
                  else
                    TextButton(
                      onPressed: () => setState(() {
                        _voicePhase = _VoicePhase.idle;
                        _speakingMessageId = null;
                      }),
                      child: const Text('Stop'),
                    ),
                ],
              ),
            ),
          Expanded(
            child: messages.isEmpty
                ? ListView(
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    children: [
                      CrickCard(
                        padding: const EdgeInsets.all(CrickSpacing.lg),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              'Ask about match states, key overs, and matchups',
                              style: Theme.of(context).textTheme.titleMedium,
                            ),
                            const SizedBox(height: CrickSpacing.xs),
                            Text(
                              'Responses read directly from live scoreboards, Cricsheet H2H history, and cricket tactical formulas.',
                              style: Theme.of(context).textTheme.bodyMedium,
                            ),
                          ],
                        ),
                      ),
                      const SizedBox(height: CrickSpacing.lg),
                      Text(
                        'Suggested prompts',
                        style: Theme.of(context).textTheme.titleSmall,
                      ),
                      const SizedBox(height: CrickSpacing.sm),
                      ..._suggestedPrompts.map(
                        (prompt) => Padding(
                          padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
                          child: CrickCard(
                            onTap: () => _send(prompt),
                            padding: const EdgeInsets.symmetric(
                              horizontal: CrickSpacing.lg,
                              vertical: CrickSpacing.md,
                            ),
                            child: Row(
                              children: [
                                Expanded(
                                  child: Text(
                                    prompt,
                                    style: const TextStyle(
                                      fontSize: 14,
                                      fontWeight: FontWeight.w500,
                                    ),
                                  ),
                                ),
                                const Icon(
                                  LucideIcons.chevronRight,
                                  size: 16,
                                  color: CrickColors.inkMuted,
                                ),
                              ],
                            ),
                          ),
                        ),
                      ),
                    ],
                  )
                : ListView.separated(
                    controller: _scrollController,
                    padding: const EdgeInsets.all(CrickSpacing.lg),
                    itemCount: messages.length + (state.aiBusy ? 1 : 0),
                    separatorBuilder: (_, _) => const SizedBox(height: CrickSpacing.md),
                    itemBuilder: (_, i) {
                      if (i == messages.length) {
                        return const CrickCard(
                          padding: EdgeInsets.all(CrickSpacing.lg),
                          child: Row(
                            children: [
                              SizedBox(
                                width: 16,
                                height: 16,
                                child: CircularProgressIndicator(
                                  strokeWidth: 2,
                                  color: CrickColors.crimson,
                                ),
                              ),
                              SizedBox(width: 12),
                              Text('Analyzing telemetry...'),
                            ],
                          ),
                        );
                      }
                      final m = messages[i];
                      return AiAssistantMessageBubble(
                        message: m,
                        isUser: m.role == 'USER',
                        isSpeaking: _voicePhase == _VoicePhase.speaking &&
                            _speakingMessageId == m.id,
                        onToggleSpeak: () => _toggleSpeakMessage(m.id),
                      );
                    },
                  ),
          ),
          if (state.aiHonestyNote != null && state.aiHonestyNote!.isNotEmpty)
            Container(
              width: double.infinity,
              padding: const EdgeInsets.symmetric(
                horizontal: CrickSpacing.lg,
                vertical: 4,
              ),
              color: CrickColors.secondarySurface,
              child: Text(
                state.aiHonestyNote!,
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ),
          Container(
            padding: const EdgeInsets.fromLTRB(
              CrickSpacing.md,
              CrickSpacing.sm,
              CrickSpacing.md,
              CrickSpacing.md,
            ),
            decoration: const BoxDecoration(
              color: CrickColors.white,
              border: Border(top: BorderSide(color: CrickColors.border)),
            ),
            child: Row(
              children: [
                IconButton(
                  tooltip: 'Voice input',
                  onPressed: _toggleMic,
                  style: IconButton.styleFrom(
                    backgroundColor: _voicePhase == _VoicePhase.listening
                        ? CrickColors.crimson
                        : CrickColors.secondarySurface,
                    foregroundColor: _voicePhase == _VoicePhase.listening
                        ? CrickColors.white
                        : CrickColors.inkPrimary,
                  ),
                  icon: Icon(
                    _voicePhase == _VoicePhase.listening
                        ? LucideIcons.micOff
                        : LucideIcons.mic,
                    size: 18,
                  ),
                ),
                const SizedBox(width: 8),
                Expanded(
                  child: TextField(
                    key: const Key('ai_chat_input'),
                    controller: _inputController,
                    decoration: const InputDecoration(
                      hintText: 'Ask about this match or player...',
                    ),
                    onSubmitted: _send,
                  ),
                ),
                const SizedBox(width: 8),
                IconButton.filled(
                  key: const Key('ai_chat_send'),
                  style: IconButton.styleFrom(
                    backgroundColor: CrickColors.crimson,
                    foregroundColor: CrickColors.white,
                  ),
                  onPressed: state.aiBusy ? null : () => _send(_inputController.text),
                  icon: const Icon(LucideIcons.send, size: 17),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
