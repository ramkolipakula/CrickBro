"""FastAPI inference contract and INSUFFICIENT_DATA guardrail tests."""

from pathlib import Path
import pytest

from fastapi.testclient import TestClient

from crickbro_ml.app import app, bowling_imitation_store, bowling_outcome_store, model_store
from crickbro_ml.bowling_features import build_over_outcome_dataset, build_over_start_bowling_dataset
from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.train_bowling_imitation import BowlingImitationConfig, train_bowling_imitation_pipelines
from crickbro_ml.train_bowling_outcome import BowlingOutcomeConfig, train_bowling_outcome_pipelines
from crickbro_ml.train_win_prob import train_and_evaluate
from tests.test_bowling_imitation import _synthetic_bowling_matches
from tests.test_bowling_outcome import _synthetic_outcome_matches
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


def test_bowling_allocation_endpoint_independent_stores_and_fail_closed(tmp_path: Path):
    bowling_imitation_store.clear()
    bowling_outcome_store.clear()

    payload = {
        "format": "T20",
        "innings_number": 1,
        "over_number": 16,
        "runs_prior": 130,
        "wickets_prior": 4,
        "legal_balls_prior": 96,
        "max_overs": 20,
        "candidates": [
            {"name": "PaceA", "role": "PACE", "overs_bowled": 2, "remaining_overs": 2, "runs_conceded_prior": 18, "wickets_prior": 1, "bowled_previous_over": False},
            {"name": "SpinB", "role": "SPIN", "overs_bowled": 3, "remaining_overs": 1, "runs_conceded_prior": 24, "wickets_prior": 0, "bowled_previous_over": True},
        ],
    }

    # 1. No models loaded -> overall INSUFFICIENT_DATA
    resp_empty = client.post("/predict/bowling-allocation", json=payload)
    assert resp_empty.status_code == 200
    body_empty = resp_empty.json()
    assert body_empty["status"] == "INSUFFICIENT_DATA"
    assert body_empty["historical_decision_imitation"]["status"] == "INSUFFICIENT_DATA"
    assert body_empty["tactical_outcomes"]["status"] == "INSUFFICIENT_DATA"

    # 2. Load & promote ONLY imitation model; outcome model remains unpromoted ->
    #    imitation returns OK while tactical_outcomes independently returns INSUFFICIENT_DATA!
    bi_snaps, bi_sum = build_over_start_bowling_dataset(_synthetic_bowling_matches("T20", 30))
    bi_res = train_bowling_imitation_pipelines(
        bi_snaps,
        tmp_path / "bi",
        version="bi-api-v1",
        config=BowlingImitationConfig(min_test_matches=4, min_test_overs=50),
        dataset_summary=bi_sum,
    )
    bowling_imitation_store.load_artifact(bi_res["T20"].artifact_path, bi_res["T20"].sha256_checksum)
    # Unpromoted by default -> still INSUFFICIENT_DATA
    assert client.post("/predict/bowling-allocation", json=payload).json()["historical_decision_imitation"]["status"] == "INSUFFICIENT_DATA"

    bowling_imitation_store.bundle["promoted"] = True
    resp_im_only = client.post("/predict/bowling-allocation", json=payload)
    assert resp_im_only.status_code == 200
    b_im = resp_im_only.json()
    assert b_im["status"] == "OK"
    assert b_im["historical_decision_imitation"]["status"] == "OK"
    assert b_im["historical_decision_imitation"]["top_role"] in ("PACE", "SPIN")
    assert b_im["tactical_outcomes"]["status"] == "INSUFFICIENT_DATA"

    # 3. Load & promote tactical outcome model -> mixed PaceA (PACE) + UnkC (UNKNOWN) + SpinB (bowled_previous_over=True)
    bo_snaps = build_over_outcome_dataset(_synthetic_outcome_matches("T20", 30))
    bo_res = train_bowling_outcome_pipelines(
        bo_snaps,
        tmp_path / "bo",
        version="bo-api-v1",
        config=BowlingOutcomeConfig(min_test_matches=4, min_test_overs=50, min_phase_overs=5),
    )
    bowling_outcome_store.load_artifact(bo_res["T20"].artifact_path, bo_res["T20"].sha256_checksum)
    bowling_outcome_store.bundle["promoted"] = True

    mixed_payload = {
        **payload,
        "candidates": [
            *payload["candidates"],
            {"name": "UnkC", "role": "UNKNOWN", "overs_bowled": 1, "remaining_overs": 3, "runs_conceded_prior": 8, "wickets_prior": 0, "bowled_previous_over": False},
        ],
    }
    resp_both = client.post("/predict/bowling-allocation", json=mixed_payload).json()
    assert resp_both["status"] == "OK"
    tact = resp_both["tactical_outcomes"]
    assert tact["status"] == "OK"
    assert tact["training_sample_count"] > 0
    assert tact["phase_sample_count"] >= 5
    assert len(tact["selection_bias_notes"]) == 4
    est_by_name = {e["bowler"]: e for e in tact["estimates"]}
    assert set(est_by_name.keys()) == {"PaceA", "UnkC"}  # SpinB excluded due to bowled_previous_over=True
    assert est_by_name["PaceA"]["status"] == "OK"
    assert est_by_name["PaceA"]["expected_runs_interval"]["low"] <= est_by_name["PaceA"]["expected_runs"] <= est_by_name["PaceA"]["expected_runs_interval"]["high"]
    assert 0.01 <= est_by_name["PaceA"]["wicket_probability_interval"]["low"] <= est_by_name["PaceA"]["wicket_prob"] <= est_by_name["PaceA"]["wicket_probability_interval"]["high"] <= 0.99
    assert est_by_name["UnkC"]["status"] == "INSUFFICIENT_DATA"
    assert est_by_name["UnkC"]["expected_runs"] is None

    # 3b. All candidates UNKNOWN -> tactical_outcomes MUST be INSUFFICIENT_DATA while imitation remains OK
    all_unk_payload = {
        **payload,
        "candidates": [
            {"name": "UnkC", "role": "UNKNOWN", "overs_bowled": 1, "remaining_overs": 3, "runs_conceded_prior": 8, "wickets_prior": 0, "bowled_previous_over": False},
        ],
    }
    resp_all_unk = client.post("/predict/bowling-allocation", json=all_unk_payload).json()
    assert resp_all_unk["historical_decision_imitation"]["status"] == "OK"
    assert resp_all_unk["tactical_outcomes"]["status"] == "INSUFFICIENT_DATA"

    # 3c. Unsupported phase (e.g. min_phase_overs higher than phase sample count) -> INSUFFICIENT_DATA
    bowling_outcome_store.bundle["min_phase_overs"] = 99999
    resp_unsup_phase = client.post("/predict/bowling-allocation", json=payload).json()
    assert resp_unsup_phase["tactical_outcomes"]["status"] == "INSUFFICIENT_DATA"
    assert "Insufficient training/evaluation support for phase" in resp_unsup_phase["tactical_outcomes"]["reason"]
    assert resp_unsup_phase["historical_decision_imitation"]["status"] == "OK"

    # 3d. Out-of-range over_number (>= max_overs) -> INSUFFICIENT_DATA
    resp_oor = client.post("/predict/bowling-allocation", json={**payload, "over_number": 20, "max_overs": 20}).json()
    assert resp_oor["status"] == "INSUFFICIENT_DATA"
    assert resp_oor["tactical_outcomes"]["status"] == "INSUFFICIENT_DATA"

    # 4. TEST format always returns INSUFFICIENT_DATA
    test_payload = {**payload, "format": "TEST"}
    resp_test = client.post("/predict/bowling-allocation", json=test_payload).json()
    assert resp_test["status"] == "INSUFFICIENT_DATA"

    bowling_imitation_store.clear()
    bowling_outcome_store.clear()
