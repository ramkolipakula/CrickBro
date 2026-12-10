"""Tests for minimum coverage gates, baseline comparison, and versioned artifact checksums."""

from datetime import date, timedelta
from pathlib import Path

import pytest

from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.train_win_prob import InsufficientCoverageError, compute_file_sha256, train_and_evaluate


def _synthetic_matches(n_matches: int) -> list[dict]:
    rows = []
    start = date(2024, 1, 1)
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        team_a_wins = (m % 2 == 0)
        winner = "Team A" if team_a_wins else "Team B"
        outcome = "WIN_BY_RUNS" if team_a_wins else "WIN_BY_WICKETS"
        # First innings
        for seq in range(1, 7):
            rows.append(
                {
                    "match_id": f"match-{m}",
                    "format": "T20",
                    "match_date": dt,
                    "overs_per_innings": 20,
                    "team_a": "Team A",
                    "team_b": "Team B",
                    "batting_first_team": "Team A",
                    "outcome_type": outcome,
                    "winner_team": winner,
                    "innings_number": 1,
                    "event_sequence": seq,
                    "over_number": 0,
                    "ball_number": seq,
                    "total_runs": 4 if team_a_wins else 1,
                    "legal_delivery": True,
                    "wicket": False if team_a_wins else (seq % 2 == 0),
                    "batting_team": "Team A",
                    "target_runs": None,
                }
            )
        # Second innings
        for seq in range(1, 7):
            rows.append(
                {
                    "match_id": f"match-{m}",
                    "format": "T20",
                    "match_date": dt,
                    "overs_per_innings": 20,
                    "team_a": "Team A",
                    "team_b": "Team B",
                    "batting_first_team": "Team A",
                    "outcome_type": outcome,
                    "winner_team": winner,
                    "innings_number": 2,
                    "event_sequence": seq,
                    "over_number": 0,
                    "ball_number": seq,
                    "total_runs": 1 if team_a_wins else 6,
                    "legal_delivery": True,
                    "wicket": (seq % 2 == 0) if team_a_wins else False,
                    "batting_team": "Team B",
                    "target_runs": None,
                }
            )
    return rows


def test_training_rejects_insufficient_coverage(tmp_path: Path):
    snaps = build_point_in_time_snapshots(_synthetic_matches(5))
    with pytest.raises(InsufficientCoverageError):
        train_and_evaluate(snaps, tmp_path, min_matches=30, min_snapshots=300)


def test_training_produces_versioned_artifact_checksum_and_baseline_metrics(tmp_path: Path):
    snaps = build_point_in_time_snapshots(_synthetic_matches(32))
    result = train_and_evaluate(snaps, tmp_path, version="wp-test-v1", min_matches=30, min_snapshots=300)

    assert result.artifact_path.exists()
    assert result.sha256_checksum == compute_file_sha256(result.artifact_path)
    assert len(result.evaluations) == 1
    ev = result.evaluations[0]
    assert ev.format == "T20"
    assert ev.sample_count > 0
    assert 0.0 <= ev.model_brier <= 1.0
    assert 0.0 <= ev.baseline_brier <= 1.0
