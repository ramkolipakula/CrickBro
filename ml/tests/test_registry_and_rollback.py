"""Phase 20-01 tests for < 5s multi-instance rollback, failure recovery, auth, and concurrency."""

from __future__ import annotations

import json
import shutil
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

from fastapi.testclient import TestClient

from crickbro_ml.app import create_app
from crickbro_ml.registry import ModelRegistry, RegistryError, win_prob_slot
from tests.phase20_test_helpers import sign_promoted_win_prob_artifact

WP_PREDICT_T20 = {"format": "T20", "innings_number": 1, "runs": 85, "wickets": 2, "legal_balls": 60, "max_overs": 20}
WP_PREDICT_ODI = {"format": "ODI", "innings_number": 1, "runs": 140, "wickets": 3, "legal_balls": 150, "max_overs": 50}


def _setup_two_instances(tmp_path: Path, poll_interval_seconds: float = 0.05):
    art_root = tmp_path / "artifacts"
    reg_path = tmp_path / "registry.json"

    t20_v1_dir, t20_v1_sha = sign_promoted_win_prob_artifact(art_root, "T20", "wp-t20-v1")
    t20_v2_dir, t20_v2_sha = sign_promoted_win_prob_artifact(art_root, "T20", "wp-t20-v2")
    odi_v1_dir, odi_v1_sha = sign_promoted_win_prob_artifact(art_root, "ODI", "wp-odi-v1")

    reg_a = ModelRegistry(registry_path=reg_path, artifact_root=art_root, poll_interval_seconds=poll_interval_seconds)
    reg_a.register_and_activate(win_prob_slot("T20"), t20_v1_dir, t20_v1_sha)
    reg_a.register_and_activate(win_prob_slot("T20"), t20_v2_dir, t20_v2_sha)
    reg_a.register_and_activate(win_prob_slot("ODI"), odi_v1_dir, odi_v1_sha)

    reg_b = ModelRegistry(registry_path=reg_path, artifact_root=art_root, poll_interval_seconds=poll_interval_seconds)
    reg_b.refresh_from_disk(force=True)

    app_a = create_app(reg_a)
    app_b = create_app(reg_b)
    return (
        reg_path,
        art_root,
        t20_v1_dir,
        t20_v2_dir,
        reg_a,
        reg_b,
        TestClient(app_a),
        TestClient(app_b),
    )


def test_registry_endpoints_enforce_bearer_auth(tmp_path: Path, monkeypatch):
    _, _, _, _, _, _, client_a, _ = _setup_two_instances(tmp_path)
    rb_body = {"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"}

    monkeypatch.delenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", raising=False)
    assert client_a.post("/registry/refresh").status_code == 403
    assert client_a.post("/registry/rollback", json=rb_body).status_code == 403

    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    assert client_a.post("/registry/refresh").status_code == 401
    assert client_a.post("/registry/rollback", json=rb_body).status_code == 401
    assert client_a.post("/registry/refresh", headers={"Authorization": "Bearer bad"}).status_code == 403
    assert client_a.post("/registry/rollback", json=rb_body, headers={"Authorization": "Bearer bad"}).status_code == 403


def test_multi_instance_inprocess_rollback_under_5000ms_and_none_fallback(tmp_path: Path, monkeypatch):
    """
    Simulated in-process dual-instance convergence test sharing registry.json & artifact_root.
    Measures actual wall-clock convergence from rollback initiation until both instances report
    v1 on /health and live /predict/win-probability.
    """
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    reg_path, _, _, _, _, _, client_a, client_b = _setup_two_instances(tmp_path, poll_interval_seconds=0.05)

    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"
    assert client_b.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"

    t0 = time.perf_counter()
    rb_resp = client_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"},
        headers={"Authorization": "Bearer reg-admin-secret", "X-Correlation-Id": "rb-meas-01"},
    )
    assert rb_resp.status_code == 200
    assert rb_resp.headers["X-Correlation-Id"] == "rb-meas-01"
    assert rb_resp.json()["active_version"] == "wp-t20-v1"

    converged = False
    while (time.perf_counter() - t0) < 5.0:
        ha = client_a.get("/health").json()
        hb = client_b.get("/health").json()
        pa = client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()
        pb = client_b.post("/predict/win-probability", json=WP_PREDICT_T20).json()
        slot_k = win_prob_slot("T20").as_key_str()
        if (
            ha["slots"][slot_k]["version"] == "wp-t20-v1"
            and hb["slots"][slot_k]["version"] == "wp-t20-v1"
            and pa["model_version"] == "wp-t20-v1"
            and pb["model_version"] == "wp-t20-v1"
        ):
            converged = True
            break
        time.sleep(0.02)
    elapsed_ms = (time.perf_counter() - t0) * 1000.0
    print(f"PHASE20_ROLLBACK_CONVERGENCE_MS={elapsed_ms:.2f}")

    assert converged is True
    assert elapsed_ms < 5000.0

    # Unrelated ODI slot stayed untouched; append-only version history keeps wp-t20-v2
    assert client_b.post("/predict/win-probability", json=WP_PREDICT_ODI).json()["model_version"] == "wp-odi-v1"
    persisted = json.loads(reg_path.read_text(encoding="utf-8"))
    versions_hist = persisted["slots"][win_prob_slot("T20").as_key_str()]["versions"]
    assert {"wp-t20-v1", "wp-t20-v2"}.issubset(set(versions_hist.keys()))

    # Emergency rollback to NONE -> Stage 1 fallback while ODI continues serving
    rb_none = client_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "NONE"},
        headers={"Authorization": "Bearer reg-admin-secret"},
    )
    assert rb_none.status_code == 200
    assert rb_none.json()["mode"] == "STAGE1_FALLBACK"
    time.sleep(0.08)
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["status"] == "INSUFFICIENT_DATA"
    assert client_b.post("/predict/win-probability", json=WP_PREDICT_T20).json()["status"] == "INSUFFICIENT_DATA"
    assert client_b.post("/predict/win-probability", json=WP_PREDICT_ODI).json()["model_version"] == "wp-odi-v1"


def test_rollback_failure_modes_and_recovery(tmp_path: Path, monkeypatch):
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    auth = {"Authorization": "Bearer reg-admin-secret"}

    # 1. Restored artifact failing SHA-256 verification preserves healthy v2 cleanly and recovers once restored
    reg_path, _, t20_v1_dir, _, reg_a, reg_b, client_a, client_b = _setup_two_instances(tmp_path / "case1")
    v1_model = t20_v1_dir / "model.joblib"
    orig_v1_bytes = v1_model.read_bytes()
    v1_model.write_bytes(orig_v1_bytes + b"\x00")

    fail_tamper = client_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"},
        headers=auth,
    )
    assert fail_tamper.status_code == 422
    assert fail_tamper.json()["status"] == "ROLLBACK_FAILED"
    # Healthy v2 remains active on Instance A & B!
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"
    assert client_b.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"

    # Recovery after restoring clean signed v1
    v1_model.write_bytes(orig_v1_bytes)
    rec_ok = client_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"},
        headers=auth,
    )
    assert rec_ok.status_code == 200
    assert rec_ok.json()["active_version"] == "wp-t20-v1"

    # 2. Missing rollback directory fails cleanly and preserves healthy v2
    _, _, del_v1_dir, _, _, _, client_del, _ = _setup_two_instances(tmp_path / "case2")
    shutil.rmtree(del_v1_dir)
    fail_missing = client_del.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"},
        headers=auth,
    )
    assert fail_missing.status_code == 422
    assert fail_missing.json()["status"] == "ROLLBACK_FAILED"
    assert client_del.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"

    # 3. Corrupt registry metadata fails closed, keeps active snapshot safe, and recovers when fixed
    reg_c_path, _, _, _, _, _, client_c, _ = _setup_two_instances(tmp_path / "case3")
    valid_reg_text = reg_c_path.read_text(encoding="utf-8")
    reg_c_path.write_text("{corrupt-json", encoding="utf-8")
    bad_ref = client_c.post("/registry/refresh", headers=auth)
    assert bad_ref.status_code == 422
    assert bad_ref.json()["status"] == "FAILED"
    assert client_c.get("/health").json()["status"] == "degraded"
    # Existing verified in-memory v2 keeps serving safely rather than crashing
    assert client_c.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"
    # Restore valid registry metadata -> clean recovery
    reg_c_path.write_text(valid_reg_text, encoding="utf-8")
    good_ref = client_c.post("/registry/refresh", headers=auth)
    assert good_ref.status_code == 200
    assert good_ref.json()["status"] == "OK"
    assert client_c.get("/health").json()["status"] == "ok"

    # 4. One instance failing to refresh: A rolls back, B raises RegistryError on refresh -> does not report false convergence
    _, _, _, _, reg_ok_a, reg_fail_b, c_ok_a, c_fail_b = _setup_two_instances(tmp_path / "case4")
    assert c_ok_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "wp-t20-v1"},
        headers=auth,
    ).status_code == 200

    orig_read = reg_fail_b._read_registry_doc
    monkeypatch.setattr(reg_fail_b, "_read_registry_doc", lambda: (_ for _ in ()).throw(RegistryError("Simulated replica B refresh I/O failure")))
    ref_b = c_fail_b.post("/registry/refresh", headers=auth)
    assert ref_b.status_code == 422
    assert ref_b.json()["status"] == "FAILED"
    assert c_fail_b.get("/health").json()["integrity_status"] == "FAILED"
    # Restoring B's reader allows B to converge cleanly
    monkeypatch.setattr(reg_fail_b, "_read_registry_doc", orig_read)
    assert c_fail_b.post("/registry/refresh", headers=auth).status_code == 200
    assert c_fail_b.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v1"


def test_concurrent_predictions_during_rollback_are_atomic_and_error_free(tmp_path: Path, monkeypatch):
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    _, _, _, _, _, _, client_a, _ = _setup_two_instances(tmp_path, poll_interval_seconds=0.02)

    seen_t20_versions: list[str | None] = []
    seen_odi_versions: list[str | None] = []
    errors: list[Exception] = []

    def _spam_predictions(idx: int) -> None:
        try:
            for j in range(30):
                resp_t20 = client_a.post("/predict/win-probability", json=WP_PREDICT_T20)
                resp_odi = client_a.post("/predict/win-probability", json=WP_PREDICT_ODI)
                assert resp_t20.status_code == 200
                assert resp_odi.status_code == 200
                b_t20 = resp_t20.json()
                b_odi = resp_odi.json()
                assert b_t20["status"] == "OK"
                assert b_odi["status"] == "OK"
                seen_t20_versions.append(b_t20["model_version"])
                seen_odi_versions.append(b_odi["model_version"])
        except Exception as exc:
            errors.append(exc)

    def _toggle_rollbacks() -> None:
        try:
            for target in ("wp-t20-v1", "wp-t20-v2", "wp-t20-v1"):
                r = client_a.post(
                    "/registry/rollback",
                    json={"model_family": "win_probability", "format": "T20", "target_version": target},
                    headers={"Authorization": "Bearer reg-admin-secret"},
                )
                assert r.status_code == 200
                time.sleep(0.01)
        except Exception as exc:
            errors.append(exc)

    with ThreadPoolExecutor(max_workers=5) as pool:
        futs = [pool.submit(_spam_predictions, i) for i in range(4)]
        futs.append(pool.submit(_toggle_rollbacks))
        for f in futs:
            f.result()

    assert not errors
    assert set(seen_t20_versions).issubset({"wp-t20-v1", "wp-t20-v2"})
    assert set(seen_odi_versions) == {"wp-odi-v1"}
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v1"


def test_failed_replacement_refresh_preserves_healthy_slot_generation_and_prunes_removed_slots(tmp_path: Path, monkeypatch):
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    auth = {"Authorization": "Bearer reg-admin-secret"}
    reg_path, art_root, _, _, reg_a, _, client_a, _ = _setup_two_instances(tmp_path, poll_interval_seconds=0.05)

    t20_v3_dir, _ = sign_promoted_win_prob_artifact(art_root, "T20", "wp-t20-v3")
    t20_key = win_prob_slot("T20").as_key_str()
    odi_key = win_prob_slot("ODI").as_key_str()

    # Before bad refresh: healthy wp-t20-v2 active at recorded generation
    gen_before = client_a.get("/health").json()["registry_generation"]
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"

    # Update registry.json to invalid replacement wp-t20-v3 (bad sha256)
    doc = json.loads(reg_path.read_text(encoding="utf-8"))
    doc["generation"] = gen_before + 5
    doc["slots"][t20_key]["versions"]["wp-t20-v3"] = {
        "version": "wp-t20-v3",
        "artifact_dir": str(t20_v3_dir.relative_to(art_root)),
        "sha256": "0" * 64,
    }
    doc["slots"][t20_key]["active_version"] = "wp-t20-v3"
    reg_path.write_text(json.dumps(doc), encoding="utf-8")

    ref_bad = client_a.post("/registry/refresh", headers=auth)
    assert ref_bad.status_code == 200
    bad_body = ref_bad.json()
    assert bad_body["status"] == "DEGRADED"
    assert bad_body["integrity_status"] == "FAILED"
    # Generation MUST NOT advance on failed refresh; healthy wp-t20-v2 MUST survive!
    assert bad_body["registry_generation"] == gen_before
    assert bad_body["slots"][t20_key]["version"] == "wp-t20-v2"
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_T20).json()["model_version"] == "wp-t20-v2"

    # Error responses (e.g., bad rollback) must sanitize filesystem paths
    bad_rb = client_a.post(
        "/registry/rollback",
        json={"model_family": "win_probability", "format": "T20", "target_version": "missing-v9"},
        headers=auth,
    )
    assert bad_rb.status_code == 422
    assert str(tmp_path) not in bad_rb.text

    # Explicit slot removal in registry.json (deleting ODI slot completely) prunes stale in-memory entry
    clean_doc = json.loads(reg_path.read_text(encoding="utf-8"))
    clean_doc["generation"] = gen_before + 10
    clean_doc["slots"][t20_key]["active_version"] = "wp-t20-v2"
    del clean_doc["slots"][odi_key]
    reg_path.write_text(json.dumps(clean_doc), encoding="utf-8")

    ref_pruned = client_a.post("/registry/refresh", headers=auth)
    assert ref_pruned.status_code == 200
    assert ref_pruned.json()["status"] == "OK"
    assert ref_pruned.json()["registry_generation"] == gen_before + 10
    assert odi_key not in ref_pruned.json()["slots"]
    assert client_a.post("/predict/win-probability", json=WP_PREDICT_ODI).json()["status"] == "INSUFFICIENT_DATA"


def test_health_snapshot_stays_internally_consistent_during_swaps(tmp_path: Path, monkeypatch):
    monkeypatch.setenv("CRICKBRO_REGISTRY_ADMIN_TOKEN", "reg-admin-secret")
    _, _, _, _, _, _, client_a, _ = _setup_two_instances(tmp_path, poll_interval_seconds=0.05)
    t20_key = win_prob_slot("T20").as_key_str()
    errors: list[Exception] = []

    def _poll_health():
        try:
            for _ in range(40):
                h = client_a.get("/health").json()
                assert h["slots"][t20_key]["version"] in ("wp-t20-v1", "wp-t20-v2")
                # Check coherent single-lock invariant inside /health
                assert h["model_version"] in (h["slots"][t20_key]["version"], h["slots"][win_prob_slot("ODI").as_key_str()]["version"])
        except Exception as exc:
            errors.append(exc)

    def _flip_versions():
        try:
            for v in ("wp-t20-v1", "wp-t20-v2", "wp-t20-v1", "wp-t20-v2"):
                r = client_a.post(
                    "/registry/rollback",
                    json={"model_family": "win_probability", "format": "T20", "target_version": v},
                    headers={"Authorization": "Bearer reg-admin-secret"},
                )
                assert r.status_code == 200
        except Exception as exc:
            errors.append(exc)

    with ThreadPoolExecutor(max_workers=4) as pool:
        futs = [pool.submit(_poll_health) for _ in range(3)]
        futs.append(pool.submit(_flip_versions))
        for f in futs:
            f.result()

    assert not errors
