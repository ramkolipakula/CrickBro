"""FastAPI inference service for CrickBro Stage 2–4 ML models and governed registry."""

from __future__ import annotations

import contextvars
import hmac
import logging
import os
import re
import time
import uuid
from pathlib import Path
from typing import Any

import numpy as np
from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

from crickbro_ml.bowling_features import (
    ROLE_CODE_MAP,
    BowlerWorkloadState,
    PointInTimeBowlingState,
    classify_innings_phase,
)
from crickbro_ml.drift import evaluate_slot_drift
from crickbro_ml.evaluate import clip_win_probability
from crickbro_ml.features import PointInTimeState
from crickbro_ml.player_features import check_eligibility
from crickbro_ml.registry import (
    ModelRegistry,
    ModelSlotKey,
    RegistryError,
    bowling_imitation_slot,
    bowling_outcome_slot,
    player_forecast_slot,
    validate_artifact_dir,
    validate_constituent_file,
    verify_slot_bundle,
    win_prob_slot,
)
from crickbro_ml.schemas import (
    BowlerOutcomeEstimate,
    BowlingAllocationRequest,
    BowlingAllocationResponse,
    DriftEvaluationRequest,
    DriftEvaluationResponse,
    HistoricalDecisionImitationSection,
    IntervalBounds,
    PlayerForecastRequest,
    PlayerForecastResponse,
    RegistryRefreshResponse,
    RegistryRollbackRequest,
    RegistryRollbackResponse,
    TacticalOutcomeSection,
    TournamentIntelligenceRequest,
    TournamentIntelligenceResponse,
    WinProbabilityRequest,
    WinProbabilityResponse,
)
from crickbro_ml.tournament_sim import (
    CompetitionRules,
    RemainingFixture,
    TeamStanding,
    simulate_tournament,
)
from crickbro_ml.train_bowling_imitation import IMITATION_DISCLAIMER, verify_bowling_imitation_bundle
from crickbro_ml.train_bowling_outcome import (
    DEFAULT_MIN_PHASE_OVERS,
    SELECTION_BIAS_DISCLAIMER,
    SELECTION_BIAS_NOTES,
    verify_bowling_outcome_bundle,
)
from crickbro_ml.train_player_forecast import FEATURE_ORDER as PF_FEATURE_ORDER, verify_player_forecast_bundle
from crickbro_ml.train_win_prob import verify_artifact_bundle

logger = logging.getLogger("crickbro_ml.api")
_correlation_id_ctx: contextvars.ContextVar[str] = contextvars.ContextVar("correlation_id", default="none")
_SAFE_CORRELATION_RE = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")
_WIN_PATH_RE = re.compile(r"[A-Za-z]:\\[^\s'\"<>|;,)]+")
_POSIX_PATH_RE = re.compile(r"(?<!:/)/[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)+")


def _sanitize_error_reason(exc: Exception | str) -> str:
    msg = str(exc)
    msg = _WIN_PATH_RE.sub("<redacted-path>", msg)
    msg = _POSIX_PATH_RE.sub("<redacted-path>", msg)
    return msg


def is_ml_enabled() -> bool:
    return os.getenv("CRICKBRO_ML_ENABLED", "false").strip().lower() == "true"


def is_tournament_sim_enabled() -> bool:
    return os.getenv("CRICKBRO_TOURNAMENT_SIM_ENABLED", "false").strip().lower() == "true"


def _authorize_bearer(request: Request, env_var: str, capability_label: str) -> tuple[bool, int, str]:
    configured_token = os.getenv(env_var, "").strip()
    if not configured_token:
        return (
            False,
            403,
            f"{capability_label} authorization is not configured ({env_var} missing).",
        )
    auth_header = request.headers.get("Authorization", "").strip()
    if not auth_header.lower().startswith("bearer "):
        return (
            False,
            401,
            f"Missing or malformed Bearer authorization header for {capability_label.lower()}.",
        )
    provided_token = auth_header[7:].strip()
    if not provided_token or not hmac.compare_digest(provided_token, configured_token):
        return (
            False,
            403,
            f"Invalid authorization token for {capability_label.lower()}.",
        )
    return True, 200, "OK"


class _BaseLegacyStore:
    def __init__(self, registry: ModelRegistry, family: str) -> None:
        self._registry = registry
        self._family = family
        self._manifest: dict[str, Any] | None = None
        self._bundle: dict[str, Any] | None = None
        self.expected_sha256: str | None = None

    @property
    def manifest(self) -> dict[str, Any] | None:
        return self._manifest

    @manifest.setter
    def manifest(self, value: dict[str, Any] | None) -> None:
        self._manifest = value

    @property
    def bundle(self) -> dict[str, Any] | None:
        return self._bundle

    @bundle.setter
    def bundle(self, value: dict[str, Any] | None) -> None:
        self._bundle = value
        if value is None:
            self._registry.clear_family(self._family)
        else:
            for slot_key in self._infer_slot_keys(self._manifest or {}, value):
                self._registry.set_legacy_slot(slot_key, self._manifest or {}, value, self.expected_sha256)

    def _infer_slot_keys(self, manifest: dict[str, Any], bundle: dict[str, Any]) -> list[ModelSlotKey]:
        raise NotImplementedError

    def clear(self) -> None:
        self._bundle = None
        self._manifest = None
        self.expected_sha256 = None
        self._registry.clear_family(self._family)


class ModelStore(_BaseLegacyStore):
    def __init__(self, registry: ModelRegistry) -> None:
        super().__init__(registry, "win_probability")

    def _infer_slot_keys(self, manifest: dict[str, Any], bundle: dict[str, Any]) -> list[ModelSlotKey]:
        fmt = manifest.get("format") or bundle.get("format")
        if fmt:
            return [win_prob_slot(str(fmt))]
        evals = manifest.get("evaluations") or bundle.get("evaluations") or []
        formats = [str(e["format"]).upper() for e in evals if isinstance(e, dict) and e.get("format")]
        if formats:
            return [win_prob_slot(f) for f in dict.fromkeys(formats)]
        return [win_prob_slot("T20")]

    def load_artifact(
        self,
        artifact_path: Path,
        expected_sha256: str | None = None,
        require_checksum: bool = True,
        enforce_promotion_and_gates: bool = False,
    ) -> None:
        manifest, bundle = verify_artifact_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        slot_keys = self._infer_slot_keys(manifest, bundle)
        if enforce_promotion_and_gates:
            if not expected_sha256:
                raise RegistryError("Expected SHA-256 checksum is required.")
            for sk in slot_keys:
                m, b, _, prom_ok, gates_ok = verify_slot_bundle(
                    sk,
                    artifact_path.parent,
                    expected_sha256,
                    require_promoted_and_gates=True,
                )
                self._manifest = m
                self._bundle = b
                self.expected_sha256 = expected_sha256
                self._registry.set_verified_startup_slot(
                    sk, m, b, expected_sha256, gates_passed=gates_ok, promoted=prom_ok
                )
            return
        self._manifest = manifest
        self._bundle = bundle
        self.expected_sha256 = expected_sha256
        for slot_key in slot_keys:
            self._registry.set_legacy_slot(slot_key, manifest, bundle, expected_sha256)


class BowlingImitationStore(_BaseLegacyStore):
    def __init__(self, registry: ModelRegistry) -> None:
        super().__init__(registry, "bowling_imitation")

    def _infer_slot_keys(self, manifest: dict[str, Any], bundle: dict[str, Any]) -> list[ModelSlotKey]:
        fmt = manifest.get("format") or bundle.get("format") or "T20"
        return [bowling_imitation_slot(str(fmt))]

    def load_artifact(
        self,
        artifact_path: Path,
        expected_sha256: str | None = None,
        require_checksum: bool = True,
        enforce_promotion_and_gates: bool = False,
    ) -> None:
        manifest, bundle = verify_bowling_imitation_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        slot_keys = self._infer_slot_keys(manifest, bundle)
        if enforce_promotion_and_gates:
            if not expected_sha256:
                raise RegistryError("Expected SHA-256 checksum is required.")
            for sk in slot_keys:
                m, b, _, prom_ok, gates_ok = verify_slot_bundle(
                    sk,
                    artifact_path.parent,
                    expected_sha256,
                    require_promoted_and_gates=True,
                )
                self._manifest = m
                self._bundle = b
                self.expected_sha256 = expected_sha256
                self._registry.set_verified_startup_slot(
                    sk, m, b, expected_sha256, gates_passed=gates_ok, promoted=prom_ok
                )
            return
        self._manifest = manifest
        self._bundle = bundle
        self.expected_sha256 = expected_sha256
        for slot_key in slot_keys:
            self._registry.set_legacy_slot(slot_key, manifest, bundle, expected_sha256)


class BowlingOutcomeStore(_BaseLegacyStore):
    def __init__(self, registry: ModelRegistry) -> None:
        super().__init__(registry, "bowling_outcome")

    def _infer_slot_keys(self, manifest: dict[str, Any], bundle: dict[str, Any]) -> list[ModelSlotKey]:
        fmt = manifest.get("format") or bundle.get("format") or "T20"
        return [bowling_outcome_slot(str(fmt))]

    def load_artifact(
        self,
        artifact_path: Path,
        expected_sha256: str | None = None,
        require_checksum: bool = True,
        enforce_promotion_and_gates: bool = False,
    ) -> None:
        manifest, bundle = verify_bowling_outcome_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        slot_keys = self._infer_slot_keys(manifest, bundle)
        if enforce_promotion_and_gates:
            if not expected_sha256:
                raise RegistryError("Expected SHA-256 checksum is required.")
            for sk in slot_keys:
                m, b, _, prom_ok, gates_ok = verify_slot_bundle(
                    sk,
                    artifact_path.parent,
                    expected_sha256,
                    require_promoted_and_gates=True,
                )
                self._manifest = m
                self._bundle = b
                self.expected_sha256 = expected_sha256
                self._registry.set_verified_startup_slot(
                    sk, m, b, expected_sha256, gates_passed=gates_ok, promoted=prom_ok
                )
            return
        self._manifest = manifest
        self._bundle = bundle
        self.expected_sha256 = expected_sha256
        for slot_key in slot_keys:
            self._registry.set_legacy_slot(slot_key, manifest, bundle, expected_sha256)


class PlayerForecastStore(_BaseLegacyStore):
    def __init__(self, registry: ModelRegistry) -> None:
        super().__init__(registry, "player_forecast")

    def _infer_slot_keys(self, manifest: dict[str, Any], bundle: dict[str, Any]) -> list[ModelSlotKey]:
        fmt = str(manifest.get("format") or bundle.get("format") or "T20")
        task = str(manifest.get("task") or bundle.get("task") or "BATTING")
        horizon = str(manifest.get("horizon") or bundle.get("horizon") or "NEXT_1_MATCH")
        return [player_forecast_slot(fmt, task, horizon)]

    def load_artifact(
        self,
        artifact_path: Path,
        expected_sha256: str | None = None,
        require_checksum: bool = True,
        enforce_promotion_and_gates: bool = False,
    ) -> None:
        manifest, bundle = verify_player_forecast_bundle(
            artifact_path.parent,
            expected_model_sha256=expected_sha256,
            require_checksum=require_checksum,
        )
        slot_keys = self._infer_slot_keys(manifest, bundle)
        if enforce_promotion_and_gates:
            if not expected_sha256:
                raise RegistryError("Expected SHA-256 checksum is required.")
            for sk in slot_keys:
                m, b, _, prom_ok, gates_ok = verify_slot_bundle(
                    sk,
                    artifact_path.parent,
                    expected_sha256,
                    require_promoted_and_gates=True,
                )
                self._manifest = m
                self._bundle = b
                self.expected_sha256 = expected_sha256
                self._registry.set_verified_startup_slot(
                    sk, m, b, expected_sha256, gates_passed=gates_ok, promoted=prom_ok
                )
            return
        self._manifest = manifest
        self._bundle = bundle
        self.expected_sha256 = expected_sha256
        for slot_key in slot_keys:
            self._registry.set_legacy_slot(slot_key, manifest, bundle, expected_sha256)


def _resolve_slot_key_from_request(
    model_family: str,
    fmt: str,
    task: str | None,
    horizon: str | None,
) -> ModelSlotKey:
    if model_family == "win_probability":
        return win_prob_slot(fmt)
    if model_family == "bowling_imitation":
        return bowling_imitation_slot(fmt)
    if model_family == "bowling_outcome":
        return bowling_outcome_slot(fmt)
    if model_family == "player_forecast":
        if not task or not horizon:
            raise RegistryError("player_forecast slot requires explicit task and horizon.")
        return player_forecast_slot(fmt, task, horizon)
    raise RegistryError(f"Unsupported model_family: {model_family}")


def create_app(registry: ModelRegistry | None = None) -> FastAPI:
    active_registry = registry if registry is not None else ModelRegistry()
    wp_store = ModelStore(active_registry)
    bi_store = BowlingImitationStore(active_registry)
    bo_store = BowlingOutcomeStore(active_registry)
    pf_store = PlayerForecastStore(active_registry)

    service = FastAPI(title="CrickBro ML Inference Service", version="0.1.0")
    service.state.registry = active_registry
    service.state.model_store = wp_store
    service.state.bowling_imitation_store = bi_store
    service.state.bowling_outcome_store = bo_store
    service.state.player_forecast_store = pf_store

    @service.middleware("http")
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

    @service.get("/health")
    def health() -> dict[str, Any]:
        try:
            active_registry.maybe_poll_refresh()
        except RegistryError:
            pass
        snap = active_registry.health_snapshot()
        wp_snap = snap["wp_snap"]
        bi_snap = snap["bi_snap"]
        bo_snap = snap["bo_snap"]
        pf_snap = snap["pf_snap"]

        overall_status = "ok" if snap["integrity_status"] == "OK" else "degraded"
        return {
            "status": overall_status,
            "ml_enabled": is_ml_enabled(),
            "tournament_sim_enabled": is_tournament_sim_enabled(),
            "registry_generation": snap["registry_generation"],
            "integrity_status": snap["integrity_status"],
            "slots": snap["slots"],
            # Backward-compatible flat summary keys
            "model_loaded": wp_snap is not None,
            "model_version": wp_snap.version if wp_snap else None,
            "promoted": bool(wp_snap.bundle.get("promoted")) if wp_snap else False,
            "bowling_imitation_loaded": bi_snap is not None,
            "bowling_imitation_promoted": bool(bi_snap.bundle.get("promoted")) if bi_snap else False,
            "bowling_outcome_loaded": bo_snap is not None,
            "bowling_outcome_promoted": bool(bo_snap.bundle.get("promoted")) if bo_snap else False,
            "player_forecast_loaded": pf_snap is not None,
            "player_forecast_promoted": bool(pf_snap.bundle.get("promoted")) if pf_snap else False,
        }

    @service.post("/registry/refresh", response_model=RegistryRefreshResponse)
    def registry_refresh(request: Request) -> RegistryRefreshResponse | JSONResponse:
        authorized, status_code, auth_reason = _authorize_bearer(
            request,
            "CRICKBRO_REGISTRY_ADMIN_TOKEN",
            "Registry management",
        )
        if not authorized:
            summary = active_registry.health_summary()
            return JSONResponse(
                status_code=status_code,
                content=RegistryRefreshResponse(
                    status="FAILED",
                    registry_generation=summary["registry_generation"],
                    integrity_status=summary["integrity_status"],
                    slots=summary["slots"],
                    reason=auth_reason,
                ).model_dump(),
            )
        try:
            summary = active_registry.refresh_from_disk(force=True)
        except RegistryError as exc:
            summary = active_registry.health_summary()
            return JSONResponse(
                status_code=422,
                content=RegistryRefreshResponse(
                    status="FAILED",
                    registry_generation=summary["registry_generation"],
                    integrity_status=summary["integrity_status"],
                    slots=summary["slots"],
                    reason=f"Registry verification failed: {_sanitize_error_reason(exc)}",
                ).model_dump(),
            )

        out_status = "OK" if summary["integrity_status"] == "OK" else "DEGRADED"
        return RegistryRefreshResponse(
            status=out_status,
            registry_generation=summary["registry_generation"],
            integrity_status=summary["integrity_status"],
            slots=summary["slots"],
        )

    @service.post("/registry/rollback", response_model=RegistryRollbackResponse)
    def registry_rollback(req: RegistryRollbackRequest, request: Request) -> RegistryRollbackResponse | JSONResponse:
        authorized, status_code, auth_reason = _authorize_bearer(
            request,
            "CRICKBRO_REGISTRY_ADMIN_TOKEN",
            "Registry management",
        )
        if not authorized:
            summary = active_registry.health_summary()
            return JSONResponse(
                status_code=status_code,
                content=RegistryRollbackResponse(
                    status="ROLLBACK_FAILED",
                    slot=f"{req.model_family}:{req.format}",
                    registry_generation=summary["registry_generation"],
                    mode="FAILED",
                    reason=auth_reason,
                ).model_dump(),
            )

        try:
            slot_key = _resolve_slot_key_from_request(req.model_family, req.format, req.task, req.horizon)
            res = active_registry.rollback_slot(slot_key, target_version=req.target_version)
            return RegistryRollbackResponse(
                status="ROLLED_BACK",
                slot=res["slot"],
                active_version=res["active_version"],
                previous_version=res.get("previous_version"),
                registry_generation=res["generation"],
                mode=res["mode"],
            )
        except RegistryError as exc:
            summary = active_registry.health_summary()
            return JSONResponse(
                status_code=422,
                content=RegistryRollbackResponse(
                    status="ROLLBACK_FAILED",
                    slot=f"{req.model_family}:{req.format}:{req.task or '-'}:{req.horizon or '-'}",
                    registry_generation=summary["registry_generation"],
                    mode="FAILED",
                    reason=_sanitize_error_reason(exc),
                ).model_dump(),
            )

    @service.post("/monitoring/drift", response_model=DriftEvaluationResponse)
    def monitoring_drift(req: DriftEvaluationRequest, request: Request) -> DriftEvaluationResponse | JSONResponse:
        authorized, status_code, auth_reason = _authorize_bearer(
            request,
            "CRICKBRO_REGISTRY_ADMIN_TOKEN",
            "Drift monitoring",
        )
        if not authorized:
            return JSONResponse(
                status_code=status_code,
                content=DriftEvaluationResponse(
                    slot_key=f"{req.model_family}:{req.format}",
                    status="INSUFFICIENT_DATA",
                    investigation_required=False,
                    auto_demote=False,
                    sample_count=0,
                    min_sample_count=req.min_samples,
                    reason=auth_reason,
                ).model_dump(),
            )
        try:
            slot_key = _resolve_slot_key_from_request(req.model_family, req.format, req.task, req.horizon)
        except RegistryError as exc:
            return JSONResponse(status_code=422, content={"detail": _sanitize_error_reason(exc)})

        snap = active_registry.get_active(slot_key, poll=True)
        model_version = snap.version if snap else None
        ref_bins = {
            k: {"bin_edges": v.bin_edges, "proportions": v.proportions}
            for k, v in req.reference_bins.items()
        }
        try:
            report = evaluate_slot_drift(
                slot_key=slot_key.as_key_str(),
                model_version=model_version,
                metric_family=req.model_family,
                reference_bins=ref_bins,
                current_features=req.current_features,
                min_samples=req.min_samples,
                min_settled_samples=req.min_settled_samples,
                settled_y_true=req.settled_y_true,
                settled_y_pred=req.settled_y_pred,
                settled_interval_low=req.settled_interval_low,
                settled_interval_high=req.settled_interval_high,
            )
        except ValueError as exc:
            return JSONResponse(status_code=422, content={"detail": _sanitize_error_reason(exc)})

        return DriftEvaluationResponse(**report.to_dict())

    @service.post("/predict/win-probability", response_model=WinProbabilityResponse)
    def predict_win_probability(req: WinProbabilityRequest) -> WinProbabilityResponse:
        if req.format == "TEST":
            return WinProbabilityResponse(
                status="INSUFFICIENT_DATA",
                reason="Three-outcome Test cricket (win/draw/loss) probabilities are not supported by the current binary model.",
            )

        snap = active_registry.get_active(win_prob_slot(req.format))
        bundle = snap.bundle if snap is not None else None
        if bundle is None or not bundle.get("promoted", False):
            return WinProbabilityResponse(
                status="INSUFFICIENT_DATA",
                reason=f"No promoted Win Probability ML artifact is active for format {req.format}.",
            )

        if req.legal_balls == 0 and req.runs == 0 and req.wickets == 0:
            return WinProbabilityResponse(
                status="INSUFFICIENT_DATA",
                reason="Zero observed deliveries in current innings; cannot emit calibrated prediction.",
                model_version=bundle.get("version"),
            )

        if req.innings_number == 2 and req.target is None:
            return WinProbabilityResponse(
                status="INSUFFICIENT_DATA",
                reason="Second innings limited-overs target is required for prediction.",
                model_version=bundle.get("version"),
            )

        evals = bundle.get("evaluations") or []
        fmt_eval = next((e for e in evals if str(e.get("format", "")).upper() == req.format), None)
        if fmt_eval is None:
            return WinProbabilityResponse(
                status="INSUFFICIENT_DATA",
                reason=f"No evaluated model coverage for format {req.format}.",
                model_version=bundle.get("version"),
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
        prob_bat = clip_win_probability(float(bundle["pipeline"].predict_proba(vec)[0, 1]))
        prob_bowl = round(1.0 - prob_bat, 6)

        return WinProbabilityResponse(
            status="OK",
            batting_win_prob=prob_bat,
            bowling_win_prob=prob_bowl,
            draw_prob=None,
            model_version=bundle.get("version"),
            calibration_ece=float(fmt_eval["model_ece"]),
        )

    @service.post("/predict/bowling-allocation", response_model=BowlingAllocationResponse)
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

        # 1. Independent Historical Decision Imitation evaluation (format-isolated slot)
        im_snap = active_registry.get_active(bowling_imitation_slot(req.format))
        im_bundle = im_snap.bundle if im_snap is not None else None
        if im_bundle is None or not im_bundle.get("promoted", False):
            imitation_sec = HistoricalDecisionImitationSection(
                status="INSUFFICIENT_DATA",
                disclaimer=IMITATION_DISCLAIMER,
                model_version=im_bundle.get("version") if im_bundle else None,
                reason=f"No promoted Historical Bowling Decision Imitation artifact is active for {req.format}.",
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

        # 2. Independent Observational Tactical Outcome evaluation (format-isolated slot)
        out_snap = active_registry.get_active(bowling_outcome_slot(req.format))
        out_bundle = out_snap.bundle if out_snap is not None else None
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
                reason=f"No promoted Tactical Outcome artifact is active for {req.format}.",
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

    @service.post("/predict/player-forecast", response_model=PlayerForecastResponse)
    def predict_player_forecast(req: PlayerForecastRequest) -> PlayerForecastResponse:
        status, reason = check_eligibility(req.task, req.innings_count, req.balls_count)
        if status != "OK":
            return PlayerForecastResponse(
                status="INSUFFICIENT_DATA",
                source="INSUFFICIENT_DATA",
                player_id=req.player_id,
                format=req.format,
                task=req.task,
                horizon=req.horizon,
                innings_count=req.innings_count,
                balls_count=req.balls_count,
                reason=reason,
            )

        # When ML is disabled, NEVER serve an ML-derived or unpromoted model estimate.
        if not is_ml_enabled():
            return PlayerForecastResponse(
                status="OK",
                source="STAGE1_DETERMINISTIC_FALLBACK",
                player_id=req.player_id,
                format=req.format,
                task=req.task,
                horizon=req.horizon,
                innings_count=req.innings_count,
                balls_count=req.balls_count,
                point_estimate=round(float(req.career_mean), 4),
                interval_low=None,
                interval_high=None,
                model_version=None,
                reason="ML disabled (crickbro.ml.enabled=false); serving Stage 1 deterministic historical average.",
            )

        snap = active_registry.get_active(player_forecast_slot(req.format, req.task, req.horizon))
        bundle = snap.bundle if snap is not None else None
        manifest = snap.manifest if snap is not None else None
        if (
            bundle is None
            or manifest is None
            or bundle.get("promoted") is not True
            or manifest.get("promoted") is not True
            or bundle.get("gates_passed") is not True
            or manifest.get("gates_passed") is not True
            or bundle.get("format") != req.format
            or bundle.get("task") != req.task
            or bundle.get("horizon") != req.horizon
        ):
            return PlayerForecastResponse(
                status="INSUFFICIENT_DATA",
                source="NO_PROMOTED_MODEL",
                player_id=req.player_id,
                format=req.format,
                task=req.task,
                horizon=req.horizon,
                innings_count=req.innings_count,
                balls_count=req.balls_count,
                point_estimate=None,
                interval_low=None,
                interval_high=None,
                model_version=bundle.get("version") if bundle else None,
                reason="No explicitly approved/promoted player forecast artifact is active for this format/task/horizon.",
            )

        feature_values = {
            "prior_innings": float(req.innings_count),
            "career_mean": float(req.career_mean),
            "last5_mean": float(req.last5_mean),
            "last10_mean": float(req.last10_mean),
            "prior_balls_mean": float(req.prior_balls_mean),
            "secondary_rate": float(req.secondary_rate),
        }
        vec = np.array([[feature_values[k] for k in PF_FEATURE_ORDER]], dtype=np.float64)
        point = float(bundle["model"].predict(vec)[0])
        q_low = float(bundle["q_low"])
        q_high = float(bundle["q_high"])
        return PlayerForecastResponse(
            status="OK",
            source="ML_MODEL",
            player_id=req.player_id,
            format=req.format,
            task=req.task,
            horizon=req.horizon,
            innings_count=req.innings_count,
            balls_count=req.balls_count,
            point_estimate=round(point, 4),
            interval_low=round(max(0.0, point + q_low), 4),
            interval_high=round(point + q_high, 4),
            model_version=bundle.get("version"),
        )

    @service.post("/predict/tournament-intelligence", response_model=TournamentIntelligenceResponse)
    def predict_tournament_intelligence(
        req: TournamentIntelligenceRequest,
        request: Request,
    ) -> TournamentIntelligenceResponse | JSONResponse:
        if not is_tournament_sim_enabled():
            return TournamentIntelligenceResponse(
                status="UNAVAILABLE",
                competition_id=req.competition_id,
                reason=(
                    "Probabilistic tournament simulation is disabled by default "
                    "(CRICKBRO_TOURNAMENT_SIM_ENABLED=false); Stage 1 deterministic standings remain authoritative."
                ),
            )

        authorized, status_code, auth_reason = _authorize_bearer(
            request,
            "CRICKBRO_TOURNAMENT_SIM_AUTH_TOKEN",
            "Tournament simulation",
        )
        if not authorized:
            return JSONResponse(
                status_code=status_code,
                content=TournamentIntelligenceResponse(
                    status="UNAVAILABLE",
                    competition_id=req.competition_id,
                    reason=auth_reason,
                ).model_dump(),
            )

        rules = (
            CompetitionRules(
                points_win=req.rules.points_win,
                points_tie=req.rules.points_tie,
                points_no_result=req.rules.points_no_result,
                qualification_slots=req.rules.qualification_slots,
                allotted_overs=req.rules.allotted_overs,
                p_abandoned=req.rules.p_abandoned,
                super_over_tie_break=req.rules.super_over_tie_break,
                tie_break_order=tuple(req.rules.tie_break_order),
            )
            if req.rules is not None
            else None
        )
        try:
            standings = [
                TeamStanding(
                    team=s.team,
                    points=s.points,
                    wins=s.wins,
                    runs_for=s.runs_for,
                    overs_faced=s.overs_faced,
                    runs_against=s.runs_against,
                    overs_bowled=s.overs_bowled,
                )
                for s in req.standings
            ]
        except ValueError as exc:
            return TournamentIntelligenceResponse(
                status="INSUFFICIENT_DATA",
                competition_id=req.competition_id,
                reason=str(exc),
            )
        fixtures = [
            RemainingFixture(
                match_id=f.match_id,
                team_a=f.team_a,
                team_b=f.team_b,
                p_team_a_win=f.p_team_a_win,
                p_tie=f.p_tie,
                expected_runs_a=f.expected_runs_a,
                expected_runs_b=f.expected_runs_b,
                overs_limit=f.overs_limit,
                all_out_a=f.all_out_a,
                all_out_b=f.all_out_b,
                is_dls=f.is_dls,
            )
            for f in req.fixtures
        ]
        res = simulate_tournament(
            standings=standings,
            fixtures=fixtures,
            rules=rules,
            n_simulations=req.n_simulations,
            seed=req.seed,
        )
        return TournamentIntelligenceResponse(
            status=res["status"],
            competition_id=req.competition_id,
            reason=res.get("reason"),
            n_simulations=res.get("n_simulations"),
            seed=res.get("seed"),
            teams=res.get("teams", []),
            leader_projections=res.get("leader_projections", []),
        )

    return service


# Default module-level instance and legacy store aliases (100% backward compatible)
_startup_reg_path = os.getenv("CRICKBRO_MODEL_REGISTRY_PATH")
_startup_art_root = os.getenv("CRICKBRO_ARTIFACT_ROOT")
_startup_poll_sec = float(os.getenv("CRICKBRO_REGISTRY_POLL_INTERVAL_SECONDS", "1.0"))

model_registry = ModelRegistry(
    registry_path=Path(_startup_reg_path) if _startup_reg_path else None,
    artifact_root=Path(_startup_art_root) if _startup_art_root else None,
    poll_interval_seconds=_startup_poll_sec,
)

app = create_app(model_registry)
model_store: ModelStore = app.state.model_store
bowling_imitation_store: BowlingImitationStore = app.state.bowling_imitation_store
bowling_outcome_store: BowlingOutcomeStore = app.state.bowling_outcome_store
player_forecast_store: PlayerForecastStore = app.state.player_forecast_store

if _startup_reg_path:
    try:
        model_registry.refresh_from_disk(force=True)
    except RegistryError as exc:
        logger.error("Startup registry refresh failed closed: %s", exc)

def _load_startup_env_artifact(
    store: _BaseLegacyStore,
    raw_path: str | None,
    expected_sha256: str | None,
    family: str,
) -> None:
    if not raw_path:
        return
    try:
        target_path = Path(raw_path)
        resolved_dir = validate_artifact_dir(target_path.parent)
        validate_constituent_file(target_path, resolved_dir)
        store.load_artifact(
            target_path,
            expected_sha256,
            require_checksum=True,
            enforce_promotion_and_gates=True,
        )
    except Exception as exc:
        logger.error("Startup %s artifact failed promotion/gate/integrity verification: %s", family, _sanitize_error_reason(exc))
        model_registry.mark_startup_slot_failure(family, _sanitize_error_reason(exc))


_load_startup_env_artifact(model_store, os.getenv("CRICKBRO_WP_ARTIFACT"), os.getenv("CRICKBRO_WP_SHA256"), "win_probability")
_load_startup_env_artifact(bowling_imitation_store, os.getenv("CRICKBRO_BI_ARTIFACT"), os.getenv("CRICKBRO_BI_SHA256"), "bowling_imitation")
_load_startup_env_artifact(bowling_outcome_store, os.getenv("CRICKBRO_BO_ARTIFACT"), os.getenv("CRICKBRO_BO_SHA256"), "bowling_outcome")
_load_startup_env_artifact(player_forecast_store, os.getenv("CRICKBRO_PF_ARTIFACT"), os.getenv("CRICKBRO_PF_SHA256"), "player_forecast")
