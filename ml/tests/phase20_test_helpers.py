"""Synthetic signed-artifact helpers for Phase 20-01 Python ML tests (no real Cricsheet data)."""

from __future__ import annotations

import hashlib
import json
from datetime import date, timedelta
from pathlib import Path
from typing import Any

import joblib
import numpy as np

from crickbro_ml.bowling_features import build_over_outcome_dataset, build_over_start_bowling_dataset
from crickbro_ml.features import build_point_in_time_dataset
from crickbro_ml.player_features import PlayerAppearance, build_player_samples
from crickbro_ml.train_bowling_imitation import (
    BowlingImitationApproval,
    BowlingImitationConfig,
    train_bowling_imitation_pipelines,
)
from crickbro_ml.train_bowling_outcome import (
    BowlingOutcomeApproval,
    BowlingOutcomeConfig,
    train_bowling_outcome_pipelines,
)
from crickbro_ml.train_player_forecast import train_and_evaluate_player_forecast
from crickbro_ml.train_win_prob import (
    PromotionApproval,
    TrainingConfig,
    compute_file_sha256,
    train_format_pipelines,
)
from tests.test_bowling_imitation import _synthetic_bowling_matches
from tests.test_bowling_outcome import _synthetic_outcome_matches
from tests.test_format_pipelines import _make_format_matches


def _separable_bowling_imitation_matches(fmt: str, n_matches: int = 26) -> list[dict[str, Any]]:
    """
    Synthetic bowling matches where role (PACE vs SPIN) depends cleanly on prior run rate
    beyond phase alone and rotates 4 Pace + 4 Spin bowlers cleanly within T20/ODI quota limits.
    """
    rows: list[dict[str, Any]] = []
    start = date(2025, 1, 1)
    n_overs = 18 if fmt == "T20" else 20
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        mid = f"{fmt}-realbi-{m:04d}"
        high_scoring = (m % 2 == 0)
        for ov in range(n_overs):
            if ov == 0:
                role, bowler, runs_per_ball = "PACE", "PaceSeed", (3 if high_scoring else 0)
            else:
                role = "SPIN" if high_scoring else "PACE"
                bowler = f"{'Spin' if high_scoring else 'Pace'}{(ov % 4) + 1}"
                runs_per_ball = 3 if high_scoring else 1
            for ball in range(1, 7):
                rows.append(
                    {
                        "match_id": mid,
                        "format": fmt,
                        "competition": "Indian Premier League" if fmt == "T20" else "ODI_SERIES",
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
                        "total_runs": runs_per_ball,
                        "legal_delivery": True,
                        "wicket": False,
                        "is_super_over": False,
                        "batting_team": "TeamA",
                        "bowling_team": "TeamB",
                        "target_runs": None,
                    }
                )
    return rows


def sign_promoted_win_prob_artifact(
    artifact_root: Path,
    fmt: str,
    version: str,
    *,
    promoted: bool = True,
    gates_passed: bool = True,
) -> tuple[Path, str]:
    rows = _make_format_matches(fmt, 40, snapshots_per_match=20)
    snaps, _ = build_point_in_time_dataset(rows)
    cfg = TrainingConfig(random_seed=42, min_test_matches=5, min_test_snapshots=80, n_bootstrap=50)
    if promoted and gates_passed:
        res = train_format_pipelines(
            snaps,
            artifact_root,
            version=version,
            config=cfg,
            promotion_approval=PromotionApproval(True, "test-approver", "Synthetic validation", "2026-12-15T00:00:00Z"),
        )[fmt]
        assert res.artifact_path is not None and res.promoted is True
        return res.artifact_path.parent, str(res.sha256_checksum)

    res = train_format_pipelines(snaps, artifact_root, version=version, config=cfg)[fmt]
    assert res.artifact_path is not None
    return resign_standard_artifact(
        res.artifact_path.parent,
        promoted=promoted,
        gates_passed=gates_passed,
        use_gate_report=True,
    )


def sign_promoted_bowling_imitation_artifact(
    artifact_root: Path,
    fmt: str,
    version: str,
    *,
    promoted: bool = True,
    gates_passed: bool = True,
) -> tuple[Path, str]:
    rows = _separable_bowling_imitation_matches(fmt, 26)
    snaps, summary = build_over_start_bowling_dataset(rows)
    cfg = BowlingImitationConfig(min_test_matches=3, min_test_overs=20)
    if promoted and gates_passed:
        res = train_bowling_imitation_pipelines(
            snaps,
            artifact_root,
            version=version,
            config=cfg,
            dataset_summary=summary,
            promotion_approval=BowlingImitationApproval(True, "test-approver", "Genuine synthetic imitation validation"),
        )[fmt]
        assert res.artifact_path is not None
        assert res.gate_report is not None and res.gate_report.passes_all_gates is True
        assert res.promoted is True
        return res.artifact_path.parent, str(res.sha256_checksum)

    res = train_bowling_imitation_pipelines(snaps, artifact_root, version=version, config=cfg, dataset_summary=summary)[fmt]
    assert res.artifact_path is not None
    return resign_standard_artifact(
        res.artifact_path.parent,
        promoted=promoted,
        gates_passed=gates_passed,
        use_gate_report=True,
    )


def _separable_bowling_outcome_matches(fmt: str, n_matches: int = 26) -> list[dict[str, Any]]:
    """
    Synthetic bowling outcome matches where PACE vs SPIN differs strongly in runs conceded
    and wicket rate, and train/test role prevalence shifts cleanly so constant phase baselines
    suffer realistic miscalibration while the causal ML model beats baseline on MAE, Brier, LL, and ECE.
    """
    rows: list[dict[str, Any]] = []
    start = date(2025, 1, 1)
    n_overs = 18 if fmt == "T20" else 20
    for m in range(n_matches):
        dt = start + timedelta(days=m)
        mid = f"{fmt}-realbo-{m:04d}"
        # Shift team pace/spin mix modestly over time so phase-constant baseline isn't artificially exact on test
        pace_threshold = 2 if m < int(n_matches * 0.7) else 1
        for ov in range(n_overs):
            use_pace = ((ov % 3) < pace_threshold)
            if use_pace:
                bowler, role, r_per_ball, wkt = f"Pace{(ov % 4) + 1}", "PACE", 0, True
            else:
                bowler, role, r_per_ball, wkt = f"Spin{(ov % 4) + 1}", "SPIN", 3, False
            for ball in range(1, 7):
                rows.append(
                    {
                        "match_id": mid,
                        "format": fmt,
                        "competition": "Indian Premier League" if fmt == "T20" else "ODI_SERIES",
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
                        "total_runs": r_per_ball,
                        "legal_delivery": True,
                        "wicket": (wkt and ball == 6),
                        "is_super_over": False,
                        "batting_team": "TeamA",
                        "bowling_team": "TeamB",
                        "target_runs": None,
                    }
                )
    return rows


def sign_promoted_bowling_outcome_artifact(
    artifact_root: Path,
    fmt: str,
    version: str,
    *,
    promoted: bool = True,
    gates_passed: bool = True,
) -> tuple[Path, str]:
    snaps = build_over_outcome_dataset(_separable_bowling_outcome_matches(fmt, 26))
    cfg = BowlingOutcomeConfig(min_test_matches=3, min_test_overs=20, min_phase_overs=2)
    if promoted and gates_passed:
        res = train_bowling_outcome_pipelines(
            snaps,
            artifact_root,
            version=version,
            config=cfg,
            promotion_approval=BowlingOutcomeApproval(True, "test-approver", "Genuine synthetic outcome validation"),
        )[fmt]
        assert res.artifact_path is not None
        assert res.gate_report is not None and res.gate_report.passes_all_gates is True
        assert res.promoted is True
        return res.artifact_path.parent, str(res.sha256_checksum)

    res = train_bowling_outcome_pipelines(snaps, artifact_root, version=version, config=cfg)[fmt]
    assert res.artifact_path is not None
    return resign_standard_artifact(
        res.artifact_path.parent,
        promoted=promoted,
        gates_passed=gates_passed,
        use_gate_report=True,
    )


def resign_standard_artifact(
    art_dir: Path,
    *,
    promoted: bool,
    gates_passed: bool,
    use_gate_report: bool,
) -> tuple[Path, str]:
    model_path = art_dir / "model.joblib"
    manifest_path = art_dir / "manifest.json"

    bundle = joblib.load(model_path)
    bundle["promoted"] = promoted
    bundle["gates_passed"] = gates_passed
    if use_gate_report and isinstance(bundle.get("gate_report"), dict):
        bundle["gate_report"]["passes_all_gates"] = gates_passed
    joblib.dump(bundle, model_path)

    new_sha = compute_file_sha256(model_path)
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    manifest["promoted"] = promoted
    manifest["gates_passed"] = gates_passed
    if use_gate_report and isinstance(manifest.get("gate_report"), dict):
        manifest["gate_report"]["passes_all_gates"] = gates_passed
    manifest["sha256_checksum"] = new_sha
    checksums = dict(manifest.get("artifact_checksums") or {})
    checksums["model.joblib"] = new_sha
    manifest["artifact_checksums"] = checksums
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return art_dir, new_sha


def sign_promoted_player_forecast_artifact(
    artifact_dir: Path,
    *,
    fmt: str,
    task: str,
    horizon: str,
    version: str,
    promoted: bool = True,
    gates_passed: bool = True,
) -> tuple[Path, str]:
    rng = np.random.default_rng(7)
    start = date(2024, 1, 1)
    apps: list[PlayerAppearance] = []
    for p in range(18):
        pid = f"p{p}"
        base_skill = 20.0 + p * 1.5
        form = 0.0
        for m in range(70):
            m_date = start + timedelta(days=m * 2)
            form = 0.9 * form + float(rng.normal(0.0, 4.0))
            if task == "BATTING":
                runs = max(0, int(round(base_skill + form + rng.normal(0.0, 1.5))))
                apps.append(
                    PlayerAppearance(
                        player_id=pid,
                        match_id=f"{fmt}-{m}",
                        match_date=m_date,
                        format=fmt,
                        batted=True,
                        runs_scored=runs,
                        balls_faced=22,
                    )
                )
            else:
                wkts = int(round(max(0.0, 1.0 + 0.15 * form + float(rng.normal(0.0, 0.3)))))
                apps.append(
                    PlayerAppearance(
                        player_id=pid,
                        match_id=f"{fmt}-{m}",
                        match_date=m_date,
                        format=fmt,
                        bowled=True,
                        wickets_taken=wkts,
                        runs_conceded=24,
                        legal_balls_bowled=24,
                    )
                )

    samples = build_player_samples(
        apps,
        fmt=fmt,
        task=task,
        horizon=horizon,
        t_train_end=start + timedelta(days=40),
        t_val_end=start + timedelta(days=60),
    )
    artifact_dir.mkdir(parents=True, exist_ok=True)
    report = train_and_evaluate_player_forecast(
        samples,
        artifact_dir=artifact_dir,
        seed=42,
        version=version,
    )
    assert report.get("status") == "OK", f"Unexpected PF training report: {report}"
    model_path = artifact_dir / "player_forecast_model.joblib"
    manifest_path = artifact_dir / "player_forecast_manifest.json"
    bundle = joblib.load(model_path)
    bundle["promoted"] = promoted
    bundle["gates_passed"] = gates_passed
    joblib.dump(bundle, model_path)

    new_sha = hashlib.sha256(model_path.read_bytes()).hexdigest()
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    manifest["promoted"] = promoted
    manifest["gates_passed"] = gates_passed
    manifest["artifact_sha256"] = new_sha
    manifest_path.write_text(json.dumps(manifest, indent=2), encoding="utf-8")
    return artifact_dir, new_sha
