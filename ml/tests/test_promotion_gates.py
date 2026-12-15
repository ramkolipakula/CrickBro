"""Tests for every individual Phase 17-02 promotion gate failure and explicit approval enforcement."""

from pathlib import Path

import numpy as np

from crickbro_ml.evaluate import evaluate_promotion_gates, stage1_heuristic_win_prob
from crickbro_ml.features import PointInTimeState
from crickbro_ml.train_win_prob import PromotionApproval, TrainingConfig, train_format_pipelines
from tests.test_format_pipelines import _make_format_matches
from crickbro_ml.features import build_point_in_time_snapshots


def _build_synthetic_test_snapshots(n_matches: int = 100, snaps_per_match: int = 20) -> list[dict]:
    """Create n_matches * snaps_per_match test snapshots where Stage 1 heuristic is overconfident (~0.70+ while 50% lose)."""
    snaps: list[dict] = []
    for m in range(n_matches):
        label = 1 if (m % 2 == 0) else 0
        for b in range(1, snaps_per_match + 1):
            # High run-rate in innings 1 so Stage 1 predicts >0.65 while 50% of matches are lost in innings 2
            runs = b * 2
            state = PointInTimeState(
                format="T20",
                innings_number=1,
                runs=runs,
                wickets=0,
                legal_balls=b,
                max_overs=20,
                target=None,
                prior_lead=0,
            )
            snaps.append(
                {
                    "match_id": f"gate-m-{m:04d}",
                    "format": "T20",
                    "state": state,
                    "label": label,
                }
            )
    return snaps


def test_promotion_gate_passes_only_when_all_criteria_hold():
    snaps = _build_synthetic_test_snapshots(n_matches=100, snaps_per_match=20)
    probs = np.array([0.97 if s["label"] == 1 else 0.03 for s in snaps], dtype=np.float64)

    ev, report = evaluate_promotion_gates(
        snaps,
        probs,
        format_name="T20",
        min_test_matches=100,
        min_test_snapshots=2000,
        n_bootstrap=1000,
        seed=42,
    )
    assert report.meets_eligibility is True
    assert report.passes_brier_gate is True
    assert report.passes_log_loss_gate is True
    assert report.passes_ece_gate is True
    assert report.passes_ci_gate is True
    assert report.passes_all_gates is True
    assert report.failed_gates == []
    assert ev.beats_baseline is True


def test_promotion_gate_fails_on_insufficient_matches_or_snapshots():
    # 99 matches (< 100) with 2,079 snapshots (>= 2000)
    snaps_few_matches = _build_synthetic_test_snapshots(n_matches=99, snaps_per_match=21)
    probs = np.array([0.96 if s["label"] == 1 else 0.04 for s in snaps_few_matches], dtype=np.float64)
    _, rep_m = evaluate_promotion_gates(snaps_few_matches, probs, "T20", n_bootstrap=200)
    assert rep_m.status == "INSUFFICIENT_DATA"
    assert "INSUFFICIENT_COVERAGE" in rep_m.failed_gates
    assert rep_m.passes_all_gates is False

    # 100 matches (>= 100) with 1,900 snapshots (< 2000)
    snaps_few_snaps = _build_synthetic_test_snapshots(n_matches=100, snaps_per_match=19)
    probs2 = np.array([0.96 if s["label"] == 1 else 0.04 for s in snaps_few_snaps], dtype=np.float64)
    _, rep_s = evaluate_promotion_gates(snaps_few_snaps, probs2, "T20", n_bootstrap=200)
    assert rep_s.status == "INSUFFICIENT_DATA"
    assert "INSUFFICIENT_COVERAGE" in rep_s.failed_gates
    assert rep_s.passes_all_gates is False


def test_promotion_gate_fails_individually_on_brier_log_loss_ece_and_ci():
    snaps = _build_synthetic_test_snapshots(n_matches=100, snaps_per_match=20)
    p_base = np.array([stage1_heuristic_win_prob(s["state"]) for s in snaps], dtype=np.float64)

    # 1. Fails 5% Brier & Log Loss improvement (predicts identical to Stage 1 baseline)
    _, rep_same = evaluate_promotion_gates(snaps, p_base, "T20", n_bootstrap=200)
    assert rep_same.passes_brier_gate is False
    assert rep_same.passes_log_loss_gate is False
    assert rep_same.passes_ci_gate is False
    assert "BRIER_RELATIVE_IMPROVEMENT" in rep_same.failed_gates
    assert "LOG_LOSS_RELATIVE_IMPROVEMENT" in rep_same.failed_gates
    assert rep_same.passes_all_gates is False

    # 2. Fails ECE > 0.05 (predicts 0.85 for label=1, 0.15 for label=0 -> ECE = 0.15 > 0.05, even though Brier/LL beat baseline!)
    probs_bad_ece = np.array([0.85 if s["label"] == 1 else 0.15 for s in snaps], dtype=np.float64)
    _, rep_ece = evaluate_promotion_gates(snaps, probs_bad_ece, "T20", n_bootstrap=200)
    assert rep_ece.passes_brier_gate is True
    assert rep_ece.passes_log_loss_gate is True
    assert rep_ece.passes_ci_gate is True
    assert rep_ece.passes_ece_gate is False
    assert "ECE_THRESHOLD" in rep_ece.failed_gates
    assert rep_ece.passes_all_gates is False

    # 3. Fails CI lower bound <= 0 when half the matches are good and half are terrible (high match-cluster variance)
    probs_high_var = np.array(
        [
            (0.96 if s["label"] == 1 else 0.04) if int(s["match_id"].split("-")[-1]) < 55
            else (0.04 if s["label"] == 1 else 0.96)
            for s in snaps
        ],
        dtype=np.float64,
    )
    _, rep_ci = evaluate_promotion_gates(snaps, probs_high_var, "T20", n_bootstrap=200)
    assert rep_ci.passes_ci_gate is False
    assert ("BOOTSTRAP_CI_BRIER" in rep_ci.failed_gates) or ("BOOTSTRAP_CI_LOG_LOSS" in rep_ci.failed_gates)
    assert rep_ci.passes_all_gates is False


def test_missing_or_invalid_promotion_approval_never_promotes(tmp_path: Path):
    rows = _make_format_matches("T20", 40, snapshots_per_match=20)
    snaps = build_point_in_time_snapshots(rows)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=100, n_bootstrap=100)

    # No approval -> promoted must be False
    res_no_app = train_format_pipelines(snaps, tmp_path / "no_app", version="wp-noapp-v1", config=cfg)
    assert res_no_app["T20"].promoted is False

    # Invalid approval (approved=False or blank approved_by) -> promoted must be False
    bad_app = PromotionApproval(approved=True, approved_by="   ", approval_reason="test")
    res_bad_app = train_format_pipelines(
        snaps, tmp_path / "bad_app", version="wp-badapp-v1", config=cfg, promotion_approval=bad_app
    )
    assert res_bad_app["T20"].promoted is False
