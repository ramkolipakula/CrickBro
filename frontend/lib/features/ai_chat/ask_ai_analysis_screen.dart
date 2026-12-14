import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/features/ai_chat/ai_answer_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class AskAiAnalysisScreen extends StatefulWidget {
  final String? initialMatchId;
  final String? initialPlayerName;

  const AskAiAnalysisScreen({
    super.key,
    this.initialMatchId,
    this.initialPlayerName,
  });

  @override
  State<AskAiAnalysisScreen> createState() => _AskAiAnalysisScreenState();
}

class _AskAiAnalysisScreenState extends State<AskAiAnalysisScreen> {
  final _questionController = TextEditingController(
    text: 'Why is this phase decisive for win probability and bowling rotation?',
  );
  final _playerController = TextEditingController();
  final _bowlerController = TextEditingController();
  String? _matchId;
  bool _submitting = false;

  @override
  void initState() {
    super.initState();
    _matchId = widget.initialMatchId;
    if (widget.initialPlayerName != null) {
      _playerController.text = widget.initialPlayerName!;
    }
  }

  @override
  void dispose() {
    _questionController.dispose();
    _playerController.dispose();
    _bowlerController.dispose();
    super.dispose();
  }

  Future<void> _runAnalysis() async {
    final q = _questionController.text.trim();
    if (q.isEmpty) return;
    setState(() => _submitting = true);
    final state = context.read<AppState>();
    String? source;
    if (_matchId != null) {
      final matches = state.allMatches.where((m) => m.matchId == _matchId);
      if (matches.isNotEmpty) {
        source = matches.first.isLocal ? 'LOCAL' : 'LIVE';
      }
    }
    final resp = await state.sendAiMessage(
      prompt: q,
      matchId: _matchId,
      matchSource: source,
      playerName: _playerController.text.trim().isEmpty
          ? null
          : _playerController.text.trim(),
      bowlerName: _bowlerController.text.trim().isEmpty
          ? null
          : _bowlerController.text.trim(),
    );
    if (!mounted) return;
    setState(() => _submitting = false);
    if (resp == null) {
      final err = state.aiError ?? 'Unable to reach CrickBro AI.';
      ScaffoldMessenger.of(context).showSnackBar(SnackBar(content: Text(err)));
      return;
    }
    await Navigator.of(context).push(
      MaterialPageRoute<void>(
        builder: (_) => AiAnswerScreen(
          response: resp,
          onOpenConversation: () => Navigator.of(context).popUntil((r) => r.isFirst),
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context) {
    final matches = context.watch<AppState>().allMatches;
    final matchIds = matches.map((m) => m.matchId).toSet();
    final selectedValue =
        (_matchId != null && matchIds.contains(_matchId)) ? _matchId : null;

    return Scaffold(
      appBar: AppBar(title: const Text('Ask AI Analysis')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  'Grounded Match & Matchup Brief',
                  style: Theme.of(context).textTheme.titleMedium,
                ),
                const SizedBox(height: CrickSpacing.xs),
                Text(
                  'Queries live scorecards, WinProbabilityService, BowlingAllocationPredictor, and Cricsheet matchup archives directly.',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
                const SizedBox(height: CrickSpacing.lg),
                DropdownButtonFormField<String?>(
                  initialValue: selectedValue,
                  isExpanded: true,
                  decoration: const InputDecoration(labelText: 'Match context'),
                  items: [
                    const DropdownMenuItem<String?>(
                      value: null,
                      child: Text('General / Current top fixture'),
                    ),
                    ...matches.map(
                      (m) => DropdownMenuItem<String?>(
                        value: m.matchId,
                        child: Text(
                          '${m.name} (${m.format})',
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                    ),
                  ],
                  onChanged: (v) => setState(() => _matchId = v),
                ),
                const SizedBox(height: CrickSpacing.md),
                TextField(
                  controller: _playerController,
                  decoration: const InputDecoration(
                    labelText: 'Batter / Player context (optional)',
                    hintText: 'e.g., Virat Kohli',
                  ),
                ),
                const SizedBox(height: CrickSpacing.md),
                TextField(
                  controller: _bowlerController,
                  decoration: const InputDecoration(
                    labelText: 'Bowler context (optional)',
                    hintText: 'e.g., Adam Zampa',
                  ),
                ),
                const SizedBox(height: CrickSpacing.md),
                TextField(
                  controller: _questionController,
                  maxLines: 3,
                  decoration: const InputDecoration(
                    labelText: 'Tactical question',
                  ),
                ),
                const SizedBox(height: CrickSpacing.lg),
                SizedBox(
                  width: double.infinity,
                  child: FilledButton(
                    onPressed: _submitting ? null : _runAnalysis,
                    child: Text(_submitting ? 'Analyzing...' : 'Generate Grounded Brief'),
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
