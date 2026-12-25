"""Tests for atomic artifact creation, full-bundle SHA-256 integrity, offline/online parity, and rollback."""

import json
from pathlib import Path

import joblib
import numpy as np
import pytest
from fastapi.testclient import TestClient

import crickbro_ml.train_win_prob as train_mod
from crickbro_ml.app import app, model_store
from crickbro_ml.evaluate import clip_win_probabilities, clip_win_probability
from crickbro_ml.features import build_point_in_time_dataset
from crickbro_ml.train_win_prob import TrainingConfig, compute_file_sha256, train_format_pipelines
from tests.test_format_pipelines import _make_format_matches

client = TestClient(app)


def test_atomic_publication_and_no_partial_dir_on_failure(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    rows = _make_format_matches("T20", 40, snapshots_per_match=20)
    snaps, outcome_summary = build_point_in_time_dataset(rows)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=100, n_bootstrap=100)

    # 1. Simulate mid-write failure during joblib.dump
    def _boom(*args, **kwargs):
        raise RuntimeError("Simulated disk failure")

    monkeypatch.setattr(train_mod.joblib, "dump", _boom)
    with pytest.raises(RuntimeError, match="Simulated disk failure"):
        train_format_pipelines(snaps, tmp_path, version="wp-fail-v1", config=cfg)

    final_dir = tmp_path / "win_probability" / "wp-fail-v1-t20"
    assert not final_dir.exists()
    leftover_tmp = list((tmp_path / "win_probability").glob(".tmp-*"))
    assert leftover_tmp == []

    # 2. Restore joblib.dump and verify clean atomic publication + collision protection
    monkeypatch.undo()
    dataset_meta = {
        "dataset_version_ids": ["dv-test-1"],
        "reconciled_match_count": 40,
        "dataset_snapshot_hash": "a" * 64,
    }
    res = train_format_pipelines(
        snaps,
        tmp_path,
        version="wp-imm-v1",
        config=cfg,
        dataset_metadata=dataset_meta,
        outcome_summary=outcome_summary,
    )
    t20 = res["T20"]
    assert t20.artifact_path is not None and t20.artifact_path.exists()
    assert t20.evaluation_report_path is not None and t20.evaluation_report_path.exists()
    assert t20.calibration_plot_path is not None and t20.calibration_plot_path.exists()

    manifest = json.loads((t20.artifact_path.parent / "manifest.json").read_text(encoding="utf-8"))
    eval_report = json.loads(t20.evaluation_report_path.read_text(encoding="utf-8"))
    assert manifest["sha256_checksum"] == compute_file_sha256(t20.artifact_path)
    assert manifest["artifact_checksums"]["model.joblib"] == compute_file_sha256(t20.artifact_path)
    assert manifest["artifact_checksums"]["evaluation_report.json"] == compute_file_sha256(t20.evaluation_report_path)
    assert manifest["artifact_checksums"]["calibration_t20.svg"] == compute_file_sha256(t20.calibration_plot_path)
    assert manifest["dataset_metadata"] == eval_report["dataset_metadata"]
    for key in (
        "dataset_version_ids",
        "reconciled_match_count",
        "format_selected_match_count",
        "format_dataset_snapshot_hash",
        "dataset_snapshot_hash",
        "snapshot_hash_mismatch_detected",
    ):
        assert key in manifest["dataset_metadata"]
        assert manifest["dataset_metadata"][key] == eval_report["dataset_metadata"][key]
    assert manifest["dataset_metadata"]["dataset_version_ids"] == ["dv-test-1"]
    assert manifest["dataset_metadata"]["reconciled_match_count"] == 40
    assert manifest["dataset_metadata"]["format_selected_match_count"] == 40
    assert manifest["dataset_metadata"]["snapshot_hash_mismatch_detected"] is True
    assert manifest["outcome_summary"]["included_matches"] == 40
    assert manifest["promoted"] is False

    # Existing version collision must fail closed
    with pytest.raises(FileExistsError, match="Immutable artifact directory already exists"):
        train_format_pipelines(snaps, tmp_path, version="wp-imm-v1", config=cfg)


def test_tampered_manifest_eval_report_svg_and_model_all_fail_closed(tmp_path: Path):
    rows = _make_format_matches("T20", 40, snapshots_per_match=20)
    snaps, _ = build_point_in_time_dataset(rows)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=100, n_bootstrap=100)
    res = train_format_pipelines(snaps, tmp_path, version="wp-tamper-v1", config=cfg)
    t20 = res["T20"]
    assert t20.artifact_path and t20.sha256_checksum and t20.evaluation_report_path and t20.calibration_plot_path
    art_dir = t20.artifact_path.parent

    # 1. Tampered evaluation_report.json
    orig_eval = t20.evaluation_report_path.read_text(encoding="utf-8")
    t20.evaluation_report_path.write_text(orig_eval + "\n ", encoding="utf-8")
    with pytest.raises(ValueError, match="Checksum mismatch for evaluation_report.json"):
        model_store.load_artifact(t20.artifact_path, t20.sha256_checksum)
    t20.evaluation_report_path.write_text(orig_eval, encoding="utf-8")

    # 2. Tampered calibration SVG
    orig_svg = t20.calibration_plot_path.read_text(encoding="utf-8")
    t20.calibration_plot_path.write_text(orig_svg + "<!-- tampered -->", encoding="utf-8")
    with pytest.raises(ValueError, match="Checksum mismatch for calibration_t20.svg"):
        model_store.load_artifact(t20.artifact_path, t20.sha256_checksum)
    t20.calibration_plot_path.write_text(orig_svg, encoding="utf-8")

    # 3. Tampered manifest.json (flag flip or malformed JSON)
    manifest_path = art_dir / "manifest.json"
    orig_manifest = manifest_path.read_text(encoding="utf-8")
    tampered_m = json.loads(orig_manifest)
    tampered_m["promoted"] = True
    manifest_path.write_text(json.dumps(tampered_m), encoding="utf-8")
    with pytest.raises(ValueError, match="Manifest promoted flag mismatch"):
        model_store.load_artifact(t20.artifact_path, t20.sha256_checksum)

    manifest_path.write_text("{not-valid-json", encoding="utf-8")
    with pytest.raises(ValueError, match="Malformed manifest.json"):
        model_store.load_artifact(t20.artifact_path, t20.sha256_checksum)
    manifest_path.write_text(orig_manifest, encoding="utf-8")

    # 4. Tampered model.joblib
    orig_bytes = t20.artifact_path.read_bytes()
    t20.artifact_path.write_bytes(orig_bytes + b"\x00")
    with pytest.raises(ValueError, match="Artifact checksum mismatch"):
        model_store.load_artifact(t20.artifact_path, t20.sha256_checksum)
    t20.artifact_path.write_bytes(orig_bytes)


def test_offline_online_probability_parity():
    raw = np.array([0.0, 0.004, 0.1234567, 0.996, 1.0], dtype=np.float64)
    vec = clip_win_probabilities(raw)
    scalar = [clip_win_probability(float(x)) for x in raw]
    assert vec.tolist() == scalar
    assert vec.tolist() == [0.01, 0.01, 0.123457, 0.99, 0.99]


def test_stage1_fallback_and_fail_closed_rollback_behavior(tmp_path: Path):
    rows = _make_format_matches("T20", 40, snapshots_per_match=20)
    snaps, _ = build_point_in_time_dataset(rows)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=100, n_bootstrap=100)
    res_v1 = train_format_pipelines(snaps, tmp_path, version="wp-rb-v1", config=cfg)
    t20_v1 = res_v1["T20"]
    assert t20_v1.artifact_path is not None and t20_v1.sha256_checksum is not None

    # 1. Loading an unpromoted artifact keeps ML disabled (INSUFFICIENT_DATA -> Stage 1 fallback in Spring Boot)
    model_store.load_artifact(t20_v1.artifact_path, t20_v1.sha256_checksum)
    resp = client.post(
        "/predict/win-probability",
        json={"format": "T20", "innings_number": 1, "runs": 30, "wickets": 1, "legal_balls": 24, "max_overs": 20},
    )
    assert resp.status_code == 200
    assert resp.json()["status"] == "INSUFFICIENT_DATA"

    # 2. Simulate an active promoted v1 model, then fail-closed rollback when v2 checksum is corrupt
    bundle_v1 = joblib.load(t20_v1.artifact_path)
    bundle_v1["promoted"] = True
    model_store.bundle = bundle_v1

    with pytest.raises(ValueError, match="checksum mismatch"):
        model_store.load_artifact(t20_v1.artifact_path, "f" * 64)
    # Active v1 remains intact after failed load
    assert model_store.bundle["version"] == "wp-rb-v1"

    # 3. Rollback to Stage 1 fallback (clear store) returns INSUFFICIENT_DATA cleanly
    model_store.clear()
    resp_after_clear = client.post(
        "/predict/win-probability",
        json={"format": "T20", "innings_number": 1, "runs": 30, "wickets": 1, "legal_balls": 24, "max_overs": 20},
    )
    assert resp_after_clear.status_code == 200
    assert resp_after_clear.json()["status"] == "INSUFFICIENT_DATA"
