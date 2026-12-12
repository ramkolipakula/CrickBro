import 'dart:convert';
import 'dart:typed_data';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/core/theme/crick_theme.dart';
import 'package:crickbro/data/models/intelligence_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:crickbro/data/services/supabase_auth_service.dart';
import 'package:crickbro/features/discovery/archive_explorer_screen.dart';
import 'package:crickbro/state/app_state.dart';
import 'package:file_picker/file_picker.dart';
import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:provider/provider.dart';

class _FakeFilePicker extends FilePicker {
  FilePickerResult? Function()? onPick;

  @override
  Future<FilePickerResult?> pickFiles({
    String? dialogTitle,
    String? initialDirectory,
    FileType type = FileType.any,
    List<String>? allowedExtensions,
    Function(FilePickerStatus)? onFileLoading,
    bool allowCompression = true,
    int compressionQuality = 30,
    bool allowMultiple = false,
    bool withData = false,
    bool withReadStream = false,
    bool lockParentWindow = false,
    bool readSequential = false,
  }) async {
    return onPick?.call();
  }
}

void main() {
  Widget wrap(AppState state, Widget child) {
    return ChangeNotifierProvider<AppState>.value(
      value: state,
      child: MaterialApp(
        theme: CrickTheme.buildLightTheme(),
        home: child,
      ),
    );
  }

  AppState buildState(MockClient client, {bool authenticated = false}) {
    final apiClient = ApiClient(
      config: const ApiConfig(baseUrl: 'http://localhost:8080'),
      httpClient: client,
      accessTokenProvider: () => authenticated ? 'test-jwt' : null,
    );
    final state = AppState(api: CrickbroApiService(apiClient));
    if (authenticated) {
      state.setAuthSession(
        const AuthSession(
          accessToken: 'test-jwt',
          refreshToken: 'ref',
          userId: '11111111-1111-1111-1111-111111111111',
          email: 'operator@crickbro.app',
        ),
      );
    }
    return state;
  }

  testWidgets(
      'Import & Data tab renders dataset versions and honest 401 prompt for unauthenticated callers',
      (tester) async {
    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/facets') {
        return http.Response(
          jsonEncode({
            'formats': ['T20'],
            'competitions': [],
            'seasons': [],
            'teams': [],
            'venues': [],
            'totalCanonicalMatches': 1,
            'playersCount': 11,
            'attribution': 'Cricsheet archive',
          }),
          200,
        );
      }
      if (req.url.path == '/api/historical/matches') {
        return http.Response('[]', 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '0',
          'x-total-pages': '0',
        });
      }
      if (req.url.path == '/api/historical/datasets') {
        return http.Response(
          jsonEncode([
            {
              'id': 'ds-1',
              'versionTag': 'cricsheet-abc123',
              'sourceName': 'CRICSHEET',
              'manifestSha256': 'abc123',
              'matchesCount': 5,
              'ballEventsCount': 1200,
              'superOverInningsCount': 2,
              'coverage': {'formats': {'T20': 5}},
              'createdAt': '2024-05-01T12:00:00Z',
            }
          ]),
          200,
          headers: {
            'x-page': '0',
            'x-size': '20',
            'x-total-elements': '1',
            'x-total-pages': '1',
          },
        );
      }
      if (req.url.path == '/api/historical/ingestion-jobs') {
        return http.Response(jsonEncode({'message': 'Unauthorized'}), 401);
      }
      return http.Response('{}', 404);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client, authenticated: false),
        ArchiveExplorerScreen(onOpenAuth: () {}),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Import & Data'));
    await tester.pumpAndSettle();

    expect(find.text('cricsheet-abc123'), findsOneWidget);
    expect(find.textContaining('Matches: 5'), findsOneWidget);
    expect(find.text('Sign in required for ingestion jobs'), findsOneWidget);
  });

  testWidgets(
      'Import validates disallowed extensions, >5MB json, and >25MB batch client-side',
      (tester) async {
    int uploadCalls = 0;
    List<SelectedArchiveFile> nextPick = const [];

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/import/batch') {
        uploadCalls++;
        return http.Response('{}', 200);
      }
      if (req.url.path == '/api/historical/datasets' ||
          req.url.path == '/api/historical/ingestion-jobs' ||
          req.url.path == '/api/historical/matches') {
        return http.Response('[]', 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '0',
          'x-total-pages': '0',
        });
      }
      return http.Response('{}', 200);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client, authenticated: true),
        ArchiveExplorerScreen(onPickFiles: () async => nextPick),
      ),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Import & Data'));
    await tester.pumpAndSettle();

    // 1. Disallowed .exe file
    nextPick = [
      SelectedArchiveFile(name: 'evil.exe', bytes: Uint8List.fromList([1, 2])),
    ];
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Unsupported file type'), findsOneWidget);

    // 2. Oversized > 5MB .json file
    nextPick = [
      SelectedArchiveFile(
        name: 'huge.json',
        bytes: Uint8List(5 * 1024 * 1024 + 10),
      ),
    ];
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('5MB per-JSON file limit'), findsOneWidget);

    // 3. Oversized > 25MB .zip compressed batch
    nextPick = [
      SelectedArchiveFile(
        name: 'huge.zip',
        bytes: Uint8List(25 * 1024 * 1024 + 10),
      ),
    ];
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('25MB compressed upload limit'), findsOneWidget);
    expect(uploadCalls, 0);
  });

  testWidgets(
      'Authenticated upload displays COMPLETED_WITH_ERRORS summary, job statuses, and 403 error honestly',
      (tester) async {
    int uploadAttempt = 0;
    final jobsResponse = [
      {
        'id': 'job-1',
        'status': 'COMPLETED_WITH_ERRORS',
        'sourceName': 'CRICSHEET:11111111',
        'filesProcessed': 3,
        'matchesIngested': 1,
        'matchesSkipped': 1,
        'errorMessage': 'bad.json: Missing teams',
        'startedAt': '2024-05-01T12:00:00Z',
        'completedAt': '2024-05-01T12:00:02Z',
      },
      {
        'id': 'job-2',
        'status': 'FAILED',
        'sourceName': 'CRICSHEET:11111111',
        'filesProcessed': 1,
        'matchesIngested': 0,
        'matchesSkipped': 0,
        'errorMessage': 'corrupt.json: Invalid JSON',
        'startedAt': '2024-04-30T12:00:00Z',
        'completedAt': '2024-04-30T12:00:01Z',
      },
    ];

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/import/batch') {
        uploadAttempt++;
        if (uploadAttempt == 1) {
          return http.Response(
            jsonEncode({
              'message': 'Historical ingestion requires Supabase app_metadata.role = admin',
            }),
            403,
          );
        }
        return http.Response(
          jsonEncode({
            'jobId': 'job-1',
            'jobStatus': 'COMPLETED_WITH_ERRORS',
            'importedCount': 1,
            'skippedDuplicateCount': 1,
            'failedCount': 1,
            'importedMatches': [
              {
                'matchId': 'm-1',
                'teams': 'India vs Australia',
                'format': 'T20',
                'deliveriesCount': 120,
                'resultSummary': 'India won',
                'superOverInningsCount': 0,
              }
            ],
            'errors': ['bad.json: Missing teams'],
          }),
          200,
        );
      }
      if (req.url.path == '/api/historical/ingestion-jobs') {
        return http.Response(jsonEncode(jobsResponse), 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '2',
          'x-total-pages': '1',
        });
      }
      if (req.url.path == '/api/historical/datasets' ||
          req.url.path == '/api/historical/matches') {
        return http.Response('[]', 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '0',
          'x-total-pages': '0',
        });
      }
      return http.Response('{}', 200);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client, authenticated: true),
        ArchiveExplorerScreen(
          onPickFiles: () async => [
            SelectedArchiveFile(
              name: 'archive.zip',
              bytes: Uint8List.fromList([0x50, 0x4B, 0x03, 0x04, ...utf8.encode('zip-entry')]),
            ),
          ],
        ),
      ),
    );
    await tester.pumpAndSettle();

    await tester.tap(find.text('Import & Data'));
    await tester.pumpAndSettle();

    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('archive.zip'), findsOneWidget);

    // First attempt returns 403
    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Access denied (403)'), findsOneWidget);

    // Second attempt succeeds with partial failure + duplicate skip report
    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();

    expect(find.text('Ingestion Batch Summary'), findsOneWidget);
    expect(find.textContaining('Imported: 1 · Skipped duplicates: 1 · Failed: 1'), findsOneWidget);
    expect(find.text('Imported Matches'), findsOneWidget);
    expect(find.text('India vs Australia · T20 · 120 balls'), findsOneWidget);
    expect(find.text('India won'), findsOneWidget);
    expect(find.text('bad.json: Missing teams'), findsWidgets);
    expect(find.text('COMPLETED_WITH_ERRORS'), findsWidgets);
    expect(find.text('FAILED'), findsOneWidget);
  });

  testWidgets(
      'M-06: Rejects empty/invalid-ZIP/malformed-UTF8/JSON files, reports unreadable bytes, preserves cancel, and handles 401/413/429/500',
      (tester) async {
    int uploadCalls = 0;
    final fakePicker = _FakeFilePicker();
    FilePicker.platform = fakePicker;

    final statusQueue = [401, 413, 429, 500];
    int statusIdx = 0;

    final client = MockClient((req) async {
      if (req.url.path == '/api/historical/import/batch') {
        uploadCalls++;
        final status = statusQueue[statusIdx++];
        if (status == 401) {
          return http.Response(jsonEncode({'message': 'Unauthorized'}), 401);
        }
        if (status == 413) {
          return http.Response(jsonEncode({'message': 'Payload exceeds limit'}), 413);
        }
        if (status == 429) {
          return http.Response(jsonEncode({'message': 'Too many imports'}), 429);
        }
        return http.Response(jsonEncode({'message': 'Database error'}), 500);
      }
      if (req.url.path == '/api/historical/datasets' ||
          req.url.path == '/api/historical/ingestion-jobs' ||
          req.url.path == '/api/historical/matches') {
        return http.Response('[]', 200, headers: {
          'x-page': '0',
          'x-size': '20',
          'x-total-elements': '0',
          'x-total-pages': '0',
        });
      }
      return http.Response('{}', 200);
    });

    await tester.pumpWidget(
      wrap(
        buildState(client, authenticated: true),
        const ArchiveExplorerScreen(),
      ),
    );
    await tester.pumpAndSettle();
    await tester.tap(find.text('Import & Data'));
    await tester.pumpAndSettle();

    // 1. Empty file
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(name: 'empty.json', size: 0, bytes: Uint8List(0)),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('empty (0 bytes)'), findsOneWidget);

    // 2. Fake ZIP without PK signature
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(
            name: 'fake.zip',
            size: 12,
            bytes: Uint8List.fromList(utf8.encode('PK-not-a-zip')),
          ),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('not a valid ZIP archive'), findsOneWidget);

    // 3. Invalid UTF-8 bytes in .json
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(
            name: 'badutf8.json',
            size: 4,
            bytes: Uint8List.fromList([0xFF, 0xFE, 0xFD, 0x80]),
          ),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('not valid UTF-8 text'), findsOneWidget);

    // 4. Malformed JSON syntax
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(
            name: 'broken.json',
            size: 7,
            bytes: Uint8List.fromList(utf8.encode('{broken')),
          ),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('malformed JSON syntax'), findsOneWidget);

    // 5. Unreadable file (bytes == null)
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(name: 'locked.zip', size: 64, bytes: null),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Could not read file bytes for locked.zip'), findsOneWidget);

    // 6. Select valid .json, then cancel next picker dialog -> selection preserved
    fakePicker.onPick = () => FilePickerResult([
          PlatformFile(
            name: 'valid.json',
            size: 15,
            bytes: Uint8List.fromList(utf8.encode('{"info":{}}')),
          ),
        ]);
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('valid.json'), findsOneWidget);

    fakePicker.onPick = () => null;
    await tester.tap(find.text('Select .json / .zip'));
    await tester.pumpAndSettle();
    expect(find.textContaining('valid.json'), findsOneWidget);

    expect(uploadCalls, 0);

    // 7. Server errors: 401 -> 413 -> 429 -> 500
    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Sign in required'), findsOneWidget);

    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Upload too large (413)'), findsOneWidget);

    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Rate limited (429)'), findsOneWidget);

    await tester.tap(find.text('Upload & Ingest'));
    await tester.pumpAndSettle();
    expect(find.textContaining('Server error (500)'), findsOneWidget);
    expect(uploadCalls, 4);
  });
}
