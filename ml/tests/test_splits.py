"""Tests for deterministic 70/15/15 chronological splits, format isolation, and insufficient data."""

from datetime import date, timedelta

from crickbro_ml.features import build_point_in_time_snapshots
from crickbro_ml.splits import chronological_match_split, chronological_match_split_by_format


def _make_match(match_id: str, fmt: str, dt: date, competition: str) -> list[dict]:
    return [
        {
            "match_id": match_id,
            "format": fmt,
            "competition": competition,
            "match_date": dt,
            "overs_per_innings": 50 if fmt == "ODI" else (20 if fmt == "T20" else None),
            "team_a": "Team A",
            "team_b": "Team B",
            "batting_first_team": "Team A",
            "outcome_type": "WIN",
            "winner_team": "Team A",
            "innings_number": 1,
            "event_sequence": seq,
            "over_number": 0,
            "ball_number": seq,
            "total_runs": 2,
            "legal_delivery": True,
            "wicket": False,
            "batting_team": "Team A",
            "target_runs": None,
        }
        for seq in (1, 2)
    ]


def test_chronological_split_by_format_isolates_t20_and_odi_and_excludes_test():
    rows: list[dict] = []
    start = date(2024, 1, 1)
    for i in range(20):
        comp = "Indian Premier League" if i % 2 == 0 else "ICC Men's T20 World Cup"
        rows.extend(_make_match(f"t20-{i:02d}", "T20", start + timedelta(days=i), comp))
        rows.extend(_make_match(f"odi-{i:02d}", "ODI", start + timedelta(days=i), "ICC Cricket World Cup"))
    for i in range(5):
        rows.extend(_make_match(f"test-{i:02d}", "TEST", start + timedelta(days=i), "Test Series"))

    snaps = build_point_in_time_snapshots(rows)
    by_fmt = chronological_match_split_by_format(snaps)

    assert set(by_fmt.keys()) == {"ODI", "T20"}
    for fmt, split in by_fmt.items():
        assert split.summary() == {
            "train": {"matches": 14, "snapshots": 28},
            "validation": {"matches": 3, "snapshots": 6},
            "test": {"matches": 3, "snapshots": 6},
        }
        train_ids = {s["match_id"] for s in split.train}
        val_ids = {s["match_id"] for s in split.validation}
        test_ids = {s["match_id"] for s in split.test}
        assert train_ids.isdisjoint(val_ids)
        assert train_ids.isdisjoint(test_ids)
        assert val_ids.isdisjoint(test_ids)
        assert all(s["format"] == fmt for s in split.train + split.validation + split.test)


def test_chronological_split_handles_insufficient_matches_cleanly():
    rows = _make_match("m-1", "T20", date(2024, 1, 1), "IPL") + _make_match("m-2", "T20", date(2024, 1, 2), "IPL")
    snaps = build_point_in_time_snapshots(rows)
    split = chronological_match_split(snaps)
    assert len(split.train) == 4
    assert split.validation == []
    assert split.test == []
