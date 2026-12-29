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
        def __init__(self) -> None:
            self._last_sql = ""

        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def execute(self, sql: str) -> None:
            self._last_sql = sql
            executed_sql.append(sql)

        def fetchone(self):
            if "FROM pg_roles" in self._last_sql:
                return ("crickbro_ml_ro", False, False, False, False, False, False)
            return None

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
    monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)

    # 1. Default (unset -> public via connection default)
    monkeypatch.delenv("CRICKBRO_DB_SCHEMA", raising=False)
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql[0] == "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY"
    assert "FROM pg_roles" in executed_sql[1]

    # 2. Explicit public schema
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "public")
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql[:2] == [
        "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY",
        "SET LOCAL search_path TO public, public",
    ]

    # 3. Explicit crickbro schema (Supabase profile)
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")
    executed_sql.clear()
    with read_only_connection("postgresql://ro@localhost/crickbro"):
        pass
    assert executed_sql[:2] == [
        "SET TRANSACTION ISOLATION LEVEL REPEATABLE READ, READ ONLY",
        "SET LOCAL search_path TO crickbro, public",
    ]

    # 4. Rejects unsafe schema identifier
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro; DROP TABLE matches")
    with pytest.raises(ValueError, match="Invalid CRICKBRO_DB_SCHEMA"):
        with read_only_connection("postgresql://ro@localhost/crickbro"):
            pass


def test_read_only_connection_rejects_privileged_write_or_unexpected_roles(monkeypatch: pytest.MonkeyPatch) -> None:
    for role_row in [
        ("postgres", True, True, True, True, True, False),
        ("crickbro_ml_ro", False, True, False, False, False, False),
        ("crickbro_ml_ro", False, False, False, False, True, False),
        ("crickbro_ml_ro", False, False, False, False, False, True),
        ("crickbro_app", False, False, False, False, False, False),
    ]:
        class _BadCursor:
            def __enter__(self):
                return self

            def __exit__(self, *args):
                return False

            def execute(self, sql: str) -> None:
                pass

            def fetchone(self, _row=role_row):
                return _row

        class _BadConn:
            def set_session(self, readonly: bool = False, autocommit: bool = False) -> None:
                pass

            def cursor(self):
                return _BadCursor()

            def rollback(self) -> None:
                pass

            def close(self) -> None:
                pass

        monkeypatch.setattr(db_mod.psycopg2, "connect", lambda dsn, _c=_BadConn: _c())
        monkeypatch.delenv("CRICKBRO_DB_SCHEMA", raising=False)
        monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)
        with pytest.raises(PermissionError):
            with read_only_connection("postgresql://ro@localhost/crickbro"):
                pass


def test_get_read_only_dsn_fails_closed_without_database_url_fallback(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.delenv("CRICKBRO_ML_RO_DSN", raising=False)
    monkeypatch.setenv("DATABASE_URL", "postgresql://postgres:secret@localhost/crickbro")
    with pytest.raises(RuntimeError, match="CRICKBRO_ML_RO_DSN must be configured"):
        db_mod.get_read_only_dsn()

    monkeypatch.setenv("CRICKBRO_ML_RO_DSN", "postgresql://crickbro_ml_ro:pw@localhost/crickbro")
    assert db_mod.get_read_only_dsn() == "postgresql://crickbro_ml_ro:pw@localhost/crickbro"


def test_canonical_snapshot_sql_filters_cricsheet_source_and_valid_outcomes() -> None:
    for sql in (CANONICAL_SNAPSHOT_SQL, db_mod.CANONICAL_BOWLING_OVER_SQL):
        assert "dv.source_name = 'CRICSHEET'" in sql
        assert "m.match_date IS NOT NULL" in sql
        assert "m.outcome_type = 'WIN'" in sql
        assert "m.outcome_method IS NULL" in sql
        assert "revised_max_legal_balls IS NOT NULL" in sql
        assert "FROM match_replacements mr" in sql
        assert "nb.non_boundary = TRUE" in sql
        assert "b.non_boundary = FALSE" in sql
        assert "LOWER(TRIM(m.winner_team)) IN (LOWER(TRIM(m.team_a)), LOWER(TRIM(m.team_b)))" in sql
        assert "WIN_BY_RUNS" not in sql
        assert "b.dismissal_type" in sql


def test_classify_competition_bucket_matches_shared_cross_language_fixture() -> None:
    from pathlib import Path
    from crickbro_ml.features import classify_competition_bucket

    fixture_path = Path(__file__).parent / "fixtures" / "bucket_classification_cases.json"
    cases = json.loads(fixture_path.read_text(encoding="utf-8"))
    for case in cases:
        assert (
            classify_competition_bucket(
                case["format"],
                case["competition"],
                case["raw_match_type"],
                case["team_type"],
                case["gender"],
            )
            == case["expected"]
        ), f"Mismatch for {case}"


def test_retired_hurt_and_incompatible_format_bucket_and_snapshot_hash_in_pit_dataset() -> None:
    from datetime import date
    from crickbro_ml.features import build_point_in_time_dataset

    rows = [
        {
            "match_id": "m-rh",
            "format": "T20",
            "raw_match_type": "T20",
            "team_type": "club",
            "gender": "male",
            "competition": "Indian Premier League",
            "match_date": date(2025, 4, 1),
            "overs_per_innings": 20,
            "team_a": "A",
            "team_b": "B",
            "batting_first_team": "A",
            "outcome_type": "WIN",
            "winner_team": "A",
            "innings_number": 1,
            "event_sequence": 1,
            "total_runs": 0,
            "legal_delivery": True,
            "wicket": True,
            "dismissal_type": "RETIRED_HURT",
            "batting_team": "A",
            "target_runs": None,
        },
        {
            "match_id": "m-rh",
            "format": "T20",
            "raw_match_type": "T20",
            "team_type": "club",
            "gender": "male",
            "competition": "Indian Premier League",
            "match_date": date(2025, 4, 1),
            "overs_per_innings": 20,
            "team_a": "A",
            "team_b": "B",
            "batting_first_team": "A",
            "outcome_type": "WIN",
            "winner_team": "A",
            "innings_number": 1,
            "event_sequence": 2,
            "total_runs": 1,
            "legal_delivery": True,
            "wicket": True,
            "dismissal_type": "BOWLED",
            "batting_team": "A",
            "target_runs": None,
        },
        {
            "match_id": "m-bad-bucket",
            "format": "ODI",
            "competition_bucket": "IPL",
            "competition": "ODI Cup",
            "match_date": date(2025, 4, 2),
            "overs_per_innings": 50,
            "team_a": "A",
            "team_b": "B",
            "batting_first_team": "A",
            "outcome_type": "WIN",
            "winner_team": "A",
            "innings_number": 1,
            "event_sequence": 1,
            "total_runs": 1,
            "legal_delivery": True,
            "wicket": False,
            "dismissal_type": None,
            "batting_team": "A",
            "target_runs": None,
        },
    ]
    snaps, summary = build_point_in_time_dataset(rows)
    assert len(snaps) == 2
    assert snaps[0]["state"].wickets == 0
    assert snaps[1]["state"].wickets == 1
    assert snaps[0]["competition_bucket"] == "IPL"
    assert summary.included_matches == 1
    assert summary.excluded_by_reason == {"INCOMPATIBLE_FORMAT_BUCKET": 1}
    assert summary.included_match_ids == ("m-rh",)
    assert summary.dataset_snapshot_hash == compute_reconciled_snapshot_hash(["m-rh"])


def test_fetch_canonical_dataset_snapshot_single_conn_isolation_conflict_and_format_check(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    id_live = "11111111-1111-1111-1111-111111111111"
    id_private_or_deleted = "22222222-2222-2222-2222-222222222222"
    id_conflict = "33333333-3333-3333-3333-333333333333"
    id_bad_fmt = "44444444-4444-4444-4444-444444444444"
    seen_queries: list[str] = []
    conn_opens = 0

    class _FakeCursor:
        def __init__(self) -> None:
            self._rows: list[dict] = []

        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def execute(self, sql: str, params=None) -> None:
            seen_queries.append(sql)
            if "FROM ball_events" in sql:
                self._rows = [
                    {"match_id": id_live, "format": "T20"},
                    {"match_id": id_conflict, "format": "T20"},
                    {"match_id": id_bad_fmt, "format": "ODI"},
                ]
            elif "FROM dataset_versions" in sql:
                self._rows = [
                    {
                        "id": "dv-1",
                        "version_tag": "cricsheet-abc",
                        "coverage_json": json.dumps(
                            {
                                "reconciledMatchIds": [id_live, id_private_or_deleted, id_conflict, id_bad_fmt, "not-a-uuid"],
                                "reconciledMatchBuckets": {
                                    id_live: "IPL",
                                    id_private_or_deleted: "T20I",
                                    id_conflict: "IPL",
                                    id_bad_fmt: "IPL",
                                },
                            }
                        ),
                    },
                    {
                        "id": "dv-2",
                        "version_tag": "cricsheet-def",
                        "coverage_json": json.dumps(
                            {
                                "reconciledMatchIds": [id_conflict],
                                "reconciledMatchBuckets": {
                                    # Attempt cross-row contamination of id_live + conflict on id_conflict
                                    id_live: "T20I",
                                    id_conflict: "T20I",
                                },
                            }
                        ),
                    },
                ]
            elif "AS format" in sql:
                self._rows = [
                    {"match_id": id_live, "format": "T20"},
                    {"match_id": id_conflict, "format": "T20"},
                    {"match_id": id_bad_fmt, "format": "ODI"},
                ]
            else:
                self._rows = [
                    {"match_id": id_live, "format": "T20"},
                    {"match_id": id_conflict, "format": "T20"},
                    {"match_id": id_bad_fmt, "format": "ODI"},
                ]

        def fetchall(self):
            return self._rows

    class _FakeConn:
        def __enter__(self):
            return self

        def __exit__(self, *args):
            return False

        def cursor(self, cursor_factory=None):
            return _FakeCursor()

    def _fake_ro(dsn=None):
        nonlocal conn_opens
        conn_opens += 1
        return _FakeConn()

    monkeypatch.setattr(db_mod, "read_only_connection", _fake_ro)
    rows, meta = db_mod.fetch_canonical_dataset_snapshot("postgresql://ro@localhost/crickbro")
    assert conn_opens == 1  # ONE atomic snapshot connection
    assert any("source_name = 'CRICSHEET'" in q for q in seen_queries)
    assert meta["raw_reconciled_id_count"] == 4
    assert meta["reconciled_match_count"] == 1
    assert meta["reconciled_match_buckets"] == {id_live: "IPL"}  # dv-2 contamination ignored
    assert sorted(meta["incompatible_or_conflicting_bucket_ids"]) == sorted([id_conflict, id_bad_fmt])
    assert [r["match_id"] for r in rows] == [id_live]
    assert meta["actual_selected_match_count"] == 1
    assert meta["dataset_snapshot_hash"] == compute_reconciled_snapshot_hash([id_live])

    # fetch_canonical_bowling_rows() and fetch_canonical_ball_rows() must exclude identical conflicting/incompatible IDs
    conn_opens = 0
    bowling_rows = db_mod.fetch_canonical_bowling_rows("postgresql://ro@localhost/crickbro")
    assert conn_opens == 1
    assert [r["match_id"] for r in bowling_rows] == [id_live]

    conn_opens = 0
    ball_rows = db_mod.fetch_canonical_ball_rows("postgresql://ro@localhost/crickbro")
    assert conn_opens == 1
    assert [r["match_id"] for r in ball_rows] == [id_live]


def test_build_point_in_time_dataset_accepts_case_insensitive_winner() -> None:
    from datetime import date
    from crickbro_ml.features import build_point_in_time_dataset

    rows = [
        {
            "match_id": "m-case",
            "format": "T20",
            "raw_match_type": "T20",
            "team_type": "club",
            "gender": "male",
            "competition": "Indian Premier League",
            "match_date": date(2025, 4, 1),
            "overs_per_innings": 20,
            "team_a": "Mumbai Indians",
            "team_b": "Chennai Super Kings",
            "batting_first_team": "Mumbai Indians",
            "outcome_type": "WIN",
            "winner_team": "mumbai indians",
            "innings_number": 1,
            "event_sequence": 1,
            "total_runs": 4,
            "legal_delivery": True,
            "wicket": False,
            "dismissal_type": None,
            "batting_team": "Mumbai Indians",
            "target_runs": None,
        }
    ]
    snaps, summary = build_point_in_time_dataset(rows)
    assert len(snaps) == 1
    assert summary.included_matches == 1
    assert summary.excluded_matches == 0
