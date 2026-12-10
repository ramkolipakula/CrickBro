"""FastAPI inference contract and INSUFFICIENT_DATA guardrail tests."""

from pathlib import Path

from fastapi.testclient import TestClient

from crickbro_ml.app import app, model_store
from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.train_win_prob import train_and_evaluate
from tests.test_training_thresholds import _synthetic_matches

client = TestClient(app)


def test_predict_returns_insufficient_data_when_no_model_loaded():
    model_store.clear()
    resp = client.post(
        "/predict/win-probability",
        json={
            "format": "T20",
            "innings_number": 1,
            "runs": 45,
            "wickets": 1,
            "legal_balls": 30,
            "max_overs": 20,
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["status"] == "INSUFFICIENT_DATA"
    assert body["batting_win_prob"] is None


def test_predict_returns_ok_with_promoted_model_and_rejects_unbacked_format(tmp_path: Path):
    snaps = build_point_in_time_snapshots(_synthetic_matches(32))
    result = train_and_evaluate(snaps, tmp_path, version="wp-api-v1", min_matches=30, min_snapshots=300)
    model_store.load_artifact(result.artifact_path, result.sha256_checksum)
    # Force promoted=True for contract verification when synthetic data is small
    model_store.bundle["promoted"] = True

    ok_resp = client.post(
        "/predict/win-probability",
        json={
            "format": "T20",
            "innings_number": 2,
            "runs": 80,
            "wickets": 2,
            "legal_balls": 60,
            "max_overs": 20,
            "target": 150,
        },
    )
    assert ok_resp.status_code == 200
    ok_body = ok_resp.json()
    assert ok_body["status"] == "OK"
    assert 0.0 < ok_body["batting_win_prob"] < 1.0
    assert ok_body["model_version"] == "wp-api-v1"
    assert ok_body["calibration_ece"] is not None

    # Format without evaluation coverage (ODI) must return INSUFFICIENT_DATA
    odi_resp = client.post(
        "/predict/win-probability",
        json={
            "format": "ODI",
            "innings_number": 1,
            "runs": 80,
            "wickets": 2,
            "legal_balls": 60,
            "max_overs": 50,
        },
    )
    assert odi_resp.status_code == 200
    assert odi_resp.json()["status"] == "INSUFFICIENT_DATA"
    model_store.clear()
