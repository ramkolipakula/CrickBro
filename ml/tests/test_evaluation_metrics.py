"""Tests for Brier, Log Loss, 10-bin ECE, match-clustered bootstrap CIs, and calibration SVG plots."""

from pathlib import Path

import numpy as np

from crickbro_ml.evaluate import (
    compute_brier,
    compute_calibration_bins,
    compute_ece,
    compute_log_loss,
    match_clustered_bootstrap_ci,
    render_calibration_svg,
)


def test_brier_log_loss_and_ece_edge_cases():
    y_true = np.array([1.0, 0.0, 1.0, 0.0])
    y_perfect = np.array([1.0, 0.0, 1.0, 0.0])
    assert compute_brier(y_true, y_perfect) == 0.0
    assert compute_log_loss(y_true, y_perfect) < 1e-5
    assert compute_ece(y_true, y_perfect) == 0.0

    # Empty ECE returns 0.0 safely
    assert compute_ece(np.array([]), np.array([])) == 0.0

    # Known 10-bin calibration bins
    y_prob = np.array([0.05, 0.15, 0.85, 0.95])
    bins = compute_calibration_bins(y_true, y_prob, n_bins=10)
    assert len(bins) == 10
    assert sum(b.count for b in bins) == 4
    assert bins[0].count == 1 and bins[0].empirical_rate == 1.0
    assert bins[9].count == 1 and bins[9].empirical_rate == 0.0


def test_match_clustered_bootstrap_ci_is_reproducible_and_handles_empty():
    empty_ci = match_clustered_bootstrap_ci([], np.array([]), np.array([]), np.array([]), n_resamples=100, seed=42)
    assert empty_ci.delta_brier_ci_low == 0.0
    assert empty_ci.delta_log_loss_ci_low == 0.0

    # 20 matches with 10 snapshots each; model clearly beats baseline
    match_ids = [f"m-{i // 10}" for i in range(200)]
    y_true = np.array([1.0 if (i // 10) % 2 == 0 else 0.0 for i in range(200)])
    p_model = np.where(y_true == 1.0, 0.85, 0.15)
    p_base = np.full(200, 0.50)

    ci1 = match_clustered_bootstrap_ci(match_ids, y_true, p_model, p_base, n_resamples=1000, seed=42)
    ci2 = match_clustered_bootstrap_ci(match_ids, y_true, p_model, p_base, n_resamples=1000, seed=42)
    assert ci1 == ci2
    assert ci1.n_resamples == 1000
    assert ci1.delta_brier_ci_low > 0.0
    assert ci1.delta_log_loss_ci_low > 0.0


def test_render_calibration_svg_writes_valid_svg_with_counts(tmp_path: Path):
    y_true = np.array([0.0, 0.0, 1.0, 1.0, 1.0, 0.0])
    y_prob = np.array([0.15, 0.25, 0.75, 0.85, 0.92, 0.35])
    bins = compute_calibration_bins(y_true, y_prob, n_bins=10)
    ece = compute_ece(y_true, y_prob, n_bins=10)
    out = render_calibration_svg("T20", bins, ece, tmp_path / "calibration_t20.svg")

    assert out.exists()
    svg = out.read_text(encoding="utf-8")
    assert svg.startswith("<svg ")
    assert "Calibration Reliability - T20" in svg
    assert "n=1" in svg
