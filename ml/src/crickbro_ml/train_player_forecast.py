"""Player performance forecast training, two-way bootstrap, and atomic artifact publication."""

from __future__ import annotations

import hashlib
import json
import os
import tempfile
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import joblib
import numpy as np
from sklearn.linear_model import Ridge

from .player_features import PlayerSample

FEATURE_ORDER = (
    "prior_innings",
    "career_mean",
    "last5_mean",
    "last10_mean",
    "prior_balls_mean",
    "secondary_rate",
)


@dataclass(frozen=True)
class BootstrapResult:
    status: str
    delta_mae_mean: float
    ci_low: float
    ci_high: float
    resamples_completed: int
    zero_weight_redraws: int


def two_way_bootstrap_delta_mae(
    y_true: np.ndarray,
    y_ml: np.ndarray,
    y_base: np.ndarray,
    match_ids: list[str],
    player_ids: list[str],
    n_resamples: int = 1000,
    seed: int = 42,
    max_attempts: int = 10000,
) -> BootstrapResult:
    """Two-way match/player dependency-aware bootstrap for delta_MAE = MAE_base - MAE_ML."""
    if not (len(y_true) == len(y_ml) == len(y_base) == len(match_ids) == len(player_ids)):
        raise ValueError("y_true, y_ml, y_base, match_ids, and player_ids must have identical length.")
    unique_matches = sorted(set(match_ids))
    unique_players = sorted(set(player_ids))
    if len(unique_matches) < 30 or len(unique_players) < 15 or len(y_true) < 50:
        return BootstrapResult(
            status="INSUFFICIENT_DATA",
            delta_mae_mean=0.0,
            ci_low=0.0,
            ci_high=0.0,
            resamples_completed=0,
            zero_weight_redraws=0,
        )

    m_idx_map = {m: i for i, m in enumerate(unique_matches)}
    p_idx_map = {p: i for i, p in enumerate(unique_players)}
    obs_m = np.array([m_idx_map[m] for m in match_ids], dtype=np.int64)
    obs_p = np.array([p_idx_map[p] for p in player_ids], dtype=np.int64)

    err_diff = np.abs(y_true - y_base) - np.abs(y_true - y_ml)
    rng = np.random.default_rng(seed)

    deltas: list[float] = []
    redraws = 0
    attempts = 0
    n_m = len(unique_matches)
    n_p = len(unique_players)

    while len(deltas) < n_resamples and attempts < max_attempts:
        attempts += 1
        sampled_m = rng.integers(0, n_m, size=n_m)
        sampled_p = rng.integers(0, n_p, size=n_p)
        w_m = np.bincount(sampled_m, minlength=n_m)
        w_p = np.bincount(sampled_p, minlength=n_p)
        w = w_m[obs_m] * w_p[obs_p]
        total_w = float(w.sum())
        if total_w <= 0.0:
            redraws += 1
            continue
        deltas.append(float(np.dot(w, err_diff) / total_w))

    if len(deltas) < n_resamples:
        return BootstrapResult(
            status="INSUFFICIENT_DATA",
            delta_mae_mean=0.0,
            ci_low=0.0,
            ci_high=0.0,
            resamples_completed=len(deltas),
            zero_weight_redraws=redraws,
        )

    arr = np.array(deltas, dtype=np.float64)
    return BootstrapResult(
        status="OK",
        delta_mae_mean=float(np.mean(arr)),
        ci_low=float(np.quantile(arr, 0.025)),
        ci_high=float(np.quantile(arr, 0.975)),
        resamples_completed=len(deltas),
        zero_weight_redraws=redraws,
    )


def _samples_to_arrays(samples: list[PlayerSample]) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    x = np.array([[s.features[k] for k in FEATURE_ORDER] for s in samples], dtype=np.float64)
    y = np.array([s.target for s in samples], dtype=np.float64)
    b = np.array([s.baseline_pred for s in samples], dtype=np.float64)
    return x, y, b


def train_and_evaluate_player_forecast(
    samples: list[PlayerSample],
    artifact_dir: Path | None = None,
    seed: int = 42,
    version: str = "player-forecast-v1",
) -> dict[str, Any]:
    """Train Ridge regressor, calibrate 80% intervals on validation, and evaluate on test."""
    train_s = [s for s in samples if s.split == "train"]
    val_s = [s for s in samples if s.split == "validation"]
    test_s = [s for s in samples if s.split == "test"]

    if not train_s or not val_s or not test_s:
        return {"status": "INSUFFICIENT_DATA", "reason": "Empty train/validation/test split", "promoted": False}

    formats = {s.format for s in samples}
    tasks = {s.task for s in samples}
    horizons = {s.horizon for s in samples}
    if len(formats) != 1 or len(tasks) != 1 or len(horizons) != 1:
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "Samples must belong to a single (format, task, horizon) slice.",
            "promoted": False,
        }
    fmt = next(iter(formats))
    task = next(iter(tasks))
    horizon = next(iter(horizons))

    x_train, y_train, _ = _samples_to_arrays(train_s)
    x_val, y_val, _ = _samples_to_arrays(val_s)
    x_test, y_test, b_test = _samples_to_arrays(test_s)

    model = Ridge(alpha=1.0, random_state=seed)
    model.fit(x_train, y_train)

    # Validation-only 80% interval calibration (10th and 90th residual quantiles)
    val_residuals = y_val - model.predict(x_val)
    q_low = float(np.quantile(val_residuals, 0.10))
    q_high = float(np.quantile(val_residuals, 0.90))

    # Untouched test evaluation on identical observations
    y_pred = model.predict(x_test)
    mae_ml = float(np.mean(np.abs(y_test - y_pred)))
    mae_base = float(np.mean(np.abs(y_test - b_test)))
    rmse_ml = float(np.sqrt(np.mean((y_test - y_pred) ** 2)))
    ss_res = float(np.sum((y_test - y_pred) ** 2))
    ss_tot = float(np.sum((y_test - np.mean(y_test)) ** 2))
    r2_ml = 1.0 - (ss_res / ss_tot) if ss_tot > 0 else 0.0

    in_interval = (y_test >= (y_pred + q_low)) & (y_test <= (y_pred + q_high))
    coverage = float(np.mean(in_interval))

    boot = two_way_bootstrap_delta_mae(
        y_true=y_test,
        y_ml=y_pred,
        y_base=b_test,
        match_ids=[s.match_id for s in test_s],
        player_ids=[s.player_id for s in test_s],
        n_resamples=1000,
        seed=seed,
    )

    gates_passed = (
        boot.status == "OK"
        and mae_ml <= 0.95 * mae_base
        and boot.ci_low > 0.0
        and 0.72 <= coverage <= 0.88
    )

    report: dict[str, Any] = {
        "status": "OK" if boot.status == "OK" else "INSUFFICIENT_DATA",
        "version": version,
        "format": fmt,
        "task": task,
        "horizon": horizon,
        "test_matches": len(set(s.match_id for s in test_s)),
        "test_players": len(set(s.player_id for s in test_s)),
        "test_observations": len(test_s),
        "mae_ml": mae_ml,
        "mae_baseline": mae_base,
        "rmse_ml": rmse_ml,
        "r2_ml": r2_ml,
        "interval_q_low": q_low,
        "interval_q_high": q_high,
        "test_interval_coverage": coverage,
        "bootstrap": {
            "status": boot.status,
            "delta_mae_mean": boot.delta_mae_mean,
            "ci_low": boot.ci_low,
            "ci_high": boot.ci_high,
            "resamples_completed": boot.resamples_completed,
            "zero_weight_redraws": boot.zero_weight_redraws,
        },
        "gates_passed": gates_passed,
        "promoted": False,  # Never auto-promote; requires explicit human approval
    }

    if artifact_dir is not None:
        artifact_dir.mkdir(parents=True, exist_ok=True)
        model_path = artifact_dir / "player_forecast_model.joblib"
        manifest_path = artifact_dir / "player_forecast_manifest.json"

        with tempfile.NamedTemporaryFile(dir=artifact_dir, delete=False, suffix=".joblib") as tmp_m:
            joblib.dump(
                {
                    "model": model,
                    "q_low": q_low,
                    "q_high": q_high,
                    "features": FEATURE_ORDER,
                    "version": version,
                    "format": fmt,
                    "task": task,
                    "horizon": horizon,
                    "gates_passed": gates_passed,
                    "promoted": False,
                },
                tmp_m.name,
            )
            tmp_m_path = Path(tmp_m.name)
        os.replace(tmp_m_path, model_path)

        sha256 = hashlib.sha256(model_path.read_bytes()).hexdigest()
        report["artifact_sha256"] = sha256

        with tempfile.NamedTemporaryFile("w", dir=artifact_dir, delete=False, suffix=".json", encoding="utf-8") as tmp_j:
            json.dump(report, tmp_j, indent=2, sort_keys=True)
            tmp_j_path = Path(tmp_j.name)
        os.replace(tmp_j_path, manifest_path)

        # Verify checksum and manifest/bundle parity immediately upon publication
        verify_player_forecast_bundle(artifact_dir, expected_model_sha256=sha256, require_checksum=True)

    return report


def verify_player_forecast_bundle(
    artifact_dir: Path,
    expected_model_sha256: str | None = None,
    require_checksum: bool = True,
) -> tuple[dict[str, Any], dict[str, Any]]:
    """Verify player forecast manifest and joblib artifact SHA-256 checksums fail-closed."""
    manifest_path = artifact_dir / "player_forecast_manifest.json"
    model_path = artifact_dir / "player_forecast_model.joblib"
    resolved_dir = artifact_dir.resolve(strict=False)
    for core_file in (manifest_path, model_path):
        if core_file.is_symlink() or not core_file.resolve(strict=False).is_relative_to(resolved_dir):
            raise ValueError(f"Symlink or out-of-directory constituent artifact is forbidden: {core_file.name}")
    if not manifest_path.exists() or not model_path.exists():
        raise FileNotFoundError(f"Missing player forecast artifact bundle in {artifact_dir}")
    if require_checksum and (not expected_model_sha256 or not expected_model_sha256.strip()):
        raise ValueError("Expected SHA-256 checksum is required for fail-closed player forecast verification.")

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    actual_sha = hashlib.sha256(model_path.read_bytes()).hexdigest()
    recorded_sha = str(manifest.get("artifact_sha256") or "").strip().lower()
    if require_checksum and (not recorded_sha or actual_sha != recorded_sha):
        raise ValueError("Player forecast artifact SHA-256 mismatch against manifest.")
    if expected_model_sha256 is not None and actual_sha != expected_model_sha256.strip().lower():
        raise ValueError("Player forecast artifact SHA-256 mismatch against expected checksum.")

    bundle = joblib.load(model_path)
    for key in ("version", "format", "task", "horizon", "promoted", "gates_passed"):
        if manifest.get(key) != bundle.get(key):
            raise ValueError(f"Player forecast manifest/bundle mismatch for '{key}'.")
    return manifest, bundle
