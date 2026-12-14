import 'dart:convert';
import 'dart:typed_data';

import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:crickbro/widgets/crick_card.dart';
import 'package:crickbro/widgets/segmented_tabs.dart';
import 'package:crickbro/widgets/state_feedback.dart';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:provider/provider.dart';

class ArchiveExplorerScreen extends StatefulWidget {
  final ValueChanged<String>? onOpenLocalMatch;
  final VoidCallback? onOpenAuth;
  final Future<List<SelectedArchiveFile>?> Function()? onPickFiles;
  final VoidCallback? onOpenMatchups;
  final VoidCallback? onOpenCompare;
  final VoidCallback? onOpenVenues;
  final VoidCallback? onOpenPhasePartnerships;

  const ArchiveExplorerScreen({
    super.key,
    this.onOpenLocalMatch,
    this.onOpenAuth,
    this.onPickFiles,
    this.onOpenMatchups,
    this.onOpenCompare,
    this.onOpenVenues,
    this.onOpenPhasePartnerships,
  });

  @override
  State<ArchiveExplorerScreen> createState() => _ArchiveExplorerScreenState();
}

class _ArchiveExplorerScreenState extends State<ArchiveExplorerScreen> {
  static const int _maxSingleJsonBytes = 5 * 1024 * 1024;
  static const int _maxBatchCompressedBytes = 25 * 1024 * 1024;

  int _selectedTab = 0;

  // Scenario search controllers (Tab 1)
  String _scenarioFormat = 'ODI';
  int _scenarioInnings = 2;
  final _scoreController = TextEditingController(text: '212');
  final _targetController = TextEditingController(text: '309');
  final _oversRemController = TextEditingController(text: '17.2');
  final _wicketsRemController = TextEditingController(text: '7');
  HistoricalScenarioSearchResponseModel? _scenarioResults;
  bool _searchingScenarios = false;
  String? _scenarioStatusNote;

  // Match browser filters & pagination (Tab 0)
  final _matchQueryController = TextEditingController();
  final _fromDateController = TextEditingController();
  final _toDateController = TextEditingController();
  String _selectedFormatFilter = 'ALL';
  String? _selectedTeamFilter;
  String? _selectedVenueFilter;
  String? _selectedCompetitionFilter;
  String? _selectedSeasonFilter;
  bool _superOverOnly = false;

  ArchiveFacetsModel? _facets;
  final List<HistoricalMatchSummaryModel> _matches = [];
  bool _matchesLoading = false;
  bool _matchesLoadingMore = false;
  String? _matchesError;
  int _matchesPage = 0;
  int _matchesTotalPages = 1;
  int _matchesTotalElements = 0;
  int _matchesRequestSeq = 0;

  // Import & Data state (Tab 2)
  List<SelectedArchiveFile> _selectedFiles = const [];
  bool _uploading = false;
  String? _uploadError;
  bool _uploadAuthRequired = false;
  BatchImportResponseModel? _lastImportResult;

  final List<DatasetVersionModel> _datasets = [];
  bool _datasetsLoading = false;
  String? _datasetsError;

  final List<IngestionJobModel> _jobs = [];
  bool _jobsLoading = false;
  bool _jobsAuthRequired = false;
  String? _jobsError;
  bool _importTabLoadedOnce = false;

  @override
  void initState() {
    super.initState();
    _loadFacets();
    _loadMatches(reset: true);
  }

  @override
  void dispose() {
    _scoreController.dispose();
    _targetController.dispose();
    _oversRemController.dispose();
    _wicketsRemController.dispose();
    _matchQueryController.dispose();
    _fromDateController.dispose();
    _toDateController.dispose();
    super.dispose();
  }

  bool get _matchesHasMore => _matchesPage + 1 < _matchesTotalPages;

  Future<void> _loadFacets() async {
    try {
      final f = await context.read<AppState>().api.fetchArchiveFacetsModel();
      if (!mounted) return;
      setState(() {
        _facets = f;
        if (_selectedTeamFilter != null && !f.teams.contains(_selectedTeamFilter)) {
          _selectedTeamFilter = null;
        }
        if (_selectedVenueFilter != null && !f.venues.contains(_selectedVenueFilter)) {
          _selectedVenueFilter = null;
        }
        if (_selectedCompetitionFilter != null &&
            !f.competitions.contains(_selectedCompetitionFilter)) {
          _selectedCompetitionFilter = null;
        }
        if (_selectedSeasonFilter != null &&
            !f.seasons.contains(_selectedSeasonFilter)) {
          _selectedSeasonFilter = null;
        }
      });
    } catch (_) {}
  }

  DateTime? _parseStrictIsoDate(String raw) {
    if (!RegExp(r'^\d{4}-\d{2}-\d{2}$').hasMatch(raw)) {
      return null;
    }
    final parts = raw.split('-');
    final y = int.parse(parts[0]);
    final m = int.parse(parts[1]);
    final d = int.parse(parts[2]);
    final dt = DateTime(y, m, d);
    if (dt.year != y || dt.month != m || dt.day != d) {
      return null;
    }
    return dt;
  }

  Future<void> _loadMatches({bool reset = false}) async {
    if (!reset && (_matchesLoading || _matchesLoadingMore)) {
      return;
    }
    final requestSeq = ++_matchesRequestSeq;

    final rawFrom = _fromDateController.text.trim();
    final rawTo = _toDateController.text.trim();
    DateTime? parsedFrom;
    DateTime? parsedTo;
    if (rawFrom.isNotEmpty) {
      parsedFrom = _parseStrictIsoDate(rawFrom);
      if (parsedFrom == null) {
        setState(() {
          _matchesLoading = false;
          _matchesLoadingMore = false;
          _matchesError = 'Invalid From date "$rawFrom". Use YYYY-MM-DD.';
        });
        return;
      }
    }
    if (rawTo.isNotEmpty) {
      parsedTo = _parseStrictIsoDate(rawTo);
      if (parsedTo == null) {
        setState(() {
          _matchesLoading = false;
          _matchesLoadingMore = false;
          _matchesError = 'Invalid To date "$rawTo". Use YYYY-MM-DD.';
        });
        return;
      }
    }
    if (parsedFrom != null && parsedTo != null && parsedFrom.isAfter(parsedTo)) {
      setState(() {
        _matchesLoading = false;
        _matchesLoadingMore = false;
        _matchesError = 'From date must not be after To date.';
      });
      return;
    }

    final targetPage = reset ? 0 : _matchesPage + 1;
    setState(() {
      if (reset) {
        _matchesLoading = true;
        _matchesLoadingMore = false;
        _matchesError = null;
      } else {
        _matchesLoadingMore = true;
        _matchesError = null;
      }
    });

    try {
      final paged = await context.read<AppState>().api.fetchHistoricalMatches(
            query: _matchQueryController.text.trim(),
            format: _selectedFormatFilter,
            team: _selectedTeamFilter,
            venue: _selectedVenueFilter,
            competition: _selectedCompetitionFilter,
            season: _selectedSeasonFilter,
            fromDate: rawFrom,
            toDate: rawTo,
            superOverOnly: _superOverOnly,
            page: targetPage,
            size: 20,
          );
      if (!mounted || requestSeq != _matchesRequestSeq) return;
      setState(() {
        if (reset) {
          _matches
            ..clear()
            ..addAll(paged.items);
        } else {
          _matches.addAll(paged.items);
        }
        _matchesPage = paged.page;
        _matchesTotalPages = paged.totalPages;
        _matchesTotalElements = paged.totalElements;
        _matchesLoading = false;
        _matchesLoadingMore = false;
      });
    } catch (e) {
      if (!mounted || requestSeq != _matchesRequestSeq) return;
      setState(() {
        _matchesLoading = false;
        _matchesLoadingMore = false;
        _matchesError = _friendlyApiError(e, 'Unable to load historical matches');
      });
    }
  }

  void _resetMatchFilters() {
    _matchQueryController.clear();
    _fromDateController.clear();
    _toDateController.clear();
    setState(() {
      _selectedFormatFilter = 'ALL';
      _selectedTeamFilter = null;
      _selectedVenueFilter = null;
      _selectedCompetitionFilter = null;
      _selectedSeasonFilter = null;
      _superOverOnly = false;
    });
    _loadMatches(reset: true);
  }

  Future<void> _loadDatasetsAndJobs() async {
    _importTabLoadedOnce = true;
    await Future.wait([_loadDatasets(), _loadIngestionJobs()]);
  }

  Future<void> _loadDatasets() async {
    setState(() {
      _datasetsLoading = true;
      _datasetsError = null;
    });
    try {
      final paged = await context.read<AppState>().api.fetchDatasetVersions(page: 0, size: 20);
      if (!mounted) return;
      setState(() {
        _datasets
          ..clear()
          ..addAll(paged.items);
        _datasetsLoading = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _datasetsLoading = false;
        _datasetsError = _friendlyApiError(e, 'Unable to load dataset versions');
      });
    }
  }

  Future<void> _loadIngestionJobs() async {
    setState(() {
      _jobsLoading = true;
      _jobsAuthRequired = false;
      _jobsError = null;
    });
    try {
      final paged = await context.read<AppState>().api.fetchIngestionJobs(page: 0, size: 20);
      if (!mounted) return;
      setState(() {
        _jobs
          ..clear()
          ..addAll(paged.items);
        _jobsLoading = false;
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _jobsLoading = false;
        if (e.statusCode == 401) {
          _jobsAuthRequired = true;
        } else {
          _jobsError = e.message;
        }
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _jobsLoading = false;
        _jobsError = e.toString();
      });
    }
  }

  Future<void> _pickFiles() async {
    List<SelectedArchiveFile>? picked;
    try {
      if (widget.onPickFiles != null) {
        picked = await widget.onPickFiles!();
        if (picked == null || picked.isEmpty) {
          // Normal user cancellation leaves existing selection intact.
          return;
        }
      } else {
        final result = await FilePicker.platform.pickFiles(
          type: FileType.custom,
          allowedExtensions: const ['json', 'zip'],
          allowMultiple: true,
          withData: true,
        );
        if (result == null || result.files.isEmpty) {
          // Normal user cancellation leaves existing selection intact.
          return;
        }
        final unreadable = result.files
            .where((f) => f.bytes == null)
            .map((f) => f.name)
            .toList();
        if (unreadable.isNotEmpty) {
          if (!mounted) return;
          setState(() {
            _selectedFiles = const [];
            _uploadError =
                'Could not read file bytes for ${unreadable.join(', ')}. Ensure the archive is accessible and retry.';
            _uploadAuthRequired = false;
          });
          return;
        }
        picked = result.files
            .map((f) => SelectedArchiveFile(name: f.name, bytes: f.bytes!))
            .toList();
      }
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _uploadError = 'Could not read selected file(s): $e';
        _uploadAuthRequired = false;
      });
      return;
    }

    final validationError = _validateSelectedFiles(picked);
    if (!mounted) return;
    if (validationError != null) {
      setState(() {
        _selectedFiles = const [];
        _uploadError = validationError;
        _uploadAuthRequired = false;
      });
      return;
    }

    setState(() {
      _selectedFiles = picked!;
      _uploadError = null;
      _uploadAuthRequired = false;
    });
  }

  bool _hasZipSignature(Uint8List bytes) {
    if (bytes.length < 4) return false;
    if (bytes[0] != 0x50 || bytes[1] != 0x4B) return false;
    final third = bytes[2];
    final fourth = bytes[3];
    return (third == 0x03 && fourth == 0x04) ||
        (third == 0x05 && fourth == 0x06) ||
        (third == 0x07 && fourth == 0x08);
  }

  String? _validateSelectedFiles(List<SelectedArchiveFile> files) {
    if (files.isEmpty) {
      return 'Select at least one Cricsheet .json or .zip file.';
    }
    int totalBytes = 0;
    for (final file in files) {
      final lower = file.name.trim().toLowerCase();
      if (!lower.endsWith('.json') && !lower.endsWith('.zip')) {
        return 'Unsupported file type "${file.name}". Only .json or .zip Cricsheet archives are allowed.';
      }
      if (file.bytes.isEmpty) {
        return 'File "${file.name}" is empty (0 bytes) and cannot be uploaded.';
      }
      if (lower.endsWith('.json') && file.bytes.length > _maxSingleJsonBytes) {
        return 'File "${file.name}" exceeds the 5MB per-JSON file limit.';
      }
      totalBytes += file.bytes.length;
      if (totalBytes > _maxBatchCompressedBytes) {
        return 'Selected batch exceeds the 25MB compressed upload limit.';
      }
      if (lower.endsWith('.zip')) {
        if (!_hasZipSignature(file.bytes)) {
          return 'File "${file.name}" is not a valid ZIP archive (missing PK signature).';
        }
      } else if (lower.endsWith('.json')) {
        String text;
        try {
          text = utf8.decode(file.bytes, allowMalformed: false);
        } on FormatException {
          return 'File "${file.name}" is not valid UTF-8 text.';
        }
        if (text.startsWith('\uFEFF')) {
          text = text.substring(1);
        }
        final trimmed = text.trim();
        if (trimmed.isEmpty) {
          return 'File "${file.name}" does not contain JSON data.';
        }
        try {
          final decoded = jsonDecode(trimmed);
          if (decoded is! Map) {
            return 'File "${file.name}" must be a Cricsheet match JSON object.';
          }
        } on FormatException {
          return 'File "${file.name}" contains malformed JSON syntax.';
        }
      }
    }
    return null;
  }

  Future<void> _uploadSelectedFiles() async {
    final validationError = _validateSelectedFiles(_selectedFiles);
    if (validationError != null) {
      setState(() => _uploadError = validationError);
      return;
    }

    setState(() {
      _uploading = true;
      _uploadError = null;
      _uploadAuthRequired = false;
      _lastImportResult = null;
    });

    try {
      final res = await context
          .read<AppState>()
          .api
          .uploadCricsheetBatch(_selectedFiles);
      if (!mounted) return;
      setState(() {
        _uploading = false;
        _lastImportResult = res;
      });
      await Future.wait([
        _loadDatasets(),
        _loadIngestionJobs(),
        _loadFacets(),
        _loadMatches(reset: true),
      ]);
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        _uploading = false;
        if (e.statusCode == 401) {
          _uploadAuthRequired = true;
          _uploadError =
              'Sign in required: authenticate to upload Cricsheet archives (401).';
        } else if (e.statusCode == 403) {
          _uploadError =
              'Access denied (403): ${e.message}. Requires admin role or local operator allowlist.';
        } else if (e.statusCode == 413) {
          _uploadError =
              'Upload too large (413): ${e.message} (max 25MB compressed batch / 5MB per entry).';
        } else if (e.statusCode == 429) {
          _uploadError = 'Rate limited (429): ${e.message}';
        } else if ((e.statusCode ?? 0) >= 500) {
          _uploadError =
              'Server error (${e.statusCode}): ${e.message} Verify archive format or retry shortly.';
        } else {
          _uploadError = e.message;
        }
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _uploading = false;
        _uploadError = 'Upload failed: $e';
      });
    }
  }

  Future<void> _searchScenarios() async {
    setState(() {
      _searchingScenarios = true;
      _scenarioStatusNote = null;
    });
    final score = int.tryParse(_scoreController.text.trim()) ?? 212;
    final target = int.tryParse(_targetController.text.trim());
    final oversRem = double.tryParse(_oversRemController.text.trim()) ?? 17.2;
    final wktsRem =
        (int.tryParse(_wicketsRemController.text.trim()) ?? 7).clamp(0, 10);
    double? rrr;
    if (target != null && oversRem > 0) {
      rrr = (target - score) / oversRem;
    }

    try {
      final resp =
          await context.read<AppState>().api.searchHistoricalScenarios(
                format: _scenarioFormat,
                inningsNumber: _scenarioInnings,
                oversRemaining: oversRem,
                score: score,
                target: _scenarioInnings == 2 ? target : null,
                wicketsRemaining: wktsRem,
                requiredRunRate: _scenarioInnings == 2 ? rrr : null,
              );
      if (!mounted) return;
      setState(() {
        _scenarioResults = resp;
        _searchingScenarios = false;
      });
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _searchingScenarios = false;
        _scenarioStatusNote =
            'Could not query Cricsheet archive ($e). Start the Spring Boot backend with imported matches to search historical precedents.';
      });
    }
  }

  String _friendlyApiError(Object error, String fallback) {
    if (error is ApiException) {
      if (error.statusCode == 429) {
        return 'Too many requests (429): ${error.message}';
      }
      if (error.statusCode == 503) {
        return 'Backend service temporarily unavailable (503): ${error.message}';
      }
      return error.message;
    }
    return '$fallback: $error';
  }

  @override
  Widget build(BuildContext context) {
    final appState = context.watch<AppState>();
    return Scaffold(
      appBar: AppBar(title: const Text('Historical Cricket Explorer')),
      body: ListView(
        padding: const EdgeInsets.all(CrickSpacing.lg),
        children: [
          SegmentedTabs(
            tabs: const ['Matches', 'Scenarios', 'Import & Data'],
            selectedIndex: _selectedTab,
            onChanged: (idx) {
              setState(() => _selectedTab = idx);
              if (idx == 2 && !_importTabLoadedOnce) {
                _loadDatasetsAndJobs();
              }
            },
          ),
          const SizedBox(height: CrickSpacing.lg),
          if (widget.onOpenMatchups != null || widget.onOpenCompare != null) ...[
            Row(
              children: [
                if (widget.onOpenMatchups != null)
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: widget.onOpenMatchups,
                      icon: const Icon(LucideIcons.swords, size: 16),
                      label: const Text('Matchup Explorer'),
                    ),
                  ),
                if (widget.onOpenMatchups != null && widget.onOpenCompare != null)
                  const SizedBox(width: CrickSpacing.sm),
                if (widget.onOpenCompare != null)
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: widget.onOpenCompare,
                      icon: const Icon(LucideIcons.scale, size: 16),
                      label: const Text('Compare'),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: CrickSpacing.md),
          ],
          if (widget.onOpenVenues != null || widget.onOpenPhasePartnerships != null) ...[
            Row(
              children: [
                if (widget.onOpenVenues != null)
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: widget.onOpenVenues,
                      icon: const Icon(LucideIcons.mapPin, size: 16),
                      label: const Text('Venues'),
                    ),
                  ),
                if (widget.onOpenVenues != null && widget.onOpenPhasePartnerships != null)
                  const SizedBox(width: CrickSpacing.sm),
                if (widget.onOpenPhasePartnerships != null)
                  Expanded(
                    child: OutlinedButton.icon(
                      onPressed: widget.onOpenPhasePartnerships,
                      icon: const Icon(LucideIcons.barChart3, size: 16),
                      label: const Text('Phases & Stands'),
                    ),
                  ),
              ],
            ),
            const SizedBox(height: CrickSpacing.md),
          ],
          if (_selectedTab == 0) _buildMatchBrowserTab(context),
          if (_selectedTab == 1) _buildScenarioSearchTab(context, appState),
          if (_selectedTab == 2) _buildImportAndDataTab(context, appState),
        ],
      ),
    );
  }

  Widget _buildMatchBrowserTab(BuildContext context) {
    final formats = <String>{'ALL', 'T20', 'ODI', 'TEST', ...?_facets?.formats}.toList();
    final teams = _facets?.teams ?? const <String>[];
    final venues = _facets?.venues ?? const <String>[];
    final competitions = _facets?.competitions ?? const <String>[];
    final seasons = _facets?.seasons ?? const <String>[];

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (_facets != null) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Row(
              children: [
                const Icon(LucideIcons.database, size: 16, color: CrickColors.crimson),
                const SizedBox(width: 8),
                Expanded(
                  child: Text(
                    '${_facets!.totalCanonicalMatches} canonical matches · ${_facets!.attribution}',
                    style: Theme.of(context).textTheme.bodySmall,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: CrickSpacing.md),
        ],
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              TextField(
                controller: _matchQueryController,
                decoration: InputDecoration(
                  labelText: 'Search teams, venues, or competitions',
                  prefixIcon: const Icon(LucideIcons.search, size: 18),
                  suffixIcon: IconButton(
                    icon: const Icon(LucideIcons.x, size: 16),
                    onPressed: () => _matchQueryController.clear(),
                  ),
                ),
                onSubmitted: (_) => _loadMatches(reset: true),
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      key: ValueKey('format_$_selectedFormatFilter'),
                      initialValue: _selectedFormatFilter,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Format'),
                      items: formats
                          .map((f) => DropdownMenuItem(value: f, child: Text(f)))
                          .toList(),
                      onChanged: (v) {
                        if (v != null) {
                          setState(() => _selectedFormatFilter = v);
                          _loadMatches(reset: true);
                        }
                      },
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: DropdownButtonFormField<String?>(
                      key: ValueKey('season_$_selectedSeasonFilter'),
                      initialValue: _selectedSeasonFilter,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Season'),
                      items: [
                        const DropdownMenuItem<String?>(value: null, child: Text('All seasons')),
                        ...seasons.map((s) => DropdownMenuItem<String?>(value: s, child: Text(s))),
                      ],
                      onChanged: (v) {
                        setState(() => _selectedSeasonFilter = v);
                        _loadMatches(reset: true);
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String?>(
                      key: ValueKey('team_$_selectedTeamFilter'),
                      initialValue: _selectedTeamFilter,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Team'),
                      items: [
                        const DropdownMenuItem<String?>(value: null, child: Text('All teams')),
                        ...teams.map((t) => DropdownMenuItem<String?>(value: t, child: Text(t))),
                      ],
                      onChanged: (v) {
                        setState(() => _selectedTeamFilter = v);
                        _loadMatches(reset: true);
                      },
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: DropdownButtonFormField<String?>(
                      key: ValueKey('venue_$_selectedVenueFilter'),
                      initialValue: _selectedVenueFilter,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Venue'),
                      items: [
                        const DropdownMenuItem<String?>(value: null, child: Text('All venues')),
                        ...venues.map((v) => DropdownMenuItem<String?>(value: v, child: Text(v))),
                      ],
                      onChanged: (v) {
                        setState(() => _selectedVenueFilter = v);
                        _loadMatches(reset: true);
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              DropdownButtonFormField<String?>(
                key: ValueKey('competition_$_selectedCompetitionFilter'),
                initialValue: _selectedCompetitionFilter,
                isExpanded: true,
                decoration: const InputDecoration(labelText: 'Competition'),
                items: [
                  const DropdownMenuItem<String?>(value: null, child: Text('All competitions')),
                  ...competitions.map((c) => DropdownMenuItem<String?>(value: c, child: Text(c))),
                ],
                onChanged: (v) {
                  setState(() => _selectedCompetitionFilter = v);
                  _loadMatches(reset: true);
                },
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _fromDateController,
                      decoration: const InputDecoration(labelText: 'From (YYYY-MM-DD)'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: _toDateController,
                      decoration: const InputDecoration(labelText: 'To (YYYY-MM-DD)'),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Wrap(
                spacing: 8,
                runSpacing: 8,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  FilterChip(
                    label: const Text('Super Over only'),
                    selected: _superOverOnly,
                    onSelected: (selected) {
                      setState(() => _superOverOnly = selected);
                      _loadMatches(reset: true);
                    },
                  ),
                  FilledButton.icon(
                    onPressed: _matchesLoading ? null : () => _loadMatches(reset: true),
                    icon: const Icon(LucideIcons.search, size: 15),
                    label: const Text('Apply'),
                  ),
                  OutlinedButton(
                    onPressed: _matchesLoading ? null : _resetMatchFilters,
                    child: const Text('Reset'),
                  ),
                ],
              ),
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.lg),
        if (_matchesLoading) ...[
          const LoadingSkeletonCard(height: 108),
          const SizedBox(height: CrickSpacing.md),
          const LoadingSkeletonCard(height: 108),
        ] else if (_matchesError != null) ...[
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.lg),
            backgroundColor: CrickColors.crimsonTint,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  _matchesError!,
                  style: const TextStyle(
                    color: CrickColors.crimsonTintText,
                    fontWeight: FontWeight.w500,
                  ),
                ),
                const SizedBox(height: CrickSpacing.md),
                OutlinedButton.icon(
                  onPressed: () => _loadMatches(reset: true),
                  icon: const Icon(LucideIcons.refreshCw, size: 15),
                  label: const Text('Retry'),
                ),
              ],
            ),
          ),
        ] else if (_matches.isEmpty) ...[
          EmptyStateCard(
            title: 'No archived matches found',
            message:
                'No public Cricsheet matches match your current filters, or none have been imported yet.',
            actionLabel: 'Reset filters',
            onAction: _resetMatchFilters,
          ),
        ] else ...[
          Padding(
            padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
            child: Text(
              'Showing ${_matches.length} of $_matchesTotalElements matches',
              style: Theme.of(context).textTheme.bodySmall,
            ),
          ),
          ..._matches.map((m) => _buildMatchCard(context, m)),
          if (_matchesHasMore) ...[
            const SizedBox(height: CrickSpacing.sm),
            SizedBox(
              width: double.infinity,
              child: OutlinedButton(
                onPressed: _matchesLoadingMore ? null : () => _loadMatches(reset: false),
                child: Text(_matchesLoadingMore ? 'Loading more...' : 'Load more matches'),
              ),
            ),
          ],
        ],
      ],
    );
  }

  Widget _buildMatchCard(BuildContext context, HistoricalMatchSummaryModel m) {
    final subtitleParts = <String>[
      if (m.competition != null && m.competition!.isNotEmpty) m.competition!,
      if (m.season != null && m.season!.isNotEmpty) m.season!,
      if (m.matchDate != null && m.matchDate!.isNotEmpty) m.matchDate!,
      if (m.venue != null && m.venue!.isNotEmpty) m.venue!,
    ];

    return Padding(
      padding: const EdgeInsets.only(bottom: CrickSpacing.md),
      child: CrickCard(
        onTap: () => widget.onOpenLocalMatch?.call(m.matchId),
        padding: const EdgeInsets.all(CrickSpacing.lg),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              children: [
                Expanded(
                  child: Text(
                    '${m.teamA} vs ${m.teamB}',
                    style: const TextStyle(fontSize: 15, fontWeight: FontWeight.w600),
                  ),
                ),
                StatusPill(label: m.format),
                if (m.hasSuperOver) ...[
                  const SizedBox(width: 6),
                  StatusPill(
                    label: m.superOverRounds > 1
                        ? 'Super Over x${m.superOverRounds}'
                        : 'Super Over',
                    crimsonSoft: true,
                  ),
                ],
              ],
            ),
            if (subtitleParts.isNotEmpty) ...[
              const SizedBox(height: 4),
              Text(
                subtitleParts.join(' · '),
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
            if (m.inningsSummaries.isNotEmpty) ...[
              const SizedBox(height: CrickSpacing.sm),
              ...m.inningsSummaries.take(4).map(
                (i) => Padding(
                  padding: const EdgeInsets.only(bottom: 2),
                  child: Text(
                    '${i.superOver ? '[SO${i.superOverRound}] ' : ''}${i.battingTeam}: ${i.runs}/${i.wickets} (${i.overs}${i.declared ? ' dec' : ''})',
                    style: CrickTextStyles.tabularStyle(
                      const TextStyle(fontSize: 13, fontWeight: FontWeight.w500),
                    ),
                  ),
                ),
              ),
            ],
            const SizedBox(height: 6),
            Row(
              children: [
                Expanded(
                  child: Text(
                    (m.resultSummary != null && m.resultSummary!.isNotEmpty)
                        ? m.resultSummary!
                        : m.outcomeType,
                    style: const TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w600,
                      color: CrickColors.inkSecondary,
                    ),
                  ),
                ),
                const Icon(LucideIcons.chevronRight, size: 16),
              ],
            ),
          ],
        ),
      ),
    );
  }

  Widget _buildScenarioSearchTab(BuildContext context, AppState appState) {
    final localMatches = appState.localArchiveMatches;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        if (_facets != null)
          Padding(
            padding: const EdgeInsets.only(bottom: CrickSpacing.md),
            child: CrickCard(
              padding: const EdgeInsets.all(CrickSpacing.md),
              child: Row(
                children: [
                  const Icon(LucideIcons.activity, size: 16, color: CrickColors.crimson),
                  const SizedBox(width: 8),
                  Expanded(
                    child: Text(
                      'Canonical archive facets loaded · Formats: ${(_facets!.formats.isNotEmpty ? _facets!.formats : const ['ODI', 'T20']).join(', ')}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ),
                ],
              ),
            ),
          ),
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Scenario Similarity Search', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                'Find archived innings with comparable runs, wickets in hand, and overs remaining.',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: DropdownButtonFormField<String>(
                      initialValue: _scenarioFormat,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Format'),
                      items: const [
                        DropdownMenuItem(value: 'T20', child: Text('T20')),
                        DropdownMenuItem(value: 'ODI', child: Text('ODI')),
                        DropdownMenuItem(value: 'TEST', child: Text('TEST')),
                      ],
                      onChanged: (v) {
                        if (v != null) setState(() => _scenarioFormat = v);
                      },
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: DropdownButtonFormField<int>(
                      initialValue: _scenarioInnings,
                      isExpanded: true,
                      decoration: const InputDecoration(labelText: 'Innings'),
                      items: const [
                        DropdownMenuItem(value: 1, child: Text('1st Innings')),
                        DropdownMenuItem(value: 2, child: Text('2nd (Chase)')),
                      ],
                      onChanged: (v) {
                        if (v != null) setState(() => _scenarioInnings = v);
                      },
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _scoreController,
                      keyboardType: TextInputType.number,
                      decoration: const InputDecoration(labelText: 'Current score'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: _targetController,
                      keyboardType: TextInputType.number,
                      enabled: _scenarioInnings == 2,
                      decoration: const InputDecoration(labelText: 'Target'),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.md),
              Row(
                children: [
                  Expanded(
                    child: TextField(
                      controller: _oversRemController,
                      keyboardType: const TextInputType.numberWithOptions(decimal: true),
                      decoration: const InputDecoration(labelText: 'Overs remaining'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: TextField(
                      controller: _wicketsRemController,
                      keyboardType: TextInputType.number,
                      decoration: const InputDecoration(labelText: 'Wickets left'),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: CrickSpacing.lg),
              SizedBox(
                width: double.infinity,
                child: FilledButton(
                  onPressed: _searchingScenarios ? null : _searchScenarios,
                  child: Text(_searchingScenarios
                      ? 'Searching archive...'
                      : 'Search Similar Situations'),
                ),
              ),
            ],
          ),
        ),
        if (_scenarioStatusNote != null) ...[
          const SizedBox(height: CrickSpacing.md),
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Text(_scenarioStatusNote!, style: Theme.of(context).textTheme.bodyMedium),
          ),
        ],
        if (_scenarioResults != null) ...[
          const SizedBox(height: CrickSpacing.lg),
          Text(
            'Archive Results (${_scenarioResults!.archivedMatchesCount} indexed matches)',
            style: Theme.of(context).textTheme.titleMedium,
          ),
          const SizedBox(height: CrickSpacing.xs),
          Text(_scenarioResults!.message, style: Theme.of(context).textTheme.bodySmall),
          const SizedBox(height: CrickSpacing.md),
          ..._scenarioResults!.matches.map(
            (m) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(m.teams, style: const TextStyle(fontWeight: FontWeight.w600)),
                        ),
                        StatusPill(
                          label: '${m.similarityScore.round()}% match',
                          crimsonSoft: true,
                        ),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(m.similarSituation, style: Theme.of(context).textTheme.bodySmall),
                    const SizedBox(height: 4),
                    Text(m.finalResult, style: const TextStyle(fontWeight: FontWeight.w500)),
                  ],
                ),
              ),
            ),
          ),
        ],
        if (localMatches.isNotEmpty) ...[
          const SizedBox(height: CrickSpacing.lg),
          Text('Indexed Local Archive Matches', style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: CrickSpacing.sm),
          ...localMatches.map(
            (m) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                onTap: () => widget.onOpenLocalMatch?.call(m.matchId),
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(m.name, style: const TextStyle(fontWeight: FontWeight.w600)),
                          const SizedBox(height: 2),
                          Text(m.statusText, style: Theme.of(context).textTheme.bodySmall),
                        ],
                      ),
                    ),
                    const Icon(LucideIcons.chevronRight, size: 16),
                  ],
                ),
              ),
            ),
          ),
        ],
      ],
    );
  }

  Widget _buildImportAndDataTab(BuildContext context, AppState appState) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        CrickCard(
          padding: const EdgeInsets.all(CrickSpacing.lg),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text('Import Cricsheet Archive', style: Theme.of(context).textTheme.titleMedium),
              const SizedBox(height: CrickSpacing.xs),
              Text(
                'Upload Cricsheet .json files (max 5MB per file) or .zip bundles (max 25MB compressed, 250 matches per batch).',
                style: Theme.of(context).textTheme.bodySmall,
              ),
              if (!appState.isAuthenticated) ...[
                const SizedBox(height: CrickSpacing.md),
                Container(
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  decoration: BoxDecoration(
                    color: CrickColors.warningBg,
                    borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                    border: Border.all(color: CrickColors.border),
                  ),
                  child: Row(
                    children: [
                      const Expanded(
                        child: Text(
                          'Sign in as an authorized operator to upload Cricsheet archives or view ingestion jobs.',
                          style: TextStyle(fontSize: 12, fontWeight: FontWeight.w500),
                        ),
                      ),
                      if (widget.onOpenAuth != null)
                        TextButton(
                          onPressed: widget.onOpenAuth,
                          child: const Text('Sign in'),
                        ),
                    ],
                  ),
                ),
              ],
              const SizedBox(height: CrickSpacing.md),
              Wrap(
                spacing: 10,
                runSpacing: 10,
                children: [
                  OutlinedButton.icon(
                    onPressed: _uploading ? null : _pickFiles,
                    icon: const Icon(LucideIcons.folderOpen, size: 16),
                    label: const Text('Select .json / .zip'),
                  ),
                  FilledButton.icon(
                    onPressed: (_selectedFiles.isEmpty || _uploading)
                        ? null
                        : _uploadSelectedFiles,
                    icon: const Icon(LucideIcons.upload, size: 16),
                    label: Text(_uploading ? 'Uploading...' : 'Upload & Ingest'),
                  ),
                ],
              ),
              if (_selectedFiles.isNotEmpty) ...[
                const SizedBox(height: CrickSpacing.md),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: _selectedFiles
                      .map((f) => Chip(label: Text('${f.name} (${_formatBytes(f.bytes.length)})')))
                      .toList(),
                ),
              ],
              if (_uploading) ...[
                const SizedBox(height: CrickSpacing.md),
                const LinearProgressIndicator(),
                const SizedBox(height: 4),
                Text(
                  'Validating archive and importing matches...',
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ],
              if (_uploadError != null) ...[
                const SizedBox(height: CrickSpacing.md),
                Container(
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  decoration: BoxDecoration(
                    color: CrickColors.crimsonTint,
                    borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        _uploadError!,
                        style: const TextStyle(
                          color: CrickColors.crimsonTintText,
                          fontSize: 13,
                          fontWeight: FontWeight.w500,
                        ),
                      ),
                      if (_uploadAuthRequired && widget.onOpenAuth != null) ...[
                        const SizedBox(height: 6),
                        OutlinedButton(
                          onPressed: widget.onOpenAuth,
                          child: const Text('Sign in'),
                        ),
                      ],
                    ],
                  ),
                ),
              ],
              if (_lastImportResult != null) ...[
                const SizedBox(height: CrickSpacing.md),
                Container(
                  padding: const EdgeInsets.all(CrickSpacing.md),
                  decoration: BoxDecoration(
                    color: CrickColors.secondarySurface,
                    borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                    border: Border.all(color: CrickColors.border),
                  ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Row(
                        children: [
                          const Expanded(
                            child: Text(
                              'Ingestion Batch Summary',
                              style: TextStyle(fontWeight: FontWeight.w600),
                            ),
                          ),
                          StatusPill(
                            label: _lastImportResult!.jobStatus,
                            crimsonSoft: _lastImportResult!.failedCount > 0,
                          ),
                        ],
                      ),
                      const SizedBox(height: 6),
                      Text(
                        'Imported: ${_lastImportResult!.importedCount} · Skipped duplicates: ${_lastImportResult!.skippedDuplicateCount} · Failed: ${_lastImportResult!.failedCount}',
                        style: const TextStyle(fontSize: 13, fontWeight: FontWeight.w500),
                      ),
                      if (_lastImportResult!.importedMatches.isNotEmpty) ...[
                        const SizedBox(height: 8),
                        const Text(
                          'Imported Matches',
                          style: TextStyle(fontSize: 12, fontWeight: FontWeight.w600),
                        ),
                        const SizedBox(height: 4),
                        ..._lastImportResult!.importedMatches.map(
                          (match) => Padding(
                            padding: const EdgeInsets.only(bottom: 4),
                            child: InkWell(
                              onTap: widget.onOpenLocalMatch == null
                                  ? null
                                  : () => widget.onOpenLocalMatch!(match.matchId),
                              borderRadius: BorderRadius.circular(CrickSpacing.radiusControl),
                              child: Padding(
                                padding: const EdgeInsets.symmetric(vertical: 4, horizontal: 2),
                                child: Column(
                                  crossAxisAlignment: CrossAxisAlignment.start,
                                  children: [
                                    Row(
                                      children: [
                                        Expanded(
                                          child: Text(
                                            '${match.teams} · ${match.format} · ${match.deliveriesCount} balls',
                                            style: const TextStyle(
                                              fontSize: 12,
                                              fontWeight: FontWeight.w600,
                                            ),
                                          ),
                                        ),
                                        if (match.superOverInningsCount > 0)
                                          StatusPill(label: 'SO x${match.superOverInningsCount}'),
                                      ],
                                    ),
                                    if (match.resultSummary != null &&
                                        match.resultSummary!.trim().isNotEmpty)
                                      Text(
                                        match.resultSummary!.trim(),
                                        style: const TextStyle(
                                          fontSize: 12,
                                          color: CrickColors.inkSecondary,
                                        ),
                                      ),
                                  ],
                                ),
                              ),
                            ),
                          ),
                        ),
                      ],
                      if (_lastImportResult!.errors.isNotEmpty) ...[
                        const SizedBox(height: 6),
                        ..._lastImportResult!.errors.map(
                          (err) => Text(
                            err,
                            style: const TextStyle(
                              fontSize: 12,
                              color: CrickColors.crimsonTintText,
                            ),
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: CrickSpacing.xl),
        SectionHeader(
          title: 'Dataset Versions',
          actionLabel: 'Refresh',
          onAction: _loadDatasetsAndJobs,
        ),
        const SizedBox(height: CrickSpacing.sm),
        if (_datasetsLoading)
          const LoadingSkeletonCard(height: 88)
        else if (_datasetsError != null)
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Row(
              children: [
                Expanded(child: Text(_datasetsError!)),
                OutlinedButton(onPressed: _loadDatasets, child: const Text('Retry')),
              ],
            ),
          )
        else if (_datasets.isEmpty)
          const EmptyStateCard(
            title: 'No dataset versions yet',
            message: 'Ingested Cricsheet batches appear here with SHA-256 manifest provenance.',
          )
        else
          ..._datasets.map(
            (ds) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(ds.versionTag, style: const TextStyle(fontWeight: FontWeight.w600)),
                        ),
                        StatusPill(label: ds.sourceName),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(
                      'Matches: ${ds.matchesCount} · Deliveries: ${ds.ballEventsCount} · Super Over inn: ${ds.superOverInningsCount}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                  ],
                ),
              ),
            ),
          ),
        const SizedBox(height: CrickSpacing.xl),
        const SectionHeader(title: 'Ingestion Jobs'),
        const SizedBox(height: CrickSpacing.sm),
        if (_jobsLoading)
          const LoadingSkeletonCard(height: 88)
        else if (_jobsAuthRequired)
          EmptyStateCard(
            title: 'Sign in required for ingestion jobs',
            message:
                'Ingestion job telemetry is protected under V8 RLS (401). Sign in to inspect job statuses and error logs.',
            actionLabel: widget.onOpenAuth != null ? 'Sign in' : 'Retry',
            onAction: widget.onOpenAuth ?? _loadIngestionJobs,
          )
        else if (_jobsError != null)
          CrickCard(
            padding: const EdgeInsets.all(CrickSpacing.md),
            child: Row(
              children: [
                Expanded(child: Text(_jobsError!)),
                OutlinedButton(onPressed: _loadIngestionJobs, child: const Text('Retry')),
              ],
            ),
          )
        else if (_jobs.isEmpty)
          const EmptyStateCard(
            title: 'No ingestion jobs recorded',
            message: 'Upload a Cricsheet .json or .zip file to track job execution here.',
          )
        else
          ..._jobs.map(
            (job) => Padding(
              padding: const EdgeInsets.only(bottom: CrickSpacing.sm),
              child: CrickCard(
                padding: const EdgeInsets.all(CrickSpacing.md),
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Expanded(
                          child: Text(
                            job.sourceName,
                            style: const TextStyle(fontWeight: FontWeight.w600),
                            overflow: TextOverflow.ellipsis,
                          ),
                        ),
                        StatusPill(
                          label: job.status,
                          crimsonSolid: job.status == 'FAILED',
                          crimsonSoft: job.status == 'COMPLETED_WITH_ERRORS',
                        ),
                      ],
                    ),
                    const SizedBox(height: 4),
                    Text(
                      'Files: ${job.filesProcessed} · Ingested: ${job.matchesIngested} · Skipped: ${job.matchesSkipped}',
                      style: Theme.of(context).textTheme.bodySmall,
                    ),
                    if (job.errorMessage != null && job.errorMessage!.isNotEmpty) ...[
                      const SizedBox(height: 4),
                      Text(
                        job.errorMessage!,
                        maxLines: 3,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 12,
                          color: CrickColors.crimsonTintText,
                        ),
                      ),
                    ],
                  ],
                ),
              ),
            ),
          ),
      ],
    );
  }

  static String _formatBytes(int bytes) {
    if (bytes >= 1024 * 1024) {
      return '${(bytes / (1024 * 1024)).toStringAsFixed(1)} MB';
    }
    if (bytes >= 1024) {
      return '${(bytes / 1024).toStringAsFixed(1)} KB';
    }
    return '$bytes B';
  }
}
