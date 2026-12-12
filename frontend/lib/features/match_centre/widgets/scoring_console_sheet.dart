import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

Future<bool?> showScoringConsoleSheet(
  BuildContext context, {
  required MatchCentreModel centre,
}) {
  return showModalBottomSheet<bool>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    backgroundColor: CrickColors.white,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(CrickSpacing.radiusHero)),
    ),
    builder: (ctx) => ScoringConsoleSheet(centre: centre),
  );
}

class ScoringConsoleSheet extends StatefulWidget {
  final MatchCentreModel centre;

  const ScoringConsoleSheet({super.key, required this.centre});

  @override
  State<ScoringConsoleSheet> createState() => _ScoringConsoleSheetState();
}

class _ScoringConsoleSheetState extends State<ScoringConsoleSheet> {
  static const List<String> _extraTypes = [
    'NONE',
    'WIDE',
    'NO_BALL',
    'BYE',
    'LEG_BYE',
  ];

  static const List<String> _dismissalTypes = [
    'BOWLED',
    'CAUGHT',
    'LBW',
    'RUN_OUT',
    'STUMPED',
    'HIT_WICKET',
    'RETIRED_OUT',
  ];

  late final TextEditingController _batterController;
  late final TextEditingController _nonStrikerController;
  late final TextEditingController _bowlerController;
  late final TextEditingController _extrasController;
  late final TextEditingController _nextBatterController;
  late final TextEditingController _drawReasonController;

  int _batterRuns = 0;
  String _extraType = 'NONE';
  bool _wicket = false;
  String _dismissalType = 'BOWLED';
  String _dismissedRole = 'STRIKER';
  bool _enforceFollowOnOnDeclare = false;
  bool _submitting = false;
  String? _error;
  String? _pendingIdempotencyKey;
  String? _pendingDeliverySignature;

  @override
  void initState() {
    super.initState();
    final batters = widget.centre.currentBatters;
    _batterController = TextEditingController(
      text: batters.isNotEmpty ? batters[0].name : 'Opener 1',
    );
    _nonStrikerController = TextEditingController(
      text: batters.length > 1 ? batters[1].name : 'Opener 2',
    );
    _bowlerController = TextEditingController(
      text: widget.centre.currentBowler?.name ?? 'Bowler 1',
    );
    _extrasController = TextEditingController(text: '0');
    _nextBatterController = TextEditingController();
    _drawReasonController = TextEditingController();
  }

  @override
  void dispose() {
    _batterController.dispose();
    _nonStrikerController.dispose();
    _bowlerController.dispose();
    _extrasController.dispose();
    _nextBatterController.dispose();
    _drawReasonController.dispose();
    super.dispose();
  }

  String _formatError(Object e) {
    if (e is ApiException) {
      if (e.statusCode == 401) {
        return 'Sign in required to score or update this match.';
      }
      if (e.statusCode == 403) {
        return 'Only the match owner can score or modify this match.';
      }
      return e.message;
    }
    return 'Action failed: $e';
  }

  void _invalidatePendingKey() {
    _pendingIdempotencyKey = null;
    _pendingDeliverySignature = null;
  }

  String _deliverySignature({
    required String batter,
    required String nonStriker,
    required String bowler,
    required int extras,
    required String? dismissed,
    required String? nextBatter,
  }) {
    return [
      widget.centre.summary.matchId,
      '${widget.centre.currentInningsNumber}',
      '${widget.centre.legalBalls}',
      batter,
      nonStriker,
      bowler,
      '$_batterRuns',
      _extraType,
      '${_extraType == 'NONE' ? 0 : extras}',
      '$_wicket',
      _wicket ? _dismissalType : '',
      dismissed ?? '',
      nextBatter ?? '',
    ].join('|');
  }

  Future<void> _submitBall() async {
    final batter = _batterController.text.trim();
    final nonStriker = _nonStrikerController.text.trim();
    final bowler = _bowlerController.text.trim();
    if (batter.isEmpty || nonStriker.isEmpty || bowler.isEmpty) {
      setState(() => _error = 'Batter, non-striker, and bowler are required.');
      return;
    }
    final extras = int.tryParse(_extrasController.text.trim()) ?? 0;
    if (extras < 0) {
      setState(() => _error = 'Extras cannot be negative.');
      return;
    }
    final dismissed = _wicket
        ? (_dismissedRole == 'NON_STRIKER' ? nonStriker : batter)
        : null;
    final nextBatter = _wicket ? _nextBatterController.text.trim() : null;
    final normalizedNextBatter =
        (nextBatter != null && nextBatter.isNotEmpty) ? nextBatter : null;

    final signature = _deliverySignature(
      batter: batter,
      nonStriker: nonStriker,
      bowler: bowler,
      extras: extras,
      dismissed: dismissed,
      nextBatter: normalizedNextBatter,
    );
    if (_pendingIdempotencyKey == null || _pendingDeliverySignature != signature) {
      _pendingIdempotencyKey = CrickbroApiService.newIdempotencyKey();
      _pendingDeliverySignature = signature;
    }
    final keyToSend = _pendingIdempotencyKey!;

    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      final resp = await context.read<AppState>().api.submitBallEvent(
            matchId: widget.centre.summary.matchId,
            batter: batter,
            nonStriker: nonStriker,
            bowler: bowler,
            batterRuns: _batterRuns,
            extras: _extraType == 'NONE' ? 0 : extras,
            extraType: _extraType,
            wicket: _wicket,
            dismissalType: _wicket ? _dismissalType : null,
            dismissedBatter: dismissed,
            nextBatter: normalizedNextBatter,
            idempotencyKey: keyToSend,
          );
      // Clear pending key only after confirmed 2xx success or confirmed duplicate response
      final _ = resp['duplicate'] as bool? ?? false;
      _invalidatePendingKey();
      if (!mounted) return;
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _submitting = false;
        _error = _formatError(e);
      });
    }
  }

  Future<void> _runTestAction(Future<Map<String, dynamic>> Function() fn) async {
    setState(() {
      _submitting = true;
      _error = null;
    });
    try {
      await fn();
      if (!mounted) return;
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _submitting = false;
        _error = _formatError(e);
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final isTest = widget.centre.summary.format.toUpperCase() == 'TEST';
    final api = context.read<AppState>().api;
    final matchId = widget.centre.summary.matchId;
    final bottomInset = MediaQuery.of(context).viewInsets.bottom;

    return Padding(
      padding: EdgeInsets.fromLTRB(
        CrickSpacing.lg,
        CrickSpacing.lg,
        CrickSpacing.lg,
        CrickSpacing.xl + bottomInset,
      ),
      child: SingleChildScrollView(
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  'Live Ball Scoring · Inn ${widget.centre.currentInningsNumber}',
                  style: Theme.of(context).textTheme.titleLarge,
                ),
                IconButton(
                  onPressed: _submitting ? null : () => Navigator.of(context).pop(false),
                  icon: const Icon(Icons.close, size: 20),
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.md),
            Row(
              children: [
                Expanded(
                  child: TextFormField(
                    key: const Key('score_batter_field'),
                    controller: _batterController,
                    onChanged: (_) => _invalidatePendingKey(),
                    decoration: const InputDecoration(labelText: 'Striker'),
                  ),
                ),
                const SizedBox(width: CrickSpacing.sm),
                Expanded(
                  child: TextFormField(
                    key: const Key('score_non_striker_field'),
                    controller: _nonStrikerController,
                    onChanged: (_) => _invalidatePendingKey(),
                    decoration: const InputDecoration(labelText: 'Non-striker'),
                  ),
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.md),
            TextFormField(
              key: const Key('score_bowler_field'),
              controller: _bowlerController,
              onChanged: (_) => _invalidatePendingKey(),
              decoration: const InputDecoration(labelText: 'Bowler'),
            ),
            const SizedBox(height: CrickSpacing.md),
            Text('Batter runs', style: Theme.of(context).textTheme.labelMedium),
            const SizedBox(height: CrickSpacing.xs),
            Wrap(
              spacing: CrickSpacing.sm,
              children: [0, 1, 2, 3, 4, 6].map((r) {
                final selected = _batterRuns == r;
                return ChoiceChip(
                  key: Key('run_chip_$r'),
                  label: Text('$r'),
                  selected: selected,
                  selectedColor: CrickColors.crimson,
                  labelStyle: TextStyle(
                    color: selected ? CrickColors.white : CrickColors.inkPrimary,
                    fontWeight: FontWeight.w600,
                  ),
                  onSelected: (_) => setState(() {
                    if (_batterRuns != r) _invalidatePendingKey();
                    _batterRuns = r;
                  }),
                );
              }).toList(),
            ),
            const SizedBox(height: CrickSpacing.md),
            Row(
              children: [
                Expanded(
                  child: DropdownButtonFormField<String>(
                    key: const Key('score_extra_type'),
                    initialValue: _extraType,
                    decoration: const InputDecoration(labelText: 'Extra type'),
                    items: _extraTypes
                        .map((t) => DropdownMenuItem(value: t, child: Text(t)))
                        .toList(),
                    onChanged: (v) {
                      if (v != null) {
                        setState(() {
                          if (_extraType != v) _invalidatePendingKey();
                          _extraType = v;
                          if (v == 'NONE') {
                            _extrasController.text = '0';
                          } else if (_extrasController.text == '0') {
                            _extrasController.text = '1';
                          }
                        });
                      }
                    },
                  ),
                ),
                const SizedBox(width: CrickSpacing.sm),
                Expanded(
                  child: TextFormField(
                    key: const Key('score_extras_runs'),
                    controller: _extrasController,
                    enabled: _extraType != 'NONE',
                    onChanged: (_) => _invalidatePendingKey(),
                    keyboardType: TextInputType.number,
                    decoration: const InputDecoration(labelText: 'Extra runs'),
                  ),
                ),
              ],
            ),
            const SizedBox(height: CrickSpacing.sm),
            SwitchListTile.adaptive(
              key: const Key('score_wicket_switch'),
              contentPadding: EdgeInsets.zero,
              title: const Text('Wicket on this ball'),
              value: _wicket,
              onChanged: (v) => setState(() {
                if (_wicket != v) _invalidatePendingKey();
                _wicket = v;
              }),
            ),
            if (_wicket) ...[
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _dismissalType,
                      decoration: const InputDecoration(labelText: 'Dismissal'),
                      items: _dismissalTypes
                          .map((d) => DropdownMenuItem(value: d, child: Text(d)))
                          .toList(),
                      onChanged: (v) {
                        if (v != null) {
                          setState(() {
                            if (_dismissalType != v) _invalidatePendingKey();
                            _dismissalType = v;
                          });
                        }
                      },
                    ),
                  ),
                  const SizedBox(width: CrickSpacing.sm),
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _dismissedRole,
                      decoration: const InputDecoration(labelText: 'Out batter'),
                      items: const [
                        DropdownMenuItem(value: 'STRIKER', child: Text('Striker')),
                        DropdownMenuItem(value: 'NON_STRIKER', child: Text('Non-striker')),
                      ],
                      onChanged: (v) {
                        if (v != null) {
                          setState(() {
                            if (_dismissedRole != v) _invalidatePendingKey();
                            _dismissedRole = v;
                          });
                        }
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.sm),
              TextFormField(
                controller: _nextBatterController,
                onChanged: (_) => _invalidatePendingKey(),
                decoration: const InputDecoration(labelText: 'Next batter (optional)'),
              ),
            ],
            if (_error != null) ...[
              const SizedBox(height: CrickSpacing.md),
              Container(
                padding: const EdgeInsets.all(CrickSpacing.md),
                decoration: BoxDecoration(
                  color: CrickColors.crimsonTint,
                  borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                  border: Border.all(color: CrickColors.border),
                ),
                child: Text(
                  _error!,
                  style: const TextStyle(color: CrickColors.crimsonTintText, fontSize: 13),
                ),
              ),
            ],
            const SizedBox(height: CrickSpacing.lg),
            FilledButton(
              key: const Key('score_submit_ball_btn'),
              onPressed: _submitting ? null : _submitBall,
              child: _submitting
                  ? const SizedBox(
                      height: 18,
                      width: 18,
                      child: CircularProgressIndicator(strokeWidth: 2, color: CrickColors.white),
                    )
                  : const Text('Record Ball Event'),
            ),
            if (isTest) ...[
              const SizedBox(height: CrickSpacing.lg),
              const Divider(),
              const SizedBox(height: CrickSpacing.md),
              Text('Test Match Controls', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.xs),
              CheckboxListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('Enforce follow-on when declaring'),
                value: _enforceFollowOnOnDeclare,
                onChanged: (v) => setState(() => _enforceFollowOnOnDeclare = v ?? false),
              ),
              Wrap(
                spacing: CrickSpacing.sm,
                runSpacing: CrickSpacing.sm,
                children: [
                  OutlinedButton(
                    key: const Key('test_declare_btn'),
                    onPressed: _submitting
                        ? null
                        : () => _runTestAction(
                              () => api.declareInnings(
                                matchId,
                                enforceFollowOn: _enforceFollowOnOnDeclare,
                              ),
                            ),
                    child: const Text('Declare Innings'),
                  ),
                  OutlinedButton(
                    key: const Key('test_follow_on_btn'),
                    onPressed: _submitting
                        ? null
                        : () => _runTestAction(() => api.enforceFollowOn(matchId)),
                    child: const Text('Enforce Follow-on'),
                  ),
                  OutlinedButton(
                    key: const Key('test_draw_btn'),
                    onPressed: _submitting
                        ? null
                        : () => _runTestAction(
                              () => api.declareTestDraw(
                                matchId,
                                reason: _drawReasonController.text.trim(),
                              ),
                            ),
                    child: const Text('Conclude Draw'),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.sm),
              TextFormField(
                controller: _drawReasonController,
                decoration: const InputDecoration(labelText: 'Draw reason (optional)'),
              ),
            ],
          ],
        ),
      ),
    );
  }
}
