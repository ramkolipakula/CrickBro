import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

void main() {
  group('CrickbroApiService', () {
    test('parses LiveDashboardResponse from /api/live-matches/dashboard', () async {
      final mockClient = MockClient((request) async {
        expect(request.url.path, '/api/live-matches/dashboard');
        return http.Response(
          jsonEncode({
            'configured': true,
            'providerName': 'cricketdata',
            'freshnessStatus': 'FRESH',
            'lastUpdatedAt': '2026-12-07T14:00:00Z',
            'providerNotice': null,
            'hitsToday': 5,
            'hitsLimit': 100,
            'liveMatches': [
              {
                'matchId': 'live-ind-aus',
                'name': 'India vs Australia, 2nd ODI',
                'format': 'ODI',
                'seriesName': 'Australia Tour of India',
                'teams': [
                  {'name': 'India', 'shortName': 'IND', 'logoUrl': null},
                  {'name': 'Australia', 'shortName': 'AUS', 'logoUrl': null},
                ],
                'venue': 'Ahmedabad',
                'statusText': 'India need 97 runs from 106 balls',
                'category': 'LIVE',
                'scores': [
                  {
                    'inningLabel': 'Australia Inning 1',
                    'inningsNumber': 1,
                    'battingTeam': 'Australia',
                    'runs': 308,
                    'wickets': 8,
                    'overs': '50.0',
                    'legalBalls': 300,
                    'declared': false,
                  },
                  {
                    'inningLabel': 'India Inning 2',
                    'inningsNumber': 2,
                    'battingTeam': 'India',
                    'runs': 212,
                    'wickets': 3,
                    'overs': '32.4',
                    'legalBalls': 196,
                    'declared': false,
                  },
                ],
                'matchStarted': true,
                'matchEnded': false,
                'dataSource': 'PROVIDER_LIVE',
              }
            ],
            'upcomingMatches': [],
            'recentMatches': [],
          }),
          200,
        );
      });

      final service = CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      );

      final dash = await service.fetchLiveDashboard();
      expect(dash.configured, isTrue);
      expect(dash.freshnessStatus, 'FRESH');
      expect(dash.liveMatches, hasLength(1));
      expect(dash.liveMatches.first.teams.first.shortName, 'IND');
      expect(dash.liveMatches.first.scores.last.runs, 212);
    });

    test('parses BallInsightReport and MatchupReport accurately', () async {
      final mockClient = MockClient((request) async {
        if (request.url.path == '/api/live-matches/m1/ball-insights') {
          return http.Response(
            jsonEncode({
              'matchId': 'm1',
              'inningsNumber': 2,
              'overNumber': 32,
              'ballNumber': 4,
              'overLabel': '32.4',
              'runs': 212,
              'wickets': 3,
              'target': 309,
              'runsRequired': 97,
              'ballsRemaining': 104,
              'currentRunRate': 6.49,
              'requiredRunRate': 5.60,
              'battingWinProbability': 68.0,
              'bowlingWinProbability': 32.0,
              'boundaryWinProbDelta': 2.4,
              'dotWinProbDelta': -1.1,
              'wicketWinProbDelta': -9.5,
              'headline': 'India hold the upper hand',
              'whyThisBallMatters': '32.4 — India need 97 runs from 104 balls.',
              'mostProbableMoves': [
                {
                  'title': 'Rotate strike',
                  'side': 'BATTING',
                  'probabilityPercent': 48,
                  'reasoning': 'Preserve wickets in hand.',
                }
              ],
              'partnerships': [
                {
                  'wicketNumber': 4,
                  'batterA': 'Virat Kohli',
                  'batterB': 'KL Rahul',
                  'runs': 68,
                  'balls': 54,
                  'unbroken': true,
                }
              ],
              'fallOfWickets': [],
              'modelDisclaimer': 'Probabilistic estimate.',
            }),
            200,
            headers: {'content-type': 'application/json; charset=utf-8'},
          );
        }
        if (request.url.path == '/api/historical/matchups') {
          return http.Response(
            jsonEncode({
              'resolvedBatterName': 'Virat Kohli',
              'resolvedBowlerName': 'Adam Zampa',
              'hasHistoricalData': true,
              'zeroDismissalsInObservedData': false,
              'statusMessage': 'Observed across 4 matches',
              'runs': 18,
              'ballsFaced': 14,
              'legalBalls': 14,
              'dotBalls': 4,
              'strikeRate': 128.57,
              'dotBallPercentage': 28.57,
              'fours': 2,
              'sixes': 0,
              'dismissals': 1,
              'nonBowlerDismissals': 0,
              'matchesCount': 4,
              'coverage': {
                'appliedFiltersDescription': 'ODI archive',
                'attribution': 'Cricsheet',
              },
            }),
            200,
          );
        }
        return http.Response('Not found', 404);
      });

      final service = CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      );

      final insight = await service.fetchBallInsights(matchId: 'm1', isLocal: false);
      expect(insight.overLabel, '32.4');
      expect(insight.requiredRunRate, 5.60);
      expect(insight.mostProbableMoves.first.title, 'Rotate strike');
      expect(insight.partnerships.first.runs, 68);

      final matchup = await service.fetchMatchup(batter: 'Virat Kohli', bowler: 'Adam Zampa');
      expect(matchup.hasHistoricalData, isTrue);
      expect(matchup.runs, 18);
      expect(matchup.dismissals, 1);
    });

    test('surfaces ApiException on HTTP 503 unconfigured response', () async {
      final mockClient = MockClient(
        (_) async => http.Response(
          jsonEncode({'message': 'CRICKET_API_KEY is not configured'}),
          503,
        ),
      );
      final service = CrickbroApiService(
        ApiClient(
          config: const ApiConfig(baseUrl: 'http://localhost:8080'),
          httpClient: mockClient,
        ),
      );

      expect(
        () => service.fetchLiveMatchCentre('bad-id'),
        throwsA(isA<ApiException>().having((e) => e.statusCode, 'statusCode', 503)),
      );
    });
  });
}
