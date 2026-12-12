"""Reproducible Win Probability training, Stage 1 baseline comparison, and versioned artifact storage."""

from __future__ import annotations

import hashlib
import json
from dataclasses import asdict, dataclass
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Sequence

import joblib
import numpy as np
from sklearn.linear_model import LogisticRegression
from sklearn.pipeline import Pipeline
from sklearn.preprocessing import StandardScaler

from crickbro_ml.evaluate import FormatEvaluation, compute_log_loss, evaluate_by_format
from crickbro_ml.features import FEATURE_NAMES, FEATURE_SCHEMA_VERSION
from crickbro_ml.splits import chronological_match_split

MODEL_NAME = "win_probability"
DEFAULT_MIN_MATCHES = 30
DEFAULT_MIN_SNAPSHOTS = 300


class InsufficientCoverageError(ValueError):
    """Raised when canonical archive coverage does not meet minimum training thresholds."""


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


def train_and_evaluate(
    snapshots: Sequence[dict[str, Any]],
    artifacts_root: Path,
    version: str | None = None,
    min_matches: int = DEFAULT_MIN_MATCHES,
    min_snapshots: int = DEFAULT_MIN_SNAPSHOTS,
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

    X_train = np.vstack([s["features"] for s in split.train])
    y_train = np.array([s["label"] for s in split.train], dtype=np.int64)
    if len(np.unique(y_train)) < 2:
        raise InsufficientCoverageError("Training labels contain only a single class.")

    X_test = np.vstack([s["features"] for s in split.test])

    # Select regularization C on chronological validation split (never touching held-out test)
    best_c = 1.0
    if split.validation:
        X_val = np.vstack([s["features"] for s in split.validation])
        y_val = np.array([s["label"] for s in split.validation], dtype=np.int64)
        if len(np.unique(y_val)) >= 2:
            best_val_loss = float("inf")
            for candidate_c in (0.1, 1.0, 10.0):
                cand = Pipeline(
                    [
                        ("scaler", StandardScaler()),
                        ("clf", LogisticRegression(C=candidate_c, max_iter=1000, random_state=42)),
                    ]
                )
                cand.fit(X_train, y_train)
                val_loss = compute_log_loss(y_val, cand.predict_proba(X_val)[:, 1])
                if val_loss < best_val_loss:
                    best_val_loss = val_loss
                    best_c = candidate_c

    pipeline = Pipeline(
        [
            ("scaler", StandardScaler()),
            ("clf", LogisticRegression(C=best_c, max_iter=1000, random_state=42)),
        ]
    )
    pipeline.fit(X_train, y_train)

    test_probs = pipeline.predict_proba(X_test)[:, 1]
    evals = evaluate_by_format(split.test, test_probs)

    promoted = bool(evals) and all(e.beats_baseline for e in evals)
    if promoted:
        promotion_reason = "Outperformed or matched Stage 1 heuristic on Brier score and log loss across all evaluated formats."
    else:
        failing = [e.format for e in evals if not e.beats_baseline]
        promotion_reason = f"Retained Stage 1 heuristic; ML model did not beat baseline on formats: {failing}."

    resolved_version = version or datetime.now(timezone.utc).strftime("wp-%Y%m%dT%H%M%SZ")
    version_dir = artifacts_root / MODEL_NAME / resolved_version
    version_dir.mkdir(parents=True, exist_ok=True)

    artifact_path = version_dir / "model.joblib"
    joblib.dump(
        {
            "pipeline": pipeline,
            "feature_schema_version": FEATURE_SCHEMA_VERSION,
            "feature_names": FEATURE_NAMES,
            "version": resolved_version,
            "promoted": promoted,
            "evaluations": [asdict(e) for e in evals],
        },
        artifact_path,
    )
    checksum = compute_file_sha256(artifact_path)

    manifest_path = version_dir / "manifest.json"
    manifest_path.write_text(
        json.dumps(
            {
                "model_name": MODEL_NAME,
                "version": resolved_version,
                "algorithm": "StandardScaler+LogisticRegression",
                "feature_schema_version": FEATURE_SCHEMA_VERSION,
                "sha256_checksum": checksum,
                "promoted": promoted,
                "promotion_reason": promotion_reason,
                "evaluations": [asdict(e) for e in evals],
            },
            indent=2,
        ),
        encoding="utf-8",
    )

    return TrainingResult(
        model_name=MODEL_NAME,
        version=resolved_version,
        algorithm="StandardScaler+LogisticRegression",
        feature_schema_version=FEATURE_SCHEMA_VERSION,
        artifact_path=artifact_path,
        sha256_checksum=checksum,
        promoted=promoted,
        promotion_reason=promotion_reason,
        evaluations=evals,
    )
