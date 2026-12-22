import hashlib
import json
from datetime import date, timedelta
from pathlib import Path

import joblib
import numpy as np
import pytest
from fastapi.testclient import TestClient

from crickbro_ml.app import app, player_forecast_store
from crickbro_ml.player_features import PlayerAppearance, build_player_samples
from crickbro_ml.train_player_forecast import (
    train_and_evaluate_player_forecast,
    two_way_bootstrap_delta_mae,
    verify_player_forecast_bundle,
)


def _generate_synthetic_samples():
    start = date(2024, 1, 1)
    rng = np.random.default_rng(7)
    apps = []
    for p_idx in range(18):
        pid = f"player_{p_idx}"
        base_skill = 20.0 + p_idx * 1.5
        form = 0.0
        for m_idx in range(70):
            d = start + timedelta(days=m_idx * 2)
            form = 0.9 * form + float(rng.normal(0.0, 4.0))
            runs = max(0, int(round(base_skill + form + rng.normal(0.0, 1.5))))
            apps.append(
                PlayerAppearance(
                    player_id=pid,
                    match_id=f"match_{m_idx}",
                    match_date=d,
                    format="T20",
                    batted=True,
                    runs_scored=runs,
                    balls_faced=22,
                )
            )
    return build_player_samples(
        apps,
        fmt="T20",
        task="BATTING",
        horizon="NEXT_1_MATCH",
        t_train_end=start + timedelta(days=40),
        t_val_end=start + timedelta(days=60),
    )


def test_training_gates_calibration_and_atomic_sha256(tmp_path: Path):
    samples = _generate_synthetic_samples()
    report = train_and_evaluate_player_forecast(samples, artifact_dir=tmp_path, seed=42)

    assert report["status"] == "OK"
    assert report["test_matches"] >= 30
    assert report["test_players"] >= 15
    assert report["test_observations"] >= 50
    assert report["mae_ml"] <= 0.95 * report["mae_baseline"]
    assert report["bootstrap"]["ci_low"] > 0.0
    assert 0.72 <= report["test_interval_coverage"] <= 0.88
    assert report["gates_passed"] is True
    assert report["promoted"] is False

    model_file = tmp_path / "player_forecast_model.joblib"
    manifest_file = tmp_path / "player_forecast_manifest.json"
    assert model_file.exists() and manifest_file.exists()
    assert hashlib.sha256(model_file.read_bytes()).hexdigest() == report["artifact_sha256"]


def test_two_way_bootstrap_zero_weight_redraw_and_insufficient_data():
    res_small = two_way_bootstrap_delta_mae(
        y_true=np.ones(10),
        y_ml=np.zeros(10),
        y_base=np.ones(10),
        match_ids=[f"m{i}" for i in range(10)],
        player_ids=[f"p{i}" for i in range(10)],
    )
    assert res_small.status == "INSUFFICIENT_DATA"

    n = 50
    res_sparse = two_way_bootstrap_delta_mae(
        y_true=np.full(n, 10.0),
        y_ml=np.full(n, 9.0),
        y_base=np.full(n, 5.0),
        match_ids=[f"m{i}" for i in range(n)],
        player_ids=[f"p{i}" for i in range(n)],
        n_resamples=20,
        seed=123,
    )
    assert res_sparse.status == "OK"
    assert res_sparse.resamples_completed == 20
    assert res_sparse.zero_weight_redraws >= 0

    # Construct sparse observation pairing (30 matches x 15 players, but only 15 diagonal pairs
    # plus 35 repeats on (m0, p0))? Better: 1 observation per (m_i, p_i) for i in 0..14 and
    # remaining on (m15..m29, p0) -> Wait: with 30 matches and 15 players, each resample has
    # ~37% chance of omitting a given single match/player; put all 50 obs on 1 match & 1 player?
    # No, require >=30 matches and >=15 players. Put 1 obs each on (m_0..m_29, p_0..p_14) -> actually
    # if 50 obs only pair m_i with p_0 for i=0..29 (30 obs) and (m_0, p_j) for j=1..14 (20 obs),
    # whenever p_0 AND m_0 are both missed (prob (1-1/15)^15 * (1-1/30)^30 ≈ 0.355 * 0.362 ≈ 12.8%),
    # total_w == 0 triggers a deterministic redraw!
    m_ids = [f"m{i}" for i in range(30)] + ["m0"] * 20
    p_ids = ["p0"] * 30 + [f"p{(j % 14) + 1}" for j in range(20)]
    res_redraw_1 = two_way_bootstrap_delta_mae(
        y_true=np.full(50, 10.0),
        y_ml=np.full(50, 9.0),
        y_base=np.full(50, 5.0),
        match_ids=m_ids,
        player_ids=p_ids,
        n_resamples=100,
        seed=7,
    )
    res_redraw_2 = two_way_bootstrap_delta_mae(
        y_true=np.full(50, 10.0),
        y_ml=np.full(50, 9.0),
        y_base=np.full(50, 5.0),
        match_ids=m_ids,
        player_ids=p_ids,
        n_resamples=100,
        seed=7,
    )
    assert res_redraw_1.status == "OK"
    assert res_redraw_1.zero_weight_redraws > 0
    assert res_redraw_1 == res_redraw_2


def test_api_serving_guards_disabled_ml_and_unpromoted_artifact(tmp_path: Path, monkeypatch):
    samples = _generate_synthetic_samples()
    report = train_and_evaluate_player_forecast(samples, artifact_dir=tmp_path, seed=42)
    model_path = tmp_path / "player_forecast_model.joblib"
    manifest_path = tmp_path / "player_forecast_manifest.json"

    client = TestClient(app)
    try:
        # 1. Task-specific eligibility failure always returns INSUFFICIENT_DATA
        monkeypatch.setenv("CRICKBRO_ML_ENABLED", "false")
        inelig = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "T20",
                "task": "BOWLING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 9,
                "balls_count": 80,
                "career_mean": 1.2,
            },
        )
        assert inelig.status_code == 200
        assert inelig.json()["status"] == "INSUFFICIENT_DATA"
        assert inelig.json()["source"] == "INSUFFICIENT_DATA"

        # 2. ML disabled returns Stage 1 deterministic fallback, NEVER ML-derived or unpromoted model
        player_forecast_store.load_artifact(model_path, report["artifact_sha256"])
        disabled = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "T20",
                "task": "BATTING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 15,
                "balls_count": 210,
                "career_mean": 32.0,
                "last5_mean": 45.0,
            },
        )
        assert disabled.status_code == 200
        d_body = disabled.json()
        assert d_body["status"] == "OK"
        assert d_body["source"] == "STAGE1_DETERMINISTIC_FALLBACK"
        assert d_body["point_estimate"] == 32.0  # Pure career_mean, never 0.6*last5 + 0.4*career
        assert d_body["interval_low"] is None
        assert d_body["interval_high"] is None
        assert d_body["model_version"] is None

        # 3. ML enabled with NO artifact fails closed
        monkeypatch.setenv("CRICKBRO_ML_ENABLED", "true")
        player_forecast_store.clear()
        no_model = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "T20",
                "task": "BATTING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 15,
                "balls_count": 210,
                "career_mean": 32.0,
                "last5_mean": 45.0,
            },
        )
        assert no_model.status_code == 200
        assert no_model.json()["status"] == "INSUFFICIENT_DATA"
        assert no_model.json()["source"] == "NO_PROMOTED_MODEL"

        # 4. ML enabled with promoted=False artifact fails closed (never served!)
        player_forecast_store.load_artifact(model_path, report["artifact_sha256"])
        unpromoted = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "T20",
                "task": "BATTING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 15,
                "balls_count": 210,
                "career_mean": 32.0,
                "last5_mean": 45.0,
            },
        )
        assert unpromoted.status_code == 200
        assert unpromoted.json()["status"] == "INSUFFICIENT_DATA"
        assert unpromoted.json()["source"] == "NO_PROMOTED_MODEL"

        # 5. Explicitly promoted artifact serves ML_MODEL for matching format/task/horizon, fails closed for mismatch
        bundle = joblib.load(model_path)
        bundle["promoted"] = True
        joblib.dump(bundle, model_path)
        new_sha = hashlib.sha256(model_path.read_bytes()).hexdigest()
        manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
        manifest["promoted"] = True
        manifest["artifact_sha256"] = new_sha
        manifest_path.write_text(json.dumps(manifest), encoding="utf-8")

        player_forecast_store.load_artifact(model_path, new_sha)
        ok_ml = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "T20",
                "task": "BATTING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 15,
                "balls_count": 210,
                "career_mean": 32.0,
                "last5_mean": 45.0,
                "last10_mean": 38.0,
                "prior_balls_mean": 22.0,
                "secondary_rate": 140.0,
            },
        )
        assert ok_ml.status_code == 200
        ml_body = ok_ml.json()
        assert ml_body["status"] == "OK"
        assert ml_body["source"] == "ML_MODEL"
        assert ml_body["model_version"] == "player-forecast-v1"
        assert ml_body["interval_low"] <= ml_body["point_estimate"] <= ml_body["interval_high"]

        # Mismatched format must fail closed
        wrong_fmt = client.post(
            "/predict/player-forecast",
            json={
                "player_id": "p1",
                "format": "ODI",
                "task": "BATTING",
                "horizon": "NEXT_1_MATCH",
                "innings_count": 15,
                "balls_count": 210,
                "career_mean": 32.0,
            },
        )
        assert wrong_fmt.json()["status"] == "INSUFFICIENT_DATA"
        assert wrong_fmt.json()["source"] == "NO_PROMOTED_MODEL"

        # 6. Checksum mismatch or missing expected checksum on load fails closed
        with pytest.raises(ValueError):
            player_forecast_store.load_artifact(model_path, "0" * 64)
        with pytest.raises(ValueError):
            verify_player_forecast_bundle(tmp_path, expected_model_sha256=None, require_checksum=True)
    finally:
        player_forecast_store.clear()
