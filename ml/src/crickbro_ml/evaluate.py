"""Evaluation metrics (Brier score, log loss, 10-bin ECE), match-clustered bootstrap CIs, calibration plots, and Stage 1 heuristic baseline."""

from __future__ import annotations

import math
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Sequence

import numpy as np

from crickbro_ml.features import PointInTimeState

PROB_MIN = 0.01
PROB_MAX = 0.99


def clip_win_probability(prob: float) -> float:
    """Canonical [0.01, 0.99] probability clipping & 6-decimal rounding shared by offline eval and online serving."""
    return round(max(PROB_MIN, min(PROB_MAX, float(prob))), 6)


def clip_win_probabilities(probs: np.ndarray) -> np.ndarray:
    """Vectorized equivalent of clip_win_probability for offline evaluation parity."""
    arr = np.asarray(probs, dtype=np.float64)
    return np.round(np.clip(arr, PROB_MIN, PROB_MAX), 6)


@dataclass(frozen=True)
class FormatEvaluation:
    format: str
    sample_count: int
    match_count: int
    model_brier: float
    model_log_loss: float
    model_ece: float
    baseline_brier: float
    baseline_log_loss: float
    baseline_ece: float
    beats_baseline: bool


@dataclass(frozen=True)
class CalibrationBin:
    bin_index: int
    bin_lower: float
    bin_upper: float
    count: int
    mean_pred: float | None
    empirical_rate: float | None


@dataclass(frozen=True)
class BootstrapCI:
    n_resamples: int
    seed: int
    delta_brier_mean: float
    delta_brier_ci_low: float
    delta_brier_ci_high: float
    delta_log_loss_mean: float
    delta_log_loss_ci_low: float
    delta_log_loss_ci_high: float


@dataclass(frozen=True)
class PromotionGateReport:
    format: str
    status: str  # "OK" | "INSUFFICIENT_DATA" | "HEURISTIC_ONLY"
    match_count: int
    sample_count: int
    meets_eligibility: bool
    brier_relative_improvement: float
    log_loss_relative_improvement: float
    passes_brier_gate: bool
    passes_log_loss_gate: bool
    passes_ece_gate: bool
    passes_ci_gate: bool
    passes_all_gates: bool
    failed_gates: list[str]
    bootstrap_ci: BootstrapCI
    calibration_bins: list[CalibrationBin]


def _resource_fraction(balls_remaining: int, wickets_remaining: int, max_balls: int) -> float:
    if balls_remaining <= 0 or wickets_remaining <= 0:
        return 0.0
    b_frac = min(1.0, max(0.0, balls_remaining / float(max_balls)))
    w_factor = (1.0 - math.exp(-0.26 * wickets_remaining)) / (1.0 - math.exp(-0.26 * 10.0))
    return (b_frac ** 0.85) * w_factor


def stage1_heuristic_win_prob(state: PointInTimeState) -> float:
    """Exact Python port of Stage 1 Java WinProbabilityService heuristic baseline in [0.01, 0.99]."""
    fmt = state.format.upper()
    wickets_rem = max(0, 10 - state.wickets)

    if fmt == "TEST":
        if state.innings_number == 4 and state.target is not None:
            runs_required = state.target - state.runs
            if runs_required <= 0:
                return 0.99
            if wickets_rem == 0:
                return 0.50 if runs_required == 1 else 0.01
            expected_rem = 260.0 * ((1.0 - math.exp(-0.24 * wickets_rem)) / (1.0 - math.exp(-2.4)))
            overs_elapsed = state.legal_balls / 6.0
            draw_signal = max(0.0, (wickets_rem / 10.0) * min(1.0, runs_required / 180.0)) * (0.45 if overs_elapsed > 50 else 0.25)
            draw_prob = min(48.0, max(4.0, round(draw_signal * 100.0, 1)))
            decisive_pool = (100.0 - draw_prob) / 100.0
            win_share = 1.0 / (1.0 + math.exp(-(expected_rem - runs_required) / 55.0))
            return float(max(0.01, min(0.99, decisive_pool * win_share)))

        expected_team_rem = 320.0 * ((1.0 - math.exp(-0.23 * wickets_rem)) / (1.0 - math.exp(-2.3)))
        projected_innings = state.runs + expected_team_rem
        if state.innings_number == 1:
            advantage = projected_innings - 340.0
        elif state.innings_number == 2:
            advantage = projected_innings - max(200.0, abs(state.prior_lead))
        else:
            advantage = state.prior_lead + projected_innings - 220.0
        overs_factor = min(1.0, (state.legal_balls / 6.0) / 140.0)
        draw_prob = min(42.0, max(16.0, round(26.0 + overs_factor * 12.0 - min(12.0, abs(advantage) / 25.0), 1)))
        decisive_pool = (100.0 - draw_prob) / 100.0
        bat_share = 1.0 / (1.0 + math.exp(-advantage / 110.0))
        return float(max(0.01, min(0.99, decisive_pool * bat_share)))

    resolved_max_overs = state.max_overs if state.max_overs is not None else (50 if fmt == "ODI" else 20)
    max_balls = max(6, resolved_max_overs * 6)
    balls_remaining = max(0, max_balls - state.legal_balls)

    if state.innings_number == 2 and state.target is not None:
        runs_required = state.target - state.runs
        if runs_required <= 0:
            return 0.99
        if balls_remaining == 0 or wickets_rem == 0:
            return 0.50 if runs_required == 1 else 0.01
        resources = _resource_fraction(balls_remaining, wickets_rem, max_balls)
        par_total = 275.0 if fmt == "ODI" else 170.0
        effective_par_base = max(par_total, state.target * 0.90)
        expected_remaining_runs = effective_par_base * resources
        delta = expected_remaining_runs - runs_required
        scale = max(6.0, math.sqrt(balls_remaining) * 3.0)
        p = 1.0 / (1.0 + math.exp(-max(-20.0, min(20.0, delta / scale))))
        return float(max(0.01, min(0.99, p)))

    par_total = 275.0 if fmt == "ODI" else 168.0
    if balls_remaining == 0 or wickets_rem == 0:
        diff = state.runs - par_total
        p = 1.0 / (1.0 + math.exp(-max(-20.0, min(20.0, diff / 22.0))))
        return float(max(0.01, min(0.99, p)))

    resources = _resource_fraction(balls_remaining, wickets_rem, max_balls)
    crr = (state.runs * 6.0 / state.legal_balls) if state.legal_balls > 0 else (par_total / resolved_max_overs)
    remaining_par = par_total * resources
    rate_factor = min(1.25, max(0.75, crr / (par_total / resolved_max_overs)))
    projected_score = state.runs + remaining_par * (0.7 + 0.3 * rate_factor)
    diff = projected_score - par_total
    scale = 34.0 if fmt == "ODI" else 22.0
    p = 1.0 / (1.0 + math.exp(-max(-20.0, min(20.0, diff / scale))))
    return float(max(0.01, min(0.99, p)))


def compute_brier(y_true: np.ndarray, y_prob: np.ndarray) -> float:
    return float(np.mean((y_prob - y_true) ** 2))


def compute_log_loss(y_true: np.ndarray, y_prob: np.ndarray) -> float:
    p = np.clip(y_prob, 1e-6, 1.0 - 1e-6)
    return float(-np.mean(y_true * np.log(p) + (1.0 - y_true) * np.log(1.0 - p)))


def compute_ece(y_true: np.ndarray, y_prob: np.ndarray, n_bins: int = 10) -> float:
    bins = np.linspace(0.0, 1.0, n_bins + 1)
    total = len(y_true)
    if total == 0:
        return 0.0
    ece = 0.0
    for i in range(n_bins):
        lo, hi = bins[i], bins[i + 1]
        if i == n_bins - 1:
            mask = (y_prob >= lo) & (y_prob <= hi)
        else:
            mask = (y_prob >= lo) & (y_prob < hi)
        if np.any(mask):
            acc = float(np.mean(y_true[mask]))
            conf = float(np.mean(y_prob[mask]))
            ece += (np.sum(mask) / total) * abs(acc - conf)
    return float(ece)


def compute_calibration_bins(y_true: np.ndarray, y_prob: np.ndarray, n_bins: int = 10) -> list[CalibrationBin]:
    edges = np.linspace(0.0, 1.0, n_bins + 1)
    result: list[CalibrationBin] = []
    for i in range(n_bins):
        lo, hi = float(edges[i]), float(edges[i + 1])
        if i == n_bins - 1:
            mask = (y_prob >= lo) & (y_prob <= hi)
        else:
            mask = (y_prob >= lo) & (y_prob < hi)
        cnt = int(np.sum(mask))
        result.append(
            CalibrationBin(
                bin_index=i,
                bin_lower=round(lo, 4),
                bin_upper=round(hi, 4),
                count=cnt,
                mean_pred=float(np.mean(y_prob[mask])) if cnt > 0 else None,
                empirical_rate=float(np.mean(y_true[mask])) if cnt > 0 else None,
            )
        )
    return result


def match_clustered_bootstrap_ci(
    match_ids: Sequence[str],
    y_true: np.ndarray,
    p_model: np.ndarray,
    p_base: np.ndarray,
    n_resamples: int = 1000,
    seed: int = 42,
) -> BootstrapCI:
    """
    Compute 95% match-clustered bootstrap confidence intervals for
    delta_brier = baseline_brier - model_brier and
    delta_log_loss = baseline_log_loss - model_log_loss.
    """
    if len(match_ids) == 0:
        return BootstrapCI(
            n_resamples=n_resamples,
            seed=seed,
            delta_brier_mean=0.0,
            delta_brier_ci_low=0.0,
            delta_brier_ci_high=0.0,
            delta_log_loss_mean=0.0,
            delta_log_loss_ci_low=0.0,
            delta_log_loss_ci_high=0.0,
        )

    clusters: dict[str, list[int]] = {}
    for i, mid in enumerate(match_ids):
        clusters.setdefault(str(mid), []).append(i)
    ordered_keys = sorted(clusters.keys())
    cluster_indices = [np.array(clusters[k], dtype=np.int64) for k in ordered_keys]
    n_clusters = len(cluster_indices)

    rng = np.random.default_rng(seed)
    delta_briers = np.empty(n_resamples, dtype=np.float64)
    delta_lls = np.empty(n_resamples, dtype=np.float64)

    for b in range(n_resamples):
        sampled = rng.integers(0, n_clusters, size=n_clusters)
        idx = np.concatenate([cluster_indices[c] for c in sampled])
        yt = y_true[idx]
        pm = p_model[idx]
        pb = p_base[idx]
        delta_briers[b] = compute_brier(yt, pb) - compute_brier(yt, pm)
        delta_lls[b] = compute_log_loss(yt, pb) - compute_log_loss(yt, pm)

    bs_low, bs_high = np.percentile(delta_briers, [2.5, 97.5])
    ll_low, ll_high = np.percentile(delta_lls, [2.5, 97.5])
    return BootstrapCI(
        n_resamples=n_resamples,
        seed=seed,
        delta_brier_mean=float(np.mean(delta_briers)),
        delta_brier_ci_low=float(bs_low),
        delta_brier_ci_high=float(bs_high),
        delta_log_loss_mean=float(np.mean(delta_lls)),
        delta_log_loss_ci_low=float(ll_low),
        delta_log_loss_ci_high=float(ll_high),
    )


def evaluate_promotion_gates(
    snapshots: Sequence[dict[str, Any]],
    model_probs: np.ndarray,
    format_name: str,
    min_test_matches: int = 100,
    min_test_snapshots: int = 2000,
    n_bootstrap: int = 1000,
    seed: int = 42,
) -> tuple[FormatEvaluation, PromotionGateReport]:
    """Evaluate a format's untouched test snapshots against all mandatory Phase 17-02 gates."""
    fmt = format_name.upper()
    y_true = np.array([s["label"] for s in snapshots], dtype=np.float64)
    p_model = np.asarray(model_probs, dtype=np.float64)
    p_base = np.array([stage1_heuristic_win_prob(s["state"]) for s in snapshots], dtype=np.float64)
    match_ids = [str(s["match_id"]) for s in snapshots]

    m_brier = compute_brier(y_true, p_model)
    m_ll = compute_log_loss(y_true, p_model)
    m_ece = compute_ece(y_true, p_model)

    b_brier = compute_brier(y_true, p_base)
    b_ll = compute_log_loss(y_true, p_base)
    b_ece = compute_ece(y_true, p_base)

    match_count = len(set(match_ids))
    sample_count = len(snapshots)

    meets_eligibility = (match_count >= min_test_matches) and (sample_count >= min_test_snapshots)
    brier_rel = ((b_brier - m_brier) / b_brier) if b_brier > 0 else 0.0
    ll_rel = ((b_ll - m_ll) / b_ll) if b_ll > 0 else 0.0

    passes_brier = m_brier <= (0.95 * b_brier)
    passes_ll = m_ll <= (0.95 * b_ll)
    passes_ece = (m_ece <= 0.05) and (m_ece <= b_ece)

    ci = match_clustered_bootstrap_ci(
        match_ids=match_ids,
        y_true=y_true,
        p_model=p_model,
        p_base=p_base,
        n_resamples=n_bootstrap,
        seed=seed,
    )
    passes_ci = (ci.delta_brier_ci_low > 0.0) and (ci.delta_log_loss_ci_low > 0.0)

    failed_gates: list[str] = []
    if not meets_eligibility:
        failed_gates.append("INSUFFICIENT_COVERAGE")
    if not passes_brier:
        failed_gates.append("BRIER_RELATIVE_IMPROVEMENT")
    if not passes_ll:
        failed_gates.append("LOG_LOSS_RELATIVE_IMPROVEMENT")
    if m_ece > 0.05:
        failed_gates.append("ECE_THRESHOLD")
    if m_ece > b_ece:
        failed_gates.append("ECE_VS_BASELINE")
    if ci.delta_brier_ci_low <= 0.0:
        failed_gates.append("BOOTSTRAP_CI_BRIER")
    if ci.delta_log_loss_ci_low <= 0.0:
        failed_gates.append("BOOTSTRAP_CI_LOG_LOSS")

    passes_all = len(failed_gates) == 0
    cal_bins = compute_calibration_bins(y_true, p_model, n_bins=10)

    eval_obj = FormatEvaluation(
        format=fmt,
        sample_count=sample_count,
        match_count=match_count,
        model_brier=m_brier,
        model_log_loss=m_ll,
        model_ece=m_ece,
        baseline_brier=b_brier,
        baseline_log_loss=b_ll,
        baseline_ece=b_ece,
        beats_baseline=passes_all,
    )
    gate_report = PromotionGateReport(
        format=fmt,
        status="OK" if meets_eligibility else "INSUFFICIENT_DATA",
        match_count=match_count,
        sample_count=sample_count,
        meets_eligibility=meets_eligibility,
        brier_relative_improvement=float(brier_rel),
        log_loss_relative_improvement=float(ll_rel),
        passes_brier_gate=passes_brier,
        passes_log_loss_gate=passes_ll,
        passes_ece_gate=passes_ece,
        passes_ci_gate=passes_ci,
        passes_all_gates=passes_all,
        failed_gates=failed_gates,
        bootstrap_ci=ci,
        calibration_bins=cal_bins,
    )
    return eval_obj, gate_report


def render_calibration_svg(
    format_name: str,
    calibration_bins: Sequence[CalibrationBin],
    ece: float,
    output_path: Path,
) -> Path:
    """Render a deterministic SVG reliability diagram with per-bin sample counts."""
    width, height = 560, 420
    pad_l, pad_r, pad_t, pad_b = 60, 30, 50, 60
    plot_w = width - pad_l - pad_r
    plot_h = height - pad_t - pad_b

    def sx(val: float) -> float:
        return pad_l + val * plot_w

    def sy(val: float) -> float:
        return pad_t + (1.0 - val) * plot_h

    points = [
        (b.mean_pred, b.empirical_rate, b.count)
        for b in calibration_bins
        if b.count > 0 and b.mean_pred is not None and b.empirical_rate is not None
    ]
    poly_str = " ".join(f"{sx(x):.1f},{sy(y):.1f}" for x, y, _ in points)

    lines = [
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{width}" height="{height}" viewBox="0 0 {width} {height}">',
        '<rect width="100%" height="100%" fill="#ffffff"/>',
        f'<text x="{width / 2:.0f}" y="26" text-anchor="middle" font-family="sans-serif" font-size="14" font-weight="bold">Calibration Reliability - {format_name} (ECE={ece:.4f})</text>',
        f'<rect x="{pad_l}" y="{pad_t}" width="{plot_w}" height="{plot_h}" fill="#f8fafc" stroke="#cbd5e1"/>',
        f'<line x1="{sx(0):.1f}" y1="{sy(0):.1f}" x2="{sx(1):.1f}" y2="{sy(1):.1f}" stroke="#94a3b8" stroke-dasharray="5,5"/>',
    ]
    if poly_str:
        lines.append(f'<polyline fill="none" stroke="#0f766e" stroke-width="2.5" points="{poly_str}"/>')
    for x, y, cnt in points:
        cx, cy = sx(x), sy(y)
        lines.append(f'<circle cx="{cx:.1f}" cy="{cy:.1f}" r="4.5" fill="#0f766e"/>')
        lines.append(f'<text x="{cx:.1f}" y="{cy - 8:.1f}" text-anchor="middle" font-family="sans-serif" font-size="10" fill="#334155">n={cnt}</text>')
    lines.append(f'<text x="{pad_l + plot_w / 2:.1f}" y="{height - 16}" text-anchor="middle" font-family="sans-serif" font-size="12">Mean Predicted Probability</text>')
    lines.append(f'<text x="18" y="{pad_t + plot_h / 2:.1f}" text-anchor="middle" font-family="sans-serif" font-size="12" transform="rotate(-90 18 {pad_t + plot_h / 2:.1f})">Empirical Win Rate</text>')
    lines.append("</svg>")

    output_path.write_text("\n".join(lines), encoding="utf-8")
    return output_path


def evaluate_by_format(
    snapshots: Sequence[dict[str, Any]],
    model_probs: np.ndarray,
) -> list[FormatEvaluation]:
    results: list[FormatEvaluation] = []
    formats = sorted({str(s["format"]).upper() for s in snapshots})
    for fmt in formats:
        idx = [i for i, s in enumerate(snapshots) if str(s["format"]).upper() == fmt]
        if not idx:
            continue
        y_true = np.array([snapshots[i]["label"] for i in idx], dtype=np.float64)
        p_model = np.asarray(model_probs[idx], dtype=np.float64)
        p_base = np.array([stage1_heuristic_win_prob(snapshots[i]["state"]) for i in idx], dtype=np.float64)

        m_brier = compute_brier(y_true, p_model)
        m_ll = compute_log_loss(y_true, p_model)
        m_ece = compute_ece(y_true, p_model)

        b_brier = compute_brier(y_true, p_base)
        b_ll = compute_log_loss(y_true, p_base)
        b_ece = compute_ece(y_true, p_base)

        beats = (m_brier <= b_brier) and (m_ll <= b_ll)
        match_count = len({snapshots[i]["match_id"] for i in idx})
        results.append(
            FormatEvaluation(
                format=fmt,
                sample_count=len(idx),
                match_count=match_count,
                model_brier=m_brier,
                model_log_loss=m_ll,
                model_ece=m_ece,
                baseline_brier=b_brier,
                baseline_log_loss=b_ll,
                baseline_ece=b_ece,
                beats_baseline=beats,
            )
        )
    return results
