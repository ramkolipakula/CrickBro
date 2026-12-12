"""Evaluation metrics (Brier score, log loss, 10-bin ECE) and Stage 1 heuristic baseline."""

from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Any, Sequence

import numpy as np

from crickbro_ml.features import PointInTimeState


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
