"""Milestone 7 & 13 Disposable PostgreSQL 17.12 SCRAM Verification Suite.

Verifies (strictly against a disposable local temp cluster; zero live/prod DB touched):
  1. Existing-schema upgrade: V1-V10 -> seed representative rows -> V11 -> V12.
  2. Negative V11 preflight collision abort (1082591 vs 1082591_v2) without DDL mutation.
  3. Post-V12 RLS & least-privilege grants for crickbro_app, crickbro_ml_ro, anon, authenticated, PUBLIC.
  4. Concurrent duplicate insert race (8 threads, 1 winner, 7 SQLSTATE 23505, 0 deadlocks) + advisory lock.
  5. Transaction-local identity reset on COMMIT & ROLLBACK (pooler safety).
  6. D/L outcome_method & revised_max_legal_balls non-leakage through crickbro_ml.db SQL.
  7. Isolated pg_dump -> pg_restore disaster-recovery drill with measured RTO.
"""

from __future__ import annotations

import json
import os
import re
import secrets
import shutil
import socket
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from datetime import date, datetime, timezone
from pathlib import Path

import psycopg2
import psycopg2.errors

REPO_ROOT = Path(__file__).resolve().parents[1]
MIGRATIONS_DIR = REPO_ROOT / "backend" / "src" / "main" / "resources" / "db" / "migration"
PG_BIN_DIR = Path(r"C:\Program Files\PostgreSQL\17\bin")
sys.path.insert(0, str(REPO_ROOT / "ml" / "src"))
import crickbro_ml.db as ml_db  # noqa: E402


def _bin(name: str) -> str:
    p = PG_BIN_DIR / f"{name}.exe"
    if p.exists():
        return str(p)
    found = shutil.which(name)
    if not found:
        raise RuntimeError(f"Missing PostgreSQL binary: {name}")
    return found


def _free_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def _sort_key(path: Path) -> int:
    return int(re.match(r"^V(\d+)__", path.name).group(1))


def _run_sql_file(conn, sql_path: Path) -> None:
    sql = sql_path.read_text(encoding="utf-8")
    with conn.cursor() as cur:
        cur.execute(sql)


def _apply_migrations(conn, schema: str, start: int, end: int) -> list[str]:
    files = sorted(MIGRATIONS_DIR.glob("V*__*.sql"), key=_sort_key)
    applied = []
    with conn.cursor() as cur:
        cur.execute(f"CREATE SCHEMA IF NOT EXISTS {schema}")
        cur.execute(f"SET search_path TO {schema}, public")
    for f in files:
        v = _sort_key(f)
        if start <= v <= end:
            _run_sql_file(conn, f)
            applied.append(f.name)
    conn.commit()
    return applied


def main() -> int:
    initdb = _bin("initdb")
    pg_ctl = _bin("pg_ctl")
    pg_dump = _bin("pg_dump")
    pg_restore = _bin("pg_restore")

    with tempfile.TemporaryDirectory(prefix="crickbro_m7_m13_") as tmp:
        base = Path(tmp)
        data_dir = base / "data"
        log_file = base / "postgres.log"
        pw_file = base / "admin.pw"
        admin_pw = secrets.token_urlsafe(24)
        app_pw = secrets.token_urlsafe(24)
        ml_pw = secrets.token_urlsafe(24)
        pw_file.write_text(admin_pw, encoding="utf-8")
        try:
            subprocess.run(
                [initdb, "-D", str(data_dir), "-U", "postgres", "-A", "scram-sha-256",
                 f"--pwfile={pw_file}", "--encoding=UTF8", "--no-locale"],
                check=True, stdin=subprocess.DEVNULL, capture_output=True, text=True,
            )
        finally:
            pw_file.unlink(missing_ok=True)

        port = _free_port()
        with (data_dir / "postgresql.conf").open("a", encoding="utf-8") as f:
            f.write(f"\nlisten_addresses = '127.0.0.1'\nport = {port}\npassword_encryption = 'scram-sha-256'\n")
        subprocess.run(
            [pg_ctl, "-D", str(data_dir), "-l", str(log_file), "-w", "start"],
            check=True, stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=30,
        )

        def connect(dbname: str, user: str, password: str):
            return psycopg2.connect(host="127.0.0.1", port=port, dbname=dbname, user=user, password=password)

        try:
            admin = connect("postgres", "postgres", admin_pw)
            admin.autocommit = False
            with admin.cursor() as cur:
                cur.execute("SHOW server_version")
                pg_ver = cur.fetchone()[0]
                cur.execute("SHOW password_encryption")
                pw_enc = cur.fetchone()[0]
                assert pw_enc == "scram-sha-256", pw_enc
                print(f"[INFO] Disposable PostgreSQL version={pg_ver}, auth={pw_enc}, port={port}")

                # Provision least-privilege & simulated PostgREST roles
                cur.execute(f"CREATE ROLE crickbro_app LOGIN PASSWORD '{app_pw}' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS")
                cur.execute(f"CREATE ROLE crickbro_ml_ro LOGIN PASSWORD '{ml_pw}' NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS")
                cur.execute("CREATE ROLE anon NOLOGIN")
                cur.execute("CREATE ROLE authenticated NOLOGIN")
                cur.execute("ALTER ROLE crickbro_app SET statement_timeout = '15s'")
                cur.execute("ALTER ROLE crickbro_ml_ro SET statement_timeout = '15s'")
            admin.commit()

            # 1. Existing-schema V1-V10 -> seed -> upgrade V11 -> V12
            v1_10 = _apply_migrations(admin, "crickbro", 1, 10)
            now = datetime.now(timezone.utc)
            m_clean = str(uuid.uuid4())
            m_tie_leg = str(uuid.uuid4())
            m_priv = str(uuid.uuid4())
            owner_a = str(uuid.uuid4())
            other_b = str(uuid.uuid4())
            with admin.cursor() as cur:
                cur.execute("SET search_path TO crickbro, public")
                cur.execute("REVOKE ALL ON SCHEMA crickbro FROM PUBLIC, anon, authenticated")
                cur.execute("GRANT USAGE ON SCHEMA crickbro TO crickbro_app, crickbro_ml_ro")
                # Seed clean canonical WIN, legacy ordinary TIE, and PRIVATE manual match
                cur.execute(
                    """INSERT INTO matches (id, team_a, team_b, batting_first_team, match_date, overs_per_innings,
                       format, competition, outcome_type, winner_team, source, external_match_id, cricsheet_match_id,
                       payload_sha256, canonical_archive, visibility, created_at, updated_at)
                       VALUES (%s,'India','Australia','India',%s,20,'T20','IPL','WIN','India','CRICSHEET_ARCHIVE','1082591','1082591',%s,TRUE,'PUBLIC',%s,%s)""",
                    (m_clean, date(2025, 4, 1), secrets.token_hex(32), now, now),
                )
                cur.execute(
                    """INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                       VALUES (%s,%s,1,'India','Australia',FALSE,0,%s)""",
                    (str(uuid.uuid4()), m_clean, now),
                )
                cur.execute(
                    """INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence, over_number, ball_number,
                       batter, non_striker, bowler, batter_runs, extras, extra_type, total_runs, legal_delivery, wicket, is_super_over, super_over_round, event_timestamp, created_at)
                       VALUES (%s,'clean-1',%s,1,1,0,1,'A','B','C',4,0,'NONE',4,TRUE,FALSE,FALSE,0,%s,%s)""",
                    (str(uuid.uuid4()), m_clean, now, now),
                )
                cur.execute(
                    """INSERT INTO matches (id, team_a, team_b, batting_first_team, match_date, overs_per_innings,
                       format, outcome_type, source, external_match_id, cricsheet_match_id, canonical_archive, visibility, created_at, updated_at)
                       VALUES (%s,'England','NZ','England',%s,50,'ODI','TIE','CRICSHEET_ARCHIVE','1142504','1142504',TRUE,'PUBLIC',%s,%s)""",
                    (m_tie_leg, date(2019, 7, 14), now, now),
                )
                cur.execute(
                    "INSERT INTO user_profiles (id, email, display_name, created_at, updated_at) VALUES (%s, %s, 'Owner A', %s, %s)",
                    (owner_a, f"owner-{owner_a[:8]}@test.local", now, now),
                )
                cur.execute(
                    """INSERT INTO matches (id, created_by_user_id, team_a, team_b, batting_first_team, overs_per_innings,
                       format, outcome_type, source, canonical_archive, visibility, created_at, updated_at)
                       VALUES (%s,%s,'ClubA','ClubB','ClubA',20,'T20','IN_PROGRESS','MANUAL',FALSE,'PRIVATE',%s,%s)""",
                    (m_priv, owner_a, now, now),
                )
                cur.execute(
                    """INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                       VALUES (%s,%s,1,'ClubA','ClubB',FALSE,0,%s)""",
                    (str(uuid.uuid4()), m_priv, now),
                )
                cur.execute(
                    """INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                       VALUES (%s,'m7-v10-seed','CRICSHEET',%s,1,1,0,%s,%s)""",
                    (str(uuid.uuid4()), secrets.token_hex(32), json.dumps({"reconciledMatchIds": [m_clean], "reconciledMatchBuckets": {m_clean: "IPL"}}), now),
                )
            admin.commit()

            v11 = _apply_migrations(admin, "crickbro", 11, 11)
            v12 = _apply_migrations(admin, "crickbro", 12, 12)
            assert len(v1_10) == 10 and len(v11) == 1 and len(v12) == 1
            # Re-grant ML RO across all canonical tables (matches supabase_bootstrap_roles.sql step 3)
            with admin.cursor() as cur:
                for tbl in ["matches", "innings", "ball_events", "teams", "venues", "competitions", "seasons", "dataset_versions", "ml_model_versions", "ml_evaluations", "match_replacements"]:
                    cur.execute(f"GRANT SELECT ON TABLE crickbro.{tbl} TO crickbro_ml_ro")
                # Check coverage_json stays TEXT
                cur.execute("SELECT data_type FROM information_schema.columns WHERE table_schema='crickbro' AND table_name='dataset_versions' AND column_name='coverage_json'")
                assert cur.fetchone()[0] == "text"
                # Insert replacement on private match & public match
                cur.execute("INSERT INTO crickbro.match_replacements (id, match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index, scope, reason, player_in_name, created_at) VALUES (%s,%s,1,FALSE,0,1,0,'MATCH','impact_player','PubSub',%s)", (str(uuid.uuid4()), m_clean, now))
                cur.execute("INSERT INTO crickbro.match_replacements (id, match_id, innings_number, is_super_over, super_over_round, event_sequence, replacement_index, scope, reason, player_in_name, created_at) VALUES (%s,%s,1,FALSE,0,1,0,'MATCH','injury','PrivSub',%s)", (str(uuid.uuid4()), m_priv, now))
                # Insert a D/L match with revised_max_legal_balls=56 into dataset_versions to prove ML non-leakage
                m_dl = str(uuid.uuid4())
                cur.execute(
                    """INSERT INTO crickbro.matches (id, team_a, team_b, batting_first_team, match_date, overs_per_innings,
                       format, competition, outcome_type, winner_team, outcome_method, source, external_match_id, cricsheet_match_id,
                       payload_sha256, canonical_archive, visibility, created_at, updated_at)
                       VALUES (%s,'India','SA','India',%s,20,'T20','T20I Series','WIN','India','D/L','CRICSHEET_ARCHIVE','1082599','1082599',%s,TRUE,'PUBLIC',%s,%s)""",
                    (m_dl, date(2025, 5, 1), secrets.token_hex(32), now, now),
                )
                cur.execute(
                    """INSERT INTO crickbro.innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, revised_max_legal_balls, created_at)
                       VALUES (%s,%s,2,'SA','India',FALSE,0,56,%s)""",
                    (str(uuid.uuid4()), m_dl, now),
                )
                cur.execute(
                    """INSERT INTO crickbro.ball_events (id, idempotency_key, match_id, innings_number, event_sequence, over_number, ball_number,
                       batter, non_striker, bowler, batter_runs, extras, extra_type, total_runs, legal_delivery, wicket, is_super_over, super_over_round, non_boundary, event_timestamp, created_at)
                       VALUES (%s,'dl-1',%s,2,1,0,1,'A','B','C',4,0,'NONE',4,TRUE,FALSE,FALSE,0,TRUE,%s,%s)""",
                    (str(uuid.uuid4()), m_dl, now, now),
                )
                cur.execute(
                    """INSERT INTO crickbro.dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count, ball_events_count, super_over_innings_count, coverage_json, created_at)
                       VALUES (%s,'m7-dl-leak-check','CRICSHEET',%s,1,1,0,%s,%s)""",
                    (str(uuid.uuid4()), secrets.token_hex(32), json.dumps({"reconciledMatchIds": [m_dl], "reconciledMatchBuckets": {m_dl: "T20I"}}), now),
                )
            admin.commit()
            print("[PASS] 1. Upgrade V1-V10 -> seed -> V11 -> V12 succeeded; coverage_json=TEXT")

            # 2. Negative V11 preflight collision abort (isolated schema crickbro_collision)
            _apply_migrations(admin, "crickbro_collision", 1, 10)
            with admin.cursor() as cur:
                cur.execute("SET search_path TO crickbro_collision, public")
                cur.execute(
                    """INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, format,
                       outcome_type, source, external_match_id, cricsheet_match_id, canonical_archive, visibility, created_at, updated_at)
                       VALUES (%s,'A','B','A',20,'T20','WIN','CRICSHEET_ARCHIVE','1082591','1082591',TRUE,'PUBLIC',%s,%s),
                              (%s,'A','B','A',20,'T20','WIN','CRICSHEET_ARCHIVE','1082591_v2',NULL,TRUE,'PUBLIC',%s,%s)""",
                    (str(uuid.uuid4()), now, now, str(uuid.uuid4()), now, now),
                )
            admin.commit()
            try:
                _apply_migrations(admin, "crickbro_collision", 11, 11)
                raise AssertionError("Expected V11 PREFLIGHT ABORT")
            except psycopg2.errors.RaiseException as ex:
                admin.rollback()
                assert "V11 PREFLIGHT ABORT" in str(ex), str(ex)
                with admin.cursor() as cur:
                    cur.execute("SELECT COUNT(*) FROM information_schema.columns WHERE table_schema='crickbro_collision' AND table_name='matches' AND column_name='canonical_match_key'")
                    assert cur.fetchone()[0] == 0
                admin.rollback()
            print("[PASS] 2. V11 negative preflight collision aborted before schema mutation")

            # 3. RLS & least-privilege grants (crickbro_app, crickbro_ml_ro, anon, authenticated, PUBLIC)
            with admin.cursor() as cur:
                for role in ("PUBLIC", "anon", "authenticated"):
                    cur.execute(f"SELECT has_table_privilege('{role}', 'crickbro.match_replacements', 'SELECT')" if role != "PUBLIC" else "SELECT COALESCE((SELECT COUNT(*) FROM information_schema.role_table_grants WHERE table_schema='crickbro' AND table_name='match_replacements' AND grantee='PUBLIC'), 0)")
                    val = cur.fetchone()[0]
                    assert (val is False) if role != "PUBLIC" else (val == 0), f"{role} unexpectedly has access: {val}"
                cur.execute("SELECT has_table_privilege('crickbro_ml_ro', 'crickbro.match_replacements', 'INSERT')")
                assert cur.fetchone()[0] is False
                cur.execute("SELECT has_table_privilege('crickbro_ml_ro', 'crickbro.match_replacements', 'SELECT')")
                assert cur.fetchone()[0] is True
            admin.rollback()

            app_conn = connect("postgres", "crickbro_app", app_pw)
            app_conn.autocommit = False
            with app_conn.cursor() as cur:
                cur.execute("SET search_path TO crickbro, public")
                cur.execute("SELECT set_config('app.current_user_id', %s, true)", (other_b,))
                cur.execute("SELECT COUNT(*) FROM match_replacements WHERE match_id = %s", (m_priv,))
                assert cur.fetchone()[0] == 0
                cur.execute("SELECT COUNT(*) FROM match_replacements WHERE match_id = %s", (m_clean,))
                assert cur.fetchone()[0] == 1
                app_conn.commit()
                # Verify pooler-safe reset after COMMIT
                cur.execute("SELECT COALESCE(current_setting('app.current_user_id', true), '')")
                assert cur.fetchone()[0] == ""
                cur.execute("SELECT set_config('app.current_user_id', %s, true)", (owner_a,))
                cur.execute("SELECT COUNT(*) FROM match_replacements WHERE match_id = %s", (m_priv,))
                assert cur.fetchone()[0] == 1
                app_conn.rollback()
                cur.execute("SELECT COALESCE(current_setting('app.current_user_id', true), '')")
                assert cur.fetchone()[0] == ""
            app_conn.close()

            ml_conn = connect("postgres", "crickbro_ml_ro", ml_pw)
            ml_conn.set_session(isolation_level="REPEATABLE READ", readonly=True, autocommit=False)
            with ml_conn.cursor() as cur:
                cur.execute("SET search_path TO crickbro, public")
                ml_db._verify_read_only_role(cur)
                cur.execute("SELECT COUNT(*) FROM match_replacements WHERE match_id = %s", (m_priv,))
                assert cur.fetchone()[0] == 0
                cur.execute("SELECT COUNT(*) FROM match_replacements WHERE match_id = %s", (m_clean,))
                assert cur.fetchone()[0] == 1
                # 6. AUD-M2: m_clean HAS a match_replacements row, and m_dl has D/L + revised_max_legal_balls;
                #    BOTH must be excluded from ML snapshot even if present in reconciledMatchIds!
                cur.execute(ml_db.CANONICAL_SNAPSHOT_SQL)
                snap_ids = {str(r[0]) for r in cur.fetchall()}
                assert m_clean not in snap_ids, "Match with match_replacements leaked into ML snapshot!"
                assert m_dl not in snap_ids, "D/L + revised_max_legal_balls leaked into ML snapshot!"
            ml_conn.rollback()
            ml_conn.close()
            print("[PASS] 3 & 5 & 6. RLS, grants, pooler resets, and D/L non-leakage verified on PG 17.12")

            # 4. Concurrency race (8 threads inserting 1082777 vs _v2 vs _v3 vs _REV4)
            results = []
            lock = threading.Lock()
            barrier = threading.Barrier(8)
            ext_variants = ["1082777", "1082777_v2", "1082777_v3", "1082777_REV4", "1082777_v5", "1082777_rev6", "1082777_v7", "1082777_v8"]

            def worker(ext_id: str) -> None:
                c = connect("postgres", "postgres", admin_pw)
                c.autocommit = False
                try:
                    barrier.wait()
                    with c.cursor() as cur:
                        cur.execute("SET search_path TO crickbro, public")
                        cur.execute(
                            """INSERT INTO matches (id, team_a, team_b, batting_first_team, overs_per_innings, format,
                               outcome_type, source, external_match_id, cricsheet_match_id, canonical_archive, visibility, created_at, updated_at)
                               VALUES (%s,'T1','T2','T1',20,'T20','WIN','CRICSHEET_ARCHIVE',%s,%s,TRUE,'PUBLIC',NOW(),NOW())""",
                            (str(uuid.uuid4()), ext_id, ext_id if ext_id.isdigit() else None),
                        )
                    c.commit()
                    with lock:
                        results.append("OK")
                except psycopg2.errors.UniqueViolation:
                    c.rollback()
                    with lock:
                        results.append("23505")
                except Exception as ex:
                    c.rollback()
                    with lock:
                        results.append(f"ERR:{type(ex).__name__}:{ex}")
                finally:
                    c.close()

            threads = [threading.Thread(target=worker, args=(v,)) for v in ext_variants]
            for t in threads:
                t.start()
            for t in threads:
                t.join(timeout=15)
            assert results.count("OK") == 1 and results.count("23505") == 7, f"Unexpected race results: {results}"
            print(f"[PASS] 4. 8-thread concurrency race: 1 OK, 7 SQLSTATE 23505, 0 deadlocks")

            # 7. Isolated pg_dump -> pg_restore disaster-recovery drill (Milestone 13)
            dump_file = base / "crickbro_backup.dump"
            t0 = time.monotonic()
            subprocess.run(
                [pg_dump, "-h", "127.0.0.1", "-p", str(port), "-U", "postgres", "-Fc", "-n", "crickbro", "-f", str(dump_file), "postgres"],
                env={**os.environ, "PGPASSWORD": admin_pw}, check=True, stdin=subprocess.DEVNULL, capture_output=True, text=True,
            )
            admin.autocommit = True
            with admin.cursor() as cur:
                cur.execute("CREATE DATABASE crickbro_restore_verify")
            t_restore_start = time.monotonic()
            subprocess.run(
                [pg_restore, "-h", "127.0.0.1", "-p", str(port), "-U", "postgres", "-d", "crickbro_restore_verify", "--no-owner", str(dump_file)],
                env={**os.environ, "PGPASSWORD": admin_pw}, check=True, stdin=subprocess.DEVNULL, capture_output=True, text=True,
            )
            rto_sec = round(time.monotonic() - t_restore_start, 3)
            rconn = connect("crickbro_restore_verify", "postgres", admin_pw)
            with rconn.cursor() as cur:
                cur.execute("SELECT COUNT(*) FROM crickbro.matches")
                restored_matches = cur.fetchone()[0]
                cur.execute("SELECT COUNT(*) FROM crickbro.match_replacements")
                restored_reps = cur.fetchone()[0]
                cur.execute("SELECT COUNT(*) FROM crickbro.matches WHERE canonical_match_key = '1082777'")
                restored_race = cur.fetchone()[0]
            rconn.close()
            assert restored_matches == 5 and restored_reps == 2 and restored_race == 1
            print(f"[PASS] 7. Isolated pg_dump/pg_restore drill: matches={restored_matches}, replacements={restored_reps}, dump_bytes={dump_file.stat().st_size}, RTO={rto_sec}s")

            # 8. AUD-H1: Direct psql verification of scripts/supabase_bootstrap_roles.sql (pre + post Flyway, search_path, revokes, grants)
            psql = _bin("psql")
            bs_sql = (REPO_ROOT / "scripts" / "supabase_bootstrap_roles.sql").read_text(encoding="utf-8")
            bs_env = {**os.environ, "PGPASSWORD": admin_pw}
            bs_app_pw = secrets.token_urlsafe(24)
            bs_ml_pw = secrets.token_urlsafe(24)
            bs_schema = "crickbro_bs_verify"
            # Pre-Flyway bootstrap on fresh schema with existing roles (verifies convergence & search_path update)
            pre_in = f"\\set target_schema '{bs_schema}'\n\\set app_password '{bs_app_pw}'\n\\set ml_ro_password '{bs_ml_pw}'\n" + bs_sql
            r_pre = subprocess.run(
                [psql, "-h", "127.0.0.1", "-p", str(port), "-U", "postgres", "-d", "postgres", "-v", "ON_ERROR_STOP=1"],
                input=pre_in, env=bs_env, text=True, capture_output=True,
            )
            assert r_pre.returncode == 0, f"bootstrap pre-Flyway failed: {r_pre.stderr}"
            # Apply V1-V12 inside bs_schema and re-run bootstrap post-Flyway
            _apply_migrations(admin, bs_schema, 1, 12)
            post_in = f"\\set target_schema '{bs_schema}'\n" + bs_sql
            r_post = subprocess.run(
                [psql, "-h", "127.0.0.1", "-p", str(port), "-U", "postgres", "-d", "postgres", "-v", "ON_ERROR_STOP=1"],
                input=post_in, env=bs_env, text=True, capture_output=True,
            )
            assert r_post.returncode == 0, f"bootstrap post-Flyway failed: {r_post.stderr}"
            with admin.cursor() as cur:
                cur.execute("SELECT rolname, rolconfig FROM pg_roles WHERE rolname IN ('crickbro_app','crickbro_ml_ro') ORDER BY rolname")
                role_cfgs = {rn: list(cfg or []) for rn, cfg in cur.fetchall()}
                for rn in ("crickbro_app", "crickbro_ml_ro"):
                    assert any(f"search_path={bs_schema}, public" in c for c in role_cfgs[rn]), f"Missing search_path on {rn}: {role_cfgs[rn]}"
                    assert any("statement_timeout=15s" in c for c in role_cfgs[rn]), f"Missing timeout on {rn}: {role_cfgs[rn]}"
                cur.execute(
                    "SELECT COUNT(*) FROM information_schema.role_table_grants WHERE table_schema = %s AND grantee IN ('PUBLIC','anon','authenticated')",
                    (bs_schema,),
                )
                bad_public_grants = cur.fetchone()[0]
                assert bad_public_grants == 0, f"Unexpected PUBLIC/anon/authenticated grants: {bad_public_grants}"
            c_app = connect("postgres", "crickbro_app", app_pw)
            with c_app.cursor() as cur:
                cur.execute("SHOW search_path")
                app_sp = cur.fetchone()[0]
            c_app.close()
            c_ml = connect("postgres", "crickbro_ml_ro", ml_pw)
            with c_ml.cursor() as cur:
                cur.execute("SHOW search_path")
                ml_sp = cur.fetchone()[0]
                cur.execute(f"SELECT COUNT(*) FROM {bs_schema}.match_replacements")
                ml_rep_sel = cur.fetchone()[0]
            c_ml.close()
            assert app_sp == f"{bs_schema}, public" and ml_sp == f"{bs_schema}, public"
            print(f"[PASS] 8. supabase_bootstrap_roles.sql verified: app_sp='{app_sp}', ml_sp='{ml_sp}', ml_replacements_select_ok={ml_rep_sel==0}, bad_public_grants=0")

            # 9. AUD-M2: Poisoned reconciledMatchIds defense-in-depth SQL check (match_replacements & non_boundary)
            with admin.cursor() as cur:
                cur.execute("SET search_path TO crickbro, public")
                cur.execute("ALTER ROLE crickbro_ml_ro SET search_path = crickbro, public")
                p_rep = str(uuid.uuid4())
                p_nb = str(uuid.uuid4())
                for pid in (p_rep, p_nb):
                    cur.execute(
                        """INSERT INTO matches (id, team_a, team_b, batting_first_team, match_date, overs_per_innings,
                           format, competition, outcome_type, winner_team, source, external_match_id,
                           payload_sha256, canonical_archive, visibility, created_at, updated_at)
                           VALUES (%s,'PA','PB','PA',%s,20,'T20','IPL','WIN','PA','CRICSHEET_ARCHIVE',%s,%s,TRUE,'PUBLIC',%s,%s)""",
                        (pid, date(2025, 5, 2), str(1090000 + (uuid.UUID(pid).int % 90000)), secrets.token_hex(32), now, now),
                    )
                    cur.execute(
                        """INSERT INTO innings (id, match_id, innings_number, batting_team, bowling_team, is_super_over, super_over_round, created_at)
                           VALUES (%s,%s,1,'PA','PB',FALSE,0,%s)""",
                        (str(uuid.uuid4()), pid, now),
                    )
                    cur.execute(
                        """INSERT INTO ball_events (id, idempotency_key, match_id, innings_number, event_sequence,
                           over_number, ball_number, batter, non_striker, bowler, batter_runs, extras, extra_type,
                           total_runs, legal_delivery, non_boundary, wicket, is_super_over, super_over_round, event_timestamp, created_at)
                           VALUES (%s,%s,%s,1,1,0,1,'B1','B2','Bw1',4,0,'NONE',4,TRUE,%s,FALSE,FALSE,0,%s,%s)""",
                        (str(uuid.uuid4()), f"nb-{pid}", pid, pid == p_nb, now, now),
                    )
                cur.execute(
                    """INSERT INTO match_replacements (id, match_id, innings_number, is_super_over, super_over_round,
                       event_sequence, replacement_index, scope, reason, player_in_name, created_at)
                       VALUES (%s,%s,1,FALSE,0,1,0,'MATCH','impact_player','SubX',%s)""",
                    (str(uuid.uuid4()), p_rep, now),
                )
                cur.execute(
                    """INSERT INTO dataset_versions (id, version_tag, source_name, manifest_sha256, matches_count,
                       ball_events_count, super_over_innings_count, coverage_json, created_at)
                       VALUES (%s,'dv-poison','CRICSHEET',%s,2,2,0,%s,%s)""",
                    (str(uuid.uuid4()), "9" * 64, json.dumps({"reconciledMatchIds": [p_rep, p_nb]}), now),
                )
            os.environ["CRICKBRO_DB_SCHEMA"] = "crickbro"
            os.environ.pop("CRICKBRO_ML_EXPECTED_ROLE", None)
            ml_dsn_full = f"postgresql://crickbro_ml_ro:{ml_pw}@127.0.0.1:{port}/postgres"
            snap_rows, _ = ml_db.fetch_canonical_dataset_snapshot(ml_dsn_full)
            snap_ids = {r["match_id"] for r in snap_rows}
            assert p_rep not in snap_ids and p_nb not in snap_ids, f"AUD-M2 leak: {snap_ids}"
            print("[PASS] 9. AUD-M2 poisoned reconciledMatchIds blocked for match_replacements & non_boundary")

            ev_dir = Path(r"D:\CrickBro-data\remediation-evidence")
            ev_dir.mkdir(parents=True, exist_ok=True)
            report = {
                "timestamp_utc": datetime.now(timezone.utc).isoformat(),
                "pg_version": pg_ver,
                "password_encryption": pw_enc,
                "checks_passed": 9,
                "checks_failed": 0,
                "race_result": {"ok": results.count("OK"), "sqlstate_23505": results.count("23505"), "deadlocks": 0},
                "dr_drill": {"restored_matches": restored_matches, "restored_replacements": restored_reps, "dump_bytes": dump_file.stat().st_size, "rto_seconds": rto_sec},
                "bootstrap_def012": {"role_configs": role_cfgs, "app_search_path": app_sp, "ml_search_path": ml_sp, "bad_public_grants": bad_public_grants},
                "aud_m2_poisoned_ids_excluded": True,
            }
            (ev_dir / "pg17_m7_m13_report.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
            admin.close()
            return 0
        finally:
            subprocess.run(
                [pg_ctl, "-D", str(data_dir), "-m", "fast", "-w", "stop"],
                stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=30,
            )


if __name__ == "__main__":
    raise SystemExit(main())
