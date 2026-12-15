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
