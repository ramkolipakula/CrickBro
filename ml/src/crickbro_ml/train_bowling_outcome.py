"""Phase 18-02: Observational Tactical Outcome Prediction (expected runs & wicket probability in over k)."""

from __future__ import annotations

import hashlib
import json
import math
import os
import shutil
import tempfile
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Sequence

import joblib
import numpy as np
from sklearn.calibration import CalibratedClassifierCV
from sklearn.ensemble import HistGradientBoostingClassifier, HistGradientBoostingRegressor
from sklearn.frozen import FrozenEstimator
from sklearn.linear_model import LogisticRegression, Ridge
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

from crickbro_ml.bowling_features import (
    BOWLING_OUTCOME_FEATURE_NAMES,
    BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION,
)
from crickbro_ml.evaluate import compute_brier, compute_ece, compute_log_loss
from crickbro_ml.splits import chronological_match_split_by_format

BOWLING_OUTCOME_MODEL_NAME = "bowling_tactical_outcome"
PREDICTION_TYPE_OUTCOME = "OBSERVATIONAL_TACTICAL_OUTCOME"
SELECTION_BIAS_DISCLAIMER = (
    "Conditional observational estimates trained exclusively on historically selected bowlers. "
    "Historical selections are non-randomized (driven by captain decisions, conditions, and availability); "
    "comparing candidates does not establish counterfactual or causal superiority."
)
SELECTION_BIAS_NOTES: tuple[str, ...] = (
    "Historical bowling selections are not randomized.",
    "Selection depends on captain decisions, match conditions, bowler availability, and contextual factors.",
    "Predictions are conditional observational estimates.",
    "Comparing two candidate bowlers does not establish which would perform better if selected.",
)
DEFAULT_MIN_TEST_MATCHES = 50
DEFAULT_MIN_TEST_OVERS = 500
DEFAULT_MIN_PHASE_OVERS = 20


@dataclass(frozen=True)
class BowlingOutcomeConfig:
    random_seed: int = 42
    train_ratio: float = 0.70
    val_ratio: float = 0.15
    min_test_matches: int = DEFAULT_MIN_TEST_MATCHES
    min_test_overs: int = DEFAULT_MIN_TEST_OVERS
    min_phase_overs: int = DEFAULT_MIN_PHASE_OVERS


@dataclass(frozen=True)
class BowlingOutcomeApproval:
    approved: bool = False
    approved_by: str | None = None
    approval_reason: str | None = None

    def is_valid(self) -> bool:
        return (
            self.approved is True
            and bool(self.approved_by and self.approved_by.strip())
            and bool(self.approval_reason and self.approval_reason.strip())
        )


@dataclass(frozen=True)
class BowlingOutcomeGateReport:
    format: str
    passes_coverage_gate: bool
    passes_phase_support_gate: bool
    passes_runs_baseline_gate: bool
    passes_wicket_baseline_gate: bool
    passes_evaluation_completeness: bool
    passes_artifact_integrity: bool
    passes_all_gates: bool
    failed_gates: list[str]


@dataclass(frozen=True)
class PhaseOutcomeMetrics:
    phase: str
    over_count: int
    runs_mae: float
    runs_rmse: float
    runs_residual_q80: float
    baseline_runs_mae: float
    baseline_runs_rmse: float
    wicket_brier: float
    wicket_log_loss: float
    wicket_ece: float
    wicket_residual_q80: float
    baseline_wicket_brier: float
    baseline_wicket_log_loss: float
    baseline_wicket_ece: float


@dataclass(frozen=True)
class BowlingOutcomeEvaluation:
    format: str
    prediction_type: str
    disclaimer: str
    selection_bias_notes: list[str]
    training_over_count: int
    match_count: int
    over_count: int
    runs_algorithm: str
    wicket_algorithm: str
    runs_mae: float
    runs_rmse: float
    runs_residual_q80: float
    baseline_runs_mae: float
    baseline_runs_rmse: float
    wicket_brier: float
    wicket_log_loss: float
    wicket_ece: float
    wicket_residual_q80: float
    baseline_wicket_brier: float
    baseline_wicket_log_loss: float
    baseline_wicket_ece: float
    beats_runs_baseline: bool
    beats_wicket_baseline: bool
    by_phase: list[PhaseOutcomeMetrics]


@dataclass(frozen=True)
class BowlingOutcomeResult:
    format: str
    status: str  # "OK" | "INSUFFICIENT_DATA" | "HEURISTIC_ONLY"
    prediction_type: str
    reason: str
    split_counts: dict[str, dict[str, int]]
    evaluation: BowlingOutcomeEvaluation | None
    gate_report: BowlingOutcomeGateReport | None
    artifact_path: Path | None
    sha256_checksum: str | None
    promoted: bool


def _compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _mae(y_true: np.ndarray, y_pred: np.ndarray) -> float:
    return float(np.mean(np.abs(y_true - y_pred)))


def _rmse(y_true: np.ndarray, y_pred: np.ndarray) -> float:
    return float(math.sqrt(float(np.mean((y_true - y_pred) ** 2))))


def _fit_train_only_phase_baselines(train_snaps: Sequence[dict[str, Any]]) -> dict[str, tuple[float, float]]:
    """Fit Stage 1 empirical phase mean-runs and wicket-rate baselines exclusively on training data."""
    all_runs = [float(s["realized_runs_conceded"]) for s in train_snaps]
    all_wkts = [float(s["wicket_taken_in_over"]) for s in train_snaps]
    global_runs = float(np.mean(all_runs)) if all_runs else 0.0
    global_wkt = float(np.clip(np.mean(all_wkts) if all_wkts else 0.05, 0.01, 0.99))

    baselines: dict[str, tuple[float, float]] = {"__GLOBAL__": (global_runs, global_wkt)}
    for ph in ("POWERPLAY", "MIDDLE", "DEATH"):
        ph_snaps = [s for s in train_snaps if str(s.get("phase")) == ph]
        if ph_snaps:
            m_r = float(np.mean([float(s["realized_runs_conceded"]) for s in ph_snaps]))
            m_w = float(np.clip(np.mean([float(s["wicket_taken_in_over"]) for s in ph_snaps]), 0.01, 0.99))
            baselines[ph] = (m_r, m_w)
    return baselines


def verify_bowling_outcome_bundle(
    artifact_dir: Path,
    expected_model_sha256: str | None = None,
    require_checksum: bool = True,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Fail-closed verification of staged/published tactical outcome artifacts."""
    artifact_path = artifact_dir / "model.joblib"
    manifest_path = artifact_dir / "manifest.json"
    resolved_dir = artifact_dir.resolve(strict=False)
    for core_file in (artifact_path, manifest_path):
        if core_file.is_symlink() or not core_file.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {core_file.name}")
    if not artifact_path.exists():
        raise FileNotFoundError(f"Missing bowling outcome artifact: {artifact_path}")
    if require_checksum and (not expected_model_sha256 or not expected_model_sha256.strip()):
        raise ValueError("Expected bowling outcome SHA-256 checksum is required.")
    if not manifest_path.exists():
        raise ValueError(f"Missing manifest.json in {artifact_dir}")

    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except Exception as exc:
        raise ValueError(f"Malformed manifest.json in {artifact_dir}: {exc}") from exc
    if not isinstance(manifest, dict):
        raise ValueError("manifest.json must be a JSON object.")

    actual_sha = _compute_sha256(artifact_path)
    if expected_model_sha256 is not None and actual_sha != expected_model_sha256.strip().lower():
        raise ValueError(f"Artifact checksum mismatch: expected {expected_model_sha256}, got {actual_sha}")

    manifest_sha = str(manifest.get("sha256_checksum") or "").strip().lower()
    if manifest_sha != actual_sha:
        raise ValueError(f"Manifest sha256_checksum mismatch: manifest={manifest_sha}, actual={actual_sha}")

    checksums = manifest.get("artifact_checksums")
    if not isinstance(checksums, dict) or "model.joblib" not in checksums:
        raise ValueError("manifest.json missing required artifact_checksums['model.joblib'].")
    for rel_name, expected_hex in checksums.items():
        if not isinstance(rel_name, str) or Path(rel_name).name != rel_name:
            raise ValueError(f"Invalid artifact_checksums filename: {rel_name}")
        target = artifact_dir / rel_name
        if target.is_symlink() or not target.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {rel_name}")
        if not target.exists():
            raise ValueError(f"Missing artifact file listed in manifest: {target}")
        if _compute_sha256(target) != str(expected_hex).strip().lower():
            raise ValueError(f"Checksum mismatch for {rel_name}")

    if manifest.get("feature_schema_version") != BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in manifest.json")
    if manifest.get("prediction_type") != PREDICTION_TYPE_OUTCOME:
        raise ValueError("Incompatible prediction_type in manifest.json")

    bundle = joblib.load(artifact_path)
    if bundle.get("feature_schema_version") != BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in model.joblib")
    if bundle.get("version") != manifest.get("version"):
        raise ValueError("Manifest version mismatch against model.joblib")
    if bool(bundle.get("promoted")) != bool(manifest.get("promoted")):
        raise ValueError("Manifest promoted flag mismatch against model.joblib")

    return manifest, bundle


def evaluate_bowling_outcome_promotion_gates(
    evaluation: BowlingOutcomeEvaluation | None,
    min_test_matches: int = DEFAULT_MIN_TEST_MATCHES,
    min_test_overs: int = DEFAULT_MIN_TEST_OVERS,
    min_phase_overs: int = DEFAULT_MIN_PHASE_OVERS,
    artifact_dir: Path | None = None,
    expected_model_sha256: str | None = None,
) -> BowlingOutcomeGateReport:
    """Dedicated promotion-gate evaluator for Phase 18-02 tactical outcome models."""
    if evaluation is None:
        return BowlingOutcomeGateReport(
            format="UNKNOWN",
            passes_coverage_gate=False,
            passes_phase_support_gate=False,
            passes_runs_baseline_gate=False,
            passes_wicket_baseline_gate=False,
            passes_evaluation_completeness=False,
            passes_artifact_integrity=False,
            passes_all_gates=False,
            failed_gates=["MISSING_EVALUATION"],
        )

    failed: list[str] = []
    passes_cov = (evaluation.match_count >= min_test_matches) and (evaluation.over_count >= min_test_overs)
    if not passes_cov:
        failed.append("INSUFFICIENT_TOTAL_COVERAGE")

    phase_map = {p.phase: p.over_count for p in evaluation.by_phase}
    passes_phase = all(phase_map.get(ph, 0) >= min_phase_overs for ph in ("POWERPLAY", "MIDDLE", "DEATH"))
    if not passes_phase:
        failed.append("INSUFFICIENT_PHASE_SUPPORT")

    passes_runs = bool(evaluation.beats_runs_baseline)
    if not passes_runs:
        failed.append("RUNS_BASELINE_NOT_BEATEN")

    passes_wkt = bool(evaluation.beats_wicket_baseline)
    if not passes_wkt:
        failed.append("WICKET_BASELINE_NOT_BEATEN")

    passes_complete = (
        bool(evaluation.by_phase)
        and math.isfinite(evaluation.runs_mae)
        and math.isfinite(evaluation.runs_rmse)
        and math.isfinite(evaluation.runs_residual_q80)
        and math.isfinite(evaluation.wicket_brier)
        and math.isfinite(evaluation.wicket_log_loss)
        and math.isfinite(evaluation.wicket_ece)
        and math.isfinite(evaluation.wicket_residual_q80)
    )
    if not passes_complete:
        failed.append("INCOMPLETE_EVALUATION")

    passes_integrity = True
    if artifact_dir is not None:
        try:
            verify_bowling_outcome_bundle(artifact_dir, expected_model_sha256=expected_model_sha256, require_checksum=True)
        except Exception:
            passes_integrity = False
            failed.append("ARTIFACT_INTEGRITY_FAILED")

    return BowlingOutcomeGateReport(
        format=evaluation.format,
        passes_coverage_gate=passes_cov,
        passes_phase_support_gate=passes_phase,
        passes_runs_baseline_gate=passes_runs,
        passes_wicket_baseline_gate=passes_wkt,
        passes_evaluation_completeness=passes_complete,
        passes_artifact_integrity=passes_integrity,
        passes_all_gates=len(failed) == 0,
        failed_gates=failed,
    )


def train_bowling_outcome_pipelines(
    snapshots: Sequence[dict[str, Any]],
    artifacts_root: Path,
    version: str | None = None,
    config: BowlingOutcomeConfig | None = None,
    dataset_metadata: dict[str, Any] | None = None,
    promotion_approval: BowlingOutcomeApproval | None = None,
) -> dict[str, BowlingOutcomeResult]:
    """
    Train format-isolated (T20, ODI) observational tactical outcome models
    (expected runs conceded & wicket probability) using chronological match-grouped splits.
    TEST remains HEURISTIC_ONLY. Promoted remains False by default.
    """
    cfg = config or BowlingOutcomeConfig()
    resolved_version = version or datetime.now(timezone.utc).strftime("bo-%Y%m%dT%H%M%SZ")
    splits_by_format = chronological_match_split_by_format(
        snapshots,
        train_ratio=cfg.train_ratio,
        val_ratio=cfg.val_ratio,
    )

    results: dict[str, BowlingOutcomeResult] = {}
    for fmt in ("T20", "ODI"):
        split = splits_by_format.get(fmt)
        if split is None:
            results[fmt] = BowlingOutcomeResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_OUTCOME,
                reason=f"No eligible over-outcome snapshots available for format {fmt}.",
                split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
                evaluation=None,
                gate_report=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        counts = split.summary()
        test_matches = counts["test"]["matches"]
        test_overs = counts["test"]["snapshots"]
        if (
            not split.train
            or not split.validation
            or test_matches < cfg.min_test_matches
            or test_overs < cfg.min_test_overs
        ):
            results[fmt] = BowlingOutcomeResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_OUTCOME,
                reason=(
                    f"Untouched test split for {fmt} has {test_matches} matches (min {cfg.min_test_matches}) "
                    f"and {test_overs} overs (min {cfg.min_test_overs})."
                ),
                split_counts=counts,
                evaluation=None,
                gate_report=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        y_wkt_train = np.array([int(s["wicket_taken_in_over"]) for s in split.train], dtype=np.int64)
        if len(np.unique(y_wkt_train)) < 2:
            results[fmt] = BowlingOutcomeResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_OUTCOME,
                reason=f"Training wicket labels for {fmt} contain only a single class.",
                split_counts=counts,
                evaluation=None,
                gate_report=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        fmt_dir = artifacts_root / BOWLING_OUTCOME_MODEL_NAME / f"{resolved_version}-{fmt.lower()}"
        if fmt_dir.exists():
            raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")

        X_train = np.vstack([s["features"] for s in split.train])
        y_runs_train = np.array([float(s["realized_runs_conceded"]) for s in split.train], dtype=np.float64)
        X_val = np.vstack([s["features"] for s in split.validation])
        y_runs_val = np.array([float(s["realized_runs_conceded"]) for s in split.validation], dtype=np.float64)
        y_wkt_val = np.array([int(s["wicket_taken_in_over"]) for s in split.validation], dtype=np.int64)

        # 1. Runs Conceded Regressor (selected strictly on validation MAE)
        ridge = Pipeline([("scaler", StandardScaler()), ("reg", Ridge(alpha=1.0, random_state=cfg.random_seed))])
        ridge.fit(X_train, y_runs_train)
        ridge_mae = _mae(y_runs_val, np.maximum(0.0, ridge.predict(X_val)))

        hgb_reg = HistGradientBoostingRegressor(max_iter=100, max_depth=4, learning_rate=0.05, random_state=cfg.random_seed)
        hgb_reg.fit(X_train, y_runs_train)
        hgb_mae = _mae(y_runs_val, np.maximum(0.0, hgb_reg.predict(X_val)))

        if hgb_mae < ridge_mae:
            runs_model, runs_algo = hgb_reg, "HistGradientBoostingRegressor"
        else:
            runs_model, runs_algo = ridge, "StandardScaler+Ridge"

        # 2. Over Wicket Classifier (calibrated & selected strictly on validation log loss)
        lr_wkt = Pipeline([("scaler", StandardScaler()), ("clf", LogisticRegression(C=1.0, max_iter=1000, random_state=cfg.random_seed))])
        lr_wkt.fit(X_train, y_wkt_train)

        val_has_two = len(np.unique(y_wkt_val)) >= 2
        if val_has_two:
            lr_loss = compute_log_loss(y_wkt_val.astype(np.float64), np.clip(lr_wkt.predict_proba(X_val)[:, 1], 0.01, 0.99))
            base_hgb = HistGradientBoostingClassifier(max_iter=100, max_depth=4, learning_rate=0.05, random_state=cfg.random_seed)
            base_hgb.fit(X_train, y_wkt_train)
            cal_hgb = CalibratedClassifierCV(FrozenEstimator(base_hgb), method="sigmoid")
            cal_hgb.fit(X_val, y_wkt_val)
            hgb_loss = compute_log_loss(y_wkt_val.astype(np.float64), np.clip(cal_hgb.predict_proba(X_val)[:, 1], 0.01, 0.99))
            if hgb_loss < lr_loss:
                wkt_model, wkt_algo = cal_hgb, "HistGradientBoosting+SigmoidCalibration"
            else:
                wkt_model, wkt_algo = lr_wkt, "StandardScaler+LogisticRegression"
        else:
            wkt_model, wkt_algo = lr_wkt, "StandardScaler+LogisticRegression"

        # 3. Evaluate once on untouched chronological test split against train-only phase baselines
        X_test = np.vstack([s["features"] for s in split.test])
        y_runs_test = np.array([float(s["realized_runs_conceded"]) for s in split.test], dtype=np.float64)
        y_wkt_test = np.array([float(s["wicket_taken_in_over"]) for s in split.test], dtype=np.float64)

        pred_runs = np.maximum(0.0, runs_model.predict(X_test))
        pred_wkt = np.clip(wkt_model.predict_proba(X_test)[:, 1], 0.01, 0.99)

        phase_baselines = _fit_train_only_phase_baselines(split.train)
        base_runs = np.array([phase_baselines.get(str(s["phase"]), phase_baselines["__GLOBAL__"])[0] for s in split.test], dtype=np.float64)
        base_wkt = np.array([phase_baselines.get(str(s["phase"]), phase_baselines["__GLOBAL__"])[1] for s in split.test], dtype=np.float64)

        by_phase: list[PhaseOutcomeMetrics] = []
        for ph in ("POWERPLAY", "MIDDLE", "DEATH"):
            idx = [i for i, s in enumerate(split.test) if str(s["phase"]) == ph]
            if not idx:
                continue
            ph_runs_res = np.abs(y_runs_test[idx] - pred_runs[idx])
            ph_wkt_res = np.abs(y_wkt_test[idx] - pred_wkt[idx])
            by_phase.append(
                PhaseOutcomeMetrics(
                    phase=ph,
                    over_count=len(idx),
                    runs_mae=_mae(y_runs_test[idx], pred_runs[idx]),
                    runs_rmse=_rmse(y_runs_test[idx], pred_runs[idx]),
                    runs_residual_q80=float(np.percentile(ph_runs_res, 80)),
                    baseline_runs_mae=_mae(y_runs_test[idx], base_runs[idx]),
                    baseline_runs_rmse=_rmse(y_runs_test[idx], base_runs[idx]),
                    wicket_brier=compute_brier(y_wkt_test[idx], pred_wkt[idx]),
                    wicket_log_loss=compute_log_loss(y_wkt_test[idx], pred_wkt[idx]),
                    wicket_ece=compute_ece(y_wkt_test[idx], pred_wkt[idx]),
                    wicket_residual_q80=float(np.percentile(ph_wkt_res, 80)),
                    baseline_wicket_brier=compute_brier(y_wkt_test[idx], base_wkt[idx]),
                    baseline_wicket_log_loss=compute_log_loss(y_wkt_test[idx], base_wkt[idx]),
                    baseline_wicket_ece=compute_ece(y_wkt_test[idx], base_wkt[idx]),
                )
            )

        runs_mae = _mae(y_runs_test, pred_runs)
        runs_rmse = _rmse(y_runs_test, pred_runs)
        runs_q80 = float(np.percentile(np.abs(y_runs_test - pred_runs), 80))
        b_runs_mae = _mae(y_runs_test, base_runs)
        b_runs_rmse = _rmse(y_runs_test, base_runs)

        wkt_brier = compute_brier(y_wkt_test, pred_wkt)
        wkt_ll = compute_log_loss(y_wkt_test, pred_wkt)
        wkt_ece = compute_ece(y_wkt_test, pred_wkt)
        wkt_q80 = float(np.percentile(np.abs(y_wkt_test - pred_wkt), 80))
        b_wkt_brier = compute_brier(y_wkt_test, base_wkt)
        b_wkt_ll = compute_log_loss(y_wkt_test, base_wkt)
        b_wkt_ece = compute_ece(y_wkt_test, base_wkt)

        eval_obj = BowlingOutcomeEvaluation(
            format=fmt,
            prediction_type=PREDICTION_TYPE_OUTCOME,
            disclaimer=SELECTION_BIAS_DISCLAIMER,
            selection_bias_notes=list(SELECTION_BIAS_NOTES),
            training_over_count=counts["train"]["snapshots"],
            match_count=test_matches,
            over_count=test_overs,
            runs_algorithm=runs_algo,
            wicket_algorithm=wkt_algo,
            runs_mae=runs_mae,
            runs_rmse=runs_rmse,
            runs_residual_q80=runs_q80,
            baseline_runs_mae=b_runs_mae,
            baseline_runs_rmse=b_runs_rmse,
            wicket_brier=wkt_brier,
            wicket_log_loss=wkt_ll,
            wicket_ece=wkt_ece,
            wicket_residual_q80=wkt_q80,
            baseline_wicket_brier=b_wkt_brier,
            baseline_wicket_log_loss=b_wkt_ll,
            baseline_wicket_ece=b_wkt_ece,
            beats_runs_baseline=(runs_mae <= b_runs_mae) and (runs_rmse <= b_runs_rmse),
            beats_wicket_baseline=(wkt_brier <= b_wkt_brier) and (wkt_ll <= b_wkt_ll) and (wkt_ece <= b_wkt_ece),
            by_phase=by_phase,
        )

        gate_report = evaluate_bowling_outcome_promotion_gates(
            eval_obj,
            min_test_matches=cfg.min_test_matches,
            min_test_overs=cfg.min_test_overs,
            min_phase_overs=cfg.min_phase_overs,
        )
        has_valid_approval = promotion_approval is not None and promotion_approval.is_valid()
        promoted = bool(gate_report.passes_all_gates and has_valid_approval)
        if promoted:
            reason = f"All Phase 18-02 gates passed and explicit promotion approved by {promotion_approval.approved_by}."
        elif not gate_report.passes_all_gates:
            reason = f"Rejected: failed gates {gate_report.failed_gates}; Stage 1 fallback retained."
        else:
            reason = "All Phase 18-02 gates passed, but explicit BowlingOutcomeApproval is missing or invalid; promoted=False."

        fmt_dir.parent.mkdir(parents=True, exist_ok=True)
        staging_dir = Path(tempfile.mkdtemp(prefix=f".tmp-{fmt_dir.name}-", dir=fmt_dir.parent))
        try:
            artifact_stage = staging_dir / "model.joblib"
            joblib.dump(
                {
                    "runs_pipeline": runs_model,
                    "wicket_pipeline": wkt_model,
                    "format": fmt,
                    "prediction_type": PREDICTION_TYPE_OUTCOME,
                    "disclaimer": SELECTION_BIAS_DISCLAIMER,
                    "selection_bias_notes": list(SELECTION_BIAS_NOTES),
                    "feature_schema_version": BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION,
                    "feature_names": BOWLING_OUTCOME_FEATURE_NAMES,
                    "version": resolved_version,
                    "random_seed": cfg.random_seed,
                    "min_phase_overs": cfg.min_phase_overs,
                    "promoted": promoted,
                    "evaluation": asdict(eval_obj),
                    "gate_report": asdict(gate_report),
                },
                artifact_stage,
            )
            checksum = _compute_sha256(artifact_stage)
            manifest_stage = staging_dir / "manifest.json"
            manifest_stage.write_text(
                json.dumps(
                    {
                        "model_name": BOWLING_OUTCOME_MODEL_NAME,
                        "format": fmt,
                        "prediction_type": PREDICTION_TYPE_OUTCOME,
                        "disclaimer": SELECTION_BIAS_DISCLAIMER,
                        "selection_bias_notes": list(SELECTION_BIAS_NOTES),
                        "version": resolved_version,
                        "runs_algorithm": runs_algo,
                        "wicket_algorithm": wkt_algo,
                        "feature_schema_version": BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION,
                        "feature_names": list(BOWLING_OUTCOME_FEATURE_NAMES),
                        "training_config": asdict(cfg),
                        "dataset_metadata": dataset_metadata or {},
                        "split_counts": counts,
                        "sha256_checksum": checksum,
                        "artifact_checksums": {"model.joblib": checksum},
                        "promoted": promoted,
                        "promotion_reason": reason,
                        "promotion_approval": asdict(promotion_approval) if promotion_approval else None,
                        "gate_report": asdict(gate_report),
                        "evaluation": asdict(eval_obj),
                        "created_at_utc": datetime.now(timezone.utc).isoformat(),
                    },
                    indent=2,
                ),
                encoding="utf-8",
            )
            verify_bowling_outcome_bundle(staging_dir, expected_model_sha256=checksum, require_checksum=True)
            if fmt_dir.exists():
                raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")
            os.replace(staging_dir, fmt_dir)
        except Exception:
            shutil.rmtree(staging_dir, ignore_errors=True)
            raise

        artifact_path = fmt_dir / "model.joblib"
        results[fmt] = BowlingOutcomeResult(
            format=fmt,
            status="OK",
            prediction_type=PREDICTION_TYPE_OUTCOME,
            reason=reason,
            split_counts=counts,
            evaluation=eval_obj,
            gate_report=gate_report,
            artifact_path=artifact_path,
            sha256_checksum=checksum,
            promoted=promoted,
        )

    results["TEST"] = BowlingOutcomeResult(
        format="TEST",
        status="HEURISTIC_ONLY",
        prediction_type=PREDICTION_TYPE_OUTCOME,
        reason="Test cricket remains heuristic-only (Stage 1 BowlingAllocationPredictor).",
        split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
        evaluation=None,
        gate_report=None,
        artifact_path=None,
        sha256_checksum=None,
        promoted=False,
    )
    return results
