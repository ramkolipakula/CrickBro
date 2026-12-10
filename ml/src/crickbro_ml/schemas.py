"""Pydantic schemas for FastAPI Win Probability inference service."""

from __future__ import annotations

from typing import Literal, Optional

from pydantic import BaseModel, Field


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
