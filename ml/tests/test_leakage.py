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


def test_changing_eventual_winner_does_not_alter_point_in_time_feature_vector():
    rows_a = _make_match_rows("m-adv", date(2024, 3, 1), "Team A")
    rows_b = _make_match_rows("m-adv", date(2024, 3, 1), "Team B")
    snap_a = build_point_in_time_snapshots(rows_a)[0]
    snap_b = build_point_in_time_snapshots(rows_b)[0]

    assert np.allclose(snap_a["features"], snap_b["features"])
    assert snap_a["label"] == 1
    assert snap_b["label"] == 0


def test_test_draw_is_excluded_from_binary_loss_and_4th_innings_prior_lead_includes_innings_3():
    rows = [
        # Test match 1: DRAW must NOT be labeled as bowling-team victory (label=0)
        {
            "match_id": "test-draw", "format": "TEST", "match_date": date(2024, 4, 1),
            "overs_per_innings": None, "team_a": "Team A", "team_b": "Team B",
            "batting_first_team": "Team A", "outcome_type": "DRAW", "winner_team": None,
            "innings_number": 1, "event_sequence": 1, "over_number": 0, "ball_number": 1,
            "total_runs": 4, "legal_delivery": True, "wicket": False, "batting_team": "Team A", "target_runs": None,
        },
        # Test match 2: 4th innings prior_lead must sum innings 1 + 3 vs innings 2
        {
            "match_id": "test-win", "format": "TEST", "match_date": date(2024, 4, 5),
            "overs_per_innings": None, "team_a": "Team A", "team_b": "Team B",
            "batting_first_team": "Team A", "outcome_type": "WIN_BY_WICKETS", "winner_team": "Team B",
            "innings_number": 1, "event_sequence": 1, "over_number": 0, "ball_number": 1,
            "total_runs": 300, "legal_delivery": True, "wicket": False, "batting_team": "Team A", "target_runs": None,
        },
        {
            "match_id": "test-win", "format": "TEST", "match_date": date(2024, 4, 5),
            "overs_per_innings": None, "team_a": "Team A", "team_b": "Team B",
            "batting_first_team": "Team A", "outcome_type": "WIN_BY_WICKETS", "winner_team": "Team B",
            "innings_number": 2, "event_sequence": 1, "over_number": 0, "ball_number": 1,
            "total_runs": 250, "legal_delivery": True, "wicket": False, "batting_team": "Team B", "target_runs": None,
        },
        {
            "match_id": "test-win", "format": "TEST", "match_date": date(2024, 4, 5),
            "overs_per_innings": None, "team_a": "Team A", "team_b": "Team B",
            "batting_first_team": "Team A", "outcome_type": "WIN_BY_WICKETS", "winner_team": "Team B",
            "innings_number": 3, "event_sequence": 1, "over_number": 0, "ball_number": 1,
            "total_runs": 200, "legal_delivery": True, "wicket": False, "batting_team": "Team A", "target_runs": None,
        },
        {
            "match_id": "test-win", "format": "TEST", "match_date": date(2024, 4, 5),
            "overs_per_innings": None, "team_a": "Team A", "team_b": "Team B",
            "batting_first_team": "Team A", "outcome_type": "WIN_BY_WICKETS", "winner_team": "Team B",
            "innings_number": 4, "event_sequence": 1, "over_number": 0, "ball_number": 1,
            "total_runs": 10, "legal_delivery": True, "wicket": False, "batting_team": "Team B", "target_runs": 251,
        },
    ]
    snaps = build_point_in_time_snapshots(rows)
    assert all(s["match_id"] != "test-draw" for s in snaps)
    inn4 = [s for s in snaps if s["match_id"] == "test-win" and s["innings_number"] == 4][0]
    assert inn4["state"].prior_lead == -250
