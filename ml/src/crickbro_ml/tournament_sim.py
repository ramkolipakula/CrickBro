"""Seeded Monte Carlo tournament qualification & official cricket NRR simulator."""

from __future__ import annotations

import math
from dataclasses import dataclass
from typing import Any

import numpy as np


def cricket_overs_to_balls(overs_notation: float) -> int:
    """Convert cricket over notation (e.g., 19.4 = 19 overs + 4 balls) to legal balls.

    Raises ValueError on non-finite, negative, non-ball-digit, or invalid ball digit >= 6 (e.g., 19.6, 19.25).
    """
    if not math.isfinite(overs_notation):
        raise ValueError(f"Non-finite overs not allowed: {overs_notation}")
    if overs_notation < 0:
        raise ValueError(f"Negative overs not allowed: {overs_notation}")
    whole = int(math.floor(overs_notation + 1e-9))
    scaled = (overs_notation - whole) * 10.0
    frac_balls = int(round(scaled))
    if abs(scaled - frac_balls) > 1e-6 or frac_balls < 0 or frac_balls >= 6:
        raise ValueError(f"Invalid cricket over notation (balls must be .0..5): {overs_notation}")
    return whole * 6 + frac_balls


def balls_to_overs_float(legal_balls: int) -> float:
    return legal_balls / 6.0


@dataclass(frozen=True)
class CompetitionRules:
    points_win: int = 2
    points_tie: int = 1
    points_no_result: int = 1
    qualification_slots: int = 4
    allotted_overs: float = 20.0
    p_abandoned: float = 0.0
    super_over_tie_break: bool = False
    tie_break_order: tuple[str, ...] = ("points", "wins", "nrr")


@dataclass
class TeamStanding:
    team: str
    points: int = 0
    wins: int = 0
    runs_for: int = 0
    balls_faced: int = 0
    runs_against: int = 0
    balls_bowled: int = 0
    overs_faced: float | None = None
    overs_bowled: float | None = None

    def __post_init__(self) -> None:
        if self.points < 0 or self.wins < 0 or self.runs_for < 0 or self.runs_against < 0:
            raise ValueError("TeamStanding points, wins, runs_for, and runs_against must be >= 0.")
        if self.balls_faced < 0 or self.balls_bowled < 0:
            raise ValueError("TeamStanding balls_faced and balls_bowled must be >= 0.")
        if self.overs_faced is not None and self.balls_faced == 0:
            self.balls_faced = cricket_overs_to_balls(self.overs_faced)
        if self.overs_bowled is not None and self.balls_bowled == 0:
            self.balls_bowled = cricket_overs_to_balls(self.overs_bowled)

    def nrr(self) -> float:
        rf = (self.runs_for / balls_to_overs_float(self.balls_faced)) if self.balls_faced > 0 else 0.0
        ra = (self.runs_against / balls_to_overs_float(self.balls_bowled)) if self.balls_bowled > 0 else 0.0
        return rf - ra


@dataclass(frozen=True)
class RemainingFixture:
    match_id: str
    team_a: str
    team_b: str
    p_team_a_win: float
    p_tie: float = 0.0
    expected_runs_a: float = 160.0
    expected_runs_b: float = 155.0
    overs_limit: float | None = None
    all_out_a: bool = False
    all_out_b: bool = False
    is_dls: bool = False


@dataclass(frozen=True)
class CompletedMatchNRRInput:
    runs_team_1: int
    overs_faced_team_1: float
    all_out_team_1: bool
    runs_team_2: int
    overs_faced_team_2: float
    all_out_team_2: bool
    allotted_overs: float
    reduced_overs_team_1: float | None = None
    reduced_overs_team_2: float | None = None
    is_dls: bool = False
    dls_revised_target: int | None = None
    dls_revised_overs: float | None = None
    abandoned_or_no_result: bool = False


def compute_completed_match_nrr_contribution(
    match: CompletedMatchNRRInput,
) -> dict[str, Any]:
    """Compute supported competition-rule NRR runs/balls contributions for a completed match.

    Supported subset:
    - Abandoned / no-result matches: excluded from NRR runs and balls denominators (all 0).
    - Standard and reduced-overs non-DLS matches: actual legal balls faced, or full allotted/reduced
      overs denominator when all out.
    - DLS-adjusted completed chases where revised target and revised overs are supplied and Team 2
      either reached the target, was all out within revised overs, or completed the full revised overs
      (Team 1 credited with dls_revised_target - 1 in dls_revised_overs).
    - Par-score early-curtailment DLS matches (not reaching target, not all out, overs < revised overs)
      fail closed with INSUFFICIENT_DATA.
    """
    if match.abandoned_or_no_result:
        return {
            "status": "OK",
            "t1_runs_for": 0,
            "t1_balls_faced": 0,
            "t1_runs_against": 0,
            "t1_balls_bowled": 0,
            "t2_runs_for": 0,
            "t2_balls_faced": 0,
            "t2_runs_against": 0,
            "t2_balls_bowled": 0,
        }

    if match.runs_team_1 < 0 or match.runs_team_2 < 0:
        return {"status": "INSUFFICIENT_DATA", "reason": "Negative team runs are invalid."}
    if match.allotted_overs <= 0:
        return {"status": "INSUFFICIENT_DATA", "reason": "allotted_overs must be > 0."}

    allotted_1 = match.reduced_overs_team_1 if match.reduced_overs_team_1 is not None else match.allotted_overs
    allotted_2 = match.reduced_overs_team_2 if match.reduced_overs_team_2 is not None else match.allotted_overs

    try:
        allotted_full_balls = cricket_overs_to_balls(match.allotted_overs)
        allotted_1_balls = cricket_overs_to_balls(allotted_1)
        allotted_2_balls = cricket_overs_to_balls(allotted_2)
        if allotted_1_balls <= 0 or allotted_2_balls <= 0 or allotted_1_balls > allotted_full_balls or allotted_2_balls > allotted_full_balls:
            return {
                "status": "INSUFFICIENT_DATA",
                "reason": "Reduced/allotted overs must be > 0 and <= match allotted_overs.",
            }

        if match.is_dls:
            if match.dls_revised_target is None or match.dls_revised_overs is None:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "DLS-adjusted match requires dls_revised_target and dls_revised_overs.",
                }
            if match.dls_revised_target < 1 or match.dls_revised_overs <= 0:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "DLS revised target must be >= 1 and revised overs must be > 0.",
                }
            t1_balls = cricket_overs_to_balls(match.dls_revised_overs)
            if t1_balls <= 0 or t1_balls > allotted_full_balls:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "dls_revised_overs must be > 0 and <= match allotted_overs.",
                }
            t2_actual_balls = cricket_overs_to_balls(match.overs_faced_team_2)
            if t2_actual_balls > t1_balls:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "Team 2 overs_faced_team_2 cannot exceed dls_revised_overs.",
                }
            if (
                match.runs_team_2 < match.dls_revised_target
                and not match.all_out_team_2
                and t2_actual_balls < t1_balls
            ):
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "DLS match truncated before dls_revised_overs without reaching target or all-out requires DLS par score (unsupported).",
                }
            t1_runs = match.dls_revised_target - 1
            t2_runs = match.runs_team_2
            t2_balls = t1_balls if match.all_out_team_2 else t2_actual_balls
        else:
            t1_actual_balls = cricket_overs_to_balls(match.overs_faced_team_1)
            t2_actual_balls = cricket_overs_to_balls(match.overs_faced_team_2)
            if t1_actual_balls > allotted_1_balls or t2_actual_balls > allotted_2_balls:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": "Innings overs faced cannot exceed allotted or reduced overs quota.",
                }
            t1_runs = match.runs_team_1
            t1_balls = allotted_1_balls if match.all_out_team_1 else t1_actual_balls
            t2_runs = match.runs_team_2
            t2_balls = allotted_2_balls if match.all_out_team_2 else t2_actual_balls
    except ValueError as exc:
        return {"status": "INSUFFICIENT_DATA", "reason": str(exc)}

    return {
        "status": "OK",
        "t1_runs_for": t1_runs,
        "t1_balls_faced": t1_balls,
        "t1_runs_against": t2_runs,
        "t1_balls_bowled": t2_balls,
        "t2_runs_for": t2_runs,
        "t2_balls_faced": t2_balls,
        "t2_runs_against": t1_runs,
        "t2_balls_bowled": t1_balls,
    }


@dataclass(frozen=True)
class PlayerProjectionInput:
    player_id: str
    team: str
    status: str  # "OK" or "INSUFFICIENT_DATA"
    expected_per_match: float = 0.0
    interval_low: float = 0.0
    interval_high: float = 0.0
    remaining_matches: int = 0


def simulate_tournament(
    standings: list[TeamStanding],
    fixtures: list[RemainingFixture],
    rules: CompetitionRules | None,
    player_projections: list[PlayerProjectionInput] | None = None,
    n_simulations: int = 1000,
    seed: int = 42,
) -> dict[str, Any]:
    """Run seeded Monte Carlo tournament simulation with official cricket NRR rules."""
    if rules is None or not standings or not fixtures:
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "Competition rules, standings, and remaining fixtures are all required.",
        }
    if rules.qualification_slots <= 0 or rules.allotted_overs <= 0:
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "Invalid competition rules: qualification_slots and allotted_overs must be > 0.",
        }
    if n_simulations <= 0:
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "n_simulations must be > 0.",
        }
    if not (0.0 <= rules.p_abandoned <= 1.0):
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "Invalid competition rules: p_abandoned must be in [0.0, 1.0].",
        }
    if not rules.tie_break_order or any(k not in {"points", "wins", "nrr"} for k in rules.tie_break_order):
        return {
            "status": "INSUFFICIENT_DATA",
            "reason": "Invalid competition rules: tie_break_order must be a non-empty subset of ('points', 'wins', 'nrr').",
        }
    try:
        default_allotted_balls = cricket_overs_to_balls(rules.allotted_overs)
    except ValueError as exc:
        return {"status": "INSUFFICIENT_DATA", "reason": str(exc)}
    if default_allotted_balls <= 0:
        return {"status": "INSUFFICIENT_DATA", "reason": "allotted_overs must correspond to > 0 balls."}

    known_teams = {s.team for s in standings}
    fixture_balls: dict[str, int] = {}
    for f in fixtures:
        if f.is_dls:
            return {
                "status": "INSUFFICIENT_DATA",
                "reason": f"DLS-adjusted future fixture {f.match_id} cannot be simulated with generic run-rate arithmetic.",
            }
        if f.team_a not in known_teams or f.team_b not in known_teams or f.team_a == f.team_b:
            return {
                "status": "INSUFFICIENT_DATA",
                "reason": f"Invalid fixture teams in {f.match_id}: {f.team_a} vs {f.team_b}",
            }
        if not (0.0 <= f.p_team_a_win <= 1.0) or not (0.0 <= f.p_tie <= 1.0) or (f.p_team_a_win + f.p_tie > 1.0 + 1e-9):
            return {
                "status": "INSUFFICIENT_DATA",
                "reason": f"Invalid outcome probabilities in {f.match_id}",
            }
        try:
            balls_limit = (
                cricket_overs_to_balls(f.overs_limit)
                if f.overs_limit is not None
                else default_allotted_balls
            )
            if balls_limit <= 0 or balls_limit > default_allotted_balls:
                return {
                    "status": "INSUFFICIENT_DATA",
                    "reason": f"Invalid overs_limit in {f.match_id}: must be > 0 and <= allotted_overs.",
                }
            fixture_balls[f.match_id] = balls_limit
        except ValueError as exc:
            return {"status": "INSUFFICIENT_DATA", "reason": str(exc)}

    rng = np.random.default_rng(seed)
    qual_counts = {s.team: 0 for s in standings}

    for _ in range(n_simulations):
        sim_teams = {
            s.team: TeamStanding(
                team=s.team,
                points=s.points,
                wins=s.wins,
                runs_for=s.runs_for,
                balls_faced=s.balls_faced,
                runs_against=s.runs_against,
                balls_bowled=s.balls_bowled,
            )
            for s in standings
        }

        for f in fixtures:
            allotted_balls = fixture_balls[f.match_id]
            if rng.random() < rules.p_abandoned:
                # Abandoned / no-result: excluded from NRR denominators
                sim_teams[f.team_a].points += rules.points_no_result
                sim_teams[f.team_b].points += rules.points_no_result
                continue

            u = rng.random()
            if u < f.p_tie:
                # Tied match: league-innings runs/balls equal; Super Over excluded from NRR
                tied_runs = max(0, int(round(f.expected_runs_a + rng.normal(0.0, 10.0))))
                sim_teams[f.team_a].runs_for += tied_runs
                sim_teams[f.team_a].balls_faced += allotted_balls
                sim_teams[f.team_a].runs_against += tied_runs
                sim_teams[f.team_a].balls_bowled += allotted_balls
                sim_teams[f.team_b].runs_for += tied_runs
                sim_teams[f.team_b].balls_faced += allotted_balls
                sim_teams[f.team_b].runs_against += tied_runs
                sim_teams[f.team_b].balls_bowled += allotted_balls
                if rules.super_over_tie_break:
                    if rng.random() < 0.5:
                        sim_teams[f.team_a].points += rules.points_win
                        sim_teams[f.team_a].wins += 1
                    else:
                        sim_teams[f.team_b].points += rules.points_win
                        sim_teams[f.team_b].wins += 1
                else:
                    sim_teams[f.team_a].points += rules.points_tie
                    sim_teams[f.team_b].points += rules.points_tie
                continue

            a_wins = u < (f.p_tie + f.p_team_a_win)
            runs_a = max(0, int(round(f.expected_runs_a + rng.normal(0.0, 12.0))))
            runs_b = max(0, int(round(f.expected_runs_b + rng.normal(0.0, 12.0))))
            if a_wins and runs_a <= runs_b:
                runs_a = runs_b + 1
            elif not a_wins and runs_b <= runs_a:
                runs_b = runs_a + 1

            # All-out innings use full allotted_balls denominator
            balls_a = allotted_balls
            balls_b = allotted_balls

            sim_teams[f.team_a].runs_for += runs_a
            sim_teams[f.team_a].balls_faced += balls_a
            sim_teams[f.team_a].runs_against += runs_b
            sim_teams[f.team_a].balls_bowled += balls_b

            sim_teams[f.team_b].runs_for += runs_b
            sim_teams[f.team_b].balls_faced += balls_b
            sim_teams[f.team_b].runs_against += runs_a
            sim_teams[f.team_b].balls_bowled += balls_a

            if a_wins:
                sim_teams[f.team_a].points += rules.points_win
                sim_teams[f.team_a].wins += 1
            else:
                sim_teams[f.team_b].points += rules.points_win
                sim_teams[f.team_b].wins += 1

        def _sort_key(t: TeamStanding) -> tuple:
            mapping = {"points": t.points, "wins": t.wins, "nrr": t.nrr()}
            return tuple(mapping[k] for k in rules.tie_break_order) + (t.team,)

        ranked = sorted(sim_teams.values(), key=_sort_key, reverse=True)
        for t in ranked[: rules.qualification_slots]:
            qual_counts[t.team] += 1

    team_results = []
    for s in standings:
        p_qual = qual_counts[s.team] / n_simulations
        se = math.sqrt(max(0.0, p_qual * (1.0 - p_qual) / n_simulations))
        team_results.append(
            {
                "team": s.team,
                "current_points": s.points,
                "current_nrr": round(s.nrr(), 4),
                "qualification_probability": round(p_qual, 4),
                "uncertainty_ci_low": round(max(0.0, p_qual - 1.96 * se), 4),
                "uncertainty_ci_high": round(min(1.0, p_qual + 1.96 * se), 4),
            }
        )

    leader_projections = []
    for p in player_projections or []:
        if p.status != "OK":
            leader_projections.append(
                {
                    "player_id": p.player_id,
                    "team": p.team,
                    "status": "INSUFFICIENT_DATA",
                    "is_guaranteed_ranking": False,
                }
            )
        else:
            leader_projections.append(
                {
                    "player_id": p.player_id,
                    "team": p.team,
                    "status": "OK",
                    "expected_remaining_total": round(p.expected_per_match * p.remaining_matches, 2),
                    "interval_low": round(p.interval_low * p.remaining_matches, 2),
                    "interval_high": round(p.interval_high * p.remaining_matches, 2),
                    "is_guaranteed_ranking": False,
                }
            )

    leader_projections.sort(
        key=lambda x: x.get("expected_remaining_total", -1.0),
        reverse=True,
    )

    return {
        "status": "OK",
        "n_simulations": n_simulations,
        "seed": seed,
        "teams": team_results,
        "leader_projections": leader_projections,
    }
