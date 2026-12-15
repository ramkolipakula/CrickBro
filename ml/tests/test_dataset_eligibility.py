"""Tests for Phase 16 ML dataset eligibility (persisted positive RECONCILED status only)."""

import json
import sqlite3

import pytest

import crickbro_ml.db as db_mod
from crickbro_ml.db import (
    CANONICAL_SNAPSHOT_SQL,
    compute_reconciled_snapshot_hash,
    is_ml_eligible_record,
    read_only_connection,
)


def test_canonical_snapshot_sql_uses_persisted_reconciled_match_ids() -> None:
    assert "m.canonical_archive = TRUE" in CANONICAL_SNAPSHOT_SQL
    assert "m.visibility = 'PUBLIC'" in CANONICAL_SNAPSHOT_SQL
    assert "UPPER(COALESCE(m.source, '')) <> 'MANUAL'" in CANONICAL_SNAPSHOT_SQL
    assert "b.is_super_over = FALSE" in CANONICAL_SNAPSHOT_SQL
    assert "m.status = 'COMPLETED'" not in CANONICAL_SNAPSHOT_SQL
    assert "'WIN'" in CANONICAL_SNAPSHOT_SQL
    assert "dv.coverage_json IS NOT NULL" in CANONICAL_SNAPSHOT_SQL
    assert "reconciledMatchIds" in CANONICAL_SNAPSHOT_SQL


def test_reconciled_snapshot_hash_is_order_independent_and_deterministic() -> None:
    h1 = compute_reconciled_snapshot_hash(["m-2", "m-1", "m-1"])
    h2 = compute_reconciled_snapshot_hash(["m-1", "m-2"])
    assert h1 == h2
    assert len(h1) == 64


def test_sql_eligibility_positive_and_negative_cases_via_sqlite_simulation() -> None:
    """Simulate the exact dataset_versions.coverage_json -> reconciledMatchIds SQL gate."""
    conn = sqlite3.connect(":memory:")
    conn.execute("CREATE TABLE matches (id TEXT PRIMARY KEY, canonical_archive INTEGER, outcome_type TEXT)")
    conn.execute("CREATE TABLE dataset_versions (id TEXT PRIMARY KEY, coverage_json TEXT)")

    reconciled_win_id = "11111111-1111-1111-1111-111111111111"
    mismatched_win_id = "22222222-2222-2222-2222-222222222222"
    unverified_id = "33333333-3333-3333-3333-333333333333"

    conn.executemany(
        "INSERT INTO matches VALUES (?, ?, ?)",
        [
            (reconciled_win_id, 1, "WIN"),
            (mismatched_win_id, 1, "WIN"),
            (unverified_id, 1, "WIN_BY_WICKETS"),
        ],
    )
    conn.execute(
        "INSERT INTO dataset_versions VALUES (?, ?)",
        (
            "dv-1",
            json.dumps(
                {
                    "reconciledMatchIds": [reconciled_win_id],
                    "criticalMismatches": 1,
                    "unsupportedEventQuarantined": 0,
                }
            ),
        ),
    )

    rows = conn.execute(
        """
        SELECT m.id
        FROM matches m
        WHERE m.canonical_archive = 1
          AND m.outcome_type IN ('WIN', 'WIN_BY_RUNS', 'WIN_BY_WICKETS', 'DRAW', 'TIE', 'SUPER_OVER')
          AND EXISTS (
              SELECT 1 FROM dataset_versions dv, json_each(dv.coverage_json, '$.reconciledMatchIds') je
              WHERE dv.coverage_json IS NOT NULL
                AND je.value = m.id
          )
        """
    ).fetchall()
    eligible_ids = [r[0] for r in rows]
    assert eligible_ids == [reconciled_win_id]


def test_ml_eligibility_helper_positive_and_negative_cases() -> None:
    assert is_ml_eligible_record("RECONCILED") is True
    assert is_ml_eligible_record("reconciled") is True

    for blocked in (
        "CRITICAL_MISMATCH",
        "UNSUPPORTED_EVENT",
        "EXCLUDED",
        "DUPLICATE",
        "UNKNOWN",
        "",
        None,
    ):
        assert is_ml_eligible_record(blocked) is False


def test_read_only_connection_supports_public_and_crickbro_schemas(monkeypatch: pytest.MonkeyPatch) -> None:
    executed_sql: list[str] = []

    class _FakeCursor:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def execute(self, sql: str) -> None:
            executed_sql.append(sql)

    class _FakeConn:
        def set_session(self, readonly: bool = False, autocommit: bool = False) -> None:
            assert readonly is True
            assert autocommit is False

        def cursor(self) -> _FakeCursor:
            return _FakeCursor()

        def rollback(self) -> None:
            pass

        def close(self) -> None:
            pass

    monkeypatch.setattr(db_mod.psycopg2, "connect", lambda dsn: _FakeConn())

    # 1. Default (unset -> public via connection default)
    monkeypatch.delenv("CRICKBRO_DB_SCHEMA", raising=False)
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql == ["SET TRANSACTION READ ONLY"]

    # 2. Explicit public schema
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "public")
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql == ["SET TRANSACTION READ ONLY", "SET LOCAL search_path TO public, public"]

    # 3. Explicit crickbro schema (Supabase profile)
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql == ["SET TRANSACTION READ ONLY", "SET LOCAL search_path TO crickbro, public"]

    # 4. Rejects unsafe schema identifier
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro; DROP TABLE matches")
    with pytest.raises(ValueError, match="Invalid CRICKBRO_DB_SCHEMA"):
        with read_only_connection("postgresql://ro@localhost/crickbro"):
            pass
