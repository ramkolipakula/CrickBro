import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/social_ai_models.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';

class StreamPlayerScreen extends StatefulWidget {
  final WatchAlongStreamModel stream;

  const StreamPlayerScreen({super.key, required this.stream});

  @override
  State<StreamPlayerScreen> createState() => _StreamPlayerScreenState();
}

class _StreamPlayerScreenState extends State<StreamPlayerScreen> {
  bool _playing = true;
  bool _muted = false;
  String _quality = 'Auto HD';

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: Text(widget.stream.title)),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                AspectRatio(
                  aspectRatio: 16 / 9,
                  child: Stack(
                    fit: StackFit.expand,
                    children: [
                      Image.asset(widget.stream.assetPath, fit: BoxFit.cover),
                      Container(
                        decoration: BoxDecoration(
                          gradient: LinearGradient(
                            begin: Alignment.topCenter,
                            end: Alignment.bottomCenter,
                            colors: [
                              Colors.transparent,
                              CrickColors.inkPrimary.withValues(alpha: 0.72),
                            ],
                          ),
                        ),
                      ),
                      Positioned(
                        top: 12,
                        left: 12,
                        child: StatusPill(
                          label: widget.stream.live ? 'LIVE STREAM' : 'REPLAY',
                          crimsonSolid: widget.stream.live,
                        ),
                      ),
                      Positioned(
                        left: 12,
                        right: 12,
                        bottom: 10,
                        child: Row(
                          children: [
                            IconButton(
                              onPressed: () => setState(() => _playing = !_playing),
                              icon: Icon(
                                _playing ? LucideIcons.pause : LucideIcons.play,
                                color: CrickColors.white,
                              ),
                            ),
                            IconButton(
                              onPressed: () => setState(() => _muted = !_muted),
                              icon: Icon(
                                _muted ? LucideIcons.volumeX : LucideIcons.volume2,
                                color: CrickColors.white,
                              ),
                            ),
                            const Spacer(),
                            Container(
                              padding: const EdgeInsets.symmetric(
                                horizontal: 10,
                                vertical: 4,
                              ),
                              decoration: BoxDecoration(
                                color: CrickColors.white.withValues(alpha: 0.92),
                                borderRadius: BorderRadius.circular(6),
                              ),
                              child: Text(
                                _quality,
                                style: const TextStyle(
                                  fontSize: 12,
                                  fontWeight: FontWeight.w600,
                                ),
                              ),
                            ),
                          ],
                        ),
                      ),
                    ],
                  ),
                ),
                Padding(
                  padding: const EdgeInsets.all(CrickSpacing.lg),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        widget.stream.title,
                        style: Theme.of(context).textTheme.titleLarge,
                      ),
                      const SizedBox(height: 4),
                      Text(
                        widget.stream.subtitle,
                        style: Theme.of(context).textTheme.bodyMedium,
                      ),
                      const SizedBox(height: CrickSpacing.md),
                      Wrap(
                        spacing: 8,
                        children: ['Auto HD', '720p', '480p', 'Audio Only']
                            .map(
                              (q) => ChoiceChip(
                                label: Text(q),
                                selected: _quality == q,
                                showCheckmark: false,
                                selectedColor: CrickColors.crimsonTint,
                                side: BorderSide(
                                  color: _quality == q
                                      ? CrickColors.crimson
                                      : CrickColors.border,
                                ),
                                backgroundColor: CrickColors.white,
                                onSelected: (_) => setState(() => _quality = q),
                              ),
                            )
                            .toList(),
                      ),
                      const SizedBox(height: CrickSpacing.md),
                      Text(
                        'Watch-along telemetry syncs live with Match Centre; video transport requires external SFU broadcast credentials.',
                        style: Theme.of(context).textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
