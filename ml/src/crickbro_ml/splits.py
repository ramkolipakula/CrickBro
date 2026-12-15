"""Match-grouped chronological train/validation/test splits."""

from __future__ import annotations

from dataclasses import dataclass
from typing import Any, Sequence


TRAINABLE_FORMATS: tuple[str, ...] = ("T20", "ODI")


@dataclass(frozen=True)
class ChronologicalSplit:
    train: list[dict[str, Any]]
    validation: list[dict[str, Any]]
    test: list[dict[str, Any]]

    def summary(self) -> dict[str, dict[str, int]]:
        return {
            "train": {
                "matches": len({str(s["match_id"]) for s in self.train}),
                "snapshots": len(self.train),
            },
            "validation": {
                "matches": len({str(s["match_id"]) for s in self.validation}),
                "snapshots": len(self.validation),
            },
            "test": {
                "matches": len({str(s["match_id"]) for s in self.test}),
                "snapshots": len(self.test),
            },
        }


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


def chronological_match_split_by_format(
    snapshots: Sequence[dict[str, Any]],
    train_ratio: float = 0.70,
    val_ratio: float = 0.15,
    allowed_formats: Sequence[str] = TRAINABLE_FORMATS,
) -> dict[str, ChronologicalSplit]:
    """
    Partition snapshots strictly by format and perform match-grouped chronological
    70/15/15 splits within each format.

    - T20 includes IPL + T20I without cross-format contamination.
    - ODI includes ODI only.
    - TEST is excluded by default (heuristic-only).
    - Insufficient data (<3 matches in a format) yields empty validation/test splits.
    """
    allowed = {f.upper() for f in allowed_formats}
    by_format: dict[str, list[dict[str, Any]]] = {}
    for snap in snapshots:
        fmt = str(snap.get("format", "")).upper()
        if fmt in allowed:
            by_format.setdefault(fmt, []).append(snap)

    return {
        fmt: chronological_match_split(fmt_snaps, train_ratio=train_ratio, val_ratio=val_ratio)
        for fmt, fmt_snaps in sorted(by_format.items())
    }
