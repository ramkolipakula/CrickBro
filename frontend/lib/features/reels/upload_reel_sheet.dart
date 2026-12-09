import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:flutter/material.dart';
import 'package:provider/provider.dart';

class UploadReelSheet extends StatefulWidget {
  const UploadReelSheet({super.key});

  @override
  State<UploadReelSheet> createState() => _UploadReelSheetState();
}

class _UploadReelSheetState extends State<UploadReelSheet> {
  final _titleController = TextEditingController();
  final _captionController = TextEditingController();
  final _matchTagController = TextEditingController(text: 'IND v AUS · 2nd ODI');
  String _category = 'HIGHLIGHTS';
  bool _submitting = false;

  @override
  void dispose() {
    _titleController.dispose();
    _captionController.dispose();
    _matchTagController.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    final title = _titleController.text.trim();
    if (title.isEmpty) return;
    setState(() => _submitting = true);
    await context.read<AppState>().publishReel(
          title: title,
          caption: _captionController.text.trim().isEmpty
              ? 'Uploaded from CrickBro.'
              : _captionController.text.trim(),
          matchTag: _matchTagController.text.trim(),
          category: _category,
        );
    if (!mounted) return;
    Navigator.of(context).pop(true);
  }

  @override
  Widget build(BuildContext context) {
    return SafeArea(
      child: Padding(
        padding: EdgeInsets.fromLTRB(
          CrickSpacing.lg,
          CrickSpacing.md,
          CrickSpacing.lg,
          MediaQuery.of(context).viewInsets.bottom + CrickSpacing.xxl,
        ),
        child: SingleChildScrollView(
          child: Column(
            mainAxisSize: MainAxisSize.min,
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Publish Cricket Reel', style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                'Post a tactical breakdown, highlight clip, or fan reaction.',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              const SizedBox(height: CrickSpacing.lg),
              TextField(
                key: const Key('upload_reel_title'),
                controller: _titleController,
                decoration: const InputDecoration(
                  labelText: 'Title',
                  hintText: 'e.g., Bumrah yorker seam position',
                ),
              ),
              const SizedBox(height: CrickSpacing.md),
              TextField(
                controller: _captionController,
                maxLines: 2,
                decoration: const InputDecoration(
                  labelText: 'Caption',
                  hintText: 'Break down the key turning point...',
                ),
              ),
              const SizedBox(height: CrickSpacing.md),
              TextField(
                controller: _matchTagController,
                decoration: const InputDecoration(labelText: 'Match tag'),
              ),
              const SizedBox(height: CrickSpacing.md),
              DropdownButtonFormField<String>(
                initialValue: _category,
                decoration: const InputDecoration(labelText: 'Category'),
                items: const [
                  DropdownMenuItem(value: 'HIGHLIGHTS', child: Text('Highlights')),
                  DropdownMenuItem(value: 'PLAYER_MOMENTS', child: Text('Player Moments')),
                  DropdownMenuItem(value: 'TACTICAL', child: Text('Tactical')),
                  DropdownMenuItem(value: 'FAN_CLIPS', child: Text('Fan Clips')),
                ],
                onChanged: (v) {
                  if (v != null) setState(() => _category = v);
                },
              ),
              const SizedBox(height: CrickSpacing.lg),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: _submitting ? null : _submit,
                  child: Text(_submitting ? 'Publishing...' : 'Publish Reel'),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
