"""Automated tests verifying zero future-data leakage and strict match-grouped chronological splits."""

from datetime import date
import numpy as np

from crickbro_ml.db import CANONICAL_SNAPSHOT_SQL
from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.splits import chronological_match_split


def _make_match_rows(match_id: str, match_date: date, winner: str) -> list[dict]:
    return [
        {
            "match_id": match_id,
            "format": "T20",
            "match_date": match_date,
            "overs_per_innings": 20,
            "team_a": "Team A",
            "team_b": "Team B",
            "batting_first_team": "Team A",
            "outcome_type": "WIN_BY_RUNS",
            "winner_team": winner,
            "innings_number": 1,
            "event_sequence": 1,
            "over_number": 0,
            "ball_number": 1,
            "total_runs": 4,
            "legal_delivery": True,
            "wicket": False,
            "batting_team": "Team A",
            "target_runs": None,
        },
        {
            "match_id": match_id,
            "format": "T20",
            "match_date": match_date,
            "overs_per_innings": 20,
            "team_a": "Team A",
            "team_b": "Team B",
            "batting_first_team": "Team A",
            "outcome_type": "WIN_BY_RUNS",
            "winner_team": winner,
            "innings_number": 1,
            "event_sequence": 2,
            "over_number": 0,
            "ball_number": 2,
            "total_runs": 6,
            "legal_delivery": True,
            "wicket": False,
            "batting_team": "Team A",
            "target_runs": None,
        },
    ]


def test_chronological_split_has_zero_match_overlap_and_strict_date_order():
    rows = []
    for idx in range(10):
        rows.extend(_make_match_rows(f"m-{idx}", date(2024, 1, idx + 1), "Team A"))

    snaps = build_point_in_time_snapshots(rows)
    split = chronological_match_split(snaps)

    train_ids = {s["match_id"] for s in split.train}
    val_ids = {s["match_id"] for s in split.validation}
    test_ids = {s["match_id"] for s in split.test}

    assert train_ids.isdisjoint(val_ids)
    assert train_ids.isdisjoint(test_ids)
    assert val_ids.isdisjoint(test_ids)

    max_train = max(s["match_date"] for s in split.train)
    min_val = min(s["match_date"] for s in split.validation)
    max_val = max(s["match_date"] for s in split.validation)
    min_test = min(s["match_date"] for s in split.test)

    assert max_train < min_val
    assert max_val < min_test


def test_point_in_time_features_do_not_leak_future_deliveries():
    base_rows = _make_match_rows("m-1", date(2024, 2, 1), "Team A")
    snaps_without_future = build_point_in_time_snapshots(base_rows[:1])
    snaps_with_future = build_point_in_time_snapshots(base_rows)

    assert np.allclose(snaps_without_future[0]["features"], snaps_with_future[0]["features"])


def test_source_query_never_reads_global_posthoc_rollups():
    sql_lower = CANONICAL_SNAPSHOT_SQL.lower()
    assert "player_matchup_stats" not in sql_lower
    assert "historical_tactical_events" not in sql_lower
