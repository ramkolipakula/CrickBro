"""Strictly causal over-start feature engineering for Phase 18 Bowling Allocation & Tactical Prediction."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Mapping, Sequence

import numpy as np

BOWLING_FEATURE_SCHEMA_VERSION = "bowling-features-v1"
BOWLING_OUTCOME_FEATURE_SCHEMA_VERSION = "bowling-outcome-features-v1"
BOWLER_CREDITED_DISMISSALS = frozenset({"BOWLED", "CAUGHT", "LBW", "STUMPED", "HIT_WICKET"})


def _classify_delivery_wicket(delivery: Mapping[str, Any]) -> tuple[bool, bool]:
    """Return (counts_as_team_wicket, credits_bowler_wicket) aligned with DismissalType.java."""
    if not bool(delivery.get("wicket")):
        return False, False
    raw = delivery.get("dismissal_type")
    dismissal = str(raw).strip().upper() if raw is not None else ""
    if not dismissal:
        # Backward compatibility for synthetic test rows that set wicket=True without dismissal_type
        return True, True
    if dismissal == "RETIRED_HURT":
        return False, False
    return True, dismissal in BOWLER_CREDITED_DISMISSALS

ROLE_CODE_MAP = {
    "UNKNOWN": 0.0,
    "PACE": 1.0,
    "SPIN": 2.0,
}

PHASE_CODE_MAP = {
    "POWERPLAY": 0.0,
    "MIDDLE": 1.0,
    "DEATH": 2.0,
}

FORMAT_CODE_MAP = {
    "T20": 0.0,
    "ODI": 1.0,
}

BOWLING_FEATURE_NAMES: tuple[str, ...] = (
    "format_code",
    "innings_number",
    "is_chasing",
    "over_number",
    "phase_code",
    "runs_prior",
    "wickets_prior",
    "legal_balls_prior",
    "current_run_rate_prior",
    "required_run_rate_prior",
    "striker_runs_prior",
    "striker_balls_prior",
    "non_striker_runs_prior",
    "eligible_bowler_count",
    "pace_eligible_count",
    "spin_eligible_count",
    "prev_bowler_overs_bowled",
    "avg_remaining_overs_eligible",
)

BOWLING_OUTCOME_FEATURE_NAMES: tuple[str, ...] = BOWLING_FEATURE_NAMES + (
    "selected_bowler_role_code",
    "selected_bowler_overs_bowled_prior",
    "selected_bowler_remaining_overs_prior",
    "selected_bowler_runs_conceded_prior",
    "selected_bowler_wickets_prior",
)


def classify_innings_phase(fmt: str, over_number: int, max_overs: int | None = None) -> str:
    """Match-phase classification aligned with TacticalConstants.MatchPhase (POWERPLAY / MIDDLE / DEATH)."""
    fmt_u = fmt.strip().upper()
    if fmt_u == "ODI":
        if over_number < 10:
            return "POWERPLAY"
        if over_number < 40:
            return "MIDDLE"
        return "DEATH"
    # T20 (default 20 overs)
    if over_number < 6:
        return "POWERPLAY"
    if over_number < 15:
        return "MIDDLE"
    return "DEATH"


def max_bowler_quota_overs(fmt: str, max_overs: int | None = None) -> int:
    fmt_u = fmt.strip().upper()
    resolved = max_overs if (max_overs is not None and max_overs > 0) else (50 if fmt_u == "ODI" else 20)
    return max(1, resolved // 5)


@dataclass(frozen=True)
class BowlerWorkloadState:
    bowler: str
    role: str  # "PACE" | "SPIN" | "UNKNOWN"
    overs_bowled: int
    remaining_overs: int
    runs_conceded: int
    wickets: int
    bowled_previous_over: bool

    @property
    def is_eligible(self) -> bool:
        return self.remaining_overs > 0 and not self.bowled_previous_over


@dataclass(frozen=True)
class PointInTimeBowlingState:
    format: str
    innings_number: int
    over_number: int
    phase: str
    runs_prior: int
    wickets_prior: int
    legal_balls_prior: int
    max_overs: int
    target: int | None
    striker_runs_prior: int
    striker_balls_prior: int
    non_striker_runs_prior: int
    eligible_bowlers: tuple[BowlerWorkloadState, ...]
    prev_bowler_overs_bowled: int

    def to_feature_vector(self) -> np.ndarray:
        fmt_u = self.format.strip().upper()
        fmt_code = FORMAT_CODE_MAP.get(fmt_u, 0.0)
        is_chasing = 1.0 if (self.target is not None and self.target > 0) else 0.0
        phase_code = PHASE_CODE_MAP.get(self.phase, 1.0)
        crr = (self.runs_prior * 6.0 / self.legal_balls_prior) if self.legal_balls_prior > 0 else 0.0

        if is_chasing and self.target is not None and self.target > 0:
            runs_needed = max(0, self.target - self.runs_prior)
            rem_balls = max(1, self.max_overs * 6 - self.legal_balls_prior)
            rrr = min(36.0, runs_needed * 6.0 / rem_balls)
        else:
            rrr = 0.0

        eligible_cnt = len(self.eligible_bowlers)
        pace_cnt = sum(1 for b in self.eligible_bowlers if b.role == "PACE")
        spin_cnt = sum(1 for b in self.eligible_bowlers if b.role == "SPIN")
        avg_rem = (
            sum(b.remaining_overs for b in self.eligible_bowlers) / float(eligible_cnt)
            if eligible_cnt > 0
            else 0.0
        )

        return np.array(
            [
                fmt_code,
                float(self.innings_number),
                is_chasing,
                float(self.over_number),
                phase_code,
                float(self.runs_prior),
                float(self.wickets_prior),
                float(self.legal_balls_prior),
                float(crr),
                float(rrr),
                float(self.striker_runs_prior),
                float(self.striker_balls_prior),
                float(self.non_striker_runs_prior),
                float(eligible_cnt),
                float(pace_cnt),
                float(spin_cnt),
                float(self.prev_bowler_overs_bowled),
                float(avg_rem),
            ],
            dtype=np.float64,
        )


def _resolve_bowler_role(bowler: str, row: Mapping[str, Any], bowler_roles: Mapping[str, str] | None) -> str:
    raw = None
    if bowler_roles and bowler in bowler_roles:
        raw = bowler_roles[bowler]
    elif row.get("bowler_role"):
        raw = row.get("bowler_role")
    role = str(raw or "").strip().upper()
    if role in ("PACE", "SPIN"):
        return role
    return "UNKNOWN"


@dataclass(frozen=True)
class FormatRoleCoverage:
    format: str
    total_candidate_overs: int
    accepted_labeled_overs: int
    unknown_role_exclusions: int
    eligibility_exclusions: int
    role_coverage_ratio: float


@dataclass(frozen=True)
class MatchRoleCoverage:
    match_id: str
    format: str
    total_candidate_overs: int
    accepted_labeled_overs: int
    unknown_role_exclusions: int
    eligibility_exclusions: int
    role_coverage_ratio: float


@dataclass(frozen=True)
class BowlingDatasetSummary:
    total_candidate_overs: int
    accepted_labeled_overs: int
    unknown_role_exclusions: int
    eligibility_exclusions: int
    overall_role_coverage_ratio: float
    by_format: dict[str, FormatRoleCoverage]
    by_match: dict[str, MatchRoleCoverage]


def build_over_start_bowling_dataset(
    rows: Sequence[Mapping[str, Any]],
    bowler_roles: Mapping[str, str] | None = None,
) -> tuple[list[dict[str, Any]], BowlingDatasetSummary]:
    """
    Build strictly causal over-start snapshots for limited-overs (T20, ODI) innings
    and return explicit role-coverage and exclusion accounting.
    For over k, ONLY deliveries from overs < k contribute to features.
    Deliveries in over >= k and final match outcome never leak into over-k features.
    """
    by_match: dict[str, list[Mapping[str, Any]]] = {}
    for row in rows:
        if bool(row.get("is_super_over", False)):
            continue
        fmt = str(row.get("format") or "").strip().upper()
        if fmt not in ("T20", "ODI"):
            continue
        mid = str(row["match_id"])
        by_match.setdefault(mid, []).append(row)

    snapshots: list[dict[str, Any]] = []
    fmt_counts: dict[str, list[int]] = {}  # [total, accepted, unknown, eligibility]
    match_coverages: dict[str, MatchRoleCoverage] = {}

    for mid, match_rows in by_match.items():
        ordered = sorted(
            match_rows,
            key=lambda r: (int(r["innings_number"]), int(r["over_number"]), int(r["event_sequence"])),
        )
        first = ordered[0]
        fmt = str(first["format"]).strip().upper()
        max_overs = int(first.get("overs_per_innings") or (50 if fmt == "ODI" else 20))
        quota = max_bowler_quota_overs(fmt, max_overs)
        match_date = first["match_date"]
        competition = first.get("competition")

        m_total = 0
        m_accepted = 0
        m_unknown = 0
        m_elig = 0

        by_innings: dict[int, list[Mapping[str, Any]]] = {}
        for r in ordered:
            by_innings.setdefault(int(r["innings_number"]), []).append(r)

        innings_totals: dict[int, int] = {}
        for inn_num in sorted(by_innings.keys()):
            inn_rows = by_innings[inn_num]
            target = inn_rows[0].get("target_runs")
            if target is None and inn_num == 2 and 1 in innings_totals:
                target = innings_totals[1] + 1

            # Group deliveries by over_number in strict ascending order
            by_over: dict[int, list[Mapping[str, Any]]] = {}
            for r in inn_rows:
                by_over.setdefault(int(r["over_number"]), []).append(r)

            runs_prior = 0
            wickets_prior = 0
            legal_balls_prior = 0
            batter_runs: dict[str, int] = {}
            batter_balls: dict[str, int] = {}
            bowler_overs: dict[str, int] = {}
            bowler_runs: dict[str, int] = {}
            bowler_wickets: dict[str, int] = {}
            known_bowler_roles: dict[str, str] = {}
            prev_over_bowler: str | None = None

            for over_num in sorted(by_over.keys()):
                over_deliveries = by_over[over_num]
                first_del = over_deliveries[0]
                actual_bowler = str(first_del["bowler"]).strip()
                actual_role = _resolve_bowler_role(actual_bowler, first_del, bowler_roles)
                known_bowler_roles.setdefault(actual_bowler, actual_role)

                # Snapshot state STRICTLY PRIOR to over_num
                striker = str(first_del.get("batter") or "").strip()
                non_striker = str(first_del.get("non_striker") or "").strip()
                phase = classify_innings_phase(fmt, over_num, max_overs)

                # Eligible bowlers from prior observed bowlers in this innings (respecting quota & no consecutive overs)
                eligible_states: list[BowlerWorkloadState] = []
                for b_name in sorted(bowler_overs.keys()):
                    ov_bowled = bowler_overs[b_name]
                    rem = max(0, quota - ov_bowled)
                    bowled_prev = (b_name == prev_over_bowler)
                    st = BowlerWorkloadState(
                        bowler=b_name,
                        role=known_bowler_roles.get(b_name, "UNKNOWN"),
                        overs_bowled=ov_bowled,
                        remaining_overs=rem,
                        runs_conceded=bowler_runs.get(b_name, 0),
                        wickets=bowler_wickets.get(b_name, 0),
                        bowled_previous_over=bowled_prev,
                    )
                    if st.is_eligible:
                        eligible_states.append(st)

                prev_bowler_ov = bowler_overs.get(prev_over_bowler, 0) if prev_over_bowler else 0
                state = PointInTimeBowlingState(
                    format=fmt,
                    innings_number=inn_num,
                    over_number=over_num,
                    phase=phase,
                    runs_prior=runs_prior,
                    wickets_prior=wickets_prior,
                    legal_balls_prior=legal_balls_prior,
                    max_overs=max_overs,
                    target=target,
                    striker_runs_prior=batter_runs.get(striker, 0),
                    striker_balls_prior=batter_balls.get(striker, 0),
                    non_striker_runs_prior=batter_runs.get(non_striker, 0),
                    eligible_bowlers=tuple(eligible_states),
                    prev_bowler_overs_bowled=prev_bowler_ov,
                )

                m_total += 1
                actual_overs_prior = bowler_overs.get(actual_bowler, 0)
                actual_legal_for_over = (actual_overs_prior < quota) and (actual_bowler != prev_over_bowler)
                if not actual_legal_for_over:
                    m_elig += 1
                elif actual_role not in ("PACE", "SPIN"):
                    m_unknown += 1
                else:
                    m_accepted += 1
                    snapshots.append(
                        {
                            "match_id": mid,
                            "match_date": match_date,
                            "format": fmt,
                            "competition": competition,
                            "innings_number": inn_num,
                            "over_number": over_num,
                            "phase": phase,
                            "actual_bowler": actual_bowler,
                            "actual_role": actual_role,
                            "label": actual_role,
                            "state": state,
                            "features": state.to_feature_vector(),
                        }
                    )

                # Now accumulate deliveries of over_num for subsequent overs > over_num
                for d in over_deliveries:
                    r_tot = int(d["total_runs"])
                    is_legal = bool(d["legal_delivery"])
                    is_team_wkt, is_bowler_wkt = _classify_delivery_wicket(d)
                    bat_name = str(d.get("batter") or "").strip()
                    bowl_name = str(d["bowler"]).strip()

                    runs_prior += r_tot
                    if is_legal:
                        legal_balls_prior += 1
                    if is_team_wkt:
                        wickets_prior += 1

                    if bat_name:
                        batter_runs[bat_name] = batter_runs.get(bat_name, 0) + r_tot
                        if is_legal:
                            batter_balls[bat_name] = batter_balls.get(bat_name, 0) + 1

                    known_bowler_roles.setdefault(bowl_name, _resolve_bowler_role(bowl_name, d, bowler_roles))
                    bowler_runs[bowl_name] = bowler_runs.get(bowl_name, 0) + r_tot
                    if is_bowler_wkt:
                        bowler_wickets[bowl_name] = bowler_wickets.get(bowl_name, 0) + 1

                bowler_overs[actual_bowler] = bowler_overs.get(actual_bowler, 0) + 1
                prev_over_bowler = actual_bowler

            innings_totals[inn_num] = runs_prior

        match_coverages[mid] = MatchRoleCoverage(
            match_id=mid,
            format=fmt,
            total_candidate_overs=m_total,
            accepted_labeled_overs=m_accepted,
            unknown_role_exclusions=m_unknown,
            eligibility_exclusions=m_elig,
            role_coverage_ratio=(m_accepted / m_total) if m_total > 0 else 0.0,
        )
        fc = fmt_counts.setdefault(fmt, [0, 0, 0, 0])
        fc[0] += m_total
        fc[1] += m_accepted
        fc[2] += m_unknown
        fc[3] += m_elig

    by_format = {
        fmt: FormatRoleCoverage(
            format=fmt,
            total_candidate_overs=vals[0],
            accepted_labeled_overs=vals[1],
            unknown_role_exclusions=vals[2],
            eligibility_exclusions=vals[3],
            role_coverage_ratio=(vals[1] / vals[0]) if vals[0] > 0 else 0.0,
        )
        for fmt, vals in sorted(fmt_counts.items())
    }
    tot_all = sum(v[0] for v in fmt_counts.values())
    acc_all = sum(v[1] for v in fmt_counts.values())
    unk_all = sum(v[2] for v in fmt_counts.values())
    elig_all = sum(v[3] for v in fmt_counts.values())
    summary = BowlingDatasetSummary(
        total_candidate_overs=tot_all,
        accepted_labeled_overs=acc_all,
        unknown_role_exclusions=unk_all,
        eligibility_exclusions=elig_all,
        overall_role_coverage_ratio=(acc_all / tot_all) if tot_all > 0 else 0.0,
        by_format=by_format,
        by_match=match_coverages,
    )
    return snapshots, summary


def build_over_start_bowling_snapshots(
    rows: Sequence[Mapping[str, Any]],
    bowler_roles: Mapping[str, str] | None = None,
) -> list[dict[str, Any]]:
    """Build strictly causal over-start snapshots for limited-overs (T20, ODI) innings."""
    snapshots, _ = build_over_start_bowling_dataset(rows, bowler_roles=bowler_roles)
    return snapshots


def build_over_outcome_dataset(
    rows: Sequence[Mapping[str, Any]],
    bowler_roles: Mapping[str, str] | None = None,
) -> list[dict[str, Any]]:
    """
    Build strictly causal over-outcome snapshots for Phase 18-02.
    Training labels (realized_runs_conceded, wicket_taken_in_over) come exclusively
    from the bowler actually selected in the historical match. Never synthesizes
    counterfactual outcomes for unselected bowlers.
    """
    by_match: dict[str, list[Mapping[str, Any]]] = {}
    for row in rows:
        if bool(row.get("is_super_over", False)):
            continue
        fmt = str(row.get("format") or "").strip().upper()
        if fmt not in ("T20", "ODI"):
            continue
        mid = str(row["match_id"])
        by_match.setdefault(mid, []).append(row)

    snapshots: list[dict[str, Any]] = []
    for mid, match_rows in by_match.items():
        ordered = sorted(
            match_rows,
            key=lambda r: (int(r["innings_number"]), int(r["over_number"]), int(r["event_sequence"])),
        )
        first = ordered[0]
        fmt = str(first["format"]).strip().upper()
        max_overs = int(first.get("overs_per_innings") or (50 if fmt == "ODI" else 20))
        quota = max_bowler_quota_overs(fmt, max_overs)
        match_date = first["match_date"]
        competition = first.get("competition")

        by_innings: dict[int, list[Mapping[str, Any]]] = {}
        for r in ordered:
            by_innings.setdefault(int(r["innings_number"]), []).append(r)

        innings_totals: dict[int, int] = {}
        for inn_num in sorted(by_innings.keys()):
            inn_rows = by_innings[inn_num]
            target = inn_rows[0].get("target_runs")
            if target is None and inn_num == 2 and 1 in innings_totals:
                target = innings_totals[1] + 1

            by_over: dict[int, list[Mapping[str, Any]]] = {}
            for r in inn_rows:
                by_over.setdefault(int(r["over_number"]), []).append(r)

            runs_prior = 0
            wickets_prior = 0
            legal_balls_prior = 0
            batter_runs: dict[str, int] = {}
            batter_balls: dict[str, int] = {}
            bowler_overs: dict[str, int] = {}
            bowler_runs: dict[str, int] = {}
            bowler_wickets: dict[str, int] = {}
            known_bowler_roles: dict[str, str] = {}
            prev_over_bowler: str | None = None

            for over_num in sorted(by_over.keys()):
                over_deliveries = by_over[over_num]
                first_del = over_deliveries[0]
                actual_bowler = str(first_del["bowler"]).strip()
                actual_role = _resolve_bowler_role(actual_bowler, first_del, bowler_roles)
                known_bowler_roles.setdefault(actual_bowler, actual_role)

                striker = str(first_del.get("batter") or "").strip()
                non_striker = str(first_del.get("non_striker") or "").strip()
                phase = classify_innings_phase(fmt, over_num, max_overs)

                eligible_states: list[BowlerWorkloadState] = []
                for b_name in sorted(bowler_overs.keys()):
                    ov_bowled = bowler_overs[b_name]
                    rem = max(0, quota - ov_bowled)
                    st = BowlerWorkloadState(
                        bowler=b_name,
                        role=known_bowler_roles.get(b_name, "UNKNOWN"),
                        overs_bowled=ov_bowled,
                        remaining_overs=rem,
                        runs_conceded=bowler_runs.get(b_name, 0),
                        wickets=bowler_wickets.get(b_name, 0),
                        bowled_previous_over=(b_name == prev_over_bowler),
                    )
                    if st.is_eligible:
                        eligible_states.append(st)

                prev_bowler_ov = bowler_overs.get(prev_over_bowler, 0) if prev_over_bowler else 0
                state = PointInTimeBowlingState(
                    format=fmt,
                    innings_number=inn_num,
                    over_number=over_num,
                    phase=phase,
                    runs_prior=runs_prior,
                    wickets_prior=wickets_prior,
                    legal_balls_prior=legal_balls_prior,
                    max_overs=max_overs,
                    target=target,
                    striker_runs_prior=batter_runs.get(striker, 0),
                    striker_balls_prior=batter_balls.get(striker, 0),
                    non_striker_runs_prior=batter_runs.get(non_striker, 0),
                    eligible_bowlers=tuple(eligible_states),
                    prev_bowler_overs_bowled=prev_bowler_ov,
                )

                sel_ov = bowler_overs.get(actual_bowler, 0)
                sel_rem = max(0, quota - sel_ov)
                sel_runs = bowler_runs.get(actual_bowler, 0)
                sel_wkts = bowler_wickets.get(actual_bowler, 0)
                sel_role_code = ROLE_CODE_MAP.get(actual_role, 0.0)
                outcome_vec = np.concatenate(
                    [
                        state.to_feature_vector(),
                        np.array(
                            [sel_role_code, float(sel_ov), float(sel_rem), float(sel_runs), float(sel_wkts)],
                            dtype=np.float64,
                        ),
                    ]
                )

                realized_runs = sum(int(d["total_runs"]) for d in over_deliveries)
                wicket_taken = 1 if any(_classify_delivery_wicket(d)[1] for d in over_deliveries) else 0

                snapshots.append(
                    {
                        "match_id": mid,
                        "match_date": match_date,
                        "format": fmt,
                        "competition": competition,
                        "innings_number": inn_num,
                        "over_number": over_num,
                        "phase": phase,
                        "selected_bowler": actual_bowler,
                        "selected_role": actual_role,
                        "realized_runs_conceded": realized_runs,
                        "wicket_taken_in_over": wicket_taken,
                        "state": state,
                        "features": outcome_vec,
                    }
                )

                for d in over_deliveries:
                    r_tot = int(d["total_runs"])
                    is_legal = bool(d["legal_delivery"])
                    is_team_wkt, is_bowler_wkt = _classify_delivery_wicket(d)
                    bat_name = str(d.get("batter") or "").strip()
                    bowl_name = str(d["bowler"]).strip()

                    runs_prior += r_tot
                    if is_legal:
                        legal_balls_prior += 1
                    if is_team_wkt:
                        wickets_prior += 1

                    if bat_name:
                        batter_runs[bat_name] = batter_runs.get(bat_name, 0) + r_tot
                        if is_legal:
                            batter_balls[bat_name] = batter_balls.get(bat_name, 0) + 1

                    known_bowler_roles.setdefault(bowl_name, _resolve_bowler_role(bowl_name, d, bowler_roles))
                    bowler_runs[bowl_name] = bowler_runs.get(bowl_name, 0) + r_tot
                    if is_bowler_wkt:
                        bowler_wickets[bowl_name] = bowler_wickets.get(bowl_name, 0) + 1

                bowler_overs[actual_bowler] = bowler_overs.get(actual_bowler, 0) + 1
                prev_over_bowler = actual_bowler

            innings_totals[inn_num] = runs_prior

    return snapshots
