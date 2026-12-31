"""Phase 20-01 tests for multi-slot routing, SHA-256 integrity, traversal safety, and env compatibility."""

from __future__ import annotations

import json
import os
import subprocess
import sys
from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from crickbro_ml.app import create_app
from crickbro_ml.registry import (
    ModelRegistry,
    ModelSlotKey,
    PathTraversalError,
    RegistryError,
    bowling_imitation_slot,
    bowling_outcome_slot,
    player_forecast_slot,
    win_prob_slot,
)
from tests.phase20_test_helpers import (
    resign_standard_artifact,
    sign_promoted_bowling_imitation_artifact,
    sign_promoted_bowling_outcome_artifact,
    sign_promoted_player_forecast_artifact,
    sign_promoted_win_prob_artifact,
)


def test_path_traversal_and_artifact_root_confinement(tmp_path: Path):
    artifact_root = tmp_path / "artifacts"
    artifact_root.mkdir()
    outside_root = tmp_path / "outside"
    art_dir, sha = sign_promoted_win_prob_artifact(outside_root, "T20", "wp-outside-v1")

    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)

    with pytest.raises(PathTraversalError):
        reg.register_and_activate(win_prob_slot("T20"), artifact_root / ".." / "outside" / art_dir.name, sha)

    with pytest.raises(PathTraversalError):
        reg.register_and_activate(win_prob_slot("T20"), art_dir, sha)

    # Corrupt registry.json containing a '..' traversal must fail closed on refresh
    t20_dir, t20_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-inside-v1")
    reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)

    malicious_doc = json.loads((tmp_path / "registry.json").read_text(encoding="utf-8"))
    slot_key = win_prob_slot("T20").as_key_str()
    malicious_doc["generation"] = 99
    malicious_doc["slots"][slot_key]["versions"]["wp-inside-v1"]["artifact_dir"] = "../outside/wp-outside-v1"
    (tmp_path / "registry.json").write_text(json.dumps(malicious_doc), encoding="utf-8")

    summary = reg.refresh_from_disk(force=True)
    assert summary["integrity_status"] == "FAILED"
    assert summary["slots"][slot_key]["loaded"] is False
    assert reg.get_active(win_prob_slot("T20")) is None


def test_registry_enforces_promoted_and_gates_passed_independently(tmp_path: Path):
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)

    # 1. promoted=True but gates_passed=False -> MUST REJECT
    wp_bad_gates, sha_bad_gates = sign_promoted_win_prob_artifact(
        artifact_root, "T20", "wp-gfail-v1", promoted=True, gates_passed=False
    )
    with pytest.raises(RegistryError, match="gates_passed"):
        reg.register_and_activate(win_prob_slot("T20"), wp_bad_gates, sha_bad_gates)

    # 2. promoted=False but gates_passed=True -> MUST REJECT
    wp_unprom, sha_unprom = sign_promoted_win_prob_artifact(
        artifact_root, "T20", "wp-unprom-v1", promoted=False, gates_passed=True
    )
    with pytest.raises(RegistryError, match="promoted"):
        reg.register_and_activate(win_prob_slot("T20"), wp_unprom, sha_unprom)

    # 3. Player forecast manifest vs bundle disagreement on gates_passed -> MUST REJECT
    pf_dir, pf_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf_bad", fmt="T20", task="BATTING", horizon="NEXT_1_MATCH", version="pf-bad-v1", promoted=True, gates_passed=True
    )
    m_path = pf_dir / "player_forecast_manifest.json"
    m = json.loads(m_path.read_text(encoding="utf-8"))
    m["gates_passed"] = False
    m_path.write_text(json.dumps(m), encoding="utf-8")
    with pytest.raises(ValueError, match="mismatch"):
        reg.register_and_activate(player_forecast_slot("T20", "BATTING", "NEXT_1_MATCH"), pf_dir, pf_sha)


def test_cross_family_compatibility_and_concurrent_multi_slot_routing(tmp_path: Path, monkeypatch):
    monkeypatch.setenv("CRICKBRO_ML_ENABLED", "true")
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)

    # Register all 4 families across multiple isolated slots simultaneously
    t20_dir, t20_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-t20-v1")
    odi_dir, odi_sha = sign_promoted_win_prob_artifact(artifact_root, "ODI", "wp-odi-v1")
    bi_t20_dir, bi_t20_sha = sign_promoted_bowling_imitation_artifact(artifact_root, "T20", "bi-v1")
    bo_t20_dir, bo_t20_sha = sign_promoted_bowling_outcome_artifact(artifact_root, "T20", "bo-v1")
    pf_bat_dir, pf_bat_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf-t20-bat", fmt="T20", task="BATTING", horizon="NEXT_1_MATCH", version="pf-t20-bat-v1"
    )
    pf_bowl_dir, pf_bowl_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf-odi-bowl", fmt="ODI", task="BOWLING", horizon="ROLLING_5_MATCH", version="pf-odi-bowl-v1"
    )

    reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)
    reg.register_and_activate(win_prob_slot("ODI"), odi_dir, odi_sha)
    reg.register_and_activate(bowling_imitation_slot("T20"), bi_t20_dir, bi_t20_sha)
    reg.register_and_activate(bowling_outcome_slot("T20"), bo_t20_dir, bo_t20_sha)
    reg.register_and_activate(player_forecast_slot("T20", "BATTING", "NEXT_1_MATCH"), pf_bat_dir, pf_bat_sha)
    reg.register_and_activate(player_forecast_slot("ODI", "BOWLING", "ROLLING_5_MATCH"), pf_bowl_dir, pf_bowl_sha)

    # Cross-slot mismatch refusal: ODI artifact cannot register into T20 slot
    with pytest.raises(RegistryError, match="format"):
        reg.register_and_activate(win_prob_slot("T20"), odi_dir, odi_sha)

    app = create_app(reg)
    client = TestClient(app)

    # Win Prob: T20 and ODI serve their independent versions concurrently; TEST remains heuristic-only
    wp_t20 = client.post("/predict/win-probability", json={"format": "T20", "innings_number": 1, "runs": 80, "wickets": 2, "legal_balls": 60, "max_overs": 20}).json()
    wp_odi = client.post("/predict/win-probability", json={"format": "ODI", "innings_number": 1, "runs": 150, "wickets": 3, "legal_balls": 180, "max_overs": 50}).json()
    wp_test = client.post("/predict/win-probability", json={"format": "TEST", "innings_number": 1, "runs": 200, "wickets": 4, "legal_balls": 240}).json()
    assert wp_t20["status"] == "OK" and wp_t20["model_version"] == "wp-t20-v1"
    assert wp_odi["status"] == "OK" and wp_odi["model_version"] == "wp-odi-v1"
    assert wp_test["status"] == "INSUFFICIENT_DATA"

    # Bowling: T20 works cleanly while ODI has no promoted bowling slot and returns INSUFFICIENT_DATA
    bowl_payload = {
        "format": "T20",
        "innings_number": 1,
        "over_number": 2,
        "runs_prior": 18,
        "wickets_prior": 1,
        "legal_balls_prior": 12,
        "max_overs": 20,
        "candidates": [{"name": "P1", "role": "PACE", "overs_bowled": 1, "remaining_overs": 3, "runs_conceded_prior": 6, "wickets_prior": 1, "bowled_previous_over": False}],
    }
    b_t20 = client.post("/predict/bowling-allocation", json=bowl_payload).json()
    b_odi = client.post("/predict/bowling-allocation", json={**bowl_payload, "format": "ODI", "max_overs": 50}).json()
    assert b_t20["status"] == "OK"
    assert b_t20["historical_decision_imitation"]["model_version"] == "bi-v1"
    assert b_t20["tactical_outcomes"]["model_version"] == "bo-v1"
    assert b_odi["status"] == "INSUFFICIENT_DATA"

    # Player Forecast: isolated by (format, task, horizon)
    pf_t20_bat = client.post("/predict/player-forecast", json={"player_id": "p1", "format": "T20", "task": "BATTING", "horizon": "NEXT_1_MATCH", "innings_count": 15, "balls_count": 180, "career_mean": 30.0, "last5_mean": 34.0, "last10_mean": 32.0, "prior_balls_mean": 20.0, "secondary_rate": 135.0}).json()
    pf_odi_bowl = client.post("/predict/player-forecast", json={"player_id": "p1", "format": "ODI", "task": "BOWLING", "horizon": "ROLLING_5_MATCH", "innings_count": 15, "balls_count": 180, "career_mean": 1.4, "last5_mean": 1.6, "last10_mean": 1.5, "prior_balls_mean": 24.0, "secondary_rate": 5.2}).json()
    pf_t20_bowl = client.post("/predict/player-forecast", json={"player_id": "p1", "format": "T20", "task": "BOWLING", "horizon": "NEXT_1_MATCH", "innings_count": 15, "balls_count": 180, "career_mean": 1.4}).json()

    assert pf_t20_bat["status"] == "OK" and pf_t20_bat["source"] == "ML_MODEL" and pf_t20_bat["model_version"] == "pf-t20-bat-v1"
    assert pf_odi_bowl["status"] == "OK" and pf_odi_bowl["source"] == "ML_MODEL" and pf_odi_bowl["model_version"] == "pf-odi-bowl-v1"
    assert pf_t20_bowl["status"] == "INSUFFICIENT_DATA" and pf_t20_bowl["source"] == "NO_PROMOTED_MODEL"

    # Tampering T20 evaluation report and refreshing clears ONLY T20 Win Prob while ODI remains healthy!
    t20_eval = t20_dir / "evaluation_report.json"
    t20_eval.write_text(t20_eval.read_text(encoding="utf-8") + " ", encoding="utf-8")
    summary = reg.refresh_from_disk(force=True)
    assert summary["integrity_status"] == "FAILED"
    assert client.post("/predict/win-probability", json={"format": "T20", "innings_number": 1, "runs": 80, "wickets": 2, "legal_balls": 60, "max_overs": 20}).json()["status"] == "INSUFFICIENT_DATA"
    assert client.post("/predict/win-probability", json={"format": "ODI", "innings_number": 1, "runs": 150, "wickets": 3, "legal_balls": 180, "max_overs": 50}).json()["status"] == "OK"

    # Enriched /health reports degraded when a slot failed integrity, with no raw file paths exposed
    health = client.get("/health").json()
    assert health["status"] == "degraded"
    assert health["integrity_status"] == "FAILED"
    assert str(artifact_root) not in json.dumps(health)


def test_backward_compatible_startup_env_vars_and_ml_disabled_guard(tmp_path: Path):
    artifact_root = tmp_path / "artifacts"
    wp_dir, wp_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-env-v1")
    pf_dir, pf_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf-env", fmt="T20", task="BATTING", horizon="NEXT_1_MATCH", version="pf-env-v1"
    )

    script = (
        "from fastapi.testclient import TestClient\n"
        "from crickbro_ml.app import app\n"
        "c = TestClient(app)\n"
        "h = c.get('/health').json()\n"
        "assert h['model_loaded'] is True and h['model_version'] == 'wp-env-v1'\n"
        "assert h['player_forecast_loaded'] is True and h['player_forecast_promoted'] is True\n"
        "wp = c.post('/predict/win-probability', json={'format':'T20','innings_number':1,'runs':60,'wickets':2,'legal_balls':42,'max_overs':20}).json()\n"
        "assert wp['status'] == 'OK' and wp['model_version'] == 'wp-env-v1'\n"
        "pf = c.post('/predict/player-forecast', json={'player_id':'p1','format':'T20','task':'BATTING','horizon':'NEXT_1_MATCH','innings_count':15,'balls_count':150,'career_mean':28.5}).json()\n"
        "assert pf['source'] == 'STAGE1_DETERMINISTIC_FALLBACK' and pf['point_estimate'] == 28.5 and pf['model_version'] is None\n"
    )
    env = dict(os.environ)
    env["CRICKBRO_ML_ENABLED"] = "false"
    env["CRICKBRO_WP_ARTIFACT"] = str(wp_dir / "model.joblib")
    env["CRICKBRO_WP_SHA256"] = wp_sha
    env["CRICKBRO_PF_ARTIFACT"] = str(pf_dir / "player_forecast_model.joblib")
    env["CRICKBRO_PF_SHA256"] = pf_sha
    env["PYTHONPATH"] = str(Path(__file__).resolve().parents[1] / "src")

    proc = subprocess.run([sys.executable, "-c", script], env=env, stdin=subprocess.DEVNULL, capture_output=True, text=True, check=False)
    assert proc.returncode == 0, f"Subprocess failed:\nSTDOUT: {proc.stdout}\nSTDERR: {proc.stderr}"


def test_constituent_symlink_rejection_and_real_bowling_imitation_contract(tmp_path: Path, monkeypatch):
    artifact_root = tmp_path / "artifacts"
    reg = ModelRegistry(registry_path=tmp_path / "registry.json", artifact_root=artifact_root)

    # 1. Symlinked constituent files (simulated or OS-level symlink) must fail closed before load
    t20_dir, t20_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-sym-v1")
    target_manifest = t20_dir / "manifest.json"
    orig_is_symlink = Path.is_symlink
    monkeypatch.setattr(Path, "is_symlink", lambda p: p == target_manifest or orig_is_symlink(p))
    with pytest.raises(RegistryError, match="Symlink"):
        reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)

    # Also test symlink on artifact_checksums entry (evaluation_report.json)
    eval_file = t20_dir / "evaluation_report.json"
    monkeypatch.setattr(Path, "is_symlink", lambda p: p == eval_file or orig_is_symlink(p))
    with pytest.raises(RegistryError, match="Symlink"):
        reg.register_and_activate(win_prob_slot("T20"), t20_dir, t20_sha)
    monkeypatch.undo()

    # Attempt real OS symlink too if OS privileges permit it
    outside_secret = tmp_path / "outside_manifest.json"
    outside_secret.write_text((t20_dir / "manifest.json").read_text(encoding="utf-8"), encoding="utf-8")
    pf_dir, pf_sha = sign_promoted_player_forecast_artifact(
        artifact_root / "pf-sym", fmt="T20", task="BATTING", horizon="NEXT_1_MATCH", version="pf-sym-v1"
    )
    sym_manifest = pf_dir / "player_forecast_manifest.json"
    orig_pf_text = sym_manifest.read_text(encoding="utf-8")
    try:
        sym_manifest.unlink()
        sym_manifest.symlink_to(outside_secret)
    except OSError:
        # Windows non-admin fallback: restore & verify symlink guard via monkeypatch on PF manifest
        sym_manifest.write_text(orig_pf_text, encoding="utf-8")
        monkeypatch.setattr(Path, "is_symlink", lambda p: p == sym_manifest or orig_is_symlink(p))
    with pytest.raises((RegistryError, ValueError), match="[Ss]ymlink"):
        reg.register_and_activate(player_forecast_slot("T20", "BATTING", "NEXT_1_MATCH"), pf_dir, pf_sha)
    monkeypatch.undo()

    # 2. Real bowling imitation without approval/gates is rejected; with genuine approval & passing gates succeeds
    from crickbro_ml.bowling_features import build_over_start_bowling_dataset
    from crickbro_ml.train_bowling_imitation import BowlingImitationConfig, train_bowling_imitation_pipelines
    from tests.phase20_test_helpers import _separable_bowling_imitation_matches

    snaps_bi, sum_bi = build_over_start_bowling_dataset(_separable_bowling_imitation_matches("T20", 26))
    unprom_bi = train_bowling_imitation_pipelines(
        snaps_bi, artifact_root, version="bi-real-unprom",
        config=BowlingImitationConfig(min_test_matches=3, min_test_overs=20),
        dataset_summary=sum_bi,
    )["T20"]
    assert unprom_bi.promoted is False and unprom_bi.artifact_path is not None
    with pytest.raises(RegistryError, match="promoted"):
        reg.register_and_activate(bowling_imitation_slot("T20"), unprom_bi.artifact_path.parent, str(unprom_bi.sha256_checksum))

    prom_bi_dir, prom_bi_sha = sign_promoted_bowling_imitation_artifact(artifact_root, "T20", "bi-real-prom")
    reg.register_and_activate(bowling_imitation_slot("T20"), prom_bi_dir, prom_bi_sha)
    assert reg.get_active(bowling_imitation_slot("T20")).version == "bi-real-prom"


def test_legacy_startup_env_vars_for_bowling_and_promotion_gate_fail_closed(tmp_path: Path):
    artifact_root = tmp_path / "artifacts"
    bi_ok_dir, bi_ok_sha = sign_promoted_bowling_imitation_artifact(artifact_root, "T20", "bi-env-ok")
    bo_ok_dir, bo_ok_sha = sign_promoted_bowling_outcome_artifact(artifact_root, "T20", "bo-env-ok")

    # 1. Valid promoted & gate-passed BI + BO startup env vars load cleanly
    ok_script = (
        "from fastapi.testclient import TestClient\n"
        "from crickbro_ml.app import app\n"
        "c = TestClient(app)\n"
        "h = c.get('/health').json()\n"
        "assert h['status'] == 'ok' and h['integrity_status'] == 'OK'\n"
        "assert h['bowling_imitation_loaded'] is True and h['bowling_imitation_promoted'] is True\n"
        "assert h['bowling_outcome_loaded'] is True and h['bowling_outcome_promoted'] is True\n"
        "resp = c.post('/predict/bowling-allocation', json={"
        "'format':'T20','innings_number':1,'over_number':16,'runs_prior':130,'wickets_prior':4,'legal_balls_prior':96,'max_overs':20,"
        "'candidates':[{'name':'PaceA','role':'PACE','overs_bowled':2,'remaining_overs':2,'runs_conceded_prior':18,'wickets_prior':1,'bowled_previous_over':False}]"
        "}).json()\n"
        "assert resp['status'] == 'OK'\n"
        "assert resp['historical_decision_imitation']['status'] == 'OK' and resp['historical_decision_imitation']['model_version'] == 'bi-env-ok'\n"
        "assert resp['tactical_outcomes']['status'] == 'OK' and resp['tactical_outcomes']['model_version'] == 'bo-env-ok'\n"
    )
    env_ok = dict(os.environ)
    env_ok["CRICKBRO_BI_ARTIFACT"] = str(bi_ok_dir / "model.joblib")
    env_ok["CRICKBRO_BI_SHA256"] = bi_ok_sha
    env_ok["CRICKBRO_BO_ARTIFACT"] = str(bo_ok_dir / "model.joblib")
    env_ok["CRICKBRO_BO_SHA256"] = bo_ok_sha
    env_ok["PYTHONPATH"] = str(Path(__file__).resolve().parents[1] / "src")
    proc_ok = subprocess.run([sys.executable, "-c", ok_script], env=env_ok, stdin=subprocess.DEVNULL, capture_output=True, text=True, check=False)
    assert proc_ok.returncode == 0, f"BI/BO startup failed:\nSTDOUT: {proc_ok.stdout}\nSTDERR: {proc_ok.stderr}"

    # 2. Promoted=True with gates_passed=False MUST FAIL CLOSED at startup for WP, BI, BO!
    wp_gfail_dir, wp_gfail_sha = sign_promoted_win_prob_artifact(artifact_root, "T20", "wp-env-gfail", promoted=True, gates_passed=False)
    bi_gfail_dir, bi_gfail_sha = sign_promoted_bowling_imitation_artifact(artifact_root, "T20", "bi-env-gfail", promoted=True, gates_passed=False)
    bo_gfail_dir, bo_gfail_sha = sign_promoted_bowling_outcome_artifact(artifact_root, "T20", "bo-env-gfail", promoted=True, gates_passed=False)

    fail_script = (
        "from fastapi.testclient import TestClient\n"
        "from crickbro_ml.app import app\n"
        "c = TestClient(app)\n"
        "h = c.get('/health').json()\n"
        "assert h['status'] == 'degraded' and h['integrity_status'] == 'FAILED'\n"
        "assert h['model_loaded'] is False and h['bowling_imitation_loaded'] is False and h['bowling_outcome_loaded'] is False\n"
        "wp = c.post('/predict/win-probability', json={'format':'T20','innings_number':1,'runs':60,'wickets':2,'legal_balls':42,'max_overs':20}).json()\n"
        "assert wp['status'] == 'INSUFFICIENT_DATA'\n"
        "ba = c.post('/predict/bowling-allocation', json={"
        "'format':'T20','innings_number':1,'over_number':16,'runs_prior':130,'wickets_prior':4,'legal_balls_prior':96,'max_overs':20,"
        "'candidates':[{'name':'PaceA','role':'PACE','overs_bowled':2,'remaining_overs':2,'runs_conceded_prior':18,'wickets_prior':1,'bowled_previous_over':False}]"
        "}).json()\n"
        "assert ba['status'] == 'INSUFFICIENT_DATA'\n"
    )
    env_fail = dict(os.environ)
    env_fail["CRICKBRO_WP_ARTIFACT"] = str(wp_gfail_dir / "model.joblib")
    env_fail["CRICKBRO_WP_SHA256"] = wp_gfail_sha
    env_fail["CRICKBRO_BI_ARTIFACT"] = str(bi_gfail_dir / "model.joblib")
    env_fail["CRICKBRO_BI_SHA256"] = bi_gfail_sha
    env_fail["CRICKBRO_BO_ARTIFACT"] = str(bo_gfail_dir / "model.joblib")
    env_fail["CRICKBRO_BO_SHA256"] = bo_gfail_sha
    env_fail["PYTHONPATH"] = str(Path(__file__).resolve().parents[1] / "src")
    proc_fail = subprocess.run([sys.executable, "-c", fail_script], env=env_fail, stdin=subprocess.DEVNULL, capture_output=True, text=True, check=False)
    assert proc_fail.returncode == 0, f"Fail-closed gate check failed:\nSTDOUT: {proc_fail.stdout}\nSTDERR: {proc_fail.stderr}"
