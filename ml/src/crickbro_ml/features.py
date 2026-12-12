"""Shared point-in-time feature definitions for Win Probability training and inference."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Sequence

import numpy as np

FEATURE_SCHEMA_VERSION = "wp-features-v1"

FORMAT_CODE_MAP = {
    "T20": 0.0,
    "ODI": 1.0,
    "TEST": 2.0,
}

FEATURE_NAMES: tuple[str, ...] = (
    "format_code",
    "innings_number",
    "is_chasing",
    "runs",
    "wickets",
    "legal_balls",
    "balls_remaining_ratio",
    "wickets_remaining_ratio",
    "current_run_rate",
    "required_run_rate",
    "runs_needed_ratio",
    "prior_lead",
)


@dataclass(frozen=True)
class PointInTimeState:
    format: str
    innings_number: int
    runs: int
    wickets: int
    legal_balls: int
    max_overs: int | None
    target: int | None
    prior_lead: int = 0

    def to_feature_vector(self) -> np.ndarray:
        fmt = self.format.upper()
        fmt_code = FORMAT_CODE_MAP.get(fmt, 0.0)
        is_chasing = 1.0 if (self.target is not None and self.target > 0) else 0.0

        if fmt == "TEST" or self.max_overs is None or self.max_overs <= 0:
            max_balls = 540  # 90 overs/day nominal reference for ratio scaling
            balls_rem_ratio = max(0.0, (max_balls - min(self.legal_balls, max_balls)) / max_balls)
        else:
            max_balls = self.max_overs * 6
            balls_rem_ratio = max(0.0, (max_balls - min(self.legal_balls, max_balls)) / max_balls)

        wickets_rem_ratio = max(0.0, (10 - min(self.wickets, 10)) / 10.0)
        crr = (self.runs * 6.0 / self.legal_balls) if self.legal_balls > 0 else 0.0

        if is_chasing and self.target is not None and self.target > 0:
            runs_needed = max(0, self.target - self.runs)
            runs_needed_ratio = min(2.0, runs_needed / max(1, self.target))
            if fmt != "TEST" and self.max_overs is not None:
                rem_balls = max(1, self.max_overs * 6 - self.legal_balls)
                rrr = runs_needed * 6.0 / rem_balls
            else:
                rrr = 0.0
        else:
            runs_needed_ratio = 0.0
            rrr = 0.0

        return np.array(
            [
                fmt_code,
                float(self.innings_number),
                is_chasing,
                float(self.runs),
                float(self.wickets),
                float(self.legal_balls),
                balls_rem_ratio,
                wickets_rem_ratio,
                crr,
                min(rrr, 36.0),
                runs_needed_ratio,
                float(self.prior_lead),
            ],
            dtype=np.float64,
        )


def build_point_in_time_snapshots(rows: Sequence[dict[str, Any]]) -> list[dict[str, Any]]:
    """
    Build strictly causal point-in-time snapshots from ordered ball_events rows.
    Only deliveries strictly up to and including the current ball index contribute to state.
    """
    # Group by match_id while preserving chronological order
    by_match: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        mid = str(row["match_id"])
        by_match.setdefault(mid, []).append(row)

    snapshots: list[dict[str, Any]] = []
    for mid, match_rows in by_match.items():
        # Sort strictly by innings_number, event_sequence
        ordered = sorted(match_rows, key=lambda r: (int(r["innings_number"]), int(r["event_sequence"])))
        first = ordered[0]
        fmt = str(first["format"]).upper()
        max_overs = first.get("overs_per_innings")
        if max_overs is None and fmt == "T20":
            max_overs = 20
        elif max_overs is None and fmt == "ODI":
            max_overs = 50

        winner_team = first.get("winner_team")
        outcome_type = str(first.get("outcome_type", ""))
        match_date = first["match_date"]

        innings_totals: dict[int, int] = {}
        innings_teams: dict[int, str] = {}
        cur_inn = None
        runs = 0
        wickets = 0
        legal_balls = 0

        for r in ordered:
            inn = int(r["innings_number"])
            if cur_inn != inn:
                if cur_inn is not None:
                    innings_totals[cur_inn] = runs
                cur_inn = inn
                runs = 0
                wickets = 0
                legal_balls = 0
                innings_teams[inn] = str(r["batting_team"])

            runs += int(r["total_runs"])
            if bool(r["legal_delivery"]):
                legal_balls += 1
            if bool(r["wicket"]):
                wickets += 1

            target = r.get("target_runs")
            if target is None and fmt != "TEST" and inn == 2 and 1 in innings_totals:
                target = innings_totals[1] + 1

            prior_lead = 0
            if fmt == "TEST" and inn >= 2:
                bat_team_now = str(r["batting_team"])
                bat_prev = sum(
                    tot for prev_inn, tot in innings_totals.items()
                    if prev_inn < inn and innings_teams.get(prev_inn) == bat_team_now
                )
                bowl_prev = sum(
                    tot for prev_inn, tot in innings_totals.items()
                    if prev_inn < inn and innings_teams.get(prev_inn) != bat_team_now
                )
                prior_lead = bat_prev - bowl_prev

            bat_team = str(r["batting_team"])
            if outcome_type in ("WIN_BY_RUNS", "WIN_BY_WICKETS", "SUPER_OVER") and winner_team:
                label = 1 if winner_team == bat_team else 0
            else:
                # Exclude DRAW / TIE / IN_PROGRESS from binary win/loss training so draws are never labeled as bowling-team wins
                continue

            state = PointInTimeState(
                format=fmt,
                innings_number=inn,
                runs=runs,
                wickets=wickets,
                legal_balls=legal_balls,
                max_overs=max_overs,
                target=target,
                prior_lead=prior_lead,
            )
            snapshots.append(
                {
                    "match_id": mid,
                    "match_date": match_date,
                    "format": fmt,
                    "innings_number": inn,
                    "event_sequence": int(r["event_sequence"]),
                    "state": state,
                    "features": state.to_feature_vector(),
                    "label": label,
                }
            )
    return snapshots
