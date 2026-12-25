"""Tests for Phase 18-01 over-start bowling feature causality, leakage prevention, and legal eligibility."""

from datetime import date

import numpy as np

from crickbro_ml.bowling_features import (
    BOWLING_FEATURE_SCHEMA_VERSION,
    build_over_start_bowling_dataset,
    build_over_start_bowling_snapshots,
    classify_innings_phase,
    max_bowler_quota_overs,
)
from crickbro_ml.db import CANONICAL_BOWLING_OVER_SQL


def _make_over_rows(
    match_id: str,
    fmt: str,
    over_number: int,
    bowler: str,
    role: str,
    runs_per_ball: int = 1,
    wicket_on_last: bool = False,
) -> list[dict]:
    rows = []
    for ball in range(1, 7):
        rows.append(
            {
                "match_id": match_id,
                "format": fmt,
                "competition": "Indian Premier League" if fmt == "T20" else "ODI Series",
                "match_date": date(2025, 4, 1),
                "overs_per_innings": 20 if fmt == "T20" else 50,
                "team_a": "TeamA",
                "team_b": "TeamB",
                "batting_first_team": "TeamA",
                "innings_number": 1,
                "event_sequence": over_number * 6 + ball,
                "over_number": over_number,
                "ball_number": ball,
                "batter": "Batter1",
                "non_striker": "Batter2",
                "bowler": bowler,
                "bowler_role": role,
                "total_runs": runs_per_ball,
                "legal_delivery": True,
                "wicket": wicket_on_last and ball == 6,
                "is_super_over": False,
                "batting_team": "TeamA",
                "bowling_team": "TeamB",
                "target_runs": None,
            }
        )
    return rows


def test_canonical_bowling_over_sql_enforces_reconciled_public_non_manual_and_no_rollups():
    sql = CANONICAL_BOWLING_OVER_SQL
    sql_lower = sql.lower()
    assert "m.canonical_archive = true" in sql_lower
    assert "m.visibility = 'public'" in sql_lower
    assert "upper(coalesce(m.source, '')) <> 'manual'" in sql_lower
    assert "b.is_super_over = false" in sql_lower
    assert "reconciledmatchids" in sql_lower
    assert "m.outcome_type = 'win'" in sql_lower
    assert "player_matchup_stats" not in sql_lower
    assert "historical_tactical_events" not in sql_lower


def test_retired_hurt_and_run_out_bowling_wicket_semantics():
    from crickbro_ml.bowling_features import build_over_outcome_dataset

    ov0_rh = _make_over_rows("m-rh-ro", "T20", 0, "BowlerA", "PACE", wicket_on_last=True)
    ov0_rh[-1]["dismissal_type"] = "RETIRED_HURT"
    ov1_ro = _make_over_rows("m-rh-ro", "T20", 1, "BowlerB", "SPIN", wicket_on_last=True)
    ov1_ro[-1]["dismissal_type"] = "RUN_OUT"
    ov2_bowled = _make_over_rows("m-rh-ro", "T20", 2, "BowlerA", "PACE", wicket_on_last=True)
    ov2_bowled[-1]["dismissal_type"] = "BOWLED"

    im_snaps = build_over_start_bowling_snapshots(ov0_rh + ov1_ro + ov2_bowled)
    # After ov0 RETIRED_HURT: team wickets_prior=0 and BowlerA wickets=0
    assert im_snaps[1]["state"].wickets_prior == 0
    # After ov1 RUN_OUT: team wickets_prior=1, BowlerB wickets=0
    assert im_snaps[2]["state"].wickets_prior == 1
    bowlers_at_ov2 = {b.bowler: b for b in im_snaps[2]["state"].eligible_bowlers}
    assert bowlers_at_ov2["BowlerA"].wickets == 0

    out_snaps = build_over_outcome_dataset(ov0_rh + ov1_ro + ov2_bowled)
    assert out_snaps[0]["wicket_taken_in_over"] == 0  # RETIRED_HURT
    assert out_snaps[1]["wicket_taken_in_over"] == 0  # RUN_OUT
    assert out_snaps[2]["wicket_taken_in_over"] == 1  # BOWLED


def test_over_start_features_do_not_leak_current_or_future_overs():
    ov0 = _make_over_rows("m-1", "T20", 0, "BowlerPace1", "PACE", runs_per_ball=1)
    ov1_a = _make_over_rows("m-1", "T20", 1, "BowlerSpin1", "SPIN", runs_per_ball=0)
    ov1_b = _make_over_rows("m-1", "T20", 1, "BowlerSpin1", "SPIN", runs_per_ball=6, wicket_on_last=True)
    ov2_future = _make_over_rows("m-1", "T20", 2, "BowlerPace1", "PACE", runs_per_ball=6)

    snaps_a = build_over_start_bowling_snapshots(ov0 + ov1_a)
    snaps_b = build_over_start_bowling_snapshots(ov0 + ov1_b + ov2_future)

    # Over 1 snapshot (index 1) must be identical regardless of runs/wickets inside over 1 or future over 2
    assert len(snaps_a) == 2
    assert len(snaps_b) == 3
    assert np.allclose(snaps_a[1]["features"], snaps_b[1]["features"])
    # Over 1 prior runs must equal exactly the 6 runs from over 0
    assert snaps_a[1]["state"].runs_prior == 6
    assert snaps_a[1]["state"].legal_balls_prior == 6
    assert BOWLING_FEATURE_SCHEMA_VERSION == "bowling-features-v1"


def test_legal_bowler_eligibility_enforces_no_consecutive_overs_and_quota():
    # T20 quota = 4 overs; BowlerA bowls overs 0, 2, 4, 6 -> exhausted before over 8
    rows: list[dict] = []
    for ov in range(9):
        if ov in (0, 2, 4, 6):
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerA", "PACE"))
        elif ov == 1:
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerB", "SPIN"))
        elif ov == 3:
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerC", "PACE"))
        elif ov == 5:
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerB", "SPIN"))
        elif ov == 7:
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerC", "PACE"))
        else:
            # Illegal consecutive over by BowlerC or quota-exceeding over by BowlerA would be filtered;
            # here BowlerB bowls over 8 legally.
            rows.extend(_make_over_rows("m-quota", "T20", ov, "BowlerB", "SPIN"))

    snaps = build_over_start_bowling_snapshots(rows)
    # At over 1 (after BowlerA bowled over 0): BowlerA is ineligible due to consecutive over rule
    ov1_eligible = {b.bowler for b in snaps[1]["state"].eligible_bowlers}
    assert "BowlerA" not in ov1_eligible

    # At over 8 (after BowlerA bowled 4 overs and BowlerC bowled over 7):
    # BowlerA has 0 remaining overs, BowlerC bowled previous over -> only BowlerB is eligible
    ov8_eligible = {b.bowler for b in snaps[8]["state"].eligible_bowlers}
    assert ov8_eligible == {"BowlerB"}

    # Dirty data: consecutive over or quota-exceeding over must NOT produce a labeled imitation sample
    dirty = _make_over_rows("m-dirty", "T20", 0, "BowlerA", "PACE") + _make_over_rows("m-dirty", "T20", 1, "BowlerA", "PACE")
    dirty_snaps = build_over_start_bowling_snapshots(dirty)
    assert len(dirty_snaps) == 1  # Over 1 illegal consecutive over excluded


def test_super_over_and_test_format_excluded_and_phase_classification():
    assert classify_innings_phase("T20", 0) == "POWERPLAY"
    assert classify_innings_phase("T20", 6) == "MIDDLE"
    assert classify_innings_phase("T20", 15) == "DEATH"
    assert classify_innings_phase("ODI", 9) == "POWERPLAY"
    assert classify_innings_phase("ODI", 10) == "MIDDLE"
    assert classify_innings_phase("ODI", 40) == "DEATH"
    assert max_bowler_quota_overs("T20", 20) == 4
    assert max_bowler_quota_overs("ODI", 50) == 10

    so_row = _make_over_rows("m-so", "T20", 0, "BowlerA", "PACE")
    for r in so_row:
        r["is_super_over"] = True
    test_row = _make_over_rows("m-test", "TEST", 0, "BowlerA", "PACE")
    assert build_over_start_bowling_snapshots(so_row + test_row) == []


def test_role_coverage_accounting_complete_partial_and_zero_coverage():
    # 1. Complete coverage: 2 overs with known PACE/SPIN roles
    complete_rows = _make_over_rows("m-comp", "T20", 0, "BowlerA", "PACE") + _make_over_rows("m-comp", "T20", 1, "BowlerB", "SPIN")
    snaps_c, sum_c = build_over_start_bowling_dataset(complete_rows)
    assert [s["label"] for s in snaps_c] == ["PACE", "SPIN"]
    assert sum_c.total_candidate_overs == 2
    assert sum_c.accepted_labeled_overs == 2
    assert sum_c.unknown_role_exclusions == 0
    assert sum_c.overall_role_coverage_ratio == 1.0
    assert sum_c.by_format["T20"].role_coverage_ratio == 1.0
    assert sum_c.by_match["m-comp"].role_coverage_ratio == 1.0

    # 2. Partial coverage: 1 known, 1 unknown, 1 illegal consecutive over
    partial_rows = (
        _make_over_rows("m-part", "T20", 0, "BowlerA", "PACE")
        + _make_over_rows("m-part", "T20", 1, "BowlerUnk", "")
        + _make_over_rows("m-part", "T20", 2, "BowlerUnk", "")  # illegal consecutive over
    )
    snaps_p, sum_p = build_over_start_bowling_dataset(partial_rows)
    assert len(snaps_p) == 1
    assert sum_p.total_candidate_overs == 3
    assert sum_p.accepted_labeled_overs == 1
    assert sum_p.unknown_role_exclusions == 1
    assert sum_p.eligibility_exclusions == 1
    assert sum_p.by_format["T20"].unknown_role_exclusions == 1
    assert sum_p.by_match["m-part"].accepted_labeled_overs == 1

    # 3. Zero coverage: all unknown roles -> 0 labeled snapshots, unknown_role_exclusions == 2
    zero_rows = _make_over_rows("m-zero", "ODI", 0, "BowlerU1", "UNKNOWN") + _make_over_rows("m-zero", "ODI", 1, "BowlerU2", "")
    snaps_z, sum_z = build_over_start_bowling_dataset(zero_rows)
    assert snaps_z == []
    assert sum_z.total_candidate_overs == 2
    assert sum_z.accepted_labeled_overs == 0
    assert sum_z.unknown_role_exclusions == 2
    assert sum_z.overall_role_coverage_ratio == 0.0
    assert sum_z.by_format["ODI"].role_coverage_ratio == 0.0
