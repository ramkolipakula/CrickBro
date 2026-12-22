"""Phase 18-01: Format-isolated Historical Bowling Decision Imitation training, role-coverage gate & verified artifacts."""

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
from sklearn.linear_model import LogisticRegression
from sklearn.metrics import balanced_accuracy_score, confusion_matrix, f1_score
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

from crickbro_ml.bowling_features import (
    BOWLING_FEATURE_NAMES,
    BOWLING_FEATURE_SCHEMA_VERSION,
    BowlingDatasetSummary,
    FormatRoleCoverage,
)
from crickbro_ml.splits import chronological_match_split_by_format

BOWLING_IMITATION_MODEL_NAME = "bowling_decision_imitation"
PREDICTION_TYPE_IMITATION = "HISTORICAL_DECISION_IMITATION"
IMITATION_DISCLAIMER = (
    "Evaluates historical bowling-role selection imitation (PACE vs SPIN) only; "
    "not tactical outcome prediction or optimal bowler selection."
)
DEFAULT_MIN_TEST_MATCHES = 50
DEFAULT_MIN_TEST_OVERS = 500
DEFAULT_MIN_ROLE_COVERAGE = 0.80


@dataclass(frozen=True)
class BowlingImitationConfig:
    random_seed: int = 42
    train_ratio: float = 0.70
    val_ratio: float = 0.15
    min_test_matches: int = DEFAULT_MIN_TEST_MATCHES
    min_test_overs: int = DEFAULT_MIN_TEST_OVERS
    min_role_coverage: float = DEFAULT_MIN_ROLE_COVERAGE


@dataclass(frozen=True)
class ImitationEvaluation:
    format: str
    prediction_type: str
    disclaimer: str
    match_count: int
    over_count: int
    classes: list[str]
    top1_accuracy: float
    balanced_accuracy: float
    macro_f1: float
    confusion_matrix: list[list[int]]
    mean_entropy: float
    baseline_top1_accuracy: float
    baseline_balanced_accuracy: float
    baseline_macro_f1: float


@dataclass(frozen=True)
class BowlingImitationApproval:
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
class BowlingImitationGateReport:
    format: str
    passes_coverage_gate: bool
    passes_role_coverage_gate: bool
    passes_baseline_gate: bool
    passes_all_gates: bool
    failed_gates: list[str]


@dataclass(frozen=True)
class BowlingImitationResult:
    format: str
    status: str  # "OK" | "INSUFFICIENT_DATA" | "HEURISTIC_ONLY"
    prediction_type: str
    reason: str
    split_counts: dict[str, dict[str, int]]
    role_coverage: FormatRoleCoverage | None
    evaluation: ImitationEvaluation | None
    artifact_path: Path | None
    sha256_checksum: str | None
    promoted: bool
    gate_report: BowlingImitationGateReport | None = None


def _evaluate_imitation_gates(
    fmt: str,
    evaluation: ImitationEvaluation,
    *,
    min_test_matches: int,
    min_test_overs: int,
    min_role_coverage: float,
    role_coverage: FormatRoleCoverage | None,
) -> BowlingImitationGateReport:
    failed: list[str] = []
    passes_cov = (evaluation.match_count >= min_test_matches) and (evaluation.over_count >= min_test_overs)
    if not passes_cov:
        failed.append("INSUFFICIENT_TEST_COVERAGE")

    passes_role = True if role_coverage is None else (role_coverage.role_coverage_ratio >= min_role_coverage)
    if not passes_role:
        failed.append("INSUFFICIENT_ROLE_COVERAGE")

    passes_base = (
        evaluation.top1_accuracy > evaluation.baseline_top1_accuracy
        and evaluation.macro_f1 >= evaluation.baseline_macro_f1
    )
    if not passes_base:
        failed.append("BASELINE_PRIOR_NOT_BEATEN")

    return BowlingImitationGateReport(
        format=fmt,
        passes_coverage_gate=passes_cov,
        passes_role_coverage_gate=passes_role,
        passes_baseline_gate=passes_base,
        passes_all_gates=(passes_cov and passes_role and passes_base),
        failed_gates=failed,
    )


def _compute_sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_bowling_imitation_bundle(
    artifact_dir: Path,
    expected_model_sha256: str | None = None,
    require_checksum: bool = True,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Fail-closed verification of staged/published bowling-imitation artifacts before publication or load."""
    artifact_path = artifact_dir / "model.joblib"
    manifest_path = artifact_dir / "manifest.json"
    resolved_dir = artifact_dir.resolve(strict=False)
    for core_file in (artifact_path, manifest_path):
        if core_file.is_symlink() or not core_file.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {core_file.name}")
    if not artifact_path.exists():
        raise FileNotFoundError(f"Missing bowling imitation artifact: {artifact_path}")
    if require_checksum and (not expected_model_sha256 or not expected_model_sha256.strip()):
        raise ValueError("Expected model SHA-256 checksum is required.")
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

    if manifest.get("feature_schema_version") != BOWLING_FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in manifest.json")
    if manifest.get("prediction_type") != PREDICTION_TYPE_IMITATION:
        raise ValueError("Incompatible prediction_type in manifest.json")

    bundle = joblib.load(artifact_path)
    if bundle.get("feature_schema_version") != BOWLING_FEATURE_SCHEMA_VERSION:
        raise ValueError("Incompatible feature_schema_version in model.joblib")
    if bundle.get("version") != manifest.get("version"):
        raise ValueError("Manifest version mismatch against model.joblib")
    if bool(bundle.get("promoted")) != bool(manifest.get("promoted")):
        raise ValueError("Manifest promoted flag mismatch against model.joblib")
    if ("gates_passed" in manifest or "gates_passed" in bundle) and bool(bundle.get("gates_passed")) != bool(manifest.get("gates_passed")):
        raise ValueError("Manifest gates_passed flag mismatch against model.joblib")
    if bundle.get("classes") != manifest.get("classes"):
        raise ValueError("Manifest classes mismatch against model.joblib")

    return manifest, bundle


def _mean_entropy(probs: np.ndarray) -> float:
    p = np.clip(probs, 1e-9, 1.0)
    ent = -np.sum(p * np.log(p), axis=1)
    return float(np.mean(ent))


def _fit_historical_prior(train_snaps: Sequence[dict[str, Any]], classes: list[str]) -> dict[str, np.ndarray]:
    """Empirical phase-conditioned selection-frequency prior fitted strictly on training split."""
    n_classes = len(classes)
    class_to_idx = {c: i for i, c in enumerate(classes)}
    global_counts = np.ones(n_classes, dtype=np.float64)
    phase_counts: dict[str, np.ndarray] = {}

    for s in train_snaps:
        idx = class_to_idx.get(str(s["label"]))
        if idx is None:
            continue
        global_counts[idx] += 1.0
        ph = str(s["phase"])
        if ph not in phase_counts:
            phase_counts[ph] = np.ones(n_classes, dtype=np.float64)
        phase_counts[ph][idx] += 1.0

    priors = {"__GLOBAL__": global_counts / np.sum(global_counts)}
    for ph, cnts in phase_counts.items():
        priors[ph] = cnts / np.sum(cnts)
    return priors


def train_bowling_imitation_pipelines(
    snapshots: Sequence[dict[str, Any]],
    artifacts_root: Path,
    version: str | None = None,
    config: BowlingImitationConfig | None = None,
    dataset_metadata: dict[str, Any] | None = None,
    dataset_summary: BowlingDatasetSummary | None = None,
    promotion_approval: BowlingImitationApproval | None = None,
) -> dict[str, BowlingImitationResult]:
    """
    Train separate T20 (IPL + T20I) and ODI Historical Bowling Decision Imitation models (PACE vs SPIN).
    Enforces role-coverage threshold when dataset_summary is provided.
    TEST remains heuristic-only. Promoted remains False by default.
    """
    cfg = config or BowlingImitationConfig()
    resolved_version = version or datetime.now(timezone.utc).strftime("bi-%Y%m%dT%H%M%SZ")
    splits_by_format = chronological_match_split_by_format(
        snapshots,
        train_ratio=cfg.train_ratio,
        val_ratio=cfg.val_ratio,
    )

    results: dict[str, BowlingImitationResult] = {}
    for fmt in ("T20", "ODI"):
        fmt_cov = dataset_summary.by_format.get(fmt) if dataset_summary is not None else None
        if dataset_summary is not None:
            if fmt_cov is None or fmt_cov.total_candidate_overs == 0 or fmt_cov.role_coverage_ratio < cfg.min_role_coverage:
                cov_ratio = fmt_cov.role_coverage_ratio if fmt_cov else 0.0
                unk_ex = fmt_cov.unknown_role_exclusions if fmt_cov else 0
                results[fmt] = BowlingImitationResult(
                    format=fmt,
                    status="INSUFFICIENT_DATA",
                    prediction_type=PREDICTION_TYPE_IMITATION,
                    reason=(
                        f"Role coverage for {fmt} is {cov_ratio:.3f} (min {cfg.min_role_coverage:.3f}); "
                        f"unknown_role_exclusions={unk_ex}. Data not representative for imitation training."
                    ),
                    split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
                    role_coverage=fmt_cov,
                    evaluation=None,
                    artifact_path=None,
                    sha256_checksum=None,
                    promoted=False,
                )
                continue

        split = splits_by_format.get(fmt)
        if split is None:
            results[fmt] = BowlingImitationResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_IMITATION,
                reason=f"No eligible bowling snapshots available for format {fmt}.",
                split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
                role_coverage=fmt_cov,
                evaluation=None,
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
            results[fmt] = BowlingImitationResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_IMITATION,
                reason=(
                    f"Untouched test split for {fmt} has {test_matches} matches (min {cfg.min_test_matches}) "
                    f"and {test_overs} overs (min {cfg.min_test_overs})."
                ),
                split_counts=counts,
                role_coverage=fmt_cov,
                evaluation=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        y_train_raw = [str(s["label"]) for s in split.train]
        classes = sorted(set(y_train_raw))
        if len(classes) < 2:
            results[fmt] = BowlingImitationResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_IMITATION,
                reason=f"Training split for {fmt} has fewer than 2 bowler-role classes.",
                split_counts=counts,
                role_coverage=fmt_cov,
                evaluation=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        fmt_dir = artifacts_root / BOWLING_IMITATION_MODEL_NAME / f"{resolved_version}-{fmt.lower()}"
        if fmt_dir.exists():
            raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")

        class_to_idx = {c: i for i, c in enumerate(classes)}
        X_train = np.vstack([s["features"] for s in split.train])
        y_train = np.array([class_to_idx[str(s["label"])] for s in split.train], dtype=np.int64)

        X_val = np.vstack([s["features"] for s in split.validation])
        y_val_list = [class_to_idx.get(str(s["label"]), -1) for s in split.validation]
        val_mask = [i for i, idx in enumerate(y_val_list) if idx >= 0]

        best_c = 1.0
        best_val_loss = float("inf")
        best_model: Pipeline | None = None
        for cand_c in (0.1, 1.0, 10.0):
            pipe = Pipeline(
                [
                    ("scaler", StandardScaler()),
                    ("clf", LogisticRegression(C=cand_c, max_iter=1000, random_state=cfg.random_seed)),
                ]
            )
            pipe.fit(X_train, y_train)
            if val_mask:
                val_probs = pipe.predict_proba(X_val[val_mask])
                y_val_arr = np.array([y_val_list[i] for i in val_mask], dtype=np.int64)
                p_true = np.clip(val_probs[np.arange(len(y_val_arr)), y_val_arr], 1e-6, 1.0)
                v_loss = float(-np.mean(np.log(p_true)))
                if v_loss < best_val_loss:
                    best_val_loss = v_loss
                    best_c = cand_c
                    best_model = pipe
            elif best_model is None:
                best_model = pipe

        assert best_model is not None

        test_eval_pairs = [
            (i, class_to_idx[str(s["label"])])
            for i, s in enumerate(split.test)
            if str(s["label"]) in class_to_idx
        ]
        if not test_eval_pairs:
            results[fmt] = BowlingImitationResult(
                format=fmt,
                status="INSUFFICIENT_DATA",
                prediction_type=PREDICTION_TYPE_IMITATION,
                reason=f"Test split for {fmt} contains no known bowler-role classes from training.",
                split_counts=counts,
                role_coverage=fmt_cov,
                evaluation=None,
                artifact_path=None,
                sha256_checksum=None,
                promoted=False,
            )
            continue

        test_idx = [p[0] for p in test_eval_pairs]
        y_test = np.array([p[1] for p in test_eval_pairs], dtype=np.int64)
        X_test = np.vstack([split.test[i]["features"] for i in test_idx])
        test_probs = best_model.predict_proba(X_test)
        y_pred = np.argmax(test_probs, axis=1)

        priors = _fit_historical_prior(split.train, classes)
        base_probs = np.vstack([priors.get(str(split.test[i]["phase"]), priors["__GLOBAL__"]) for i in test_idx])
        base_pred = np.argmax(base_probs, axis=1)

        label_indices = list(range(len(classes)))
        cm = confusion_matrix(y_test, y_pred, labels=label_indices).tolist()

        eval_obj = ImitationEvaluation(
            format=fmt,
            prediction_type=PREDICTION_TYPE_IMITATION,
            disclaimer=IMITATION_DISCLAIMER,
            match_count=test_matches,
            over_count=len(test_idx),
            classes=classes,
            top1_accuracy=float(np.mean(y_pred == y_test)),
            balanced_accuracy=float(balanced_accuracy_score(y_test, y_pred)),
            macro_f1=float(f1_score(y_test, y_pred, average="macro", zero_division=0)),
            confusion_matrix=cm,
            mean_entropy=_mean_entropy(test_probs),
            baseline_top1_accuracy=float(np.mean(base_pred == y_test)),
            baseline_balanced_accuracy=float(balanced_accuracy_score(y_test, base_pred)),
            baseline_macro_f1=float(f1_score(y_test, base_pred, average="macro", zero_division=0)),
        )

        gate_report = _evaluate_imitation_gates(
            fmt,
            eval_obj,
            min_test_matches=cfg.min_test_matches,
            min_test_overs=cfg.min_test_overs,
            min_role_coverage=cfg.min_role_coverage,
            role_coverage=fmt_cov,
        )
        has_valid_approval = promotion_approval is not None and promotion_approval.is_valid()
        promoted = bool(gate_report.passes_all_gates and has_valid_approval)
        if promoted:
            promo_reason = f"All Phase 18-01 imitation gates passed and explicit approval granted by {promotion_approval.approved_by}."
        elif not gate_report.passes_all_gates:
            promo_reason = f"Rejected: failed imitation gates {gate_report.failed_gates}; promoted=False."
        else:
            promo_reason = "Historical decision-imitation gates passed, but explicit BowlingImitationApproval is missing; promoted=False."

        fmt_dir.parent.mkdir(parents=True, exist_ok=True)
        staging_dir = Path(tempfile.mkdtemp(prefix=f".tmp-{fmt_dir.name}-", dir=fmt_dir.parent))
        try:
            artifact_stage = staging_dir / "model.joblib"
            joblib.dump(
                {
                    "pipeline": best_model,
                    "format": fmt,
                    "prediction_type": PREDICTION_TYPE_IMITATION,
                    "disclaimer": IMITATION_DISCLAIMER,
                    "classes": classes,
                    "feature_schema_version": BOWLING_FEATURE_SCHEMA_VERSION,
                    "feature_names": BOWLING_FEATURE_NAMES,
                    "version": resolved_version,
                    "random_seed": cfg.random_seed,
                    "gates_passed": gate_report.passes_all_gates,
                    "gate_report": asdict(gate_report),
                    "promoted": promoted,
                    "evaluation": asdict(eval_obj),
                },
                artifact_stage,
            )
            checksum = _compute_sha256(artifact_stage)
            manifest_stage = staging_dir / "manifest.json"
            manifest_stage.write_text(
                json.dumps(
                    {
                        "model_name": BOWLING_IMITATION_MODEL_NAME,
                        "format": fmt,
                        "prediction_type": PREDICTION_TYPE_IMITATION,
                        "disclaimer": IMITATION_DISCLAIMER,
                        "version": resolved_version,
                        "algorithm": f"StandardScaler+LogisticRegression(C={best_c})",
                        "feature_schema_version": BOWLING_FEATURE_SCHEMA_VERSION,
                        "feature_names": list(BOWLING_FEATURE_NAMES),
                        "classes": classes,
                        "training_config": asdict(cfg),
                        "dataset_metadata": dataset_metadata or {},
                        "role_coverage": asdict(fmt_cov) if fmt_cov else None,
                        "split_counts": counts,
                        "sha256_checksum": checksum,
                        "artifact_checksums": {"model.joblib": checksum},
                        "gates_passed": gate_report.passes_all_gates,
                        "gate_report": asdict(gate_report),
                        "promoted": promoted,
                        "promotion_reason": promo_reason,
                        "promotion_approval": asdict(promotion_approval) if promotion_approval else None,
                        "evaluation": asdict(eval_obj),
                        "created_at_utc": datetime.now(timezone.utc).isoformat(),
                    },
                    indent=2,
                ),
                encoding="utf-8",
            )
            verify_bowling_imitation_bundle(staging_dir, expected_model_sha256=checksum, require_checksum=True)
            if fmt_dir.exists():
                raise FileExistsError(f"Immutable artifact directory already exists: {fmt_dir}")
            os.replace(staging_dir, fmt_dir)
        except Exception:
            shutil.rmtree(staging_dir, ignore_errors=True)
            raise

        artifact_path = fmt_dir / "model.joblib"
        results[fmt] = BowlingImitationResult(
            format=fmt,
            status="OK",
            prediction_type=PREDICTION_TYPE_IMITATION,
            reason=promo_reason,
            split_counts=counts,
            role_coverage=fmt_cov,
            evaluation=eval_obj,
            artifact_path=artifact_path,
            sha256_checksum=checksum,
            promoted=promoted,
            gate_report=gate_report,
        )

    results["TEST"] = BowlingImitationResult(
        format="TEST",
        status="HEURISTIC_ONLY",
        prediction_type=PREDICTION_TYPE_IMITATION,
        reason="Test cricket remains heuristic-only (Stage 1 BowlingAllocationPredictor).",
        split_counts={"train": {"matches": 0, "snapshots": 0}, "validation": {"matches": 0, "snapshots": 0}, "test": {"matches": 0, "snapshots": 0}},
        role_coverage=None,
        evaluation=None,
        artifact_path=None,
        sha256_checksum=None,
        promoted=False,
    )
    return results
