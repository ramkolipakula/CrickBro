"""Tests for Phase 17-01 format-isolated pipelines, candidate training, sufficiency gate, and reproducibility."""

from datetime import date, timedelta
from pathlib import Path

from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.train_win_prob import TrainingConfig, compute_file_sha256, train_format_pipelines


def _make_format_matches(fmt: str, n_matches: int, snapshots_per_match: int = 24) -> list[dict]:
    rows: list[dict] = []
    start = date(2024, 1, 1)
    half = snapshots_per_match // 2
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        team_a_wins = (m % 2 == 0)
        winner = "Team A" if team_a_wins else "Team B"
        comp = "Indian Premier League" if (fmt == "T20" and m % 2 == 0) else ("T20I Series" if fmt == "T20" else "ODI Series")
        is_ipl = (fmt == "T20" and m % 2 == 0)
        raw_mt = "T20" if is_ipl else ("IT20" if fmt == "T20" else "ODI")
        team_type = "club" if is_ipl else "international"
        for seq in range(1, half + 1):
            rows.append(
                {
                    "match_id": f"{fmt}-{m:04d}",
                    "format": fmt,
                    "raw_match_type": raw_mt,
                    "team_type": team_type,
                    "gender": "male",
                    "competition": comp,
                    "match_date": dt,
                    "overs_per_innings": 50 if fmt == "ODI" else 20,
                    "team_a": "Team A",
                    "team_b": "Team B",
                    "batting_first_team": "Team A",
                    "outcome_type": "WIN",
                    "winner_team": winner,
                    "innings_number": 1,
                    "event_sequence": seq,
                    "over_number": (seq - 1) // 6,
                    "ball_number": ((seq - 1) % 6) + 1,
                    "total_runs": 4 if team_a_wins else 1,
                    "legal_delivery": True,
                    "wicket": False if team_a_wins else (seq % 3 == 0),
                    "batting_team": "Team A",
                    "target_runs": None,
                }
            )
        for seq in range(1, half + 1):
            rows.append(
                {
                    "match_id": f"{fmt}-{m:04d}",
                    "format": fmt,
                    "raw_match_type": raw_mt,
                    "team_type": team_type,
                    "gender": "male",
                    "competition": comp,
                    "match_date": dt,
                    "overs_per_innings": 50 if fmt == "ODI" else 20,
                    "team_a": "Team A",
                    "team_b": "Team B",
                    "batting_first_team": "Team A",
                    "outcome_type": "WIN",
                    "winner_team": winner,
                    "innings_number": 2,
                    "event_sequence": seq,
                    "over_number": (seq - 1) // 6,
                    "ball_number": ((seq - 1) % 6) + 1,
                    "total_runs": 1 if team_a_wins else 6,
                    "legal_delivery": True,
                    "wicket": (seq % 3 == 0) if team_a_wins else False,
                    "batting_team": "Team B",
                    "target_runs": None,
                }
            )
    return rows


def test_format_pipelines_return_insufficient_data_below_test_split_threshold(tmp_path: Path):
    # 40 T20 matches (only ~6 test matches < 100 min_test_matches)
    snaps = build_point_in_time_snapshots(_make_format_matches("T20", 40))
    results = train_format_pipelines(snaps, tmp_path, version="wp-small-v1")

    assert results["T20"].status == "INSUFFICIENT_DATA"
    assert results["T20"].promoted is False
    assert results["T20"].artifact_path is None
    assert results["ODI"].status == "INSUFFICIENT_DATA"
    assert results["TEST"].status == "HEURISTIC_ONLY"


def test_separate_t20_and_odi_pipelines_train_deterministically_and_report_ipl_t20i_diagnostics(tmp_path: Path):
    rows = _make_format_matches("T20", 40, snapshots_per_match=20) + _make_format_matches("ODI", 40, snapshots_per_match=20)
    snaps = build_point_in_time_snapshots(rows)

    # Use explicit unit-test thresholds while keeping default production thresholds = (100, 2000)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=100)
    res1 = train_format_pipelines(snaps, tmp_path / "run1", version="wp-det-v1", config=cfg)
    res2 = train_format_pipelines(snaps, tmp_path / "run2", version="wp-det-v1", config=cfg)

    for fmt in ("T20", "ODI"):
        r1 = res1[fmt]
        r2 = res2[fmt]
        assert r1.status == "OK"
        assert r1.promoted is False  # Phase 17-01 never auto-promotes
        assert r1.artifact_path is not None and r1.artifact_path.exists()
        assert r1.sha256_checksum == compute_file_sha256(r1.artifact_path)
        assert r1.evaluation is not None
        assert r2.evaluation is not None
        assert r1.evaluation.model_brier == r2.evaluation.model_brier
        assert r1.evaluation.model_log_loss == r2.evaluation.model_log_loss
        assert r1.algorithm == r2.algorithm

    # T20 must report IPL and T20I diagnostics separately
    diag_formats = {d.format for d in res1["T20"].competition_diagnostics}
    assert diag_formats == {"IPL", "T20I"}
    assert res1["TEST"].status == "HEURISTIC_ONLY"
