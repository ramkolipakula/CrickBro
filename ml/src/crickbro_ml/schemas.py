"""Pydantic schemas for FastAPI Win Probability inference service."""

from __future__ import annotations

from typing import Literal, Optional

from pydantic import BaseModel, Field, model_validator


class WinProbabilityRequest(BaseModel):
    format: Literal["T20", "ODI", "TEST"]
    innings_number: int = Field(ge=1, le=4)
    runs: int = Field(ge=0)
    wickets: int = Field(ge=0, le=10)
    legal_balls: int = Field(ge=0)
    max_overs: Optional[int] = Field(default=None, ge=1, le=100)
    target: Optional[int] = Field(default=None, ge=1)
    prior_lead: int = 0


class WinProbabilityResponse(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"]
    reason: Optional[str] = None
    batting_win_prob: Optional[float] = None
    bowling_win_prob: Optional[float] = None
    draw_prob: Optional[float] = None
    model_name: str = "win_probability"
    model_version: Optional[str] = None
    calibration_ece: Optional[float] = None


class BowlerCandidateInput(BaseModel):
    name: str
    role: Literal["PACE", "SPIN", "UNKNOWN"] = "UNKNOWN"
    overs_bowled: int = Field(default=0, ge=0)
    remaining_overs: int = Field(default=0, ge=0)
    runs_conceded_prior: int = Field(default=0, ge=0)
    wickets_prior: int = Field(default=0, ge=0)
    bowled_previous_over: bool = False


class BowlingAllocationRequest(BaseModel):
    format: Literal["T20", "ODI", "TEST"]
    innings_number: int = Field(ge=1, le=2)
    over_number: int = Field(ge=0, le=50)
    runs_prior: int = Field(ge=0)
    wickets_prior: int = Field(ge=0, le=10)
    legal_balls_prior: int = Field(ge=0)
    max_overs: Optional[int] = Field(default=None, ge=1, le=50)
    target: Optional[int] = Field(default=None, ge=1)
    striker_runs_prior: int = Field(default=0, ge=0)
    striker_balls_prior: int = Field(default=0, ge=0)
    non_striker_runs_prior: int = Field(default=0, ge=0)
    prev_bowler_overs_bowled: int = Field(default=0, ge=0)
    candidates: list[BowlerCandidateInput] = Field(default_factory=list)


class HistoricalDecisionImitationSection(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"]
    prediction_type: str = "HISTORICAL_DECISION_IMITATION"
    disclaimer: str
    role_probabilities: Optional[dict[str, float]] = None
    top_role: Optional[str] = None
    entropy: Optional[float] = None
    model_version: Optional[str] = None
    reason: Optional[str] = None


class IntervalBounds(BaseModel):
    low: float
    high: float

    @model_validator(mode="after")
    def _validate_order(self) -> "IntervalBounds":
        if self.low > self.high:
            raise ValueError(f"Invalid interval ordering: low ({self.low}) > high ({self.high})")
        return self


class BowlerOutcomeEstimate(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"] = "OK"
    bowler: str
    role: str
    expected_runs: Optional[float] = None
    expected_runs_interval: Optional[IntervalBounds] = None
    wicket_prob: Optional[float] = None
    wicket_probability_interval: Optional[IntervalBounds] = None
    reason: Optional[str] = None


class TacticalOutcomeSection(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"]
    prediction_type: str = "OBSERVATIONAL_TACTICAL_OUTCOME"
    disclaimer: str
    selection_bias_notes: list[str] = Field(default_factory=list)
    training_sample_count: Optional[int] = None
    phase_sample_count: Optional[int] = None
    estimates: list[BowlerOutcomeEstimate] = Field(default_factory=list)
    model_version: Optional[str] = None
    reason: Optional[str] = None


class BowlingAllocationResponse(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"]
    reason: Optional[str] = None
    historical_decision_imitation: HistoricalDecisionImitationSection
    tactical_outcomes: TacticalOutcomeSection


class PlayerForecastRequest(BaseModel):
    player_id: str
    format: Literal["T20", "ODI", "TEST"]
    task: Literal["BATTING", "BOWLING"]
    horizon: Literal["NEXT_1_MATCH", "ROLLING_5_MATCH"] = "NEXT_1_MATCH"
    innings_count: int = Field(..., ge=0)
    balls_count: int = Field(..., ge=0)
    career_mean: float = 0.0
    last5_mean: float = 0.0
    last10_mean: float = 0.0
    prior_balls_mean: float = 0.0
    secondary_rate: float = 0.0


class PlayerForecastResponse(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA"]
    source: Literal["ML_MODEL", "STAGE1_DETERMINISTIC_FALLBACK", "INSUFFICIENT_DATA", "NO_PROMOTED_MODEL"]
    player_id: str
    format: Literal["T20", "ODI", "TEST"]
    task: Literal["BATTING", "BOWLING"]
    horizon: Literal["NEXT_1_MATCH", "ROLLING_5_MATCH"]
    innings_count: int
    balls_count: int
    point_estimate: Optional[float] = None
    interval_low: Optional[float] = None
    interval_high: Optional[float] = None
    model_version: Optional[str] = None
    reason: Optional[str] = None
    disclaimer: str = "Probabilistic out-of-sample projection; not a causal explanation or guarantee."


class CompetitionRulesSchema(BaseModel):
    points_win: int = 2
    points_tie: int = 1
    points_no_result: int = 1
    qualification_slots: int = 4
    allotted_overs: float = 20.0
    p_abandoned: float = 0.0
    super_over_tie_break: bool = False
    tie_break_order: list[str] = Field(default_factory=lambda: ["points", "wins", "nrr"])


class TeamStandingSchema(BaseModel):
    team: str
    points: int = 0
    wins: int = 0
    runs_for: int = 0
    overs_faced: float = 0.0
    runs_against: int = 0
    overs_bowled: float = 0.0


class RemainingFixtureSchema(BaseModel):
    match_id: str
    team_a: str
    team_b: str
    p_team_a_win: float
    p_tie: float = 0.0
    expected_runs_a: float = 160.0
    expected_runs_b: float = 155.0
    overs_limit: Optional[float] = None
    all_out_a: bool = False
    all_out_b: bool = False
    is_dls: bool = False


class TournamentIntelligenceRequest(BaseModel):
    competition_id: str
    rules: Optional[CompetitionRulesSchema] = None
    standings: list[TeamStandingSchema] = Field(default_factory=list)
    fixtures: list[RemainingFixtureSchema] = Field(default_factory=list)
    n_simulations: int = Field(default=1000, ge=100, le=10000)
    seed: int = 42


class TournamentIntelligenceResponse(BaseModel):
    status: Literal["OK", "INSUFFICIENT_DATA", "UNAVAILABLE"]
    competition_id: str
    reason: Optional[str] = None
    n_simulations: Optional[int] = None
    seed: Optional[int] = None
    teams: list[dict] = Field(default_factory=list)
    leader_projections: list[dict] = Field(default_factory=list)


class RegistryRefreshResponse(BaseModel):
    status: Literal["OK", "DEGRADED", "FAILED"]
    registry_generation: int
    integrity_status: str
    slots: dict[str, dict] = Field(default_factory=dict)
    reason: Optional[str] = None


class RegistryRollbackRequest(BaseModel):
    model_family: Literal["win_probability", "bowling_imitation", "bowling_outcome", "player_forecast"]
    format: Literal["T20", "ODI", "TEST"]
    task: Optional[str] = None
    horizon: Optional[str] = None
    target_version: Optional[str] = None


class RegistryRollbackResponse(BaseModel):
    status: Literal["ROLLED_BACK", "ROLLBACK_FAILED"]
    slot: str
    active_version: Optional[str] = None
    previous_version: Optional[str] = None
    registry_generation: int
    mode: Literal["MODEL_ACTIVE", "STAGE1_FALLBACK", "FAILED"]
    reason: Optional[str] = None


class DriftFeatureBaselineSchema(BaseModel):
    bin_edges: list[float]
    proportions: list[float]


class DriftEvaluationRequest(BaseModel):
    model_family: Literal["win_probability", "bowling_imitation", "bowling_outcome", "player_forecast"]
    format: Literal["T20", "ODI", "TEST"]
    task: Optional[str] = None
    horizon: Optional[str] = None
    reference_bins: dict[str, DriftFeatureBaselineSchema] = Field(default_factory=dict)
    current_features: dict[str, list[float]] = Field(default_factory=dict)
    min_samples: int = Field(default=100, ge=1, le=100000)
    min_settled_samples: int = Field(default=30, ge=1, le=100000)
    settled_y_true: Optional[list[float]] = None
    settled_y_pred: Optional[list[float]] = None
    settled_interval_low: Optional[list[float]] = None
    settled_interval_high: Optional[list[float]] = None


class DriftEvaluationResponse(BaseModel):
    slot_key: str
    model_version: Optional[str] = None
    status: Literal["STABLE", "MODERATE_SHIFT", "INVESTIGATION_REQUIRED", "INSUFFICIENT_DATA"]
    investigation_required: bool
    auto_demote: bool = False
    sample_count: int
    min_sample_count: int
    max_psi: Optional[float] = None
    features: list[dict] = Field(default_factory=list)
    settled_performance: Optional[dict] = None
    reason: Optional[str] = None

