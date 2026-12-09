import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class FanConnectPanel extends StatefulWidget {
  const FanConnectPanel({super.key});

  @override
  State<FanConnectPanel> createState() => _FanConnectPanelState();
}

class _FanConnectPanelState extends State<FanConnectPanel> {
  String _favoriteTeam = 'India';
  String _favoriteFormat = 'ODI';
  String _topic = 'Live Chase';
  String _mode = 'VIDEO';
  final _chatController = TextEditingController();

  static const _teams = [
    'India',
    'Australia',
    'England',
    'Pakistan',
    'New Zealand',
    'South Africa',
  ];

  static const _formats = ['ODI', 'T20', 'TEST'];

  static const _topics = [
    'Live Chase',
    'Bowling Strategy',
    'Matchup Talk',
    'IPL & Squads',
  ];

  @override
  void dispose() {
    _chatController.dispose();
    super.dispose();
  }

  Future<void> _showSafetyDialog({required bool block}) async {
    final state = context.read<AppState>();
    final reason = await showDialog<String>(
      context: context,
      builder: (ctx) => SimpleDialog(
        backgroundColor: CrickColors.white,
        title: Text(block ? 'Block peer & leave room?' : 'Report peer'),
        children: [
          for (final r in const [
            'Abusive or disrespectful language',
            'Spam or off-topic disruption',
            'Inappropriate camera/audio behavior',
          ])
            SimpleDialogOption(
              onPressed: () => Navigator.of(ctx).pop(r),
              child: Padding(
                padding: const EdgeInsets.symmetric(vertical: 6),
                child: Text(r),
              ),
            ),
        ],
      ),
    );
    if (reason == null || !mounted) return;
    await state.reportOrBlockFanPeer(block: block, reason: reason);
    if (!mounted) return;
    ScaffoldMessenger.of(context).showSnackBar(
      SnackBar(
        content: Text(
          block
              ? 'Peer blocked and moderation report saved.'
              : 'Moderation report submitted.',
        ),
      ),
    );
  }

  void _sendChat(AppState state) {
    final txt = _chatController.text.trim();
    if (txt.isEmpty) return;
    _chatController.clear();
    state.sendFanConnectMessage(txt);
  }

  @override
  Widget build(BuildContext context) {
    final state = context.watch<AppState>();
    final session = state.fanSession;

    if (session == null) {
      return _buildSetupView(context, state);
    }
    if (session.status == 'SEARCHING') {
      return _buildSearchingView(context, state, session);
    }
    return _buildConnectedView(context, state, session);
  }

  Widget _buildSetupView(BuildContext context, AppState state) {
    return ListView(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  const StatusPill(label: 'Anonymous Room', crimsonSoft: true),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      'Matched by team & format',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Text(
                'Connect with a verified cricket fan',
                style: Theme.of(context).textTheme.titleLarge,
              ),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                'Talk live tactics via text, voice, or video without exposing your name or email.',
                style: Theme.of(context).textTheme.bodyMedium,
              ),
              const SizedBox(height: CrickSpacing.lg),
              DropdownButtonFormField<String>(
                initialValue: _favoriteTeam,
                isExpanded: true,
                decoration: const InputDecoration(labelText: 'Team interest'),
                items: _teams
                    .map(
                      (t) => DropdownMenuItem(
                        value: t,
                        child: Text(t, overflow: TextOverflow.ellipsis),
                      ),
                    )
                    .toList(),
                onChanged: (v) {
                  if (v != null) setState(() => _favoriteTeam = v);
                },
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _favoriteFormat,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Format'),
                      items: _formats
                          .map(
                            (f) => DropdownMenuItem(
                              value: f,
                              child: Text(f, overflow: TextOverflow.ellipsis),
                            ),
                          )
                          .toList(),
                      onChanged: (v) {
                        if (v != null) setState(() => _favoriteFormat = v);
                      },
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _topic,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Topic'),
                      items: _topics
                          .map(
                            (t) => DropdownMenuItem(
                              value: t,
                              child: Text(t, overflow: TextOverflow.ellipsis),
                            ),
                          )
                          .toList(),
                      onChanged: (v) {
                        if (v != null) setState(() => _topic = v);
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Text(
                'Session mode',
                style: Theme.of(context).textTheme.labelLarge,
              ),
              const SizedBox(height: CrickSpacing.xs),
              Wrap(
                spacing: 8,
                children: [
                  for (final m in const [
                    ('VIDEO', 'Video + Voice + Text'),
                    ('VOICE', 'Voice + Text'),
                    ('TEXT', 'Text Only'),
                  ])
                    ChoiceChip(
                      label: Text(m.$2),
                      selected: _mode == m.$1,
                      showCheckmark: false,
                      selectedColor: CrickColors.crimsonTint,
                      side: BorderSide(
                        color: _mode == m.$1
                            ? CrickColors.crimson
                            : CrickColors.border,
                      ),
                      backgroundColor: CrickColors.white,
                      labelStyle: TextStyle(
                        fontSize: 12,
                        fontWeight: _mode == m.$1 ? FontWeight.w600 : FontWeight.w500,
                        color: _mode == m.$1
                            ? CrickColors.crimson
                            : CrickColors.inkSecondary,
                      ),
                      onSelected: (_) => setState(() => _mode = m.$1),
                    ),
                ],
              ),
              const SizedBox(height: CrickSpacing.lg),
              Container(
                padding: const EdgeInsets.all(CrickSpacing.md),
                decoration: BoxDecoration(
                  color: CrickColors.secondarySurface,
                  borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                ),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    const Icon(
                      LucideIcons.shield,
                      size: 16,
                      color: CrickColors.inkSecondary,
                    ),
                    const SizedBox(width: 8),
                    Expanded(
                      child: Text(
                        'Privacy notice: Peers only see an ephemeral Fan alias and shared team tag. Report or block controls remain one tap away.',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: CrickSpacing.lg),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: state.fanConnecting
                      ? null
                      : () => state.startFanConnect(
                            favoriteTeam: _favoriteTeam,
                            favoriteFormat: _favoriteFormat,
                            topic: _topic,
                            mode: _mode,
                          ),
                  child: const Text('Start Connection'),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }

  Widget _buildSearchingView(
    BuildContext context,
    AppState state,
    FanSessionModel session,
  ) {
    return Padding(
      padding: const EdgeInsets.all(CrickSpacing.lg),
      child: CrickCard(
        padding: const EdgeInsets.all(CrickSpacing.xxl),
        child: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            const CircularProgressIndicator(color: CrickColors.crimson),
            const SizedBox(height: CrickSpacing.lg),
            Text(
              'Searching for a matched fan...',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: CrickSpacing.xs),
            Text(
              session.sharedInterests,
              style: Theme.of(context).textTheme.bodyMedium,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: CrickSpacing.sm),
            Text(
              session.transportNotice,
              style: Theme.of(context).textTheme.bodySmall,
              textAlign: TextAlign.center,
            ),
            const SizedBox(height: CrickSpacing.lg),
            OutlinedButton(
              onPressed: state.endFanConnection,
              child: const Text('Cancel search'),
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildConnectedView(
    BuildContext context,
    AppState state,
    FanSessionModel session,
  ) {
    return Column(
      children: [
        Expanded(
          child: ListView(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            children: [
              CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Container(
                          width: 8,
                          height: 8,
                          decoration: const BoxDecoration(
                            color: CrickColors.positive,
                            shape: BoxShape.circle,
                          ),
                        ),
                        const SizedBox(width: 8),
                        Expanded(
                          child: Text(
                            session.peerAlias,
                            style: Theme.of(context).textTheme.titleMedium,
                            overflow: TextOverflow.ellipsis,
                          ),
                        ),
                        IconButton(
                          tooltip: 'Report fan',
                          onPressed: () => _showSafetyDialog(block: false),
                          icon: const Icon(LucideIcons.flag, size: 17),
                        ),
                        IconButton(
                          tooltip: 'Block fan',
                          onPressed: () => _showSafetyDialog(block: true),
                          icon: const Icon(
                            LucideIcons.shieldAlert,
                            size: 17,
                            color: CrickColors.crimson,
                          ),
                        ),
                      ],
                    ),
                    Text(
                      session.sharedInterests,
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    if (_mode != 'TEXT') ...[
                      const SizedBox(height: CrickSpacing.md),
                      Row(
                        children: [
                          Expanded(
                            child: _PeerMediaTile(
                              label: session.peerAlias.split('·').first.trim(),
                              videoActive: _mode == 'VIDEO',
                              micActive: true,
                              accentCrimson: false,
                            ),
                          ),
                          const SizedBox(width: 10),
                          Expanded(
                            child: _PeerMediaTile(
                              label: 'You (Anonymous)',
                              videoActive: _mode == 'VIDEO' && state.fanCameraOn,
                              micActive: state.fanMicOn,
                              accentCrimson: true,
                            ),
                          ),
                        ],
                      ),
                    ],
                    const SizedBox(height: CrickSpacing.md),
                    Container(
                      width: double.infinity,
                      padding: const EdgeInsets.all(8),
                      decoration: BoxDecoration(
                        color: CrickColors.secondarySurface,
                        borderRadius: BorderRadius.circular(6),
                      ),
                      child: Text(
                        session.transportNotice,
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ),
                    const SizedBox(height: CrickSpacing.md),
                    Wrap(
                      spacing: 8,
                      runSpacing: 8,
                      crossAxisAlignment: WrapCrossAlignment.center,
                      children: [
                        IconButton.filledTonal(
                          tooltip: 'Toggle microphone',
                          style: IconButton.styleFrom(
                            backgroundColor: state.fanMicOn
                                ? CrickColors.secondarySurface
                                : CrickColors.crimsonTint,
                            foregroundColor: state.fanMicOn
                                ? CrickColors.inkPrimary
                                : CrickColors.crimson,
                          ),
                          onPressed: state.toggleFanMic,
                          icon: Icon(
                            state.fanMicOn ? LucideIcons.mic : LucideIcons.micOff,
                            size: 18,
                          ),
                        ),
                        IconButton.filledTonal(
                          tooltip: 'Toggle camera',
                          style: IconButton.styleFrom(
                            backgroundColor: state.fanCameraOn
                                ? CrickColors.secondarySurface
                                : CrickColors.crimsonTint,
                            foregroundColor: state.fanCameraOn
                                ? CrickColors.inkPrimary
                                : CrickColors.crimson,
                          ),
                          onPressed: state.toggleFanCamera,
                          icon: Icon(
                            state.fanCameraOn
                                ? LucideIcons.video
                                : LucideIcons.videoOff,
                            size: 18,
                          ),
                        ),
                        OutlinedButton.icon(
                          onPressed: state.nextFanConnection,
                          icon: const Icon(LucideIcons.skipForward, size: 15),
                          label: const Text('Next'),
                        ),
                        OutlinedButton.icon(
                          style: OutlinedButton.styleFrom(
                            foregroundColor: CrickColors.crimson,
                            side: const BorderSide(color: CrickColors.crimson),
                          ),
                          onPressed: state.endFanConnection,
                          icon: const Icon(LucideIcons.phoneOff, size: 15),
                          label: const Text('End'),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
              const SizedBox(height: CrickSpacing.md),
              CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Session chat',
                      style: Theme.of(context).textTheme.titleSmall,
                    ),
                    const SizedBox(height: CrickSpacing.sm),
                    if (session.messages.isEmpty)
                      Text(
                        'Connected. Say hello to start discussing the match.',
                        style: Theme.of(context).textTheme.bodySmall,
                      )
                    else
                      ...session.messages.map(
                        (m) => Padding(
                          padding: const EdgeInsets.only(bottom: 8),
                          child: Container(
                            width: double.infinity,
                            padding: const EdgeInsets.all(10),
                            decoration: BoxDecoration(
                              color: m.fromPeer
                                  ? CrickColors.secondarySurface
                                  : CrickColors.crimsonTint,
                              borderRadius: BorderRadius.circular(8),
                            ),
                            child: Column(
                              crossAxisAlignment: CrossAxisAlignment.start,
                              children: [
                                Text(
                                  m.senderAlias,
                                  style: TextStyle(
                                    fontSize: 11,
                                    fontWeight: FontWeight.w600,
                                    color: m.fromPeer
                                        ? CrickColors.inkMuted
                                        : CrickColors.crimson,
                                  ),
                                ),
                                const SizedBox(height: 2),
                                Text(m.body),
                              ],
                            ),
                          ),
                        ),
                      ),
                  ],
                ),
              ),
            ],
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
              Expanded(
                child: TextField(
                  key: const Key('fan_chat_input'),
                  controller: _chatController,
                  decoration: const InputDecoration(
                    hintText: 'Message your connected fan...',
                  ),
                  onSubmitted: (_) => _sendChat(state),
                ),
              ),
              const SizedBox(width: 8),
              IconButton.filled(
                key: const Key('fan_chat_send'),
                style: IconButton.styleFrom(
                  backgroundColor: CrickColors.crimson,
                  foregroundColor: CrickColors.white,
                ),
                onPressed: () => _sendChat(state),
                icon: const Icon(LucideIcons.send, size: 17),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _PeerMediaTile extends StatelessWidget {
  final String label;
  final bool videoActive;
  final bool micActive;
  final bool accentCrimson;

  const _PeerMediaTile({
    required this.label,
    required this.videoActive,
    required this.micActive,
    required this.accentCrimson,
  });

  @override
  Widget build(BuildContext context) {
    return Container(
      height: 108,
      padding: const EdgeInsets.all(10),
      decoration: BoxDecoration(
        color: CrickColors.canvas,
        borderRadius: BorderRadius.circular(10),
        border: Border.all(
          color: accentCrimson ? CrickColors.crimson.withValues(alpha: 0.4) : CrickColors.border,
        ),
      ),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(
                videoActive ? LucideIcons.video : LucideIcons.videoOff,
                size: 14,
                color: videoActive ? CrickColors.crimson : CrickColors.inkMuted,
              ),
              const Spacer(),
              Icon(
                micActive ? LucideIcons.mic : LucideIcons.micOff,
                size: 14,
                color: micActive ? CrickColors.inkSecondary : CrickColors.crimson,
              ),
            ],
          ),
          Center(
            child: CircleAvatar(
              radius: 18,
              backgroundColor: accentCrimson
                  ? CrickColors.crimsonTint
                  : CrickColors.secondarySurface,
              child: Text(
                label.isNotEmpty ? label[0].toUpperCase() : 'F',
                style: TextStyle(
                  fontWeight: FontWeight.w700,
                  color: accentCrimson ? CrickColors.crimson : CrickColors.inkPrimary,
                ),
              ),
            ),
          ),
          Text(
            label,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 11, fontWeight: FontWeight.w600),
          ),
        ],
      ),
    );
  }
}
