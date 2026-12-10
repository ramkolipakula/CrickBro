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


def stage1_heuristic_win_prob(state: PointInTimeState) -> float:
    """Reproduces Stage 1 WinProbabilityService transparent heuristic baseline in [0.01, 0.99]."""
    fmt = state.format.upper()
    if fmt == "TEST":
        effective_lead = state.prior_lead + state.runs
        z = (effective_lead / 140.0) - (state.wickets * 0.16)
        p = 1.0 / (1.0 + math.exp(-max(-10.0, min(10.0, z))))
        return float(max(0.01, min(0.99, p)))

    max_overs = state.max_overs or (50 if fmt == "ODI" else 20)
    max_balls = max(1, max_overs * 6)
    rem_balls = max(0, max_balls - state.legal_balls)
    wickets_rem = max(0, 10 - state.wickets)
    resource_rem = 0.55 * (rem_balls / max_balls) + 0.45 * (wickets_rem / 10.0)

    if state.target is not None and state.target > 0:
        runs_needed = max(0, state.target - state.runs)
        par_expected = state.target * resource_rem
        margin = (par_expected - runs_needed) / max(15.0, state.target * 0.25)
    else:
        crr = (state.runs * 6.0 / state.legal_balls) if state.legal_balls > 0 else (7.5 if fmt == "T20" else 5.2)
        par_rr = 8.0 if fmt == "T20" else 5.4
        margin = ((crr - par_rr) * 0.35) + ((wickets_rem - 5) * 0.12)

    p = 1.0 / (1.0 + math.exp(-max(-10.0, min(10.0, margin))))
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
