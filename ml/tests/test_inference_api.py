"""FastAPI inference contract and INSUFFICIENT_DATA guardrail tests."""

from pathlib import Path
import pytest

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

    # TEST format must return INSUFFICIENT_DATA rather than inventing draw_prob=0.0
    test_resp = client.post(
        "/predict/win-probability",
        json={
            "format": "TEST",
            "innings_number": 2,
            "runs": 120,
            "wickets": 3,
            "legal_balls": 180,
            "prior_lead": -300,
        },
    )
    assert test_resp.status_code == 200
    assert test_resp.json()["status"] == "INSUFFICIENT_DATA"

    # Missing second-innings target must return INSUFFICIENT_DATA
    no_target = client.post(
        "/predict/win-probability",
        json={
            "format": "T20",
            "innings_number": 2,
            "runs": 40,
            "wickets": 1,
            "legal_balls": 30,
            "max_overs": 20,
        },
    )
    assert no_target.status_code == 200
    assert no_target.json()["status"] == "INSUFFICIENT_DATA"


def test_health_and_correlation_id_validation():
    model_store.clear()
    valid_id = "req-123.abc:456_xyz"
    resp = client.get("/health", headers={"X-Correlation-Id": valid_id})
    assert resp.status_code == 200
    assert resp.headers.get("X-Correlation-Id") == valid_id
    body = resp.json()
    assert body["status"] == "ok"
    assert body["model_loaded"] is False
    assert body["promoted"] is False

    # Malformed or oversized correlation ID must be replaced with a generated UUID
    bad_resp = client.get("/health", headers={"X-Correlation-Id": "bad id with spaces\n<script>"})
    assert bad_resp.status_code == 200
    echoed = bad_resp.headers.get("X-Correlation-Id")
    assert echoed is not None
    assert echoed != "bad id with spaces\n<script>"
    assert len(echoed) == 36
    model_store.clear()


def test_model_store_fails_closed_on_missing_or_bad_checksum(tmp_path: Path):
    snaps = build_point_in_time_snapshots(_synthetic_matches(32))
    result = train_and_evaluate(snaps, tmp_path, version="wp-sec-v1", min_matches=30, min_snapshots=300)

    with pytest.raises(ValueError, match="CRICKBRO_WP_SHA256"):
        model_store.load_artifact(result.artifact_path, None)

    with pytest.raises(ValueError, match="checksum mismatch"):
        model_store.load_artifact(result.artifact_path, "0" * 64)

    with pytest.raises(FileNotFoundError):
        model_store.load_artifact(tmp_path / "nonexistent.joblib", "0" * 64)
