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
from fastapi import FastAPI, Request

from crickbro_ml.features import FEATURE_SCHEMA_VERSION, PointInTimeState
from crickbro_ml.schemas import WinProbabilityRequest, WinProbabilityResponse
from crickbro_ml.train_win_prob import compute_file_sha256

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
        self.expected_sha256: str | None = None

    def load_artifact(self, artifact_path: Path, expected_sha256: str | None = None, require_checksum: bool = True) -> None:
        if not artifact_path.exists():
            raise FileNotFoundError(f"ML artifact not found: {artifact_path}")
        if require_checksum and (not expected_sha256 or not expected_sha256.strip()):
            raise ValueError("CRICKBRO_WP_SHA256 is required for fail-closed artifact integrity verification.")
        if expected_sha256 is not None:
            actual = compute_file_sha256(artifact_path)
            if actual != expected_sha256.strip().lower():
                raise ValueError(f"Artifact checksum mismatch: expected {expected_sha256}, got {actual}")
        bundle = joblib.load(artifact_path)
        if bundle.get("feature_schema_version") != FEATURE_SCHEMA_VERSION:
            raise ValueError("Incompatible feature_schema_version in artifact")
        self.bundle = bundle
        self.expected_sha256 = expected_sha256

    def clear(self) -> None:
        self.bundle = None
        self.expected_sha256 = None


model_store = ModelStore()

_startup_artifact = os.getenv("CRICKBRO_WP_ARTIFACT")
if _startup_artifact:
    model_store.load_artifact(Path(_startup_artifact), os.getenv("CRICKBRO_WP_SHA256"), require_checksum=True)


@app.get("/health")
def health() -> dict[str, Any]:
    return {
        "status": "ok",
        "model_loaded": model_store.bundle is not None,
        "model_version": model_store.bundle.get("version") if model_store.bundle else None,
        "promoted": bool(model_store.bundle.get("promoted")) if model_store.bundle else False,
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
    prob_bat = float(model_store.bundle["pipeline"].predict_proba(vec)[0, 1])
    prob_bat = round(max(0.01, min(0.99, prob_bat)), 6)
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
