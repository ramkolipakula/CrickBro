"""Shared point-in-time feature definitions for Win Probability training and inference."""

from __future__ import annotations

import hashlib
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


SUPPORTED_DECISIVE_OUTCOMES = frozenset({"WIN", "WIN_BY_RUNS", "WIN_BY_WICKETS", "SUPER_OVER"})
EXCLUDED_OUTCOMES = frozenset({"IN_PROGRESS", "TIE", "DRAW", "NO_RESULT", "ABANDONED"})


@dataclass(frozen=True)
class DatasetOutcomeSummary:
    total_matches: int
    included_matches: int
    excluded_matches: int
    excluded_by_reason: dict[str, int]
    total_snapshots: int
    included_match_ids: tuple[str, ...] = ()
    dataset_snapshot_hash: str = ""


CURATED_COMPETITION_BUCKETS = frozenset({"IPL", "T20I", "ODI"})
BUCKET_COMPATIBLE_FORMATS: dict[str, frozenset[str]] = {
    "IPL": frozenset({"T20"}),
    "T20I": frozenset({"T20"}),
    "ODI": frozenset({"ODI"}),
}


def is_bucket_compatible_with_format(bucket: str, fmt: str) -> bool:
    allowed = BUCKET_COMPATIBLE_FORMATS.get((bucket or "").strip().upper())
    if not allowed:
        return False
    return (fmt or "").strip().upper() in allowed


def classify_competition_bucket(
    fmt: str,
    competition: str | None,
    raw_match_type: str | None = None,
    team_type: str | None = None,
    gender: str | None = None,
) -> str:
    """Strict Phase 24 classifier matching CricsheetReconciliationAdapter.classifyCuratedBucket."""
    fmt_u = (fmt or "").strip().upper()
    comp_u = (competition or "").strip().upper()
    raw_mt = (raw_match_type or "").strip().upper()
    tt = (team_type or "").strip().lower()
    gen = (gender or "").strip().lower()

    if gen == "female":
        return "WOMENS"
    if raw_mt == "ODM":
        return "ODM"
    if raw_mt == "MDM":
        return "MDM"
    if raw_mt == "TEST" or fmt_u == "TEST":
        return "TEST"
    if gen != "male":
        return "UNKNOWN"

    if fmt_u == "T20" or raw_mt in ("T20", "IT20"):
        is_ipl = "INDIAN PREMIER LEAGUE" in comp_u or comp_u == "IPL"
        if raw_mt == "IT20":
            return "T20I" if tt in ("", "international") else "UNKNOWN"
        if is_ipl:
            return "IPL" if tt in ("", "club") else "UNKNOWN"
        if tt == "international":
            return "T20I"
        if tt == "club":
            return "T20_DOMESTIC"
        return "UNKNOWN"

    if fmt_u == "ODI" or raw_mt == "ODI":
        if raw_mt == "ODI" and tt == "international":
            return "ODI"
        return "UNKNOWN"

    return "UNKNOWN"


def _is_valid_winner(winner_team: Any, team_a: Any, team_b: Any) -> bool:
    if winner_team is None:
        return False
    winner = str(winner_team).strip().lower()
    if not winner:
        return False
    teams = {str(t).strip().lower() for t in (team_a, team_b) if t is not None and str(t).strip()}
    if teams and winner not in teams:
        return False
    return True


def build_point_in_time_dataset(rows: Sequence[dict[str, Any]]) -> tuple[list[dict[str, Any]], DatasetOutcomeSummary]:
    """
    Build strictly causal point-in-time snapshots from ordered ball_events rows
    and return an explicit summary of included and excluded matches/outcomes.
    Only deliveries strictly up to and including the current ball index contribute to state.
    """
    by_match: dict[str, list[dict[str, Any]]] = {}
    for row in rows:
        if bool(row.get("is_super_over", False)):
            # Exclude Super Over deliveries from regulation-state features
            continue
        mid = str(row["match_id"])
        by_match.setdefault(mid, []).append(row)

    snapshots: list[dict[str, Any]] = []
    excluded_by_reason: dict[str, int] = {}
    included_match_ids: list[str] = []
    included_matches = 0

    for mid, match_rows in by_match.items():
        # Sort strictly by innings_number, event_sequence
        ordered = sorted(match_rows, key=lambda r: (int(r["innings_number"]), int(r["event_sequence"])))
        first = ordered[0]
        fmt = str(first["format"]).upper()
        competition = first.get("competition")
        explicit_bucket = str(first.get("competition_bucket") or "").strip().upper()
        if explicit_bucket in CURATED_COMPETITION_BUCKETS:
            if not is_bucket_compatible_with_format(explicit_bucket, fmt):
                excluded_by_reason["INCOMPATIBLE_FORMAT_BUCKET"] = (
                    excluded_by_reason.get("INCOMPATIBLE_FORMAT_BUCKET", 0) + 1
                )
                continue
            comp_bucket = explicit_bucket
        else:
            comp_bucket = classify_competition_bucket(
                fmt,
                competition,
                raw_match_type=first.get("raw_match_type"),
                team_type=first.get("team_type"),
                gender=first.get("gender"),
            )
        max_overs = first.get("overs_per_innings")
        if max_overs is None and fmt == "T20":
            max_overs = 20
        elif max_overs is None and fmt == "ODI":
            max_overs = 50

        winner_team = first.get("winner_team")
        outcome_type = str(first.get("outcome_type") or "").strip().upper()
        match_date = first["match_date"]

        if outcome_type in EXCLUDED_OUTCOMES:
            excluded_by_reason[outcome_type] = excluded_by_reason.get(outcome_type, 0) + 1
            continue
        if outcome_type not in SUPPORTED_DECISIVE_OUTCOMES:
            reason = f"UNSUPPORTED_OUTCOME:{outcome_type or 'EMPTY'}"
            excluded_by_reason[reason] = excluded_by_reason.get(reason, 0) + 1
            continue
        if not _is_valid_winner(winner_team, first.get("team_a"), first.get("team_b")):
            excluded_by_reason["INVALID_OR_MISSING_WINNER"] = excluded_by_reason.get("INVALID_OR_MISSING_WINNER", 0) + 1
            continue

        winner_clean = str(winner_team).strip()
        included_matches += 1
        included_match_ids.append(mid)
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
            if bool(r["wicket"]) and str(r.get("dismissal_type") or "").strip().upper() != "RETIRED_HURT":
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

            bat_team = str(r["batting_team"]).strip()
            label = 1 if winner_clean == bat_team else 0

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
                    "competition": competition,
                    "competition_bucket": comp_bucket,
                    "innings_number": inn,
                    "event_sequence": int(r["event_sequence"]),
                    "state": state,
                    "features": state.to_feature_vector(),
                    "label": label,
                }
            )

    sorted_included_ids = tuple(sorted(set(included_match_ids)))
    snapshot_hash = hashlib.sha256("\n".join(sorted_included_ids).encode("utf-8")).hexdigest()
    summary = DatasetOutcomeSummary(
        total_matches=len(by_match),
        included_matches=included_matches,
        excluded_matches=len(by_match) - included_matches,
        excluded_by_reason=excluded_by_reason,
        total_snapshots=len(snapshots),
        included_match_ids=sorted_included_ids,
        dataset_snapshot_hash=snapshot_hash,
    )
    return snapshots, summary


def build_point_in_time_snapshots(rows: Sequence[dict[str, Any]]) -> list[dict[str, Any]]:
    """Build strictly causal point-in-time snapshots from ordered ball_events rows."""
    snapshots, _ = build_point_in_time_dataset(rows)
    return snapshots
