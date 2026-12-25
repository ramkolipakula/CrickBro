"""Reproducible Win Probability training, candidate selection, format-isolated pipelines, and artifact storage."""

from __future__ import annotations

import hashlib
import json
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
from sklearn.ensemble import HistGradientBoostingClassifier
from sklearn.frozen import FrozenEstimator
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

from crickbro_ml.evaluate import (
    FormatEvaluation,
    PromotionGateReport,
    clip_win_probabilities,
    compute_log_loss,
    evaluate_by_format,
    evaluate_promotion_gates,
    render_calibration_svg,
)
from crickbro_ml.features import (
    FEATURE_NAMES,
    FEATURE_SCHEMA_VERSION,
    DatasetOutcomeSummary,
    classify_competition_bucket,
)
from crickbro_ml.splits import ChronologicalSplit, chronological_match_split, chronological_match_split_by_format

MODEL_NAME = "win_probability"
DEFAULT_MIN_MATCHES = 30
DEFAULT_MIN_SNAPSHOTS = 300
DEFAULT_MIN_TEST_MATCHES = 100
DEFAULT_MIN_TEST_SNAPSHOTS = 2000


class InsufficientCoverageError(ValueError):
    """Raised when canonical archive coverage does not meet minimum training thresholds."""


@dataclass(frozen=True)
class TrainingConfig:
    random_seed: int = 42
    train_ratio: float = 0.70
    val_ratio: float = 0.15
    min_test_matches: int = DEFAULT_MIN_TEST_MATCHES
    min_test_snapshots: int = DEFAULT_MIN_TEST_SNAPSHOTS
    n_bootstrap: int = 1000
    candidate_algorithms: tuple[str, ...] = ("logistic_regression", "calibrated_hgb")


@dataclass(frozen=True)
class PromotionApproval:
    approved: bool = False
    approved_by: str | None = None
    approval_reason: str | None = None
    approved_at_utc: str | None = None

    def is_valid(self) -> bool:
        return (
            self.approved is True
            and bool(self.approved_by and self.approved_by.strip())
            and bool(self.approval_reason and self.approval_reason.strip())
        )


@dataclass(frozen=True)
class FormatPipelineResult:
    format: str
    status: str  # "OK" | "INSUFFICIENT_DATA" | "HEURISTIC_ONLY"
    reason: str
    algorithm: str | None
    split_counts: dict[str, dict[str, int]]
    evaluation: FormatEvaluation | None
    gate_report: PromotionGateReport | None
    competition_diagnostics: list[FormatEvaluation]
    artifact_path: Path | None
    evaluation_report_path: Path | None
    calibration_plot_path: Path | None
    sha256_checksum: str | None
    promoted: bool


@dataclass(frozen=True)
class TrainingResult:
    model_name: str
    version: str
    algorithm: str
    feature_schema_version: str
    artifact_path: Path
    sha256_checksum: str
    promoted: bool
    promotion_reason: str
    evaluations: list[FormatEvaluation]


def compute_file_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_artifact_bundle(
    artifact_dir: Path,
    expected_model_sha256: str | None = None,
    require_checksum: bool = True,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """
    Fail-closed verification of an immutable artifact directory:
    1. model.joblib and manifest.json must exist and parse cleanly.
    2. model.joblib SHA-256 must match expected_model_sha256 and manifest.sha256_checksum.
    3. Every file in manifest.artifact_checksums (including evaluation_report.json and
       calibration SVG when present) must exist and match its recorded SHA-256.
    4. manifest metadata (version, promoted, feature_schema_version) must match model.joblib.
    """
    artifact_path = artifact_dir / "model.joblib"
    manifest_path = artifact_dir / "manifest.json"
    resolved_dir = artifact_dir.resolve(strict=False)
    for core_file in (artifact_path, manifest_path):
        if core_file.is_symlink() or not core_file.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {core_file.name}")
    if not artifact_path.exists():
        raise FileNotFoundError(f"ML artifact not found: {artifact_path}")
    if require_checksum and (not expected_model_sha256 or not expected_model_sha256.strip()):
        raise ValueError("CRICKBRO_WP_SHA256 is required for fail-closed artifact integrity verification.")
    if not manifest_path.exists():
        raise ValueError(f"Missing manifest.json in artifact directory: {artifact_dir}")

    try:
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    except Exception as exc:
        raise ValueError(f"Malformed manifest.json in {artifact_dir}: {exc}") from exc
    if not isinstance(manifest, dict):
        raise ValueError("manifest.json must be a JSON object.")

    actual_model_sha = compute_file_sha256(artifact_path)
    if expected_model_sha256 is not None and actual_model_sha != expected_model_sha256.strip().lower():
        raise ValueError(f"Artifact checksum mismatch: expected {expected_model_sha256}, got {actual_model_sha}")

    manifest_model_sha = str(manifest.get("sha256_checksum") or "").strip().lower()
    if manifest_model_sha != actual_model_sha:
        raise ValueError(f"Manifest sha256_checksum mismatch: manifest={manifest_model_sha}, actual={actual_model_sha}")

    checksums = manifest.get("artifact_checksums")
    if not isinstance(checksums, dict) or "model.joblib" not in checksums:
        raise ValueError("manifest.json missing required artifact_checksums mapping.")

    for required_key in ("evaluation_report_file", "calibration_plot_file"):
        fname = manifest.get(required_key)
        if fname and fname not in checksums:
            raise ValueError(f"manifest.json artifact_checksums missing entry for {fname}")

    for rel_name, expected_hex in checksums.items():
        if not isinstance(rel_name, str) or Path(rel_name).name != rel_name:
            raise ValueError(f"Invalid artifact_checksums filename: {rel_name}")
        target = artifact_dir / rel_name
        if target.is_symlink() or not target.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {rel_name}")
        if not target.exists():
            raise ValueError(f"Missing artifact file listed in manifest: {target}")
        actual_hex = compute_file_sha256(target)
        if actual_hex != str(expected_hex).strip().lower():
            raise ValueError(f"Checksum mismatch for {rel_name}: expected {expected_hex}, got {actual_hex}")

    if manifest.get("feature_schema_version") != FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in manifest.json")

    bundle = joblib.load(artifact_path)
    if bundle.get("feature_schema_version") != FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in artifact")
    if bundle.get("version") != manifest.get("version"):
        raise ValueError("Manifest version mismatch against model.joblib bundle")
    if bool(bundle.get("promoted")) != bool(manifest.get("promoted")):
        raise ValueError("Manifest promoted flag mismatch against model.joblib bundle")

    return manifest, bundle


def _select_and_fit_candidate(
    split: ChronologicalSplit,
    config: TrainingConfig,
) -> tuple[Any, str, float | None]:
    """
    Fit candidate models on train split, calibrate and select strictly on validation split.
    Never uses the untouched test split.
    """
    X_train = np.vstack([s["features"] for s in split.train])
    y_train = np.array([s["label"] for s in split.train], dtype=np.int64)
    if len(np.unique(y_train)) < 2:
        raise InsufficientCoverageError("Training labels contain only a single class.")

    has_val = bool(split.validation)
    X_val = np.vstack([s["features"] for s in split.validation]) if has_val else None
    y_val = np.array([s["label"] for s in split.validation], dtype=np.int64) if has_val else None
    val_has_two_classes = bool(has_val and y_val is not None and len(np.unique(y_val)) >= 2)

    candidates: list[tuple[str, Any, float]] = []

    # Candidate 1: StandardScaler + LogisticRegression
    if "logistic_regression" in config.candidate_algorithms:
        best_c = 1.0
        best_lr_loss = float("inf")
        best_lr_model: Any = None
        for candidate_c in (0.1, 1.0, 10.0):
            lr = Pipeline(
                [
                    ("scaler", StandardScaler()),
                    ("clf", LogisticRegression(C=candidate_c, max_iter=1000, random_state=config.random_seed)),
                ]
            )
            lr.fit(X_train, y_train)
            if val_has_two_classes and X_val is not None and y_val is not None:
                val_loss = compute_log_loss(y_val, lr.predict_proba(X_val)[:, 1])
                if val_loss < best_lr_loss:
                    best_lr_loss = val_loss
                    best_c = candidate_c
                    best_lr_model = lr
            elif best_lr_model is None:
                best_lr_model = lr
        if best_lr_model is None:
            best_lr_model = Pipeline(
                [
                    ("scaler", StandardScaler()),
                    ("clf", LogisticRegression(C=best_c, max_iter=1000, random_state=config.random_seed)),
                ]
            )
            best_lr_model.fit(X_train, y_train)
        candidates.append(("StandardScaler+LogisticRegression", best_lr_model, best_lr_loss))

    # Candidate 2: HistGradientBoostingClassifier calibrated strictly on validation split
    if "calibrated_hgb" in config.candidate_algorithms and val_has_two_classes and X_val is not None and y_val is not None:
        base_hgb = HistGradientBoostingClassifier(
            max_iter=100,
            max_depth=4,
            learning_rate=0.05,
            random_state=config.random_seed,
        )
        base_hgb.fit(X_train, y_train)
        cal_hgb = CalibratedClassifierCV(FrozenEstimator(base_hgb), method="sigmoid")
        cal_hgb.fit(X_val, y_val)
        hgb_val_loss = compute_log_loss(y_val, cal_hgb.predict_proba(X_val)[:, 1])
        candidates.append(("HistGradientBoosting+SigmoidCalibration", cal_hgb, hgb_val_loss))

    if not candidates:
        raise ValueError("No valid candidate algorithms configured.")

    if val_has_two_classes:
        best_algo, best_model, best_val_loss = min(candidates, key=lambda item: item[2])
        return best_model, best_algo, best_val_loss

    best_algo, best_model, _ = candidates[0]
    return best_model, best_algo, None


def train_format_pipelines(
    snapshots: Sequence[dict[str, Any]],
    artifacts_root: Path,
    version: str | None = None,
    config: TrainingConfig | None = None,
    dataset_metadata: dict[str, Any] | None = None,
    outcome_summary: DatasetOutcomeSummary | None = None,
    promotion_approval: PromotionApproval | None = None,
) -> dict[str, FormatPipelineResult]:
    """
    Train separate, format-isolated Win Probability pipelines for T20 (IPL + T20I)
    and ODI (ODI only). TEST remains heuristic-only and is never trained.

    Enforces:
    - Minimum test-split coverage (>=100 matches and >=2,000 snapshots per format).
    - All Phase 17-02 mathematical promotion gates (5% Brier, 5% Log Loss, ECE<=0.05 & <=Stage1, 95% CI > 0).
    - Explicit PromotionApproval (never auto-promotes).
    - Immutable versioned artifact directories (FileExistsError on duplicate version).
    """
    cfg = config or TrainingConfig()
    resolved_version = version or datetime.now(timezone.utc).strftime("wp-%Y%m%dT%H%M%SZ")
    splits_by_format = chronological_match_split_by_format(
        snapshots,
        train_ratio=cfg.train_ratio,
        val_ratio=cfg.val_ratio,
    )

    results: dict[str, FormatPipelineResult] = {}
    for fmt in ("T20", "ODI"):
        split = splits_by_format.get(fmt)
        if split is None:
            results[fmt] = FormatPipelineResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                reason=f"No eligible snapshots available for format {fmt}.",
                algorithm=None,
                split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
                evaluation=None,
                gate_report=None,
                competition_diagnostics=[],
                artifact_path=None,
                evaluation_report_path=None,
                calibration_plot_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        counts = split.summary()
        test_matches = counts["test"]["matches"]
        test_snapshots = counts["test"]["snapshots"]
        if (
            not split.train
            or not split.validation
            or test_matches < cfg.min_test_matches
            or test_snapshots < cfg.min_test_snapshots
        ):
            results[fmt] = FormatPipelineResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                reason=(
                    f"Untouched test split for {fmt} has {test_matches} matches (min {cfg.min_test_matches}) "
                    f"and {test_snapshots} snapshots (min {cfg.min_test_snapshots})."
                ),
                algorithm=None,
                split_counts=counts,
                evaluation=None,
                gate_report=None,
                competition_diagnostics=[],
                artifact_path=None,
                evaluation_report_path=None,
                calibration_plot_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        fmt_dir = artifacts_root / MODEL_NAME / f"{resolved_version}-{fmt.lower()}"
        if fmt_dir.exists():
            raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")

        model, algo_name, val_log_loss = _select_and_fit_candidate(split, cfg)
        X_test = np.vstack([s["features"] for s in split.test])
        test_probs = clip_win_probabilities(model.predict_proba(X_test)[:, 1])
        primary_eval, gate_report = evaluate_promotion_gates(
            split.test,
            test_probs,
            format_name=fmt,
            min_test_matches=cfg.min_test_matches,
            min_test_snapshots=cfg.min_test_snapshots,
            n_bootstrap=cfg.n_bootstrap,
            seed=cfg.random_seed,
        )

        # Separate IPL and T20I diagnostic reporting for T20 (never promoted independently)
        comp_diagnostics: list[FormatEvaluation] = []
        if fmt == "T20":
            diag_snaps = []
            for s in split.test:
                bucket = str(
                    s.get("competition_bucket")
                    or classify_competition_bucket(
                        str(s.get("format") or "T20"),
                        s.get("competition"),
                        raw_match_type=s.get("raw_match_type"),
                        team_type=s.get("team_type"),
                        gender=s.get("gender"),
                    )
                )
                diag_snaps.append({**s, "format": bucket})
            comp_diagnostics = evaluate_by_format(diag_snaps, test_probs)

        has_valid_approval = promotion_approval is not None and promotion_approval.is_valid()
        promoted = bool(gate_report.passes_all_gates and has_valid_approval)
        if promoted:
            promotion_reason = f"All Phase 17-02 gates passed and explicit promotion approved by {promotion_approval.approved_by}."
        elif not gate_report.passes_all_gates:
            promotion_reason = f"Rejected: failed gates {gate_report.failed_gates}; Stage 1 fallback retained."
        else:
            promotion_reason = "All mathematical gates passed, but explicit PromotionApproval is missing or invalid; Stage 1 fallback retained."

        fmt_dir.parent.mkdir(parents=True, exist_ok=True)
        staging_dir = Path(tempfile.mkdtemp(prefix=f".tmp-{fmt_dir.name}-", dir=fmt_dir.parent))
        try:
            cal_svg_name = f"calibration_{fmt.lower()}.svg"
            cal_svg_stage = render_calibration_svg(
                fmt,
                gate_report.calibration_bins,
                primary_eval.model_ece,
                staging_dir / cal_svg_name,
            )

            eval_report_name = "evaluation_report.json"
            eval_report_stage = staging_dir / eval_report_name
            selected_match_ids = sorted({str(s["match_id"]) for s in (split.train + split.validation + split.test)})
            actual_snapshot_hash = hashlib.sha256("\n".join(selected_match_ids).encode("utf-8")).hexdigest()
            effective_metadata = dict(dataset_metadata or {})
            effective_metadata["format_selected_match_count"] = len(selected_match_ids)
            effective_metadata["format_dataset_snapshot_hash"] = actual_snapshot_hash
            if outcome_summary and outcome_summary.dataset_snapshot_hash:
                effective_metadata["dataset_snapshot_hash"] = outcome_summary.dataset_snapshot_hash
                if (
                    dataset_metadata
                    and dataset_metadata.get("dataset_snapshot_hash")
                    and dataset_metadata.get("dataset_snapshot_hash") != outcome_summary.dataset_snapshot_hash
                ):
                    effective_metadata["snapshot_hash_mismatch_detected"] = True
            eval_report_stage.write_text(
                json.dumps(
                    {
                        "model_name": MODEL_NAME,
                        "format": fmt,
                        "version": resolved_version,
                        "algorithm": algo_name,
                        "dataset_metadata": effective_metadata,
                        "outcome_summary": asdict(outcome_summary) if outcome_summary else None,
                        "split_counts": counts,
                        "evaluation": asdict(primary_eval),
                        "gate_report": asdict(gate_report),
                        "competition_diagnostics": [asdict(d) for d in comp_diagnostics],
                        "promoted": promoted,
                        "promotion_reason": promotion_reason,
                    },
                    indent=2,
                ),
                encoding="utf-8",
            )

            artifact_stage = staging_dir / "model.joblib"
            joblib.dump(
                {
                    "pipeline": model,
                    "format": fmt,
                    "algorithm": algo_name,
                    "feature_schema_version": FEATURE_SCHEMA_VERSION,
                    "feature_names": FEATURE_NAMES,
                    "version": resolved_version,
                    "random_seed": cfg.random_seed,
                    "promoted": promoted,
                    "evaluations": [asdict(primary_eval)],
                    "gate_report": asdict(gate_report),
                    "competition_diagnostics": [asdict(d) for d in comp_diagnostics],
                },
                artifact_stage,
            )
            checksum = compute_file_sha256(artifact_stage)
            artifact_checksums = {
                "model.joblib": checksum,
                eval_report_name: compute_file_sha256(eval_report_stage),
                cal_svg_name: compute_file_sha256(cal_svg_stage),
            }

            created_at_utc = datetime.now(timezone.utc).isoformat()
            manifest_stage = staging_dir / "manifest.json"
            manifest_stage.write_text(
                json.dumps(
                    {
                        "model_name": MODEL_NAME,
                        "format": fmt,
                        "version": resolved_version,
                        "algorithm": algo_name,
                        "validation_log_loss": val_log_loss,
                        "feature_schema_version": FEATURE_SCHEMA_VERSION,
                        "feature_names": list(FEATURE_NAMES),
                        "training_config": asdict(cfg),
                        "random_seed": cfg.random_seed,
                        "dataset_metadata": effective_metadata,
                        "outcome_summary": asdict(outcome_summary) if outcome_summary else None,
                        "split_counts": counts,
                        "gate_report": asdict(gate_report),
                        "promotion_approval": asdict(promotion_approval) if promotion_approval else None,
                        "evaluation_report_file": eval_report_name,
                        "calibration_plot_file": cal_svg_name,
                        "sha256_checksum": checksum,
                        "artifact_checksums": artifact_checksums,
                        "promoted": promoted,
                        "promotion_reason": promotion_reason,
                        "created_at_utc": created_at_utc,
                    },
                    indent=2,
                ),
                encoding="utf-8",
            )

            verify_artifact_bundle(staging_dir, expected_model_sha256=checksum, require_checksum=True)
            if fmt_dir.exists():
                raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")
            os.replace(staging_dir, fmt_dir)
        except Exception:
            shutil.rmtree(staging_dir, ignore_errors=True)
            raise

        artifact_path = fmt_dir / "model.joblib"
        eval_report_path = fmt_dir / "evaluation_report.json"
        cal_svg_path = fmt_dir / f"calibration_{fmt.lower()}.svg"

        results[fmt] = FormatPipelineResult(
            format=fmt,
            status="OK",
            reason=promotion_reason,
            algorithm=algo_name,
            split_counts=counts,
            evaluation=primary_eval,
            gate_report=gate_report,
            competition_diagnostics=comp_diagnostics,
            artifact_path=artifact_path,
            evaluation_report_path=eval_report_path,
            calibration_plot_path=cal_svg_path,
            sha256_checksum=checksum,
            promoted=promoted,
        )

    # TEST cricket remains heuristic-only unless independently qualified
    results["TEST"] = FormatPipelineResult(
        format="TEST",
        status="HEURISTIC_ONLY",
        reason="Test cricket remains heuristic-only (stage1_heuristic_win_prob).",
        algorithm=None,
        split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
        evaluation=None,
        gate_report=None,
        competition_diagnostics=[],
        artifact_path=None,
        evaluation_report_path=None,
        calibration_plot_path=None,
        sha256_checksum=None,
        promoted=False,
    )
    return results


def train_and_evaluate(
    snapshots: Sequence[dict[str, Any]],
    artifacts_root: Path,
    version: str | None = None,
    min_matches: int = DEFAULT_MIN_MATCHES,
    min_snapshots: int = DEFAULT_MIN_SNAPSHOTS,
    random_seed: int = 42,
) -> TrainingResult:
    unique_matches = {str(s["match_id"]) for s in snapshots}
    if len(unique_matches) < min_matches or len(snapshots) < min_snapshots:
        raise InsufficientCoverageError(
            f"Insufficient coverage for training: {len(unique_matches)} matches (min {min_matches}), "
            f"{len(snapshots)} snapshots (min {min_snapshots})."
        )

    split = chronological_match_split(snapshots)
    if not split.train or not split.test:
        raise InsufficientCoverageError("Chronological split produced empty train or test set.")

    cfg = TrainingConfig(random_seed=random_seed)
    pipeline, algo_name, _ = _select_and_fit_candidate(split, cfg)

    X_test = np.vstack([s["features"] for s in split.test])
    test_probs = clip_win_probabilities(pipeline.predict_proba(X_test)[:, 1])
    evals = evaluate_by_format(split.test, test_probs)

    promoted = bool(evals) and all(e.beats_baseline for e in evals)
    if promoted:
        promotion_reason = "Outperformed or matched Stage 1 heuristic on Brier score and log loss across all evaluated formats."
    else:
        failing = [e.format for e in evals if not e.beats_baseline]
        promotion_reason = f"Retained Stage 1 heuristic; ML model did not beat baseline on formats: {failing}."

    resolved_version = version or datetime.now(timezone.utc).strftime("wp-%Y%m%dT%H%M%SZ")
    version_dir = artifacts_root / MODEL_NAME / resolved_version
    if version_dir.exists():
        raise FileExistsError(f"Immutable artifact directory already exists: {version_dir}")

    version_dir.parent.mkdir(parents=True, exist_ok=True)
    staging_dir = Path(tempfile.mkdtemp(prefix=f".tmp-{version_dir.name}-", dir=version_dir.parent))
    try:
        artifact_stage = staging_dir / "model.joblib"
        joblib.dump(
            {
                "pipeline": pipeline,
                "feature_schema_version": FEATURE_SCHEMA_VERSION,
                "feature_names": FEATURE_NAMES,
                "version": resolved_version,
                "promoted": promoted,
                "evaluations": [asdict(e) for e in evals],
            },
            artifact_stage,
        )
        checksum = compute_file_sha256(artifact_stage)

        manifest_stage = staging_dir / "manifest.json"
        manifest_stage.write_text(
            json.dumps(
                {
                    "model_name": MODEL_NAME,
                    "version": resolved_version,
                    "algorithm": algo_name,
                    "feature_schema_version": FEATURE_SCHEMA_VERSION,
                    "sha256_checksum": checksum,
                    "artifact_checksums": {"model.joblib": checksum},
                    "promoted": promoted,
                    "promotion_reason": promotion_reason,
                    "evaluations": [asdict(e) for e in evals],
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        verify_artifact_bundle(staging_dir, expected_model_sha256=checksum, require_checksum=True)
        os.replace(staging_dir, version_dir)
    except Exception:
        shutil.rmtree(staging_dir, ignore_errors=True)
        raise

    artifact_path = version_dir / "model.joblib"

    return TrainingResult(
        model_name=MODEL_NAME,
        version=resolved_version,
        algorithm=algo_name,
        feature_schema_version=FEATURE_SCHEMA_VERSION,
        artifact_path=artifact_path,
        sha256_checksum=checksum,
        promoted=promoted,
        promotion_reason=promotion_reason,
        evaluations=evals,
    )
