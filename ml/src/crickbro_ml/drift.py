"""PSI drift monitoring and paired settled-match evaluation diagnostics (Phase 20-B)."""

from __future__ import annotations

import math
from dataclasses import asdict, dataclass
from typing import Any, Sequence

import numpy as np

from crickbro_ml.evaluate import compute_brier, compute_ece, compute_log_loss

PSI_STABLE_THRESHOLD = 0.10
PSI_INVESTIGATION_THRESHOLD = 0.20
DEFAULT_MIN_DRIFT_SAMPLES = 100
DEFAULT_MIN_SETTLED_SAMPLES = 30
PSI_EPSILON = 1e-6


@dataclass(frozen=True)
class FeatureDriftResult:
    feature_name: str
    psi: float | None
    status: str  # "STABLE" | "MODERATE_SHIFT" | "INVESTIGATION_REQUIRED" | "INSUFFICIENT_DATA"
    bin_edges: list[float]
    reference_proportions: list[float]
    current_proportions: list[float]


@dataclass(frozen=True)
class SettledOutcomeSummary:
    metric_family: str
    status: str  # "OK" | "INSUFFICIENT_DATA"
    sample_count: int
    metrics: dict[str, float]
    note: str


@dataclass(frozen=True)
class DriftEvaluationReport:
    slot_key: str
    model_version: str | None
    status: str  # "STABLE" | "MODERATE_SHIFT" | "INVESTIGATION_REQUIRED" | "INSUFFICIENT_DATA"
    investigation_required: bool
    auto_demote: bool
    sample_count: int
    min_sample_count: int
    max_psi: float | None
    features: list[FeatureDriftResult]
    settled_performance: SettledOutcomeSummary | None
    reason: str | None = None

    def to_dict(self) -> dict[str, Any]:
        return asdict(self)


def _validate_finite_1d(values: Sequence[float], label: str) -> np.ndarray:
    arr = np.asarray(list(values), dtype=np.float64)
    if arr.ndim != 1 or arr.size == 0:
        raise ValueError(f"{label} must be a non-empty 1D numeric sequence.")
    if not np.all(np.isfinite(arr)):
        raise ValueError(f"{label} contains non-finite (NaN/Inf) values.")
    return arr


def build_reference_bins(
    values: Sequence[float],
    *,
    n_bins: int = 10,
    fixed_probability_grid: bool = False,
) -> tuple[list[float], list[float]]:
    """
    Build monotonic outer-unbounded bin edges [-inf, ..., +inf] and normalized
    reference bin proportions from a reference feature or prediction window.
    """
    if n_bins < 2:
        raise ValueError("n_bins must be >= 2.")
    arr = _validate_finite_1d(values, "reference values")
    if fixed_probability_grid:
        interior = [round(i / float(n_bins), 6) for i in range(1, n_bins)]
    else:
        raw_quantiles = np.quantile(arr, np.linspace(0.0, 1.0, n_bins + 1))[1:-1]
        interior = sorted({float(x) for x in raw_quantiles})
        if not interior:
            interior = [float(arr[0])]
    edges = [-math.inf, *interior, math.inf]
    counts, _ = np.histogram(arr, bins=np.asarray(edges, dtype=np.float64))
    total = float(np.sum(counts))
    if total <= 0:
        raise ValueError("Reference bin counts sum to zero.")
    props = (counts.astype(np.float64) / total).tolist()
    edges_serializable = [
        -1e18 if math.isinf(e) and e < 0 else (1e18 if math.isinf(e) and e > 0 else float(e))
        for e in edges
    ]
    return edges_serializable, [round(float(p), 8) for p in props]


def classify_psi(psi: float) -> str:
    if psi < PSI_STABLE_THRESHOLD:
        return "STABLE"
    if psi <= PSI_INVESTIGATION_THRESHOLD:
        return "MODERATE_SHIFT"
    return "INVESTIGATION_REQUIRED"


def compute_psi(
    reference_proportions: Sequence[float],
    current_values: Sequence[float],
    bin_edges: Sequence[float],
    *,
    epsilon: float = PSI_EPSILON,
) -> tuple[float, list[float], list[float]]:
    """
    Compute smoothed Population Stability Index (PSI) between reference proportions
    and a current numeric sample over fixed bin_edges.
    """
    if epsilon <= 0 or not math.isfinite(epsilon):
        raise ValueError("epsilon must be finite and positive.")
    ref = np.asarray(list(reference_proportions), dtype=np.float64)
    edges = np.asarray(list(bin_edges), dtype=np.float64)
    if edges.ndim != 1 or edges.size < 3:
        raise ValueError("bin_edges must contain at least 3 edges (>= 2 bins).")
    if np.any(np.isnan(edges)) or not np.all(np.diff(edges) > 0):
        raise ValueError("bin_edges must be strictly increasing without NaN.")
    if ref.ndim != 1 or ref.size != edges.size - 1:
        raise ValueError("reference_proportions length must equal len(bin_edges) - 1.")
    if not np.all(np.isfinite(ref)) or np.any(ref < 0.0) or float(np.sum(ref)) <= 0.0:
        raise ValueError("reference_proportions must be finite, non-negative, and sum > 0.")

    cur_arr = _validate_finite_1d(current_values, "current_values")
    # Expand outer bins smoothly if serialized finite sentinels were used so no value is dropped
    eval_edges = edges.copy()
    eval_edges[0] = -math.inf
    eval_edges[-1] = math.inf
    counts, _ = np.histogram(cur_arr, bins=eval_edges)
    raw_cur_props = counts.astype(np.float64) / float(cur_arr.size)

    p = np.maximum(ref / float(np.sum(ref)), epsilon)
    p = p / float(np.sum(p))
    q = np.maximum(raw_cur_props, epsilon)
    q = q / float(np.sum(q))

    psi = float(np.sum((q - p) * np.log(q / p)))
    return round(max(0.0, psi), 6), [round(float(x), 8) for x in p], [round(float(x), 8) for x in q]


def _evaluate_settled_outcomes(
    metric_family: str,
    y_true: Sequence[float],
    y_pred: Sequence[float],
    *,
    min_settled_samples: int = DEFAULT_MIN_SETTLED_SAMPLES,
    interval_low: Sequence[float] | None = None,
    interval_high: Sequence[float] | None = None,
) -> SettledOutcomeSummary:
    if (interval_low is None) != (interval_high is None):
        raise ValueError("settled_interval_low and settled_interval_high must be supplied together.")
    yt = _validate_finite_1d(y_true, "settled y_true")
    yp = _validate_finite_1d(y_pred, "settled y_pred")
    if yt.size != yp.size:
        raise ValueError("settled y_true and y_pred must have equal length.")
    if interval_low is not None and interval_high is not None:
        lo = _validate_finite_1d(interval_low, "interval_low")
        hi = _validate_finite_1d(interval_high, "interval_high")
        if lo.size != yt.size or hi.size != yt.size:
            raise ValueError("interval_low/interval_high length must match settled y_true.")
        if np.any(lo > hi):
            raise ValueError("interval_low must not exceed interval_high.")
    else:
        lo = None
        hi = None

    fam = metric_family.strip().lower()
    if fam == "win_probability":
        if not np.all((yt == 0.0) | (yt == 1.0)):
            raise ValueError("win_probability settled_y_true must contain only binary targets (0 or 1).")
        if np.any((yp < 0.0) | (yp > 1.0)):
            raise ValueError("win_probability settled_y_pred probabilities must lie in [0.0, 1.0].")

    if yt.size < min_settled_samples:
        return SettledOutcomeSummary(
            metric_family=fam,
            status="INSUFFICIENT_DATA",
            sample_count=int(yt.size),
            metrics={},
            note=f"Insufficient settled observations ({yt.size} < min {min_settled_samples}) for performance check.",
        )

    if fam == "win_probability":
        clipped_p = np.clip(yp, 0.01, 0.99)
        metrics = {
            "brier_score": round(compute_brier(yt, clipped_p), 6),
            "log_loss": round(compute_log_loss(yt, clipped_p), 6),
            "ece": round(compute_ece(yt, clipped_p), 6),
        }
        return SettledOutcomeSummary(
            metric_family="win_probability",
            status="OK",
            sample_count=int(yt.size),
            metrics=metrics,
            note="Rolling settled-match evaluation paired with PSI drift diagnostics.",
        )

    mae = float(np.mean(np.abs(yt - yp)))
    rmse = float(math.sqrt(float(np.mean((yt - yp) ** 2))))
    metrics = {"mae": round(mae, 6), "rmse": round(rmse, 6)}
    if lo is not None and hi is not None:
        cov = float(np.mean((yt >= lo) & (yt <= hi)))
        metrics["interval_coverage_80"] = round(cov, 6)

    return SettledOutcomeSummary(
        metric_family=fam,
        status="OK",
        sample_count=int(yt.size),
        metrics=metrics,
        note="Rolling settled-outcome accuracy paired with PSI drift diagnostics.",
    )


def evaluate_slot_drift(
    *,
    slot_key: str,
    model_version: str | None,
    metric_family: str,
    reference_bins: dict[str, dict[str, Sequence[float]]],
    current_features: dict[str, Sequence[float]],
    min_samples: int = DEFAULT_MIN_DRIFT_SAMPLES,
    min_settled_samples: int = DEFAULT_MIN_SETTLED_SAMPLES,
    settled_y_true: Sequence[float] | None = None,
    settled_y_pred: Sequence[float] | None = None,
    settled_interval_low: Sequence[float] | None = None,
    settled_interval_high: Sequence[float] | None = None,
) -> DriftEvaluationReport:
    """
    Evaluate PSI drift across ALL required reference feature/score distributions.
    Missing required features or sample_count < min_samples (default 100) fail safe
    with INSUFFICIENT_DATA. Half-paired settled inputs raise ValueError.
    PSI > 0.20 flags INVESTIGATION_REQUIRED with auto_demote=False (never demotes automatically).
    """
    if min_samples < 1:
        raise ValueError("min_samples must be >= 1.")
    if min_settled_samples < 1:
        raise ValueError("min_settled_samples must be >= 1.")
    if (settled_y_true is None) != (settled_y_pred is None):
        raise ValueError("Both settled_y_true and settled_y_pred must be supplied together as paired observations.")

    if not reference_bins:
        return DriftEvaluationReport(
            slot_key=slot_key,
            model_version=model_version,
            status="INSUFFICIENT_DATA",
            investigation_required=False,
            auto_demote=False,
            sample_count=0,
            min_sample_count=min_samples,
            max_psi=None,
            features=[],
            settled_performance=None,
            reason="Missing reference baseline bin distributions.",
        )

    missing_names = sorted(name for name in reference_bins if name not in current_features)
    if missing_names:
        return DriftEvaluationReport(
            slot_key=slot_key,
            model_version=model_version,
            status="INSUFFICIENT_DATA",
            investigation_required=False,
            auto_demote=False,
            sample_count=0,
            min_sample_count=min_samples,
            max_psi=None,
            features=[],
            settled_performance=None,
            reason=f"Missing required drift feature(s): {', '.join(missing_names)}.",
        )

    matched_names = list(reference_bins.keys())
    sample_count = min(len(current_features[name]) for name in matched_names)
    if sample_count < min_samples:
        return DriftEvaluationReport(
            slot_key=slot_key,
            model_version=model_version,
            status="INSUFFICIENT_DATA",
            investigation_required=False,
            auto_demote=False,
            sample_count=sample_count,
            min_sample_count=min_samples,
            max_psi=None,
            features=[],
            settled_performance=None,
            reason=f"Insufficient sample count ({sample_count} < min {min_samples}) for reliable PSI.",
        )

    feature_results: list[FeatureDriftResult] = []
    for name in matched_names:
        ref_spec = reference_bins[name]
        psi_val, ref_p, cur_p = compute_psi(
            ref_spec["proportions"],
            current_features[name],
            ref_spec["bin_edges"],
        )
        feat_status = classify_psi(psi_val)
        feature_results.append(
            FeatureDriftResult(
                feature_name=name,
                psi=psi_val,
                status=feat_status,
                bin_edges=[float(e) for e in ref_spec["bin_edges"]],
                reference_proportions=ref_p,
                current_proportions=cur_p,
            )
        )

    max_psi = max((f.psi or 0.0) for f in feature_results)
    overall_status = classify_psi(max_psi)
    investigation_required = overall_status == "INVESTIGATION_REQUIRED"

    settled_summary: SettledOutcomeSummary | None = None
    if settled_y_true is not None and settled_y_pred is not None:
        settled_summary = _evaluate_settled_outcomes(
            metric_family,
            settled_y_true,
            settled_y_pred,
            min_settled_samples=min_settled_samples,
            interval_low=settled_interval_low,
            interval_high=settled_interval_high,
        )

    reason = (
        f"PSI={max_psi:.4f} exceeds {PSI_INVESTIGATION_THRESHOLD:.2f}; manual investigation required (model remains active)."
        if investigation_required
        else None
    )

    return DriftEvaluationReport(
        slot_key=slot_key,
        model_version=model_version,
        status=overall_status,
        investigation_required=investigation_required,
        auto_demote=False,
        sample_count=sample_count,
        min_sample_count=min_samples,
        max_psi=round(max_psi, 6),
        features=feature_results,
        settled_performance=settled_summary,
        reason=reason,
    )
