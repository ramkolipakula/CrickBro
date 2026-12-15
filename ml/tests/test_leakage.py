"""Automated tests verifying zero future-data leakage and strict match-grouped chronological splits."""

from datetime import date
import numpy as np

from crickbro_ml.db import CANONICAL_SNAPSHOT_SQL
from crickbro_ml.features import build_point_in_time_dataset, build_point_in_time_snapshots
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


def test_future_innings_deliveries_do_not_leak_into_first_innings_features():
    inn1 = _make_match_rows("m-inn-leak", date(2024, 5, 1), "Team A")
    inn2 = [
        {
            "match_id": "m-inn-leak",
            "format": "T20",
            "match_date": date(2024, 5, 1),
            "overs_per_innings": 20,
            "team_a": "Team A",
            "team_b": "Team B",
            "batting_first_team": "Team A",
            "outcome_type": "WIN",
            "winner_team": "Team A",
            "innings_number": 2,
            "event_sequence": 1,
            "over_number": 0,
            "ball_number": 1,
            "total_runs": 1,
            "legal_delivery": True,
            "wicket": True,
            "batting_team": "Team B",
            "target_runs": None,
        }
    ]
    snaps_inn1_only = build_point_in_time_snapshots(inn1)
    snaps_both = build_point_in_time_snapshots(inn1 + inn2)
    assert np.allclose(snaps_inn1_only[0]["features"], snaps_both[0]["features"])
    assert np.allclose(snaps_inn1_only[1]["features"], snaps_both[1]["features"])


def test_outcome_labeling_reconciles_win_and_excludes_non_decisive_or_invalid_outcomes():
    rows = []
    # Supported decisive outcomes: WIN, WIN_BY_RUNS, WIN_BY_WICKETS, SUPER_OVER
    for idx, outcome in enumerate(["WIN", "WIN_BY_RUNS", "WIN_BY_WICKETS", "SUPER_OVER"]):
        match_rows = _make_match_rows(f"ok-{idx}", date(2024, 6, idx + 1), "Team A")
        for r in match_rows:
            r["outcome_type"] = outcome
        rows.extend(match_rows)

    # WIN where bowling team wins -> label 0
    win_bowl = _make_match_rows("ok-bowl-win", date(2024, 6, 10), "Team B")
    for r in win_bowl:
        r["outcome_type"] = "WIN"
    rows.extend(win_bowl)

    # Excluded outcomes: IN_PROGRESS, TIE, DRAW, NO_RESULT, ABANDONED, and invalid winner
    for idx, outcome in enumerate(["IN_PROGRESS", "TIE", "DRAW", "NO_RESULT", "ABANDONED"]):
        ex_rows = _make_match_rows(f"ex-{idx}", date(2024, 6, 11 + idx), "Team A")
        for r in ex_rows:
            r["outcome_type"] = outcome
        rows.extend(ex_rows)

    bad_winner = _make_match_rows("ex-bad-winner", date(2024, 6, 20), "UnknownTeam")
    for r in bad_winner:
        r["outcome_type"] = "WIN"
    rows.extend(bad_winner)

    missing_winner = _make_match_rows("ex-no-winner", date(2024, 6, 21), "Team A")
    for r in missing_winner:
        r["outcome_type"] = "WIN"
        r["winner_team"] = None
    rows.extend(missing_winner)

    # Super Over delivery row must be excluded from regulation-state features
    so_row = dict(_make_match_rows("ok-0", date(2024, 6, 1), "Team A")[0])
    so_row["is_super_over"] = True
    so_row["event_sequence"] = 999
    rows.append(so_row)

    snaps, summary = build_point_in_time_dataset(rows)
    assert summary.total_matches == 12
    assert summary.included_matches == 5
    assert summary.excluded_matches == 7
    assert summary.excluded_by_reason == {
        "IN_PROGRESS": 1,
        "TIE": 1,
        "DRAW": 1,
        "NO_RESULT": 1,
        "ABANDONED": 1,
        "INVALID_OR_MISSING_WINNER": 2,
    }
    assert summary.total_snapshots == 10  # 5 included matches * 2 regulation balls each
    assert all(s["event_sequence"] != 999 for s in snaps)
    win_bat_snaps = [s for s in snaps if s["match_id"] == "ok-0"]
    win_bowl_snaps = [s for s in snaps if s["match_id"] == "ok-bowl-win"]
    assert all(s["label"] == 1 for s in win_bat_snaps)
    assert all(s["label"] == 0 for s in win_bowl_snaps)
