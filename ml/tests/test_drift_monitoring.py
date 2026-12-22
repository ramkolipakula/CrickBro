"""Phase 20-01 tests for PSI drift calculation, thresholds, non-demotion, and endpoints."""

from __future__ import annotations

import numpy as np
import pytest
from fastapi.testclient import TestClient

from crickbro_ml.app import create_app
from crickbro_ml.drift import (
    DEFAULT_MIN_DRIFT_SAMPLES,
    PSI_INVESTIGATION_THRESHOLD,
    PSI_STABLE_THRESHOLD,
    build_reference_bins,
    compute_psi,
    evaluate_slot_drift,
)
from crickbro_ml.registry import ModelRegistry, player_forecast_slot, win_prob_slot
from tests.phase20_test_helpers import sign_promoted_player_forecast_artifact, sign_promoted_win_prob_artifact


def test_psi_identity_zero_bin_smoothing_and_non_finite_rejection():
    ref_vals = np.linspace(0.0, 1.0, 500)
    edges, ref_props = build_reference_bins(ref_vals, n_bins=10, fixed_probability_grid=True)
    psi_same, _, _ = compute_psi(ref_props, ref_vals, edges)
    assert psi_same == 0.0

    # Extreme concentration in one bin tests zero-count smoothing (must remain finite and large)
    shifted = np.full(200, 0.99)
    psi_shifted, _, _ = compute_psi(ref_props, shifted, edges)
    assert psi_shifted > PSI_INVESTIGATION_THRESHOLD

    with pytest.raises(ValueError, match="non-finite"):
        compute_psi(ref_props, [0.1, float("nan"), 0.5], edges)


def test_drift_sample_threshold_insufficient_data_and_non_destructive_thresholds(tmp_path):
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)
    t20_dir, t20_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-drift-v1")
    reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)

    rng = np.random.default_rng(42)
    ref_runs = rng.normal(loc=100.0, scale=20.0, size=500)
    edges_r, props_r = build_reference_bins(ref_runs, n_bins=10)
    baseline = {"runs": {"bin_edges": edges_r, "proportions": props_r}}

    # 1. Below N=100 minimum sample gate -> INSUFFICIENT_DATA
    too_small = evaluate_slot_drift(
        slot_key=win_prob_slot("T20").as_key_str(),
        model_version="wp-drift-v1",
        metric_family="win_probability",
        reference_bins=baseline,
        current_features={"runs": ref_runs[: DEFAULT_MIN_DRIFT_SAMPLES - 1].tolist()},
    )
    assert too_small.status == "INSUFFICIENT_DATA"
    assert too_small.investigation_required is False
    assert too_small.auto_demote is False

    # 2. Matching distribution -> STABLE (< 0.10)
    stable = evaluate_slot_drift(
        slot_key=win_prob_slot("T20").as_key_str(),
        model_version="wp-drift-v1",
        metric_family="win_probability",
        reference_bins=baseline,
        current_features={"runs": rng.normal(loc=100.0, scale=20.0, size=250).tolist()},
    )
    assert stable.status == "STABLE"
    assert stable.max_psi is not None and stable.max_psi < PSI_STABLE_THRESHOLD
    assert stable.investigation_required is False

    # 3. Mild shift -> MODERATE_SHIFT (0.10 <= PSI <= 0.20)
    mild = evaluate_slot_drift(
        slot_key=win_prob_slot("T20").as_key_str(),
        model_version="wp-drift-v1",
        metric_family="win_probability",
        reference_bins=baseline,
        current_features={"runs": rng.normal(loc=106.8, scale=20.0, size=1000).tolist()},
    )
    assert mild.status == "MODERATE_SHIFT", f"Got {mild.status} with max_psi={mild.max_psi}"
    assert PSI_STABLE_THRESHOLD <= (mild.max_psi or 0.0) <= PSI_INVESTIGATION_THRESHOLD
    assert mild.investigation_required is False

    # 4. Large shift -> INVESTIGATION_REQUIRED (> 0.20), auto_demote=False, model stays active!
    large = evaluate_slot_drift(
        slot_key=win_prob_slot("T20").as_key_str(),
        model_version="wp-drift-v1",
        metric_family="win_probability",
        reference_bins=baseline,
        current_features={"runs": rng.normal(loc=160.0, scale=15.0, size=250).tolist()},
        settled_y_true=[1, 0, 1, 0, 1] * 25,
        settled_y_pred=[0.78, 0.22, 0.71, 0.30, 0.80] * 25,
    )
    assert large.status == "INVESTIGATION_REQUIRED"
    assert large.max_psi is not None and large.max_psi > PSI_INVESTIGATION_THRESHOLD
    assert large.investigation_required is True
    assert large.auto_demote is False
    assert large.settled_performance is not None
    assert "brier_score" in large.settled_performance.metrics
    assert "ece" in large.settled_performance.metrics

    # Model remains active and promoted (drift investigation MUST NOT demote automatically)
    assert reg.get_active(win_prob_slot("T20")) is not None


def test_drift_monitoring_endpoint_auth_and_player_forecast_settled_metrics(tmp_path, monkeypatch):
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)
    pf_dir, pf_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf", fmt="T20", task="BATTING", horizon="NEXT_1_MATCH", version="pf-drift-v1"
    )
    reg.register_and_activate(player_forecast_slot("T20", "BATTING", "NEXT_1_MATCH"), pf_dir, pf_sha)

    app = create_app(reg)
    client = TestClient(app)

    edges, props = build_reference_bins(np.linspace(15.0, 45.0, 200), n_bins=10)
    payload = {
        "model_family": "player_forecast",
        "format": "T20",
        "task": "BATTING",
        "horizon": "NEXT_1_MATCH",
        "reference_bins": {"career_mean": {"bin_edges": edges, "proportions": props}},
        "current_features": {"career_mean": np.linspace(55.0, 85.0, 120).tolist()},
        "settled_y_true": [30.0] * 40,
        "settled_y_pred": [28.0] * 40,
        "settled_interval_low": [20.0] * 40,
        "settled_interval_high": [38.0] * 40,
    }

    # Missing server token config -> 403
    monkeypatch.delenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", raising=False)
    assert client.post("/monitoring/drift", json=payload).status_code == 403

    # Configured server token but missing/wrong Bearer -> 401 / 403
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "ops-secret-token")
    assert client.post("/monitoring/drift", json=payload).status_code == 401
    assert client.post("/monitoring/drift", json=payload, headers={"Authorization": "Bearer wrong"}).status_code == 403

    # Authorized call -> 200 with investigation_required=True and auto_demote=False
    ok = client.post(
        "/monitoring/drift",
        json=payload,
        headers={"Authorization": "Bearer ops-secret-token", "X-Correlation-Id": "drift-check-01"},
    )
    assert ok.status_code == 200
    assert ok.headers["X-Correlation-Id"] == "drift-check-01"
    body = ok.json()
    assert body["status"] == "INVESTIGATION_REQUIRED"
    assert body["investigation_required"] is True
    assert body["auto_demote"] is False
    assert body["model_version"] == "pf-drift-v1"
    assert body["settled_performance"]["status"] == "OK"
    assert body["settled_performance"]["metrics"]["interval_coverage_80"] == 1.0
    assert reg.get_active(player_forecast_slot("T20", "BATTING", "NEXT_1_MATCH")) is not None


def test_missing_features_half_settled_pairs_min_settled_and_non_binary_targets(tmp_path, monkeypatch):
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)
    t20_dir, t20_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-drift-strict-v1")
    reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)
    app = create_app(reg)
    client = TestClient(app)
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "ops-secret-token")
    auth = {"Authorization": "Bearer ops-secret-token"}

    edges, props = build_reference_bins(np.linspace(0, 100, 200), n_bins=10)
    ref = {
        "runs": {"bin_edges": edges, "proportions": props},
        "wickets": {"bin_edges": edges, "proportions": props},
    }

    # 1. Missing required feature ('wickets') MUST return INSUFFICIENT_DATA, never STABLE!
    miss_resp = client.post(
        "/monitoring/drift",
        json={
            "model_family": "win_probability",
            "format": "T20",
            "reference_bins": ref,
            "current_features": {"runs": np.linspace(0, 100, 150).tolist()},
        },
        headers=auth,
    )
    assert miss_resp.status_code == 200
    assert miss_resp.json()["status"] == "INSUFFICIENT_DATA"
    assert "wickets" in miss_resp.json()["reason"]

    # 2. Half-supplied settled pair MUST fail closed (422)
    half_resp = client.post(
        "/monitoring/drift",
        json={
            "model_family": "win_probability",
            "format": "T20",
            "reference_bins": {"runs": {"bin_edges": edges, "proportions": props}},
            "current_features": {"runs": np.linspace(0, 100, 150).tolist()},
            "settled_y_true": [1.0, 0.0],
        },
        headers=auth,
    )
    assert half_resp.status_code == 422

    # 3. Too few settled observations (< 30) returns settled_performance.status = INSUFFICIENT_DATA with empty metrics
    small_settled = client.post(
        "/monitoring/drift",
        json={
            "model_family": "win_probability",
            "format": "T20",
            "reference_bins": {"runs": {"bin_edges": edges, "proportions": props}},
            "current_features": {"runs": np.linspace(0, 100, 150).tolist()},
            "settled_y_true": [1.0, 0.0] * 5,
            "settled_y_pred": [0.8, 0.2] * 5,
        },
        headers=auth,
    )
    assert small_settled.status_code == 200
    sp = small_settled.json()["settled_performance"]
    assert sp["status"] == "INSUFFICIENT_DATA"
    assert sp["metrics"] == {}

    # 4. Non-binary target for win_probability MUST fail closed (422)
    bad_target = client.post(
        "/monitoring/drift",
        json={
            "model_family": "win_probability",
            "format": "T20",
            "reference_bins": {"runs": {"bin_edges": edges, "proportions": props}},
            "current_features": {"runs": np.linspace(0, 100, 150).tolist()},
            "settled_y_true": [0.5] * 35,
            "settled_y_pred": [0.5] * 35,
        },
        headers=auth,
    )
    assert bad_target.status_code == 422
