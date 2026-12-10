"""Match-grouped chronological train/validation/test splits."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Sequence


@dataclass(frozen=True)
class ChronologicalSplit:
    train: list[dict[str, Any]]
    validation: list[dict[str, Any]]
    test: list[dict[str, Any]]


def chronological_match_split(
    snapshots: Sequence[dict[str, Any]],
    train_ratio: float = 0.70,
    val_ratio: float = 0.15,
) -> ChronologicalSplit:
    """
    Split snapshots into train/validation/test strictly grouped by match_id
    and ordered chronologically by match_date.
    """
    if not snapshots:
        return ChronologicalSplit([], [], [])

    match_dates: dict[str, Any] = {}
    for snap in snapshots:
        mid = str(snap["match_id"])
        dt = snap["match_date"]
        if mid not in match_dates or dt < match_dates[mid]:
            match_dates[mid] = dt

    ordered_matches = sorted(match_dates.keys(), key=lambda m: (match_dates[m], m))
    n = len(ordered_matches)
    if n < 3:
        return ChronologicalSplit(list(snapshots), [], [])

    train_end = max(1, int(n * train_ratio))
    val_end = max(train_end + 1, int(n * (train_ratio + val_ratio)))
    if val_end >= n:
        val_end = n - 1

    train_ids = set(ordered_matches[:train_end])
    val_ids = set(ordered_matches[train_end:val_end])
    test_ids = set(ordered_matches[val_end:])

    train = [s for s in snapshots if str(s["match_id"]) in train_ids]
    val = [s for s in snapshots if str(s["match_id"]) in val_ids]
    test = [s for s in snapshots if str(s["match_id"]) in test_ids]
    return ChronologicalSplit(train=train, validation=val, test=test)
