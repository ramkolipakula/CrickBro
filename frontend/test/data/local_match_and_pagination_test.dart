import 'dart:convert';

import 'package:crickbro/core/config/api_config.dart';
import 'package:crickbro/core/network/api_client.dart';
import 'package:crickbro/data/models/match_models.dart';
import 'package:crickbro/data/services/crickbro_api_service.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';

void main() {
  test('MatchCentreModel.fromLocalDetailJson uses battingFirstTeam, striker, nonStriker, and currentBowler', () {
    final json = {
      'matchId': 'm-local-1',
      'teamA': 'India',
      'teamB': 'Australia',
      'battingFirstTeam': 'Australia',
      'format': 'ODI',
      'oversPerInnings': 50,
      'status': 'IN_PROGRESS',
      'outcomeType': 'IN_PROGRESS',
      'currentInningsNumber': 1,
      'innings': [
        {
          'inningsNumber': 1,
          'battingTeam': 'Australia',
          'bowlingTeam': 'India',
          'totalRuns': 45,
          'wickets': 1,
          'legalBalls': 36,
          'overs': '6.0',
          'striker': 'Travis Head',
          'nonStriker': 'Mitchell Marsh',
          'currentBowler': 'Mitchell Starc',
          'batting': [
            {'name': 'David Warner', 'runs': 10, 'ballsFaced': 12, 'fours': 2, 'sixes': 0, 'out': true},
            {'name': 'Travis Head', 'runs': 25, 'ballsFaced': 18, 'fours': 4, 'sixes': 1, 'out': false},
            {'name': 'Mitchell Marsh', 'runs': 10, 'ballsFaced': 6, 'fours': 1, 'sixes': 0, 'out': false},
          ],
          'bowling': [
            {'name': 'Jasprit Bumrah', 'legalBalls': 18, 'overs': '3.0', 'runsConceded': 15, 'wickets': 1},
            {'name': 'Mitchell Starc', 'legalBalls': 18, 'overs': '3.0', 'runsConceded': 30, 'wickets': 0},
          ],
        },
      ],
    };

    final centre = MatchCentreModel.fromLocalDetailJson(json);

    expect(centre.battingTeam, 'Australia');
    expect(centre.bowlingTeam, 'India');
    expect(centre.currentBatters.map((b) => b.name).toList(), ['Travis Head', 'Mitchell Marsh']);
    expect(centre.currentBowler?.name, 'Mitchell Starc');
  });

  test('CrickbroApiService.fetchLocalMatchesPaged parses X-Page, X-Total-Elements, and X-Total-Pages headers', () async {
    final mockClient = MockClient((_) async {
      return http.Response(
        jsonEncode([
          {
            'matchId': 'm-1',
            'teamA': 'India',
            'teamB': 'Australia',
            'battingFirstTeam': 'Australia',
            'format': 'T20',
            'status': 'IN_PROGRESS',
            'outcomeType': 'IN_PROGRESS',
            'innings1Score': '120/2 (12.0)',
          }
        ]),
        200,
        headers: {
          'content-type': 'application/json',
          'x-page': '1',
          'x-size': '20',
          'x-total-elements': '45',
          'x-total-pages': '3',
        },
      );
    });

    final api = CrickbroApiService(
      ApiClient(config: const ApiConfig(baseUrl: 'http://localhost:8080'), httpClient: mockClient),
    );
    final paged = await api.fetchLocalMatchesPaged(page: 1, size: 20);

    expect(paged.page, 1);
    expect(paged.size, 20);
    expect(paged.totalElements, 45);
    expect(paged.totalPages, 3);
    expect(paged.hasMore, isTrue);
    expect(paged.items.single.scores.single.battingTeam, 'Australia');
  });
}
