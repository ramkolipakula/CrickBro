"""FastAPI inference service for CrickBro Stage 2 Win Probability."""

from __future__ import annotations

import contextvars
import logging
import os
import re
import time
import uuid
from pathlib import Path
from typing import Any

import joblib
import numpy as np
from fastapi import FastAPI, Request

from crickbro_ml.bowling_features import (
    ROLE_CODE_MAP,
    BowlerWorkloadState,
    PointInTimeBowlingState,
    classify_innings_phase,
)
from crickbro_ml.evaluate import clip_win_probability
from crickbro_ml.features import PointInTimeState
from crickbro_ml.schemas import (
    BowlerOutcomeEstimate,
    BowlingAllocationRequest,
    BowlingAllocationResponse,
    HistoricalDecisionImitationSection,
    IntervalBounds,
    TacticalOutcomeSection,
    WinProbabilityRequest,
    WinProbabilityResponse,
)
from crickbro_ml.train_bowling_imitation import IMITATION_DISCLAIMER, verify_bowling_imitation_bundle
from crickbro_ml.train_bowling_outcome import (
    DEFAULT_MIN_PHASE_OVERS,
    SELECTION_BIAS_DISCLAIMER,
    SELECTION_BIAS_NOTES,
    verify_bowling_outcome_bundle,
)
from crickbro_ml.train_win_prob import verify_artifact_bundle

app = FastAPI(title="CrickBro ML Inference Service", version="0.1.0")

logger = logging.getLogger("crickbro_ml.api")
_correlation_id_ctx: contextvars.ContextVar[str] = contextvars.ContextVar("correlation_id", default="none")
_SAFE_CORRELATION_RE = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")


@app.middleware("http")
async def correlation_id_middleware(request: Request, call_next):
    incoming = request.headers.get("X-Correlation-Id", "").strip()
    correlation_id = incoming if _SAFE_CORRELATION_RE.match(incoming) else str(uuid.uuid4())
    token = _correlation_id_ctx.set(correlation_id)
    start = time.perf_counter()
    try:
        response = await call_next(request)
        duration_ms = round((time.perf_counter() - start) * 1000.0, 2)
        response.headers["X-Correlation-Id"] = correlation_id
        logger.info(
            "method=%s path=%s status=%s duration_ms=%s correlation_id=%s",
            request.method,
            request.url.path,
            response.status_code,
            duration_ms,
            correlation_id,
        )
        return response
    finally:
        _correlation_id_ctx.reset(token)


class ModelStore:
    def __init__(self) -> None:
        self.bundle: dict[str, Any] | None = None
        self.manifest: dict[str, Any] | None = None
        self.expected_sha256: str | None = None

    def load_artifact(self, artifact_path: Path, expected_sha256: str | None = None, require_checksum: bool = True) -> None:
        manifest, bundle = verify_artifact_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        self.manifest = manifest
        self.bundle = bundle
        self.expected_sha256 = expected_sha256

    def clear(self) -> None:
        self.bundle = None
        self.manifest = None
        self.expected_sha256 = None


class BowlingImitationStore:
    def __init__(self) -> None:
        self.bundle: dict[str, Any] | None = None
        self.manifest: dict[str, Any] | None = None
        self.expected_sha256: str | None = None

    def load_artifact(self, artifact_path: Path, expected_sha256: str | None = None, require_checksum: bool = True) -> None:
        manifest, bundle = verify_bowling_imitation_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        self.manifest = manifest
        self.bundle = bundle
        self.expected_sha256 = expected_sha256

    def clear(self) -> None:
        self.bundle = None
        self.manifest = None
        self.expected_sha256 = None


class BowlingOutcomeStore:
    def __init__(self) -> None:
        self.bundle: dict[str, Any] | None = None
        self.manifest: dict[str, Any] | None = None
        self.expected_sha256: str | None = None

    def load_artifact(self, artifact_path: Path, expected_sha256: str | None = None, require_checksum: bool = True) -> None:
        manifest, bundle = verify_bowling_outcome_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        self.manifest = manifest
        self.bundle = bundle
        self.expected_sha256 = expected_sha256

    def clear(self) -> None:
        self.bundle = None
        self.manifest = None
        self.expected_sha256 = None


model_store = ModelStore()
bowling_imitation_store = BowlingImitationStore()
bowling_outcome_store = BowlingOutcomeStore()

_startup_artifact = os.getenv("CRICKBRO_WP_ARTIFACT")
if _startup_artifact:
    model_store.load_artifact(Path(_startup_artifact), os.getenv("CRICKBRO_WP_SHA256"), require_checksum=True)

_startup_bi = os.getenv("CRICKBRO_BI_ARTIFACT")
if _startup_bi:
    bowling_imitation_store.load_artifact(Path(_startup_bi), os.getenv("CRICKBRO_BI_SHA256"), require_checksum=True)

_startup_bo = os.getenv("CRICKBRO_BO_ARTIFACT")
if _startup_bo:
    bowling_outcome_store.load_artifact(Path(_startup_bo), os.getenv("CRICKBRO_BO_SHA256"), require_checksum=True)


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "model_loaded": model_store.bundle is not None,
        "model_version": model_store.bundle.get("version") if model_store.bundle else None,
        "promoted": bool(model_store.bundle.get("promoted")) if model_store.bundle else False,
        "bowling_imitation_loaded": bowling_imitation_store.bundle is not None,
        "bowling_imitation_promoted": bool(bowling_imitation_store.bundle.get("promoted")) if bowling_imitation_store.bundle else False,
        "bowling_outcome_loaded": bowling_outcome_store.bundle is not None,
        "bowling_outcome_promoted": bool(bowling_outcome_store.bundle.get("promoted")) if bowling_outcome_store.bundle else False,
    }


@app.post("/predict/win-probability", response_model=WinProbabilityResponse)
def predict_win_probability(req: WinProbabilityRequest) -> WinProbabilityResponse:
    if model_store.bundle is None or not model_store.bundle.get("promoted", False):
        return WinProbabilityResponse(
            status="INSUFFICIENT_DATA",
            reason="No promoted Win Probability ML artifact is active.",
        )

    if req.legal_balls == 0 and req.runs == 0 and req.wickets == 0:
        return WinProbabilityResponse(
            status="INSUFFICIENT_DATA",
            reason="Zero observed deliveries in current innings; cannot emit calibrated prediction.",
            model_version=model_store.bundle.get("version"),
        )

    if req.format != "TEST" and req.innings_number == 2 and req.target is None:
        return WinProbabilityResponse(
            status="INSUFFICIENT_DATA",
            reason="Second innings limited-overs target is required for prediction.",
            model_version=model_store.bundle.get("version"),
        )

    if req.format == "TEST":
        return WinProbabilityResponse(
            status="INSUFFICIENT_DATA",
            reason="Three-outcome Test cricket (win/draw/loss) probabilities are not supported by the current binary model.",
            model_version=model_store.bundle.get("version"),
        )

    state = PointInTimeState(
        format=req.format,
        innings_number=req.innings_number,
        runs=req.runs,
        wickets=req.wickets,
        legal_balls=req.legal_balls,
        max_overs=req.max_overs,
        target=req.target,
        prior_lead=req.prior_lead,
    )
    vec = state.to_feature_vector().reshape(1, -1)
    prob_bat = clip_win_probability(float(model_store.bundle["pipeline"].predict_proba(vec)[0, 1]))
    prob_bowl = round(1.0 - prob_bat, 6)

    evals = model_store.bundle.get("evaluations") or []
    fmt_eval = next((e for e in evals if e.get("format") == req.format), None)
    if fmt_eval is None:
        return WinProbabilityResponse(
            status="INSUFFICIENT_DATA",
            reason=f"No evaluated model coverage for format {req.format}.",
            model_version=model_store.bundle.get("version"),
        )

    return WinProbabilityResponse(
        status="OK",
        batting_win_prob=prob_bat,
        bowling_win_prob=prob_bowl,
        draw_prob=None,
        model_version=model_store.bundle.get("version"),
        calibration_ece=float(fmt_eval["model_ece"]),
    )


@app.post("/predict/bowling-allocation", response_model=BowlingAllocationResponse)
def predict_bowling_allocation(req: BowlingAllocationRequest) -> BowlingAllocationResponse:
    if req.format == "TEST":
        return BowlingAllocationResponse(
            status="INSUFFICIENT_DATA",
            reason="Test cricket remains heuristic-only (Stage 1 BowlingAllocationPredictor).",
            historical_decision_imitation=HistoricalDecisionImitationSection(
                status="INSUFFICIENT_DATA",
                disclaimer=IMITATION_DISCLAIMER,
                reason="Test cricket is heuristic-only.",
            ),
            tactical_outcomes=TacticalOutcomeSection(
                status="INSUFFICIENT_DATA",
                disclaimer=SELECTION_BIAS_DISCLAIMER,
                reason="Test cricket is heuristic-only.",
            ),
        )

    resolved_max_overs = req.max_overs if req.max_overs is not None else (50 if req.format == "ODI" else 20)
    if req.over_number >= resolved_max_overs:
        return BowlingAllocationResponse(
            status="INSUFFICIENT_DATA",
            reason=f"Requested over_number ({req.over_number}) is out of range for {req.format} (max_overs={resolved_max_overs}).",
            historical_decision_imitation=HistoricalDecisionImitationSection(
                status="INSUFFICIENT_DATA",
                disclaimer=IMITATION_DISCLAIMER,
                reason=f"over_number {req.over_number} >= max_overs {resolved_max_overs}.",
            ),
            tactical_outcomes=TacticalOutcomeSection(
                status="INSUFFICIENT_DATA",
                disclaimer=SELECTION_BIAS_DISCLAIMER,
                selection_bias_notes=list(SELECTION_BIAS_NOTES),
                reason=f"over_number {req.over_number} >= max_overs {resolved_max_overs}.",
            ),
        )

    phase = classify_innings_phase(req.format, req.over_number, resolved_max_overs)
    eligible_workloads = tuple(
        BowlerWorkloadState(
            bowler=c.name,
            role=c.role,
            overs_bowled=c.overs_bowled,
            remaining_overs=c.remaining_overs,
            runs_conceded=c.runs_conceded_prior,
            wickets=c.wickets_prior,
            bowled_previous_over=c.bowled_previous_over,
        )
        for c in req.candidates
        if c.remaining_overs > 0 and not c.bowled_previous_over
    )
    state = PointInTimeBowlingState(
        format=req.format,
        innings_number=req.innings_number,
        over_number=req.over_number,
        phase=phase,
        runs_prior=req.runs_prior,
        wickets_prior=req.wickets_prior,
        legal_balls_prior=req.legal_balls_prior,
        max_overs=resolved_max_overs,
        target=req.target,
        striker_runs_prior=req.striker_runs_prior,
        striker_balls_prior=req.striker_balls_prior,
        non_striker_runs_prior=req.non_striker_runs_prior,
        eligible_bowlers=eligible_workloads,
        prev_bowler_overs_bowled=req.prev_bowler_overs_bowled,
    )
    base_vec = state.to_feature_vector()

    # 1. Independent Historical Decision Imitation evaluation
    im_bundle = bowling_imitation_store.bundle
    if im_bundle is None or not im_bundle.get("promoted", False):
        imitation_sec = HistoricalDecisionImitationSection(
            status="INSUFFICIENT_DATA",
            disclaimer=IMITATION_DISCLAIMER,
            model_version=im_bundle.get("version") if im_bundle else None,
            reason="No promoted Historical Bowling Decision Imitation artifact is active.",
        )
    elif str(im_bundle.get("format", "")).upper() != req.format:
        imitation_sec = HistoricalDecisionImitationSection(
            status="INSUFFICIENT_DATA",
            disclaimer=IMITATION_DISCLAIMER,
            model_version=im_bundle.get("version"),
            reason=f"Loaded imitation artifact format {im_bundle.get('format')} does not match request format {req.format}.",
        )
    else:
        classes: list[str] = list(im_bundle["classes"])
        probs = im_bundle["pipeline"].predict_proba(base_vec.reshape(1, -1))[0]
        role_probs = {classes[i]: round(float(probs[i]), 6) for i in range(len(classes))}
        top_idx = int(np.argmax(probs))
        ent = float(-np.sum(np.clip(probs, 1e-9, 1.0) * np.log(np.clip(probs, 1e-9, 1.0))))
        imitation_sec = HistoricalDecisionImitationSection(
            status="OK",
            disclaimer=IMITATION_DISCLAIMER,
            role_probabilities=role_probs,
            top_role=classes[top_idx],
            entropy=round(ent, 6),
            model_version=im_bundle.get("version"),
        )

    # 2. Independent Observational Tactical Outcome evaluation
    out_bundle = bowling_outcome_store.bundle
    out_eval = (out_bundle.get("evaluation") or {}) if out_bundle else {}
    bias_notes = list(out_bundle.get("selection_bias_notes") or SELECTION_BIAS_NOTES) if out_bundle else list(SELECTION_BIAS_NOTES)
    training_samples = out_eval.get("training_over_count")

    if out_bundle is None or not out_bundle.get("promoted", False):
        outcome_sec = TacticalOutcomeSection(
            status="INSUFFICIENT_DATA",
            disclaimer=SELECTION_BIAS_DISCLAIMER,
            selection_bias_notes=bias_notes,
            training_sample_count=training_samples,
            model_version=out_bundle.get("version") if out_bundle else None,
            reason="No promoted Tactical Outcome artifact is active.",
        )
    elif str(out_bundle.get("format", "")).upper() != req.format:
        outcome_sec = TacticalOutcomeSection(
            status="INSUFFICIENT_DATA",
            disclaimer=SELECTION_BIAS_DISCLAIMER,
            selection_bias_notes=bias_notes,
            training_sample_count=training_samples,
            model_version=out_bundle.get("version"),
            reason=f"Loaded tactical outcome artifact format {out_bundle.get('format')} does not match request format {req.format}.",
        )
    elif not eligible_workloads:
        outcome_sec = TacticalOutcomeSection(
            status="INSUFFICIENT_DATA",
            disclaimer=SELECTION_BIAS_DISCLAIMER,
            selection_bias_notes=bias_notes,
            training_sample_count=training_samples,
            model_version=out_bundle.get("version"),
            reason="No eligible bowler candidates with remaining quota and legal availability.",
        )
    else:
        min_phase_req = int(out_bundle.get("min_phase_overs") or DEFAULT_MIN_PHASE_OVERS)
        by_phase = out_eval.get("by_phase") or []
        phase_meta = next((p for p in by_phase if str(p.get("phase", "")).upper() == phase), None)
        phase_samples = int(phase_meta.get("over_count", 0)) if phase_meta else 0

        if phase_meta is None or phase_samples < min_phase_req:
            outcome_sec = TacticalOutcomeSection(
                status="INSUFFICIENT_DATA",
                disclaimer=SELECTION_BIAS_DISCLAIMER,
                selection_bias_notes=bias_notes,
                training_sample_count=training_samples,
                phase_sample_count=phase_samples,
                model_version=out_bundle.get("version"),
                reason=f"Insufficient training/evaluation support for phase {phase}: {phase_samples} overs (min {min_phase_req}).",
            )
        else:
            runs_q80 = phase_meta.get("runs_residual_q80")
            wkt_q80 = phase_meta.get("wicket_residual_q80")
            estimates: list[BowlerOutcomeEstimate] = []
            for w in eligible_workloads:
                if w.role not in ("PACE", "SPIN"):
                    estimates.append(
                        BowlerOutcomeEstimate(
                            status="INSUFFICIENT_DATA",
                            bowler=w.bowler,
                            role=w.role,
                            reason="Bowler role is UNKNOWN; refusing to guess PACE/SPIN.",
                        )
                    )
                    continue

                cand_vec = np.concatenate(
                    [
                        base_vec,
                        np.array(
                            [
                                ROLE_CODE_MAP[w.role],
                                float(w.overs_bowled),
                                float(w.remaining_overs),
                                float(w.runs_conceded),
                                float(w.wickets),
                            ],
                            dtype=np.float64,
                        ),
                    ]
                ).reshape(1, -1)
                exp_runs = round(max(0.0, float(out_bundle["runs_pipeline"].predict(cand_vec)[0])), 4)
                wkt_prob = clip_win_probability(float(out_bundle["wicket_pipeline"].predict_proba(cand_vec)[0, 1]))

                runs_iv = (
                    IntervalBounds(
                        low=round(max(0.0, exp_runs - float(runs_q80)), 4),
                        high=round(exp_runs + float(runs_q80), 4),
                    )
                    if runs_q80 is not None and np.isfinite(float(runs_q80)) and float(runs_q80) >= 0.0
                    else None
                )
                wkt_iv = (
                    IntervalBounds(
                        low=clip_win_probability(wkt_prob - float(wkt_q80)),
                        high=clip_win_probability(wkt_prob + float(wkt_q80)),
                    )
                    if wkt_q80 is not None and np.isfinite(float(wkt_q80)) and float(wkt_q80) >= 0.0
                    else None
                )
                estimates.append(
                    BowlerOutcomeEstimate(
                        status="OK",
                        bowler=w.bowler,
                        role=w.role,
                        expected_runs=exp_runs,
                        expected_runs_interval=runs_iv,
                        wicket_prob=wkt_prob,
                        wicket_probability_interval=wkt_iv,
                    )
                )

            has_supported = any(e.status == "OK" for e in estimates)
            outcome_sec = TacticalOutcomeSection(
                status="OK" if has_supported else "INSUFFICIENT_DATA",
                disclaimer=SELECTION_BIAS_DISCLAIMER,
                selection_bias_notes=bias_notes,
                training_sample_count=training_samples,
                phase_sample_count=phase_samples,
                estimates=estimates,
                model_version=out_bundle.get("version"),
                reason=None if has_supported else "All candidate bowlers have unsupported UNKNOWN role.",
            )

    overall_status = "OK" if (imitation_sec.status == "OK" or outcome_sec.status == "OK") else "INSUFFICIENT_DATA"
    overall_reason = None if overall_status == "OK" else "No promoted bowling imitation or tactical outcome model available."
    return BowlingAllocationResponse(
        status=overall_status,
        reason=overall_reason,
        historical_decision_imitation=imitation_sec,
        tactical_outcomes=outcome_sec,
    )
