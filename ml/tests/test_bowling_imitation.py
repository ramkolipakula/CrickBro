"""Tests for Phase 18-01 Historical Bowling Decision Imitation training, role-coverage gate, and staged verification."""

import hashlib
import json
from datetime import date, timedelta
from pathlib import Path

import pytest

import crickbro_ml.train_bowling_imitation as bi_mod
from crickbro_ml.bowling_features import build_over_start_bowling_dataset
from crickbro_ml.train_bowling_imitation import (
    PREDICTION_TYPE_IMITATION,
    BowlingImitationConfig,
    train_bowling_imitation_pipelines,
    verify_bowling_imitation_bundle,
)


def _synthetic_bowling_matches(fmt: str, n_matches: int, unknown_every_n_overs: int = 0) -> list[dict]:
    rows: list[dict] = []
    start = date(2025, 1, 1)
    n_overs = 18 if fmt == "T20" else 20
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        mid = f"{fmt}-bowl-{m:04d}"
        for ov in range(n_overs):
            if unknown_every_n_overs > 0 and (ov % unknown_every_n_overs == 0):
                bowler, role = f"UnkBowler{ov % 3}", ""
            elif ov < 6:
                bowler, role = ("Pace1" if ov % 2 == 0 else "Pace2"), "PACE"
            elif ov < 14:
                bowler, role = ("Spin1" if ov % 2 == 0 else "Spin2"), "SPIN"
            else:
                bowler, role = ("Pace3" if ov % 2 == 0 else "Pace4"), "PACE"
            for ball in range(1, 7):
                rows.append(
                    {
                        "match_id": mid,
                        "format": fmt,
                        "competition": "Indian Premier League" if (fmt == "T20" and m % 2 == 0) else "International",
                        "match_date": dt,
                        "overs_per_innings": 20 if fmt == "T20" else 50,
                        "team_a": "TeamA",
                        "team_b": "TeamB",
                        "batting_first_team": "TeamA",
                        "innings_number": 1,
                        "event_sequence": ov * 6 + ball,
                        "over_number": ov,
                        "ball_number": ball,
                        "batter": "Batter1",
                        "non_striker": "Batter2",
                        "bowler": bowler,
                        "bowler_role": role,
                        "total_runs": 1 if role == "SPIN" else 2,
                        "legal_delivery": True,
                        "wicket": False,
                        "is_super_over": False,
                        "batting_team": "TeamA",
                        "bowling_team": "TeamB",
                        "target_runs": None,
                    }
                )
    return rows


def _sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def test_bowling_imitation_returns_insufficient_data_below_threshold(tmp_path: Path):
    snaps, summary = build_over_start_bowling_dataset(_synthetic_bowling_matches("T20", 20))
    res = train_bowling_imitation_pipelines(snaps, tmp_path, version="bi-small-v1", dataset_summary=summary)
    assert res["T20"].status == "INSUFFICIENT_DATA"
    assert res["T20"].promoted is False
    assert res["ODI"].status == "INSUFFICIENT_DATA"
    assert res["TEST"].status == "HEURISTIC_ONLY"


def test_role_coverage_threshold_boundary_blocks_low_coverage_and_allows_sufficient_coverage(tmp_path: Path):
    # Every 2nd over is unknown -> 50% role coverage (< 0.80 min_role_coverage)
    rows_low = _synthetic_bowling_matches("T20", 30, unknown_every_n_overs=2)
    snaps_low, sum_low = build_over_start_bowling_dataset(rows_low)
    cfg = BowlingImitationConfig(random_seed=42, min_test_matches=4, min_test_overs=50, min_role_coverage=0.80)
    res_low = train_bowling_imitation_pipelines(
        snaps_low, tmp_path / "low", version="bi-cov-low", config=cfg, dataset_summary=sum_low
    )
    assert res_low["T20"].status == "INSUFFICIENT_DATA"
    assert "Role coverage" in res_low["T20"].reason
    assert res_low["T20"].role_coverage is not None
    assert res_low["T20"].role_coverage.role_coverage_ratio == 0.5
    assert res_low["T20"].artifact_path is None

    # Exact boundary: min_role_coverage == 0.50 -> allowed (5 test matches * 9 known overs = 45 test overs)
    cfg_boundary = BowlingImitationConfig(random_seed=42, min_test_matches=4, min_test_overs=40, min_role_coverage=0.50)
    res_ok = train_bowling_imitation_pipelines(
        snaps_low, tmp_path / "boundary", version="bi-cov-ok", config=cfg_boundary, dataset_summary=sum_low
    )
    assert res_ok["T20"].status == "OK"


def test_bowling_imitation_trains_isolated_t20_and_odi_pipelines_with_pace_spin_metrics(tmp_path: Path):
    rows = _synthetic_bowling_matches("T20", 30) + _synthetic_bowling_matches("ODI", 30)
    snaps, summary = build_over_start_bowling_dataset(rows)
    cfg = BowlingImitationConfig(random_seed=42, min_test_matches=4, min_test_overs=50, min_role_coverage=0.80)

    r1 = train_bowling_imitation_pipelines(snaps, tmp_path / "run1", version="bi-det-v1", config=cfg, dataset_summary=summary)
    r2 = train_bowling_imitation_pipelines(snaps, tmp_path / "run2", version="bi-det-v1", config=cfg, dataset_summary=summary)

    for fmt in ("T20", "ODI"):
        res1 = r1[fmt]
        res2 = r2[fmt]
        assert res1.status == "OK"
        assert res1.promoted is False
        assert res1.prediction_type == PREDICTION_TYPE_IMITATION
        assert res1.artifact_path is not None and res1.artifact_path.exists()
        assert res1.sha256_checksum == _sha256(res1.artifact_path)

        ev1 = res1.evaluation
        ev2 = res2.evaluation
        assert ev1 is not None and ev2 is not None
        assert ev1.classes == ["PACE", "SPIN"]
        assert not hasattr(ev1, "top3_accuracy")
        assert not hasattr(ev1, "baseline_top3_accuracy")
        assert ev1.prediction_type == PREDICTION_TYPE_IMITATION
        assert "not tactical outcome prediction" in ev1.disclaimer
        assert 0.0 <= ev1.top1_accuracy <= 1.0
        assert 0.0 <= ev1.balanced_accuracy <= 1.0
        assert 0.0 <= ev1.macro_f1 <= 1.0
        assert len(ev1.confusion_matrix) == 2 and len(ev1.confusion_matrix[0]) == 2
        assert sum(sum(row) for row in ev1.confusion_matrix) == ev1.over_count
        assert ev1.mean_entropy >= 0.0
        assert ev1.top1_accuracy == ev2.top1_accuracy
        assert ev1.balanced_accuracy == ev2.balanced_accuracy
        assert ev1.macro_f1 == ev2.macro_f1

        manifest_dict = json.loads((res1.artifact_path.parent / "manifest.json").read_text(encoding="utf-8"))
        assert manifest_dict["prediction_type"] == PREDICTION_TYPE_IMITATION
        assert manifest_dict["promoted"] is False
        assert manifest_dict["sha256_checksum"] == res1.sha256_checksum
        assert "top3_accuracy" not in json.dumps(manifest_dict)

        # Published bundle passes verify_bowling_imitation_bundle
        verify_bowling_imitation_bundle(res1.artifact_path.parent, expected_model_sha256=res1.sha256_checksum)

    assert r1["TEST"].status == "HEURISTIC_ONLY"

    # Immutable version collision must fail closed
    with pytest.raises(FileExistsError, match="Immutable artifact directory already exists"):
        train_bowling_imitation_pipelines(snaps, tmp_path / "run1", version="bi-det-v1", config=cfg, dataset_summary=summary)


def test_staged_artifact_verification_failure_cleans_up_and_blocks_publication(tmp_path: Path, monkeypatch: pytest.MonkeyPatch):
    rows = _synthetic_bowling_matches("T20", 30)
    snaps, summary = build_over_start_bowling_dataset(rows)
    cfg = BowlingImitationConfig(random_seed=42, min_test_matches=4, min_test_overs=50)

    # 1. Simulate tampered staged manifest during verification -> no final dir, no .tmp-* dir left behind
    def _tampered_verify(artifact_dir: Path, expected_model_sha256: str | None = None, require_checksum: bool = True):
        raise ValueError("Simulated staged checksum mismatch")

    monkeypatch.setattr(bi_mod, "verify_bowling_imitation_bundle", _tampered_verify)
    with pytest.raises(ValueError, match="Simulated staged checksum mismatch"):
        train_bowling_imitation_pipelines(snaps, tmp_path, version="bi-fail-v1", config=cfg, dataset_summary=summary)

    assert not (tmp_path / "bowling_decision_imitation" / "bi-fail-v1-t20").exists()
    assert list((tmp_path / "bowling_decision_imitation").glob(".tmp-*")) == []

    # 2. Direct verify_bowling_imitation_bundle checks on missing/tampered files
    monkeypatch.undo()
    res = train_bowling_imitation_pipelines(snaps, tmp_path, version="bi-good-v1", config=cfg, dataset_summary=summary)
    art_dir = res["T20"].artifact_path.parent
    sha = res["T20"].sha256_checksum

    manifest_path = art_dir / "manifest.json"
    orig_manifest = manifest_path.read_text(encoding="utf-8")
    tampered = json.loads(orig_manifest)
    tampered["promoted"] = True
    manifest_path.write_text(json.dumps(tampered), encoding="utf-8")
    with pytest.raises(ValueError, match="Manifest promoted flag mismatch"):
        verify_bowling_imitation_bundle(art_dir, expected_model_sha256=sha)

    manifest_path.unlink()
    with pytest.raises(ValueError, match="Missing manifest.json"):
        verify_bowling_imitation_bundle(art_dir, expected_model_sha256=sha)
