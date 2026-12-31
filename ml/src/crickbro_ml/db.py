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
_UUID_RE = re.compile(
    r"^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
)
DEFAULT_EXPECTED_ML_RO_ROLE = "crickbro_ml_ro"
_CURATED_BUCKETS = frozenset({"IPL", "T20I", "ODI"})
BUCKET_COMPATIBLE_FORMATS: dict[str, frozenset[str]] = {
    "IPL": frozenset({"T20"}),
    "T20I": frozenset({"T20"}),
    "ODI": frozenset({"ODI"}),
}

_CANONICAL_MATCH_ELIGIBILITY_WHERE = """m.canonical_archive = TRUE
  AND m.visibility = 'PUBLIC'
  AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
  AND m.match_date IS NOT NULL
  AND m.outcome_type = 'WIN'
  AND m.outcome_method IS NULL
  AND NULLIF(TRIM(COALESCE(m.winner_team, '')), '') IS NOT NULL
  AND LOWER(TRIM(m.winner_team)) IN (LOWER(TRIM(m.team_a)), LOWER(TRIM(m.team_b)))
  AND NOT EXISTS (
      SELECT 1 FROM innings ri
      WHERE ri.match_id = m.id AND ri.revised_max_legal_balls IS NOT NULL
  )
  AND NOT EXISTS (
      SELECT 1 FROM match_replacements mr
      WHERE mr.match_id = m.id
  )
  AND NOT EXISTS (
      SELECT 1 FROM ball_events nb
      WHERE nb.match_id = m.id AND nb.non_boundary = TRUE
  )
  AND EXISTS (
      SELECT 1
      FROM dataset_versions dv
      WHERE dv.source_name = 'CRICSHEET'
        AND dv.coverage_json IS NOT NULL
        AND dv.coverage_json ~ '^[[:space:]]*[{]'
        AND jsonb_typeof(dv.coverage_json::jsonb -> 'reconciledMatchIds') = 'array'
        AND (dv.coverage_json::jsonb -> 'reconciledMatchIds') ? m.id::text
  )"""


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
    b.dismissal_type,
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
  AND m.outcome_type = 'WIN'
  AND m.outcome_method IS NULL
  AND NULLIF(TRIM(COALESCE(m.winner_team, '')), '') IS NOT NULL
  AND LOWER(TRIM(m.winner_team)) IN (LOWER(TRIM(m.team_a)), LOWER(TRIM(m.team_b)))
  AND b.is_super_over = FALSE
  AND b.non_boundary = FALSE
  AND i.revised_max_legal_balls IS NULL
  AND NOT EXISTS (
      SELECT 1 FROM innings ri
      WHERE ri.match_id = m.id AND ri.revised_max_legal_balls IS NOT NULL
  )
  AND NOT EXISTS (
      SELECT 1 FROM match_replacements mr
      WHERE mr.match_id = m.id
  )
  AND NOT EXISTS (
      SELECT 1 FROM ball_events nb
      WHERE nb.match_id = m.id AND nb.non_boundary = TRUE
  )
  AND EXISTS (
      SELECT 1
      FROM dataset_versions dv
      WHERE dv.source_name = 'CRICSHEET'
        AND dv.coverage_json IS NOT NULL
        AND dv.coverage_json ~ '^[[:space:]]*[{]'
        AND jsonb_typeof(dv.coverage_json::jsonb -> 'reconciledMatchIds') = 'array'
        AND (dv.coverage_json::jsonb -> 'reconciledMatchIds') ? m.id::text
  )
ORDER BY m.match_date ASC, m.id ASC, b.innings_number ASC, b.event_sequence ASC
"""


_VERIFY_READ_ONLY_ROLE_SQL = """
WITH RECURSIVE role_tree AS (
    SELECT m.roleid
    FROM pg_auth_members m
    JOIN pg_roles self_r ON self_r.oid = m.member
    WHERE self_r.rolname = current_user
    UNION
    SELECT m.roleid
    FROM pg_auth_members m
    JOIN role_tree rt ON rt.roleid = m.member
)
SELECT
    current_user AS role_name,
    r.rolsuper,
    r.rolbypassrls,
    r.rolcreatedb,
    r.rolcreaterole,
    EXISTS (
        SELECT 1
        FROM pg_class c
        JOIN pg_namespace n ON n.oid = c.relnamespace
        WHERE n.nspname = ANY(current_schemas(false))
          AND n.nspname NOT IN ('pg_catalog', 'information_schema')
          AND c.relkind IN ('r', 'p', 'v', 'm')
          AND pg_catalog.has_table_privilege(
              current_user,
              c.oid,
              'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER'
          )
    ) AS has_write_priv,
    EXISTS (SELECT 1 FROM role_tree) AS has_unexpected_membership
FROM pg_roles r
WHERE r.rolname = current_user
"""


def _verify_read_only_role(cur: Any) -> None:
    """
    Fail-closed verification that the connected PostgreSQL role is read-only and non-RLS-bypassing.

    Explicit assumption: the default expected role name is ``crickbro_ml_ro`` (overridable via
    ``CRICKBRO_ML_EXPECTED_ROLE`` for controlled environments), and catalog flags
    (``rolsuper``, ``rolbypassrls``, ``rolcreatedb``, ``rolcreaterole``, write privileges on any
    relation in ``current_schemas(false)``, and recursive ``pg_auth_members`` memberships) are
    ALWAYS rejected regardless of role name.
    """
    expected_role = (os.getenv("CRICKBRO_ML_EXPECTED_ROLE") or DEFAULT_EXPECTED_ML_RO_ROLE).strip()
    cur.execute(_VERIFY_READ_ONLY_ROLE_SQL)
    row = cur.fetchone()
    if row is None:
        raise PermissionError("Unable to verify connected PostgreSQL role privileges")
    role_name, rolsuper, rolbypassrls, rolcreatedb, rolcreaterole, has_write_priv, has_unexpected_membership = row
    if expected_role and str(role_name) != expected_role:
        raise PermissionError(
            f"ML read-only connection rejected unexpected role '{role_name}' (expected '{expected_role}')"
        )
    if rolsuper or rolbypassrls or rolcreatedb or rolcreaterole or has_write_priv or has_unexpected_membership:
        raise PermissionError(
            f"ML read-only connection rejected privileged/write-capable role '{role_name}' "
            f"(super={rolsuper}, bypassrls={rolbypassrls}, createdb={rolcreatedb}, "
            f"createrole={rolcreaterole}, write_priv={has_write_priv}, "
            f"unexpected_membership={has_unexpected_membership})"
        )


def is_ml_eligible_record(record_status: str | None) -> bool:
    """ML eligibility is derived strictly from positive RECONCILED status."""
    return str(record_status or "").strip().upper() == "RECONCILED"


def get_read_only_dsn() -> str:
    dsn = (os.getenv("CRICKBRO_ML_RO_DSN") or "").strip()
    if not dsn:
        raise RuntimeError(
            "CRICKBRO_ML_RO_DSN must be configured (refusing to fall back to DATABASE_URL)"
        )
    return dsn


@contextmanager
def read_only_connection(dsn: str | None = None) -> Iterator[Any]:
    """Open a PostgreSQL connection forced into REPEATABLE READ, READ ONLY snapshot mode with role checks."""
    conn = psycopg2.connect(dsn or get_read_only_dsn())
    try:
        conn.set_session(readonly=True, autocommit=False)
        schema = (os.getenv("CRICKBRO_DB_SCHEMA") or "").strip()
        with conn.cursor() as cur:
            cur.execute("SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY")
            if schema:
                if not _SAFE_SCHEMA_RE.match(schema):
                    raise ValueError(f"Invalid CRICKBRO_DB_SCHEMA identifier: {schema}")
                cur.execute(f"SET LOCAL search_path TO {schema}, public")
            _verify_read_only_role(cur)
        yield conn
    finally:
        conn.rollback()
        conn.close()


def _fetch_canonical_ball_rows_on_conn(conn: Any) -> list[dict[str, Any]]:
    with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
        cur.execute(CANONICAL_SNAPSHOT_SQL)
        return [dict(row) for row in cur.fetchall()]


def fetch_canonical_ball_rows(dsn: str | None = None) -> list[dict[str, Any]]:
    """Fetch canonical regulation ball events with bucket-conflict filtering from a single read-only snapshot."""
    rows, _ = fetch_canonical_dataset_snapshot(dsn)
    return rows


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
    m.outcome_type,
    m.winner_team,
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
    b.dismissal_type,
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
  AND m.outcome_type = 'WIN'
  AND m.outcome_method IS NULL
  AND NULLIF(TRIM(COALESCE(m.winner_team, '')), '') IS NOT NULL
  AND LOWER(TRIM(m.winner_team)) IN (LOWER(TRIM(m.team_a)), LOWER(TRIM(m.team_b)))
  AND b.is_super_over = FALSE
  AND b.non_boundary = FALSE
  AND i.revised_max_legal_balls IS NULL
  AND m.format IN ('T20', 'ODI')
  AND NULLIF(TRIM(COALESCE(b.batter, '')), '') IS NOT NULL
  AND NULLIF(TRIM(COALESCE(b.bowler, '')), '') IS NOT NULL
  AND NOT EXISTS (
      SELECT 1 FROM innings ri
      WHERE ri.match_id = m.id AND ri.revised_max_legal_balls IS NOT NULL
  )
  AND NOT EXISTS (
      SELECT 1 FROM match_replacements mr
      WHERE mr.match_id = m.id
  )
  AND NOT EXISTS (
      SELECT 1 FROM ball_events nb
      WHERE nb.match_id = m.id AND nb.non_boundary = TRUE
  )
  AND EXISTS (
      SELECT 1
      FROM dataset_versions dv
      WHERE dv.source_name = 'CRICSHEET'
        AND dv.coverage_json IS NOT NULL
        AND dv.coverage_json ~ '^[[:space:]]*[{]'
        AND jsonb_typeof(dv.coverage_json::jsonb -> 'reconciledMatchIds') = 'array'
        AND (dv.coverage_json::jsonb -> 'reconciledMatchIds') ? m.id::text
  )
ORDER BY m.match_date ASC, m.id ASC, b.innings_number ASC, b.over_number ASC, b.event_sequence ASC
"""


def _filter_rows_by_snapshot_metadata(
    rows: list[dict[str, Any]], meta: dict[str, Any]
) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    buckets = meta.get("reconciled_match_buckets") or {}
    incompatible = set(meta.get("incompatible_or_conflicting_bucket_ids") or ())
    filtered_rows: list[dict[str, Any]] = []
    selected_match_ids: set[str] = set()
    for row in rows:
        mid = str(row.get("match_id", "")).strip()
        if mid in incompatible:
            continue
        bucket = buckets.get(mid)
        if bucket in _CURATED_BUCKETS:
            row["competition_bucket"] = bucket
        selected_match_ids.add(mid)
        filtered_rows.append(row)
    meta["actual_selected_match_count"] = len(selected_match_ids)
    meta["dataset_snapshot_hash"] = compute_reconciled_snapshot_hash(selected_match_ids)
    return filtered_rows, meta


def fetch_canonical_bowling_snapshot(dsn: str | None = None) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    """Fetch metadata and canonical bowling rows from ONE atomic REPEATABLE READ READ ONLY snapshot."""
    with read_only_connection(dsn) as conn:
        meta = _fetch_reconciled_dataset_metadata_on_conn(conn)
        with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
            cur.execute(CANONICAL_BOWLING_OVER_SQL)
            rows = [dict(row) for row in cur.fetchall()]
    return _filter_rows_by_snapshot_metadata(rows, meta)


def fetch_canonical_bowling_rows(dsn: str | None = None) -> list[dict[str, Any]]:
    """Fetch canonical regulation deliveries for over-level bowling features excluding conflicting/incompatible buckets."""
    rows, _ = fetch_canonical_bowling_snapshot(dsn)
    return rows


def compute_reconciled_snapshot_hash(match_ids: list[str] | set[str]) -> str:
    """Compute a deterministic SHA-256 provenance hash over sorted unique reconciled match IDs."""
    canonical = "\n".join(sorted({str(mid).strip() for mid in match_ids if str(mid).strip()}))
    return hashlib.sha256(canonical.encode("utf-8")).hexdigest()


def _is_bucket_compatible_with_format(bucket: str, fmt: str) -> bool:
    allowed = BUCKET_COMPATIBLE_FORMATS.get(bucket.strip().upper())
    if not allowed:
        return False
    return fmt.strip().upper() in allowed


def _fetch_reconciled_dataset_metadata_on_conn(conn: Any) -> dict[str, Any]:
    ds_sql = """
    SELECT id, version_tag, coverage_json
    FROM dataset_versions
    WHERE source_name = 'CRICSHEET'
      AND coverage_json IS NOT NULL
      AND coverage_json ~ '^[[:space:]]*[{]'
      AND jsonb_typeof(coverage_json::jsonb -> 'reconciledMatchIds') = 'array'
    ORDER BY created_at ASC, id ASC
    """
    live_sql = """
    SELECT id::text AS match_id, UPPER(format) AS format
    FROM matches m
    WHERE m.canonical_archive = TRUE
      AND m.visibility = 'PUBLIC'
      AND UPPER(COALESCE(m.source, '')) <> 'MANUAL'
      AND m.match_date IS NOT NULL
      AND m.outcome_type = 'WIN'
      AND m.outcome_method IS NULL
      AND NULLIF(TRIM(COALESCE(m.winner_team, '')), '') IS NOT NULL
      AND LOWER(TRIM(m.winner_team)) IN (LOWER(TRIM(m.team_a)), LOWER(TRIM(m.team_b)))
      AND NOT EXISTS (
          SELECT 1 FROM innings ri
          WHERE ri.match_id = m.id AND ri.revised_max_legal_balls IS NOT NULL
      )
      AND NOT EXISTS (
          SELECT 1 FROM match_replacements mr
          WHERE mr.match_id = m.id
      )
      AND NOT EXISTS (
          SELECT 1 FROM ball_events nb
          WHERE nb.match_id = m.id AND nb.non_boundary = TRUE
      )
      AND m.id::text = ANY(%s)
    """
    dataset_version_ids: list[str] = []
    raw_reconciled_ids: set[str] = set()
    raw_buckets: dict[str, str] = {}
    conflicting_bucket_ids: set[str] = set()
    with conn.cursor(cursor_factory=psycopg2.extras.RealDictCursor) as cur:
        cur.execute(ds_sql)
        for row in cur.fetchall():
            raw_cov = row.get("coverage_json")
            if not raw_cov:
                continue
            cov = json.loads(raw_cov) if isinstance(raw_cov, str) else dict(raw_cov)
            ids = [
                mid.strip()
                for mid in (cov.get("reconciledMatchIds") or [])
                if isinstance(mid, str) and _UUID_RE.match(mid.strip())
            ]
            if not ids:
                continue
            row_id_set = set(ids)
            dataset_version_ids.append(str(row["id"]))
            raw_reconciled_ids.update(row_id_set)
            buckets_map = cov.get("reconciledMatchBuckets") or {}
            if isinstance(buckets_map, dict):
                for mid, bval in buckets_map.items():
                    if not isinstance(mid, str) or not isinstance(bval, str):
                        continue
                    mid_clean = mid.strip()
                    b_clean = bval.strip().upper()
                    # Strictly scope bucket annotations to THIS dataset_versions row's reconciledMatchIds
                    if mid_clean not in row_id_set or b_clean not in _CURATED_BUCKETS:
                        continue
                    if mid_clean in conflicting_bucket_ids:
                        continue
                    existing_bucket = raw_buckets.get(mid_clean)
                    if existing_bucket is not None and existing_bucket != b_clean:
                        conflicting_bucket_ids.add(mid_clean)
                        raw_buckets.pop(mid_clean, None)
                    else:
                        raw_buckets[mid_clean] = b_clean

        live_formats: dict[str, str] = {}
        if raw_reconciled_ids:
            cur.execute(live_sql, (sorted(raw_reconciled_ids),))
            for r in cur.fetchall():
                mid_clean = str(r["match_id"]).strip()
                live_formats[mid_clean] = str(r.get("format") or "").strip().upper()
        live_ids = set(live_formats.keys())

    verified_buckets: dict[str, str] = {}
    incompatible_bucket_ids: set[str] = set()
    for mid in sorted(live_ids):
        if mid in conflicting_bucket_ids:
            incompatible_bucket_ids.add(mid)
            continue
        b = raw_buckets.get(mid)
        if b is not None:
            if _is_bucket_compatible_with_format(b, live_formats.get(mid, "")):
                verified_buckets[mid] = b
            else:
                incompatible_bucket_ids.add(mid)

    eligible_ids = live_ids - incompatible_bucket_ids
    return {
        "dataset_version_ids": dataset_version_ids,
        "reconciled_match_count": len(eligible_ids),
        "raw_reconciled_id_count": len(raw_reconciled_ids),
        "excluded_from_live_count": len(raw_reconciled_ids - eligible_ids),
        "incompatible_or_conflicting_bucket_ids": sorted(incompatible_bucket_ids),
        "reconciled_match_buckets": verified_buckets,
        "dataset_snapshot_hash": compute_reconciled_snapshot_hash(eligible_ids),
    }


def fetch_reconciled_dataset_metadata(dsn: str | None = None) -> dict[str, Any]:
    """Fetch CRICSHEET dataset_version IDs, live-intersected ML-eligible match count, verified buckets, and snapshot hash."""
    with read_only_connection(dsn) as conn:
        return _fetch_reconciled_dataset_metadata_on_conn(conn)


def fetch_canonical_dataset_snapshot(dsn: str | None = None) -> tuple[list[dict[str, Any]], dict[str, Any]]:
    """Fetch metadata and canonical regulation ball rows from ONE atomic REPEATABLE READ READ ONLY snapshot."""
    with read_only_connection(dsn) as conn:
        meta = _fetch_reconciled_dataset_metadata_on_conn(conn)
        rows = _fetch_canonical_ball_rows_on_conn(conn)
    return _filter_rows_by_snapshot_metadata(rows, meta)


def fetch_canonical_ball_rows_with_buckets(dsn: str | None = None) -> list[dict[str, Any]]:
    """Fetch canonical regulation ball rows annotated with verified competition_bucket metadata from a single snapshot."""
    rows, _ = fetch_canonical_dataset_snapshot(dsn)
    return rows
