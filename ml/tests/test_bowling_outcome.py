"""Tests for Phase 18-02 Observational Tactical Outcome Prediction, baselines, per-phase metrics, and artifacts."""

import hashlib
import json
from datetime import date, timedelta
from pathlib import Path

import pytest

from crickbro_ml.bowling_features import build_over_outcome_dataset
from crickbro_ml.train_bowling_outcome import (
    PREDICTION_TYPE_OUTCOME,
    BowlingOutcomeApproval,
    BowlingOutcomeConfig,
    BowlingOutcomeEvaluation,
    PhaseOutcomeMetrics,
    evaluate_bowling_outcome_promotion_gates,
    train_bowling_outcome_pipelines,
    verify_bowling_outcome_bundle,
)


def _synthetic_outcome_matches(fmt: str, n_matches: int) -> list[dict]:
    rows: list[dict] = []
    start = date(2025, 1, 1)
    n_overs = 18 if fmt == "T20" else 20
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        mid = f"{fmt}-out-{m:04d}"
        for ov in range(n_overs):
            if ov < 6:
                bowler, role, r_per_ball, wkt = ("Pace1" if ov % 2 == 0 else "Pace2"), "PACE", 1, (ov == 2)
            elif ov < 14:
                bowler, role, r_per_ball, wkt = ("Spin1" if ov % 2 == 0 else "Spin2"), "SPIN", 1, (ov == 10 and m % 2 == 0)
            else:
                bowler, role, r_per_ball, wkt = ("Pace3" if ov % 2 == 0 else "Pace4"), "PACE", 2, (ov == 16)
            for ball in range(1, 7):
                rows.append(
                    {
                        "match_id": mid,
                        "format": fmt,
                        "competition": "Indian Premier League" if (fmt == "T20" and m % 2 == 0) else "International",
                        "match_date": dt,
                        "overs_per_innings": 20 if fmt == "T20" else 50,
                        "team_a": "TeamA",
                        "team_b": "TeamB",
                        "batting_first_team": "TeamA",
                        "innings_number": 1,
                        "event_sequence": ov * 6 + ball,
                        "over_number": ov,
                        "ball_number": ball,
                        "batter": "Batter1",
                        "non_striker": "Batter2",
                        "bowler": bowler,
                        "bowler_role": role,
                        "total_runs": r_per_ball,
                        "legal_delivery": True,
                        "wicket": wkt and ball == 6,
                        "is_super_over": False,
                        "batting_team": "TeamA",
                        "bowling_team": "TeamB",
                        "target_runs": None,
                    }
                )
    return rows


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def test_bowling_outcome_returns_insufficient_data_below_threshold(tmp_path: Path):
    snaps = build_over_outcome_dataset(_synthetic_outcome_matches("T20", 15))
    res = train_bowling_outcome_pipelines(snaps, tmp_path, version="bo-small-v1")
    assert res["T20"].status == "INSUFFICIENT_DATA"
    assert res["T20"].promoted is False
    assert res["ODI"].status == "INSUFFICIENT_DATA"
    assert res["TEST"].status == "HEURISTIC_ONLY"


def test_bowling_outcome_trains_isolated_t20_odi_with_phase_metrics_and_bias_manifest(tmp_path: Path):
    rows = _synthetic_outcome_matches("T20", 30) + _synthetic_outcome_matches("ODI", 30)
    snaps = build_over_outcome_dataset(rows)
    cfg = BowlingOutcomeConfig(random_seed=42, min_test_matches=4, min_test_overs=50)

    r1 = train_bowling_outcome_pipelines(snaps, tmp_path / "run1", version="bo-det-v1", config=cfg)
    r2 = train_bowling_outcome_pipelines(snaps, tmp_path / "run2", version="bo-det-v1", config=cfg)

    for fmt in ("T20", "ODI"):
        res1 = r1[fmt]
        res2 = r2[fmt]
        assert res1.status == "OK"
        assert res1.promoted is False
        assert res1.prediction_type == PREDICTION_TYPE_OUTCOME
        assert res1.artifact_path is not None and res1.artifact_path.exists()
        assert res1.sha256_checksum == _sha256(res1.artifact_path)

        ev1 = res1.evaluation
        ev2 = res2.evaluation
        assert ev1 is not None and ev2 is not None
        assert ev1.runs_mae >= 0.0 and ev1.runs_rmse >= ev1.runs_mae
        assert 0.0 <= ev1.wicket_brier <= 1.0
        assert ev1.wicket_log_loss >= 0.0
        assert 0.0 <= ev1.wicket_ece <= 1.0
        assert len(ev1.by_phase) == (3 if fmt == "T20" else 2)
        assert sum(p.over_count for p in ev1.by_phase) == ev1.over_count
        assert ev1.runs_mae == ev2.runs_mae
        assert ev1.wicket_brier == ev2.wicket_brier

        manifest = json.loads((res1.artifact_path.parent / "manifest.json").read_text(encoding="utf-8"))
        assert manifest["prediction_type"] == PREDICTION_TYPE_OUTCOME
        assert manifest["promoted"] is False
        assert len(manifest["selection_bias_notes"]) == 4
        assert "non-randomized" in manifest["disclaimer"]

        verify_bowling_outcome_bundle(res1.artifact_path.parent, expected_model_sha256=res1.sha256_checksum)

    assert r1["TEST"].status == "HEURISTIC_ONLY"

    with pytest.raises(FileExistsError, match="Immutable artifact directory already exists"):
        train_bowling_outcome_pipelines(snaps, tmp_path / "run1", version="bo-det-v1", config=cfg)


def test_bowling_outcome_promotion_gate_all_pass_and_individual_failures(tmp_path: Path):
    phases = [
        PhaseOutcomeMetrics(
            phase=ph, over_count=200, runs_mae=1.0, runs_rmse=1.2, runs_residual_q80=1.5,
            baseline_runs_mae=2.0, baseline_runs_rmse=2.4, wicket_brier=0.05, wicket_log_loss=0.20,
            wicket_ece=0.02, wicket_residual_q80=0.25, baseline_wicket_brier=0.10,
            baseline_wicket_log_loss=0.35, baseline_wicket_ece=0.05,
        )
        for ph in ("POWERPLAY", "MIDDLE", "DEATH")
    ]
    good_eval = BowlingOutcomeEvaluation(
        format="T20", prediction_type=PREDICTION_TYPE_OUTCOME, disclaimer="d", selection_bias_notes=["n"],
        training_over_count=2000, match_count=60, over_count=600, runs_algorithm="HGB", wicket_algorithm="LR",
        runs_mae=1.0, runs_rmse=1.2, runs_residual_q80=1.5, baseline_runs_mae=2.0, baseline_runs_rmse=2.4,
        wicket_brier=0.05, wicket_log_loss=0.20, wicket_ece=0.02, wicket_residual_q80=0.25,
        baseline_wicket_brier=0.10, baseline_wicket_log_loss=0.35, baseline_wicket_ece=0.05,
        beats_runs_baseline=True, beats_wicket_baseline=True, by_phase=phases,
    )

    # 1. All gates pass
    rep_ok = evaluate_bowling_outcome_promotion_gates(good_eval, min_test_matches=50, min_test_overs=500, min_phase_overs=20)
    assert rep_ok.passes_all_gates is True
    assert rep_ok.failed_gates == []

    # 2. Baseline improvement failure
    bad_runs = BowlingOutcomeEvaluation(**{**good_eval.__dict__, "beats_runs_baseline": False})
    rep_runs = evaluate_bowling_outcome_promotion_gates(bad_runs, min_test_matches=50, min_test_overs=500, min_phase_overs=20)
    assert "RUNS_BASELINE_NOT_BEATEN" in rep_runs.failed_gates
    assert rep_runs.passes_all_gates is False

    # 3. Insufficient phase support
    low_phase = [phases[0], phases[1], PhaseOutcomeMetrics(**{**phases[2].__dict__, "over_count": 5})]
    bad_phase = BowlingOutcomeEvaluation(**{**good_eval.__dict__, "by_phase": low_phase})
    rep_phase = evaluate_bowling_outcome_promotion_gates(bad_phase, min_test_matches=50, min_test_overs=500, min_phase_overs=20)
    assert "INSUFFICIENT_PHASE_SUPPORT" in rep_phase.failed_gates

    # 4. Missing evaluation metrics
    rep_missing = evaluate_bowling_outcome_promotion_gates(None)
    assert rep_missing.passes_all_gates is False
    assert "MISSING_EVALUATION" in rep_missing.failed_gates

    # 5. Artifact integrity failure
    rep_int = evaluate_bowling_outcome_promotion_gates(
        good_eval, min_test_matches=50, min_test_overs=500, min_phase_overs=20,
        artifact_dir=tmp_path / "nonexistent", expected_model_sha256="0" * 64,
    )
    assert "ARTIFACT_INTEGRITY_FAILED" in rep_int.failed_gates

    # 6. Explicit approval absent -> promoted remains False even when training succeeds
    rows = _synthetic_outcome_matches("T20", 30)
    snaps = build_over_outcome_dataset(rows)
    cfg = BowlingOutcomeConfig(random_seed=42, min_test_matches=4, min_test_overs=50, min_phase_overs=5)
    no_app = train_bowling_outcome_pipelines(snaps, tmp_path / "no_app", version="bo-noapp-v1", config=cfg)
    assert no_app["T20"].promoted is False

    bad_app = BowlingOutcomeApproval(approved=True, approved_by="  ", approval_reason="test")
    res_bad_app = train_bowling_outcome_pipelines(
        snaps, tmp_path / "bad_app", version="bo-badapp-v1", config=cfg, promotion_approval=bad_app
    )
    assert res_bad_app["T20"].promoted is False
