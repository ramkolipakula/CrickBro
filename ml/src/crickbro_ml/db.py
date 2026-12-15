"""Read-only PostgreSQL access for canonical cricket source data and scoped ML metadata persistence."""

from __future__ import annotations

import hashlib
import json
import os
import re
from contextlib import contextmanager
from typing import Any, Iterator

import psycopg2
import psycopg2.extras

_SAFE_SCHEMA_RE = re.compile(r"^[A-Za-z_][A-Za-z0-9_]*$")


CANONICAL_SNAPSHOT_SQL = """
SELECT
    m.id AS match_id,
    m.format,
    m.competition,
    m.match_date,
    m.overs_per_innings,
    m.team_a,
    m.team_b,
    m.batting_first_team,
    m.outcome_type,
    m.winner_team,
    b.innings_number,
    b.event_sequence,
    b.over_number,
    b.ball_number,
    b.total_runs,
    b.legal_delivery,
    b.wicket,
    b.is_super_over,
    i.batting_team,
    i.target_runs
FROM ball_events b
JOIN matches m ON m.id = b.match_id
JOIN innings i
  ON i.match_id = b.match_id
 AND i.innings_number = b.innings_number
 AND i.is_super_over = b.is_super_over
 AND i.super_over_round = b.super_over_round
WHERE m.canonical_archive = TRUE
  AND m.visibility = 'PUBLIC'
  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
  AND m.match_date IS NOT NULL
  AND b.is_super_over = FALSE
  AND m.outcome_type IN ('WIN', 'WIN_BY_RUNS', 'WIN_BY_WICKETS', 'DRAW', 'TIE', 'SUPER_OVER')
  AND EXISTS (
      SELECT 1
      FROM dataset_versions dv
      WHERE dv.coverage_json IS NOT NULL
        AND (dv.coverage_json::jsonb -> 'reconciledMatchIds') ? m.id::text
  )
ORDER BY m.match_date ASC, m.id ASC, b.innings_number ASC, b.event_sequence ASC
"""


def is_ml_eligible_record(record_status: str | None) -> bool:
    """ML eligibility is derived strictly from positive RECONCILED status."""
    return str(record_status or "").strip().upper() == "RECONCILED"


def get_read_only_dsn() -> str:
    dsn = os.getenv("CRICKBRO_ML_RO_DSN") or os.getenv("DATABASE_URL") or ""
    if not dsn:
        raise RuntimeError("CRICKBRO_ML_RO_DSN or DATABASE_URL must be configured")
    return dsn


@contextmanager
def read_only_connection(dsn: str | None = None) -> Iterator[Any]:
    """Open a PostgreSQL connection forced into READ ONLY transaction mode."""
    conn = psycopg2.connect(dsn or get_read_only_dsn())
    try:
        conn.set_session(readonly=True, autocommit=False)
        schema = (os.getenv("CRICKBRO_DB_SCHEMA") or "").strip()
        with conn.cursor() as cur:
            cur.execute("SET TRANSACTION READ ONLY")
            if schema:
                if not _SAFE_SCHEMA_RE.match(schema):
                    raise ValueError(f"Invalid CRICKBRO_DB_SCHEMA identifier: {schema}")
                cur.execute(f"SET LOCAL search_path TO {schema}, public")
        yield conn
    finally:
        conn.rollback()
        conn.close()


def fetch_canonical_ball_rows(dsn: str | None = None) -> list[dict[str, Any]]:
    """Fetch canonical regulation ball events in strict read-only mode."""
    with read_only_connection(dsn) as conn:
        with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
            cur.execute(CANONICAL_SNAPSHOT_SQL)
            return [dict(row) for row in cur.fetchall()]


CANONICAL_BOWLING_OVER_SQL = """
SELECT
    m.id AS match_id,
    m.format,
    m.competition,
    m.match_date,
    m.overs_per_innings,
    m.team_a,
    m.team_b,
    m.batting_first_team,
    b.innings_number,
    b.event_sequence,
    b.over_number,
    b.ball_number,
    b.batter,
    b.non_striker,
    b.bowler,
    b.total_runs,
    b.legal_delivery,
    b.wicket,
    b.is_super_over,
    i.batting_team,
    i.bowling_team,
    i.target_runs
FROM ball_events b
JOIN matches m ON m.id = b.match_id
JOIN innings i
  ON i.match_id = b.match_id
 AND i.innings_number = b.innings_number
 AND i.is_super_over = b.is_super_over
 AND i.super_over_round = b.super_over_round
WHERE m.canonical_archive = TRUE
  AND m.visibility = 'PUBLIC'
  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
  AND m.match_date IS NOT NULL
  AND b.is_super_over = FALSE
  AND m.format IN ('T20', 'ODI')
  AND EXISTS (
      SELECT 1
      FROM dataset_versions dv
      WHERE dv.coverage_json IS NOT NULL
        AND (dv.coverage_json::jsonb -> 'reconciledMatchIds') ? m.id::text
  )
ORDER BY m.match_date ASC, m.id ASC, b.innings_number ASC, b.over_number ASC, b.event_sequence ASC
"""


def fetch_canonical_bowling_rows(dsn: str | None = None) -> list[dict[str, Any]]:
    """Fetch canonical regulation deliveries for over-level bowling feature extraction in strict read-only mode."""
    with read_only_connection(dsn) as conn:
        with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
            cur.execute(CANONICAL_BOWLING_OVER_SQL)
            return [dict(row) for row in cur.fetchall()]


def compute_reconciled_snapshot_hash(match_ids: list[str] | set[str]) -> str:
    """Compute a deterministic SHA-256 provenance hash over sorted unique reconciled match IDs."""
    canonical = "\n".join(sorted({str(mid).strip() for mid in match_ids if str(mid).strip()}))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def fetch_reconciled_dataset_metadata(dsn: str | None = None) -> dict[str, Any]:
    """Fetch dataset_version IDs, reconciled match count, and snapshot hash in read-only mode."""
    sql = """
    SELECT id, version_tag, coverage_json
    FROM dataset_versions
    WHERE coverage_json IS NOT NULL
    ORDER BY created_at ASC, id ASC
    """
    dataset_version_ids: list[str] = []
    reconciled_ids: set[str] = set()
    with read_only_connection(dsn) as conn:
        with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
            cur.execute(sql)
            for row in cur.fetchall():
                raw_cov = row.get("coverage_json")
                if not raw_cov:
                    continue
                cov = json.loads(raw_cov) if isinstance(raw_cov, str) else dict(raw_cov)
                ids = cov.get("reconciledMatchIds") or []
                if ids:
                    dataset_version_ids.append(str(row["id"]))
                    reconciled_ids.update(str(mid) for mid in ids)
    return {
        "dataset_version_ids": dataset_version_ids,
        "reconciled_match_count": len(reconciled_ids),
        "dataset_snapshot_hash": compute_reconciled_snapshot_hash(reconciled_ids),
    }
