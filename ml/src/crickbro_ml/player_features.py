"""Point-in-time player feature extraction, target definitions, and eligibility gates."""

from __future__ import annotations

from dataclasses import dataclass
from datetime import date
from typing import Literal

TaskType = Literal["BATTING", "BOWLING"]
HorizonType = Literal["NEXT_1_MATCH", "ROLLING_5_MATCH"]
FormatType = Literal["T20", "ODI", "TEST"]

MIN_INNINGS = 10
MIN_BALLS = 60


@dataclass(frozen=True)
class PlayerAppearance:
    player_id: str
    match_id: str
    match_date: date
    format: FormatType
    batted: bool = False
    runs_scored: int = 0
    balls_faced: int = 0
    not_out: bool = False
    bowled: bool = False
    wickets_taken: int = 0
    runs_conceded: int = 0
    legal_balls_bowled: int = 0
    abandoned: bool = False


@dataclass(frozen=True)
class PlayerSample:
    player_id: str
    match_id: str
    match_date: date
    format: FormatType
    task: TaskType
    horizon: HorizonType
    split: Literal["train", "validation", "test"]
    features: dict[str, float]
    target: float
    baseline_pred: float
    target_match_dates: tuple[date, ...]


def check_eligibility(
    task: TaskType,
    innings_count: int,
    balls_count: int,
) -> tuple[Literal["OK", "INSUFFICIENT_DATA"], str]:
    """Enforce independent BATTING / BOWLING eligibility (>= 10 innings AND >= 60 balls)."""
    if task not in ("BATTING", "BOWLING"):
        return "INSUFFICIENT_DATA", f"Unsupported task: {task}"
    if innings_count < MIN_INNINGS or balls_count < MIN_BALLS:
        return (
            "INSUFFICIENT_DATA",
            f"{task} requires >= {MIN_INNINGS} innings and >= {MIN_BALLS} balls "
            f"(got innings={innings_count}, balls={balls_count})",
        )
    return "OK", "ELIGIBLE"


def _is_eligible_appearance(app: PlayerAppearance, task: TaskType) -> bool:
    if app.abandoned:
        return False
    if task == "BATTING":
        return app.batted
    return app.bowled and app.legal_balls_bowled > 0


def _primary_target_value(app: PlayerAppearance, task: TaskType) -> float:
    if task == "BATTING":
        return float(app.runs_scored)
    return float(app.wickets_taken)


def _compute_point_in_time_features(
    history: list[PlayerAppearance],
    task: TaskType,
) -> tuple[dict[str, float], float]:
    """Compute strictly point-in-time features from prior appearances (match_date < current)."""
    if not history:
        return {
            "prior_innings": 0.0,
            "career_mean": 0.0,
            "last5_mean": 0.0,
            "last10_mean": 0.0,
            "prior_balls_mean": 0.0,
            "secondary_rate": 0.0,
        }, 0.0

    vals = [_primary_target_value(a, task) for a in history]
    n = len(vals)
    career_mean = sum(vals) / n
    last5_mean = sum(vals[-5:]) / len(vals[-5:])
    last10_mean = sum(vals[-10:]) / len(vals[-10:])

    if task == "BATTING":
        total_balls = sum(a.balls_faced for a in history)
        total_runs = sum(a.runs_scored for a in history)
        prior_balls_mean = total_balls / n
        secondary_rate = (total_runs / total_balls * 100.0) if total_balls > 0 else 0.0
    else:
        total_balls = sum(a.legal_balls_bowled for a in history)
        total_runs = sum(a.runs_conceded for a in history)
        prior_balls_mean = total_balls / n
        secondary_rate = (total_runs / (total_balls / 6.0)) if total_balls > 0 else 0.0

    features = {
        "prior_innings": float(n),
        "career_mean": float(career_mean),
        "last5_mean": float(last5_mean),
        "last10_mean": float(last10_mean),
        "prior_balls_mean": float(prior_balls_mean),
        "secondary_rate": float(secondary_rate),
    }
    return features, float(career_mean)


def build_player_samples(
    appearances: list[PlayerAppearance],
    fmt: FormatType,
    task: TaskType,
    horizon: HorizonType,
    t_train_end: date,
    t_val_end: date,
) -> list[PlayerSample]:
    """Build point-in-time samples with chronological split assignment and ROLLING_5_MATCH purging."""
    by_player: dict[str, list[PlayerAppearance]] = {}
    for app in appearances:
        if app.format != fmt or not _is_eligible_appearance(app, task):
            continue
        by_player.setdefault(app.player_id, []).append(app)

    samples: list[PlayerSample] = []
    window_size = 1 if horizon == "NEXT_1_MATCH" else 5

    for player_id, p_apps in sorted(by_player.items()):
        p_apps.sort(key=lambda a: (a.match_date, a.match_id))
        for idx, origin in enumerate(p_apps):
            # Target window: next `window_size` eligible appearances strictly after origin
            window = p_apps[idx + 1 : idx + 1 + window_size]
            if len(window) < window_size:
                continue

            # Assign split by prediction-origin date
            if origin.match_date < t_train_end:
                split: Literal["train", "validation", "test"] = "train"
                if any(w.match_date >= t_train_end for w in window):
                    continue  # Purge train sample whose target window crosses t_train_end
            elif origin.match_date < t_val_end:
                split = "validation"
                if any(w.match_date >= t_val_end for w in window):
                    continue  # Purge validation sample whose target window crosses t_val_end
            else:
                split = "test"

            # Features strictly prior to origin.match_date
            prior_history = [a for a in p_apps[:idx] if a.match_date < origin.match_date]
            if not prior_history:
                continue

            features, baseline_pred = _compute_point_in_time_features(prior_history, task)
            target = sum(_primary_target_value(w, task) for w in window) / window_size
            samples.append(
                PlayerSample(
                    player_id=player_id,
                    match_id=origin.match_id,
                    match_date=origin.match_date,
                    format=fmt,
                    task=task,
                    horizon=horizon,
                    split=split,
                    features=features,
                    target=float(target),
                    baseline_pred=float(baseline_pred),
                    target_match_dates=tuple(w.match_date for w in window),
                )
            )
    return samples
