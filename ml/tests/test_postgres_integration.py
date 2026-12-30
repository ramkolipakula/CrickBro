"""Direct Python-to-PostgreSQL integration tests using a disposable local cluster (no live Supabase)."""

from __future__ import annotations

import json
import os
import re
import secrets
import shutil
import socket
import subprocess
import uuid
from datetime import date, datetime, timezone
from pathlib import Path
from typing import Any

import psycopg2
import psycopg2.errors
import pytest

import crickbro_ml.db as db_mod


def _find_pg_bin(name: str) -> str | None:
    found = shutil.which(name)
    if found:
        return found
    for candidate_dir in (
        Path(r"C:\Program Files\PostgreSQL\17\bin"),
        Path(r"C:\Program Files\PostgreSQL\16\bin"),
    ):
        exe = candidate_dir / f"{name}.exe"
        if exe.exists():
            return str(exe)
    return None


def _free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def _migration_sort_key(path: Path) -> int:
    m = re.match(r"^V(\d+)__", path.name)
    if not m:
        raise ValueError(f"Unexpected migration filename: {path.name}")
    return int(m.group(1))


def _insert_match_fixture(
    cur: Any,
    *,
    match_id: str,
    fmt: str,
    team_a: str,
    team_b: str,
    outcome_type: str,
    winner_team: str | None,
    match_date: date | None,
    source: str = "CRICSHEET_ARCHIVE",
    visibility: str = "PUBLIC",
    canonical_archive: bool = True,
    competition: str = "Indian Premier League",
) -> None:
    now = datetime.now(timezone.utc)
    overs = 20 if fmt == "T20" else 50
    cur.execute(
        """
        INSERT INTO crickbro.matches (
            id, team_a, team_b, batting_first_team, match_date, overs_per_innings,
            format, competition, season, outcome_type, winner_team, source,
            external_match_id, payload_sha256, canonical_archive, visibility,
            created_at, updated_at
        ) VALUES (%s, %s, %s, %s, %s, %s, %s, %s, '2025', %s, %s, %s, %s, %s, %s, %s, %s, %s)
        """,
        (
            match_id,
            team_a,
            team_b,
            team_a,
            match_date,
            overs,
            fmt,
            competition,
            outcome_type,
            winner_team,
            source,
            f"ext-{match_id[:8]}",
            secrets.token_hex(32),
            canonical_archive,
            visibility,
            now,
            now,
        ),
    )
    inn_id = str(uuid.uuid4())
    cur.execute(
        """
        INSERT INTO crickbro.innings (
            id, match_id, innings_number, batting_team, bowling_team,
            is_super_over, super_over_round, created_at
        ) VALUES (%s, %s, 1, %s, %s, FALSE, 0, %s)
        """,
        (inn_id, match_id, team_a, team_b, now),
    )
    cur.execute(
        """
        INSERT INTO crickbro.ball_events (
            id, idempotency_key, match_id, innings_number, event_sequence,
            over_number, ball_number, batter, non_striker, bowler,
            batter_runs, extras, extra_type, total_runs, legal_delivery,
            wicket, is_super_over, super_over_round, event_timestamp, created_at
        ) VALUES (%s, %s, %s, 1, 1, 0, 1, 'Batter1', 'Batter2', 'Bowler1',
                  4, 0, 'NONE', 4, TRUE, FALSE, FALSE, 0, %s, %s)
        """,
        (str(uuid.uuid4()), f"idem-{match_id}", match_id, now, now),
    )


@pytest.fixture(scope="module")
def disposable_pg(tmp_path_factory: pytest.TempPathFactory):
    initdb = _find_pg_bin("initdb")
    pg_ctl = _find_pg_bin("pg_ctl")
    if not initdb or not pg_ctl:
        if os.getenv("CRICKBRO_REQUIRE_PG_TESTS", "").strip().lower() in ("1", "true", "yes"):
            pytest.fail("CRICKBRO_REQUIRE_PG_TESTS is enabled, but PostgreSQL binaries (initdb/pg_ctl) are not available")
        pytest.skip("Local PostgreSQL binaries (initdb/pg_ctl) not available")

    repo_root = Path(__file__).resolve().parents[2]
    migrations_dir = repo_root / "backend" / "src" / "main" / "resources" / "db" / "migration"
    migrations = sorted(migrations_dir.glob("V*__*.sql"), key=_migration_sort_key)
    assert [m.name.split("__")[0] for m in migrations] == [f"V{i}" for i in range(1, 13)]

    base_dir = tmp_path_factory.mktemp("crickbro_pg_it")
    data_dir = base_dir / "data"
    log_file = base_dir / "postgres.log"
    pw_file = base_dir / "admin.pw"
    admin_pw = secrets.token_urlsafe(24)
    pw_file.write_text(admin_pw, encoding="utf-8")

    try:
        init_res = subprocess.run(
            [
                initdb,
                "-D",
                str(data_dir),
                "-U",
                "postgres",
                "-A",
                "scram-sha-256",
                f"--pwfile={pw_file}",
                "--encoding=UTF8",
                "--no-locale",
            ],
            check=False,
            stdin=subprocess.DEVNULL,
            capture_output=True,
            text=True,
        )
        if init_res.returncode != 0:
            raise RuntimeError(
                f"initdb failed (rc={init_res.returncode})\nstdout:\n{init_res.stdout}\nstderr:\n{init_res.stderr}"
            )
    finally:
        pw_file.unlink(missing_ok=True)

    port = _free_port()
    pg_conf = data_dir / "postgresql.conf"
    extra_conf = [
        "",
        "listen_addresses = '127.0.0.1'",
        f"port = {port}",
        "password_encryption = 'scram-sha-256'",
    ]
    if os.name != "nt":
        # Ubuntu/Debian packaged PostgreSQL defaults unix_socket_directories to /var/run/postgresql,
        # which is not writable by unprivileged CI runner users.
        sock_dir = base_dir / "sock"
        sock_dir_str = str(sock_dir)
        if len(sock_dir_str) < 90:
            sock_dir.mkdir(mode=0o700, exist_ok=True)
            escaped_sock = sock_dir_str.replace("'", "''")
            extra_conf.append(f"unix_socket_directories = '{escaped_sock}'")
        else:
            extra_conf.append("unix_socket_directories = ''")
    with pg_conf.open("a", encoding="utf-8") as f:
        f.write("\n".join(extra_conf) + "\n")

    # Redirect pg_ctl stdout/stderr to a regular file (NOT a pipe!) so Windows child postgres.exe
    # inheriting descriptors cannot block subprocess.run() waiting for EOF on a pipe.
    pg_ctl_log = base_dir / "pg_ctl_start.log"
    try:
        with pg_ctl_log.open("w", encoding="utf-8") as ctl_f:
            start_res = subprocess.run(
                [pg_ctl, "-D", str(data_dir), "-l", str(log_file), "-w", "start"],
                check=False,
                stdin=subprocess.DEVNULL,
                stdout=ctl_f,
                stderr=subprocess.STDOUT,
                timeout=30,
            )
        if start_res.returncode != 0:
            ctl_text = pg_ctl_log.read_text(encoding="utf-8", errors="replace") if pg_ctl_log.exists() else ""
            pg_log_text = log_file.read_text(encoding="utf-8", errors="replace") if log_file.exists() else ""
            raise RuntimeError(
                f"Disposable PostgreSQL pg_ctl start failed (rc={start_res.returncode})\n"
                f"pg_ctl output:\n{ctl_text}\n"
                f"postgres.log ({log_file}):\n{pg_log_text}"
            )
    except subprocess.TimeoutExpired as exc:
        ctl_text = pg_ctl_log.read_text(encoding="utf-8", errors="replace") if pg_ctl_log.exists() else ""
        pg_log_text = log_file.read_text(encoding="utf-8", errors="replace") if log_file.exists() else ""
        raise RuntimeError(
            f"Disposable PostgreSQL pg_ctl start timed out: {exc}\n"
            f"pg_ctl output:\n{ctl_text}\n"
            f"postgres.log ({log_file}):\n{pg_log_text}"
        ) from exc

    passwords = {
        "postgres": admin_pw,
        "crickbro_app": secrets.token_urlsafe(24),
        "crickbro_ml_ro": secrets.token_urlsafe(24),
        "crickbro_bad_super": secrets.token_urlsafe(24),
        "crickbro_bad_bypass": secrets.token_urlsafe(24),
        "crickbro_bad_createdb": secrets.token_urlsafe(24),
        "crickbro_bad_createrole": secrets.token_urlsafe(24),
        "crickbro_bad_write": secrets.token_urlsafe(24),
        "crickbro_bad_member": secrets.token_urlsafe(24),
    }

    def _dsn(role: str) -> str:
        return f"postgresql://{role}:{passwords[role]}@127.0.0.1:{port}/postgres"

    try:
        admin_conn = psycopg2.connect(_dsn("postgres"))
        admin_conn.autocommit = True
        try:
            with admin_conn.cursor() as cur:
                cur.execute("SELECT version()")
                pg_version = cur.fetchone()[0]
                cur.execute("SHOW password_encryption")
                pw_enc = cur.fetchone()[0]
                cur.execute("SELECT DISTINCT auth_method FROM pg_hba_file_rules WHERE type = 'host' AND address = '127.0.0.1'")
                hba_methods = sorted({r[0] for r in cur.fetchall()})

                cur.execute("CREATE SCHEMA crickbro")
                cur.execute("REVOKE ALL ON SCHEMA crickbro FROM PUBLIC")
                cur.execute(
                    "CREATE ROLE crickbro_app LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS",
                    (passwords["crickbro_app"],),
                )
                cur.execute(
                    "CREATE ROLE crickbro_ml_ro LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS",
                    (passwords["crickbro_ml_ro"],),
                )
                cur.execute("GRANT USAGE ON SCHEMA crickbro TO crickbro_app")
                cur.execute("GRANT USAGE ON SCHEMA crickbro TO crickbro_ml_ro")

                # Apply Flyway V1-V10 in exact order inside crickbro schema
                cur.execute("SET search_path TO crickbro, public")
                for mig in migrations:
                    cur.execute(mig.read_text(encoding="utf-8"))

                # Mirror scripts/supabase_bootstrap_roles.sql canonical read grants
                for tbl in (
                    "matches",
                    "innings",
                    "ball_events",
                    "teams",
                    "venues",
                    "competitions",
                    "seasons",
                    "dataset_versions",
                    "ml_model_versions",
                    "ml_evaluations",
                    "match_replacements",
                ):
                    cur.execute(f"GRANT SELECT ON TABLE crickbro.{tbl} TO crickbro_ml_ro")

                # Negative-test roles
                cur.execute(
                    "CREATE ROLE crickbro_bad_super LOGIN PASSWORD %s SUPERUSER",
                    (passwords["crickbro_bad_super"],),
                )
                cur.execute(
                    "CREATE ROLE crickbro_bad_bypass LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS",
                    (passwords["crickbro_bad_bypass"],),
                )
                cur.execute("ALTER ROLE crickbro_bad_bypass BYPASSRLS")
                cur.execute(
                    "CREATE ROLE crickbro_bad_createdb LOGIN PASSWORD %s NOSUPERUSER CREATEDB NOCREATEROLE NOBYPASSRLS",
                    (passwords["crickbro_bad_createdb"],),
                )
                cur.execute(
                    "CREATE ROLE crickbro_bad_createrole LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB CREATEROLE NOBYPASSRLS",
                    (passwords["crickbro_bad_createrole"],),
                )
                cur.execute(
                    "CREATE ROLE crickbro_bad_write LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS",
                    (passwords["crickbro_bad_write"],),
                )
                cur.execute("GRANT USAGE ON SCHEMA crickbro TO crickbro_bad_write")
                cur.execute("GRANT SELECT ON crickbro.matches, crickbro.innings, crickbro.ball_events, crickbro.dataset_versions TO crickbro_bad_write")
                # Write grant specifically on a table OUTSIDE the original 4 core tables
                cur.execute("GRANT INSERT ON crickbro.teams TO crickbro_bad_write")
                cur.execute(
                    "CREATE ROLE crickbro_bad_member LOGIN PASSWORD %s NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS",
                    (passwords["crickbro_bad_member"],),
                )
                cur.execute("GRANT USAGE ON SCHEMA crickbro TO crickbro_bad_member")
                cur.execute("GRANT crickbro_app TO crickbro_bad_member")

                # Seed canonical positive & negative dataset fixtures
                ids = {
                    "eligible": str(uuid.uuid4()),
                    "tie": str(uuid.uuid4()),
                    "manual": str(uuid.uuid4()),
                    "private": str(uuid.uuid4()),
                    "dateless": str(uuid.uuid4()),
                    "conflict": str(uuid.uuid4()),
                    "bad_fmt": str(uuid.uuid4()),
                    "unreconciled": str(uuid.uuid4()),
                }
                _insert_match_fixture(
                    cur,
                    match_id=ids["eligible"],
                    fmt="T20",
                    team_a="Mumbai Indians",
                    team_b="Chennai Super Kings",
                    outcome_type="WIN",
                    winner_team="mumbai indians",  # lowercase verifies case-insensitive SQL parity
                    match_date=date(2025, 4, 1),
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["tie"],
                    fmt="T20",
                    team_a="TeamA",
                    team_b="TeamB",
                    outcome_type="TIE",
                    winner_team=None,
                    match_date=date(2025, 4, 2),
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["manual"],
                    fmt="T20",
                    team_a="TeamC",
                    team_b="TeamD",
                    outcome_type="WIN",
                    winner_team="TeamC",
                    match_date=date(2025, 4, 3),
                    source="MANUAL",
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["private"],
                    fmt="T20",
                    team_a="TeamE",
                    team_b="TeamF",
                    outcome_type="WIN",
                    winner_team="TeamE",
                    match_date=date(2025, 4, 4),
                    visibility="PRIVATE",
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["dateless"],
                    fmt="T20",
                    team_a="TeamG",
                    team_b="TeamH",
                    outcome_type="WIN",
                    winner_team="TeamG",
                    match_date=None,
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["conflict"],
                    fmt="T20",
                    team_a="TeamI",
                    team_b="TeamJ",
                    outcome_type="WIN",
                    winner_team="TeamI",
                    match_date=date(2025, 4, 5),
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["bad_fmt"],
                    fmt="ODI",
                    team_a="TeamK",
                    team_b="TeamL",
                    outcome_type="WIN",
                    winner_team="TeamK",
                    match_date=date(2025, 4, 6),
                    competition="ODI Series",
                )
                _insert_match_fixture(
                    cur,
                    match_id=ids["unreconciled"],
                    fmt="T20",
                    team_a="TeamM",
                    team_b="TeamN",
                    outcome_type="WIN",
                    winner_team="TeamM",
                    match_date=date(2025, 4, 7),
                )

                now = datetime.now(timezone.utc)
                cur.execute(
                    """
                    INSERT INTO crickbro.dataset_versions (
                        id, version_tag, source_name, manifest_sha256, matches_count,
                        ball_events_count, super_over_innings_count, coverage_json, created_at
                    ) VALUES (%s, %s, 'CRICSHEET', %s, 7, 7, 0, %s, %s)
                    """,
                    (
                        str(uuid.uuid4()),
                        "it-dv-1",
                        "1" * 64,
                        json.dumps(
                            {
                                "reconciledMatchIds": [
                                    ids["eligible"],
                                    ids["tie"],
                                    ids["manual"],
                                    ids["private"],
                                    ids["dateless"],
                                    ids["conflict"],
                                    ids["bad_fmt"],
                                ],
                                "reconciledMatchBuckets": {
                                    ids["eligible"]: "IPL",
                                    ids["conflict"]: "IPL",
                                    ids["bad_fmt"]: "IPL",  # incompatible with ODI
                                },
                            }
                        ),
                        now,
                    ),
                )
                # Second dataset_version introduces a conflicting bucket (T20I vs IPL) for ids["conflict"]
                # and attempts cross-row bucket contamination on ids["eligible"]
                cur.execute(
                    """
                    INSERT INTO crickbro.dataset_versions (
                        id, version_tag, source_name, manifest_sha256, matches_count,
                        ball_events_count, super_over_innings_count, coverage_json, created_at
                    ) VALUES (%s, %s, 'CRICSHEET', %s, 1, 1, 0, %s, %s)
                    """,
                    (
                        str(uuid.uuid4()),
                        "it-dv-2",
                        "2" * 64,
                        json.dumps(
                            {
                                "reconciledMatchIds": [ids["conflict"]],
                                "reconciledMatchBuckets": {
                                    ids["eligible"]: "T20I",  # cross-row contamination -> ignored
                                    ids["conflict"]: "T20I",  # conflict -> excluded everywhere
                                },
                            }
                        ),
                        now,
                    ),
                )
        finally:
            admin_conn.close()

        yield {
            "dsn": _dsn,
            "ids": ids,
            "pg_version": pg_version,
            "password_encryption": pw_enc,
            "hba_methods": hba_methods,
        }
    finally:
        try:
            subprocess.run(
                [pg_ctl, "-D", str(data_dir), "-m", "fast", "-w", "stop"],
                check=False,
                stdin=subprocess.DEVNULL,
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=30,
            )
        except Exception:
            pass


def test_real_pg_read_only_connection_scram_and_write_enforcement(disposable_pg, monkeypatch: pytest.MonkeyPatch) -> None:
    expected_major = (os.getenv("CRICKBRO_EXPECTED_PG_MAJOR") or "").strip()
    pg_version = disposable_pg["pg_version"]
    if expected_major:
        assert f"PostgreSQL {expected_major}" in pg_version, (
            f"Expected PostgreSQL {expected_major}, got {pg_version!r}"
        )
    else:
        assert re.search(r"PostgreSQL (16|17)\b", pg_version), (
            f"Unsupported PostgreSQL major version: {pg_version!r} (expected 16 or 17)"
        )
    assert disposable_pg["password_encryption"] == "scram-sha-256"
    assert disposable_pg["hba_methods"] == ["scram-sha-256"]

    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")
    monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)
    ro_dsn = disposable_pg["dsn"]("crickbro_ml_ro")

    with db_mod.read_only_connection(ro_dsn) as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT current_user, current_setting('transaction_read_only'), current_setting('transaction_isolation')")
            role, ro_flag, iso = cur.fetchone()
            assert role == "crickbro_ml_ro"
            assert ro_flag == "on"
            assert iso == "repeatable read"

            with pytest.raises(psycopg2.errors.ReadOnlySqlTransaction):
                cur.execute(
                    "INSERT INTO crickbro.teams (id, name, normalized_name, created_at, updated_at) "
                    "VALUES (%s, 'Hack', 'hack', NOW(), NOW())",
                    (str(uuid.uuid4()),),
                )
        conn.rollback()

    with db_mod.read_only_connection(ro_dsn) as conn:
        with conn.cursor() as cur:
            with pytest.raises(psycopg2.errors.ReadOnlySqlTransaction):
                cur.execute("CREATE TABLE crickbro.should_fail (id int)")
        conn.rollback()


def test_real_pg_verify_read_only_role_rejects_unexpected_privileged_write_and_member_roles(
    disposable_pg, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")

    # 1. Default expected role ('crickbro_ml_ro') rejects unexpected role names
    monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)
    for role in ("postgres", "crickbro_app"):
        with pytest.raises(PermissionError, match="unexpected role"):
            with db_mod.read_only_connection(disposable_pg["dsn"](role)):
                pass

    # 2. Even if CRICKBRO_ML_EXPECTED_ROLE matches the role name, catalog/write/membership checks MUST reject
    for role in (
        "crickbro_bad_super",
        "crickbro_bad_bypass",
        "crickbro_bad_createdb",
        "crickbro_bad_createrole",
        "crickbro_bad_write",
        "crickbro_bad_member",
    ):
        monkeypatch.setenv("CRICKBRO_ML_EXPECTED_ROLE", role)
        with pytest.raises(PermissionError, match="privileged/write-capable role"):
            with db_mod.read_only_connection(disposable_pg["dsn"](role)):
                pass


def test_real_pg_snapshot_ball_and_bowling_parity_and_repeatable_read_isolation(
    disposable_pg, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")
    monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)
    ro_dsn = disposable_pg["dsn"]("crickbro_ml_ro")
    ids = disposable_pg["ids"]

    snap_rows, meta = db_mod.fetch_canonical_dataset_snapshot(ro_dsn)
    assert [r["match_id"] for r in snap_rows] == [ids["eligible"]]
    assert snap_rows[0]["competition_bucket"] == "IPL"
    assert meta["reconciled_match_buckets"] == {ids["eligible"]: "IPL"}
    assert sorted(meta["incompatible_or_conflicting_bucket_ids"]) == sorted([ids["conflict"], ids["bad_fmt"]])
    assert meta["actual_selected_match_count"] == 1
    assert meta["dataset_snapshot_hash"] == db_mod.compute_reconciled_snapshot_hash([ids["eligible"]])

    # fetch_canonical_ball_rows and fetch_canonical_bowling_rows MUST agree identically
    ball_rows = db_mod.fetch_canonical_ball_rows(ro_dsn)
    bowling_rows = db_mod.fetch_canonical_bowling_rows(ro_dsn)
    assert [r["match_id"] for r in ball_rows] == [ids["eligible"]]
    assert [r["match_id"] for r in bowling_rows] == [ids["eligible"]]

    # Verify real REPEATABLE READ isolation across a concurrent committed insert on a separate connection
    late_match_id = str(uuid.uuid4())
    with db_mod.read_only_connection(ro_dsn) as ro_conn:
        before_meta = db_mod._fetch_reconciled_dataset_metadata_on_conn(ro_conn)
        before_raw = db_mod._fetch_canonical_ball_rows_on_conn(ro_conn)
        before_rows, _ = db_mod._filter_rows_by_snapshot_metadata(before_raw, dict(before_meta))
        assert before_meta["reconciled_match_count"] == 1
        assert [r["match_id"] for r in before_rows] == [ids["eligible"]]

        writer = psycopg2.connect(disposable_pg["dsn"]("postgres"))
        try:
            with writer.cursor() as wcur:
                _insert_match_fixture(
                    wcur,
                    match_id=late_match_id,
                    fmt="T20",
                    team_a="LateA",
                    team_b="LateB",
                    outcome_type="WIN",
                    winner_team="LateA",
                    match_date=date(2025, 4, 20),
                )
                wcur.execute(
                    """
                    INSERT INTO crickbro.dataset_versions (
                        id, version_tag, source_name, manifest_sha256, matches_count,
                        ball_events_count, super_over_innings_count, coverage_json, created_at
                    ) VALUES (%s, %s, 'CRICSHEET', %s, 1, 1, 0, %s, NOW())
                    """,
                    (
                        str(uuid.uuid4()),
                        "it-dv-late",
                        "3" * 64,
                        json.dumps({"reconciledMatchIds": [late_match_id], "reconciledMatchBuckets": {late_match_id: "IPL"}}),
                    ),
                )
            writer.commit()
        finally:
            writer.close()

        # SAME REPEATABLE READ transaction MUST NOT see the late committed insert
        after_same_tx_meta = db_mod._fetch_reconciled_dataset_metadata_on_conn(ro_conn)
        after_same_tx_raw = db_mod._fetch_canonical_ball_rows_on_conn(ro_conn)
        after_same_tx_rows, _ = db_mod._filter_rows_by_snapshot_metadata(after_same_tx_raw, dict(after_same_tx_meta))
        assert after_same_tx_meta["reconciled_match_count"] == 1
        assert [r["match_id"] for r in after_same_tx_rows] == [ids["eligible"]]

    # A NEW snapshot transaction sees both matches
    fresh_rows, fresh_meta = db_mod.fetch_canonical_dataset_snapshot(ro_dsn)
    assert sorted(r["match_id"] for r in fresh_rows) == sorted([ids["eligible"], late_match_id])
    assert fresh_meta["actual_selected_match_count"] == 2


def test_real_pg_tier2_exclusions_block_poisoned_reconciled_ids(
    disposable_pg, monkeypatch: pytest.MonkeyPatch
) -> None:
    """Defense-in-depth (AUD-M2): even if a match UUID is wrongly placed in reconciledMatchIds,
    SQL MUST exclude replacements, non_boundary, outcome_method, and revised_max_legal_balls.
    """
    monkeypatch.setenv("CRICKBRO_DB_SCHEMA", "crickbro")
    monkeypatch.delenv("CRICKBRO_ML_EXPECTED_ROLE", raising=False)
    ro_dsn = disposable_pg["dsn"]("crickbro_ml_ro")

    poison_rep = str(uuid.uuid4())
    poison_nb = str(uuid.uuid4())
    poison_method = str(uuid.uuid4())
    poison_awarded = str(uuid.uuid4())
    poison_revised = str(uuid.uuid4())
    poison_no_result = str(uuid.uuid4())
    poison_manual = str(uuid.uuid4())
    poison_blank_batter = str(uuid.uuid4())
    poison_ids = [
        poison_rep, poison_nb, poison_method, poison_awarded,
        poison_revised, poison_no_result, poison_manual, poison_blank_batter,
    ]

    writer = psycopg2.connect(disposable_pg["dsn"]("postgres"))
    try:
        with writer.cursor() as cur:
            for mid in poison_ids:
                _insert_match_fixture(
                    cur,
                    match_id=mid,
                    fmt="T20",
                    team_a="PoisonA",
                    team_b="PoisonB",
                    outcome_type="WIN",
                    winner_team="PoisonA",
                    match_date=date(2025, 5, 1),
                )
            cur.execute(
                """
                INSERT INTO crickbro.match_replacements (
                    id, match_id, innings_number, is_super_over, super_over_round,
                    event_sequence, replacement_index, scope, reason, player_in_name, created_at
                ) VALUES (%s, %s, 1, FALSE, 0, 1, 0, 'MATCH', 'impact_player', 'SubIn', NOW())
                """,
                (str(uuid.uuid4()), poison_rep),
            )
            cur.execute(
                "UPDATE crickbro.ball_events SET non_boundary = TRUE WHERE match_id = %s",
                (poison_nb,),
            )
            cur.execute(
                "UPDATE crickbro.matches SET outcome_method = 'D/L' WHERE id = %s",
                (poison_method,),
            )
            cur.execute(
                "UPDATE crickbro.matches SET outcome_method = 'Awarded' WHERE id = %s",
                (poison_awarded,),
            )
            cur.execute(
                "UPDATE crickbro.innings SET revised_max_legal_balls = 56 WHERE match_id = %s",
                (poison_revised,),
            )
            cur.execute(
                "UPDATE crickbro.matches SET outcome_type = 'NO_RESULT', winner_team = NULL WHERE id = %s",
                (poison_no_result,),
            )
            cur.execute(
                "UPDATE crickbro.matches SET source = 'MANUAL' WHERE id = %s",
                (poison_manual,),
            )
            cur.execute(
                "UPDATE crickbro.ball_events SET batter = '   ' WHERE match_id = %s",
                (poison_blank_batter,),
            )
            # Non-JSON coverage_json row MUST NOT break metadata or snapshot queries
            cur.execute(
                """
                INSERT INTO crickbro.dataset_versions (
                    id, version_tag, source_name, manifest_sha256, matches_count,
                    ball_events_count, super_over_innings_count, coverage_json, created_at
                ) VALUES (%s, 'it-dv-badjson', 'CRICSHEET', %s, 0, 0, 0, 'not-json{{{', NOW())
                """,
                (str(uuid.uuid4()), "5" * 64),
            )
            cur.execute(
                """
                INSERT INTO crickbro.dataset_versions (
                    id, version_tag, source_name, manifest_sha256, matches_count,
                    ball_events_count, super_over_innings_count, coverage_json, created_at
                ) VALUES (%s, 'it-dv-poison', 'CRICSHEET', %s, 8, 8, 0, %s, NOW())
                """,
                (
                    str(uuid.uuid4()),
                    "4" * 64,
                    json.dumps({
                        "reconciledMatchIds": poison_ids,
                        "reconciledMatchBuckets": {mid: "IPL" for mid in poison_ids},
                    }),
                ),
            )
        writer.commit()
    finally:
        writer.close()

    snap_rows, _ = db_mod.fetch_canonical_dataset_snapshot(ro_dsn)
    bowl_rows = db_mod.fetch_canonical_bowling_rows(ro_dsn)
    meta = db_mod.fetch_reconciled_dataset_metadata(ro_dsn)
    snap_ids = {r["match_id"] for r in snap_rows}
    bowl_ids = {r["match_id"] for r in bowl_rows}
    for pid in (poison_rep, poison_nb, poison_method, poison_awarded, poison_revised, poison_no_result, poison_manual):
        assert pid not in snap_ids, f"Poisoned match {pid} leaked into CANONICAL_SNAPSHOT_SQL"
    for pid in poison_ids:
        assert pid not in bowl_ids, f"Poisoned match {pid} leaked into CANONICAL_BOWLING_OVER_SQL"
    assert meta["excluded_from_live_count"] >= 7
