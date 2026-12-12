import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:go_router/go_router.dart';
import 'package:provider/provider.dart';

Future<MatchCentreModel?> showCreateMatchSheet(BuildContext context) {
  return showModalBottomSheet<MatchCentreModel>(
    context: context,
    isScrollControlled: true,
    useSafeArea: true,
    backgroundColor: CrickColors.white,
    shape: const RoundedRectangleBorder(
      borderRadius: BorderRadius.vertical(top: Radius.circular(CrickSpacing.radiusHero)),
    ),
    builder: (ctx) => const CreateMatchSheet(),
  );
}

class CreateMatchSheet extends StatefulWidget {
  const CreateMatchSheet({super.key});

  @override
  State<CreateMatchSheet> createState() => _CreateMatchSheetState();
}

class _CreateMatchSheetState extends State<CreateMatchSheet> {
  final _formKey = GlobalKey<FormState>();
  final _teamAController = TextEditingController(text: 'India');
  final _teamBController = TextEditingController(text: 'Australia');
  final _venueController = TextEditingController();
  final _oversController = TextEditingController(text: '20');
  final _daysController = TextEditingController(text: '5');

  String _format = 'T20';
  bool _teamABatsFirst = true;
  bool _submitting = false;
  String? _error;

  @override
  void dispose() {
    _teamAController.dispose();
    _teamBController.dispose();
    _venueController.dispose();
    _oversController.dispose();
    _daysController.dispose();
    super.dispose();
  }

  void _onFormatChanged(String next) {
    setState(() {
      _format = next;
      if (next == 'T20') {
        _oversController.text = '20';
      } else if (next == 'ODI') {
        _oversController.text = '50';
      }
    });
  }

  Future<void> _submit() async {
    if (!(_formKey.currentState?.validate() ?? false)) return;
    final teamA = _teamAController.text.trim();
    final teamB = _teamBController.text.trim();
    if (teamA.toLowerCase() == teamB.toLowerCase()) {
      setState(() => _error = 'Team A and Team B must be different teams.');
      return;
    }
    final battingFirst = _teamABatsFirst ? teamA : teamB;
    final overs = _format == 'TEST' ? null : int.tryParse(_oversController.text.trim());
    final days = _format == 'TEST' ? int.tryParse(_daysController.text.trim()) : null;

    setState(() {
      _submitting = true;
      _error = null;
    });

    try {
      final created = await context.read<AppState>().api.createMatch(
            teamA: teamA,
            teamB: teamB,
            battingFirstTeam: battingFirst,
            format: _format,
            oversPerInnings: overs,
            daysScheduled: days,
            venue: _venueController.text.trim(),
          );
      if (!mounted) return;
      Navigator.of(context).pop(created);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _submitting = false;
        _error = e.statusCode == 401
            ? 'Sign in required to create a local match.'
            : e.message;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _submitting = false;
        _error = 'Unable to create match: $e';
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final teamA = _teamAController.text.trim().isEmpty ? 'Team A' : _teamAController.text.trim();
    final teamB = _teamBController.text.trim().isEmpty ? 'Team B' : _teamBController.text.trim();
    final bottomInset = MediaQuery.of(context).viewInsets.bottom;

    return Padding(
      padding: EdgeInsets.fromLTRB(
        CrickSpacing.lg,
        CrickSpacing.lg,
        CrickSpacing.lg,
        CrickSpacing.xl + bottomInset,
      ),
      child: SingleChildScrollView(
        child: Form(
          key: _formKey,
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                mainAxisAlignment: MainAxisAlignment.spaceBetween,
                children: [
                  Text('Create Local Match', style: Theme.of(context).textTheme.titleLarge),
                  IconButton(
                    onPressed: _submitting ? null : () => Navigator.of(context).pop(),
                    icon: const Icon(Icons.close, size: 20),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.sm),
              Text(
                'Scored deterministically by the CrickBro match engine (private to your account until published).',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              const SizedBox(height: CrickSpacing.md),
              SegmentedButton<String>(
                segments: const [
                  ButtonSegment(value: 'T20', label: Text('T20')),
                  ButtonSegment(value: 'ODI', label: Text('ODI')),
                  ButtonSegment(value: 'TEST', label: Text('TEST')),
                ],
                selected: {_format},
                onSelectionChanged: (sel) => _onFormatChanged(sel.first),
              ),
              const SizedBox(height: CrickSpacing.md),
              TextFormField(
                key: const Key('create_match_team_a'),
                controller: _teamAController,
                decoration: const InputDecoration(labelText: 'Team A'),
                onChanged: (_) => setState(() {}),
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Team A is required' : null,
              ),
              const SizedBox(height: CrickSpacing.md),
              TextFormField(
                key: const Key('create_match_team_b'),
                controller: _teamBController,
                decoration: const InputDecoration(labelText: 'Team B'),
                onChanged: (_) => setState(() {}),
                validator: (v) => (v == null || v.trim().isEmpty) ? 'Team B is required' : null,
              ),
              const SizedBox(height: CrickSpacing.md),
              DropdownButtonFormField<bool>(
                key: const Key('create_match_batting_first'),
                initialValue: _teamABatsFirst,
                decoration: const InputDecoration(labelText: 'Batting first'),
                items: [
                  DropdownMenuItem(value: true, child: Text(teamA)),
                  DropdownMenuItem(value: false, child: Text(teamB)),
                ],
                onChanged: (v) {
                  if (v != null) setState(() => _teamABatsFirst = v);
                },
              ),
              const SizedBox(height: CrickSpacing.md),
              if (_format != 'TEST')
                TextFormField(
                  key: const Key('create_match_overs'),
                  controller: _oversController,
                  keyboardType: TextInputType.number,
                  decoration: const InputDecoration(labelText: 'Overs per innings (1-100)'),
                  validator: (v) {
                    final n = int.tryParse((v ?? '').trim());
                    if (n == null || n < 1 || n > 100) {
                      return 'Enter overs between 1 and 100';
                    }
                    return null;
                  },
                )
              else
                TextFormField(
                  key: const Key('create_match_days'),
                  controller: _daysController,
                  keyboardType: TextInputType.number,
                  decoration: const InputDecoration(labelText: 'Scheduled days (1-6)'),
                  validator: (v) {
                    final n = int.tryParse((v ?? '').trim());
                    if (n == null || n < 1 || n > 6) {
                      return 'Enter days between 1 and 6';
                    }
                    return null;
                  },
                ),
              const SizedBox(height: CrickSpacing.md),
              TextFormField(
                key: const Key('create_match_venue'),
                controller: _venueController,
                decoration: const InputDecoration(labelText: 'Venue (optional)'),
              ),
              if (_error != null) ...[
                const SizedBox(height: CrickSpacing.md),
                Container(
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  decoration: BoxDecoration(
                    color: CrickColors.crimsonTint,
                    borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                    border: Border.all(color: CrickColors.border),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        _error!,
                        style: const TextStyle(color: CrickColors.crimsonTintText, fontSize: 13),
                      ),
                      if (_error!.contains('Sign in')) ...[
                        const SizedBox(height: CrickSpacing.xs),
                        TextButton(
                          onPressed: () {
                            Navigator.of(context).pop();
                            context.push('/auth');
                          },
                          child: const Text('Go to Sign In'),
                        ),
                      ],
                    ],
                  ),
                ),
              ],
              const SizedBox(height: CrickSpacing.lg),
              FilledButton(
                key: const Key('create_match_submit'),
                onPressed: _submitting ? null : _submit,
                child: _submitting
                    ? const SizedBox(
                        height: 18,
                        width: 18,
                        child: CircularProgressIndicator(strokeWidth: 2, color: CrickColors.white),
                      )
                    : const Text('Start Match'),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
