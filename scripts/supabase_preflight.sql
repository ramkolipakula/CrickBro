-- CrickBro Live Supabase / PostgreSQL Security Preflight (READ-ONLY)
-- Executes zero DDL/DML/GRANT/ALTER mutations. Raises an exception on any failed security gate.
-- Default target schema: crickbro (override with psql -v target_schema=crickbro)

\if :{?target_schema}
\else
\set target_schema 'crickbro'
\endif

SELECT set_config('crickbro.preflight_schema', :'target_schema', false);

-- 1. Flyway migration history V1-V10 check
SELECT
    installed_rank,
    version,
    description,
    type,
    checksum,
    success
FROM :target_schema.flyway_schema_history
WHERE version IN ('1', '2', '3', '4', '5', '6', '7', '8', '9', '10')
ORDER BY installed_rank;

SELECT
    COUNT(*) FILTER (WHERE success = TRUE AND version IN ('1','2','3','4','5','6','7','8','9','10')) AS applied_v1_to_v10_count,
    COUNT(*) FILTER (WHERE success = FALSE) AS failed_migrations_count
FROM :target_schema.flyway_schema_history;

-- 2. Runtime role security check (crickbro_app MUST be NOSUPERUSER NOBYPASSRLS)
SELECT
    rolname,
    rolsuper,
    rolinherit,
    rolcreaterole,
    rolcreatedb,
    rolcanlogin,
    rolreplication,
    rolbypassrls,
    pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'USAGE') AS has_schema_usage,
    pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'CREATE') AS has_schema_create,
    CASE
        WHEN rolname = 'crickbro_app'
             AND NOT rolsuper
             AND NOT rolcreaterole
             AND NOT rolcreatedb
             AND NOT rolreplication
             AND NOT rolbypassrls
             AND rolcanlogin
             AND pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'USAGE')
             AND NOT pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'CREATE')
        THEN 'PASS'
        ELSE 'FAIL'
    END AS role_gate
FROM pg_roles
WHERE rolname = 'crickbro_app';

-- 2b. Runtime role table privilege hygiene (forbidden TRUNCATE/TRIGGER/REFERENCES)
SELECT
    grantee,
    table_name,
    privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = :'target_schema'
  AND grantee = 'crickbro_app'
  AND privilege_type IN ('TRUNCATE', 'REFERENCES', 'TRIGGER')
ORDER BY table_name, privilege_type;

-- 3. Read-only ML role check (crickbro_ml_ro)
WITH ml_role AS (
    SELECT
        r.rolname,
        r.rolsuper,
        r.rolbypassrls,
        r.rolcreatedb,
        r.rolcreaterole
    FROM pg_roles r
    WHERE r.rolname = 'crickbro_ml_ro'
)
SELECT
    COALESCE(m.rolname, 'crickbro_ml_ro') AS rolname,
    CASE WHEN m.rolname IS NULL THEN 'NOT_PROVISIONED' ELSE 'PROVISIONED' END AS provisioning_status,
    COALESCE(m.rolsuper, TRUE) AS rolsuper,
    COALESCE(m.rolbypassrls, TRUE) AS rolbypassrls,
    COALESCE(pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'USAGE'), FALSE) AS has_schema_usage,
    (
        SELECT COUNT(*)
        FROM information_schema.role_table_grants p
        WHERE p.grantee = 'crickbro_ml_ro'
          AND p.table_schema = :'target_schema'
          AND p.privilege_type = 'SELECT'
          AND p.table_name IN ('matches', 'innings', 'ball_events')
    ) AS required_select_count,
    (
        SELECT COUNT(*)
        FROM information_schema.role_table_grants p
        WHERE p.grantee = 'crickbro_ml_ro'
          AND p.table_schema = :'target_schema'
          AND p.privilege_type IN ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER')
    ) AS write_privilege_count,
    CASE
        WHEN m.rolname IS NULL THEN 'NOT_PROVISIONED'
        WHEN NOT m.rolsuper
             AND NOT m.rolbypassrls
             AND NOT m.rolcreatedb
             AND NOT m.rolcreaterole
             AND pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'USAGE')
             AND (
                 SELECT COUNT(*)
                 FROM information_schema.role_table_grants p
                 WHERE p.grantee = 'crickbro_ml_ro'
                   AND p.table_schema = :'target_schema'
                   AND p.privilege_type = 'SELECT'
                   AND p.table_name IN ('matches', 'innings', 'ball_events')
             ) = 3
             AND (
                 SELECT COUNT(*)
                 FROM information_schema.role_table_grants p
                 WHERE p.grantee = 'crickbro_ml_ro'
                   AND p.table_schema = :'target_schema'
                   AND p.privilege_type IN ('INSERT', 'UPDATE', 'DELETE', 'TRUNCATE', 'REFERENCES', 'TRIGGER')
             ) = 0
        THEN 'PASS'
        ELSE 'FAIL'
    END AS ml_role_gate
FROM (SELECT 1) dummy
LEFT JOIN ml_role m ON TRUE;

-- 4. RLS ENABLE + FORCE ROW LEVEL SECURITY check across all V5-V10 protected tables
WITH expected_rls_tables(table_name) AS (
    VALUES
        ('user_profiles'),
        ('creator_follows'),
        ('user_preferences'),
        ('ai_conversations'),
        ('ai_messages'),
        ('reel_user_states'),
        ('fan_connect_reports'),
        ('reels'),
        ('matches'),
        ('innings'),
        ('ball_events'),
        ('replay_sessions'),
        ('teams'),
        ('venues'),
        ('competitions'),
        ('seasons'),
        ('dataset_versions'),
        ('ingestion_jobs'),
        ('ml_model_versions'),
        ('ml_evaluations'),
        ('ml_predictions'),
        ('saved_matches'),
        ('saved_players'),
        ('user_notifications')
)
SELECT
    e.table_name,
    COALESCE(t.rowsecurity, FALSE) AS rls_enabled,
    COALESCE(c.relforcerowsecurity, FALSE) AS rls_forced,
    CASE
        WHEN COALESCE(t.rowsecurity, FALSE) AND COALESCE(c.relforcerowsecurity, FALSE) THEN 'PASS'
        ELSE 'FAIL'
    END AS rls_gate
FROM expected_rls_tables e
LEFT JOIN pg_tables t
    ON t.schemaname = :'target_schema'
   AND t.tablename = e.table_name
LEFT JOIN pg_namespace n
    ON n.nspname = :'target_schema'
LEFT JOIN pg_class c
    ON c.relnamespace = n.oid
   AND c.relname = e.table_name
   AND c.relkind = 'r'
ORDER BY e.table_name;

-- 5. PostgREST anon/authenticated/PUBLIC lockdown check (expected 0 privileges)
SELECT
    grantee,
    table_schema,
    table_name,
    privilege_type
FROM information_schema.role_table_grants
WHERE table_schema = :'target_schema'
  AND grantee IN ('anon', 'authenticated', 'PUBLIC')
ORDER BY grantee, table_name, privilege_type;

SELECT
    nspname AS schema_name,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon')
         THEN pg_catalog.has_schema_privilege('anon', nspname, 'USAGE')
         ELSE FALSE END AS anon_usage,
    CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated')
         THEN pg_catalog.has_schema_privilege('authenticated', nspname, 'USAGE')
         ELSE FALSE END AS authenticated_usage
FROM pg_namespace
WHERE nspname = :'target_schema';

-- 6. Verify crickbro_app does NOT own tables in target_schema
SELECT
    tablename,
    tableowner
FROM pg_tables
WHERE schemaname = :'target_schema'
  AND tableowner = 'crickbro_app'
ORDER BY tablename;

-- 7. Fail-closed assertions (read-only checks; raises exception on any security gate failure)
DO $$
DECLARE
    v_schema TEXT := COALESCE(NULLIF(current_setting('crickbro.preflight_schema', TRUE), ''), 'crickbro');
    v_applied INT;
    v_failed INT;
    v_app_ok BOOLEAN;
    v_app_bad_privs INT;
    v_app_v1_v5_v10_count INT;
    v_app_v6_v7_count INT;
    v_app_v6_v7_delete_count INT;
    v_seq_missing INT;
    v_restricted_owned INT;
    v_unexpected_memberships INT;
    v_ml_exists BOOLEAN;
    v_ml_ok BOOLEAN;
    v_ml_select_count INT;
    v_ml_write_count INT;
    v_rls_fail_count INT;
    v_forbidden_grants INT;
    v_anon_usage BOOLEAN := FALSE;
    v_auth_usage BOOLEAN := FALSE;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = v_schema) THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: target schema % does not exist', v_schema;
    END IF;

    EXECUTE format(
        'SELECT COUNT(*) FILTER (WHERE success = TRUE AND version IN (''1'',''2'',''3'',''4'',''5'',''6'',''7'',''8'',''9'',''10'')), COUNT(*) FILTER (WHERE success = FALSE) FROM %I.flyway_schema_history',
        v_schema
    ) INTO v_applied, v_failed;

    IF v_applied <> 10 OR v_failed <> 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: Flyway V1-V10 check failed (applied=%, failed=%)', v_applied, v_failed;
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = 'crickbro_app'
          AND NOT rolsuper AND NOT rolcreaterole AND NOT rolcreatedb
          AND NOT rolreplication AND NOT rolbypassrls AND rolcanlogin
    ) INTO v_app_ok;

    IF NOT v_app_ok
       OR NOT pg_catalog.has_schema_privilege('crickbro_app', v_schema, 'USAGE')
       OR pg_catalog.has_schema_privilege('crickbro_app', v_schema, 'CREATE') THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app missing or violates NOSUPERUSER/NOBYPASSRLS/USAGE/no-CREATE in schema %', v_schema;
    END IF;

    -- Effective forbidden table privileges (catches both direct and inherited grants)
    SELECT COUNT(*) INTO v_app_bad_privs
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = v_schema
      AND c.relkind = 'r'
      AND pg_catalog.has_table_privilege('crickbro_app', c.oid, 'TRUNCATE, REFERENCES, TRIGGER');
    IF v_app_bad_privs > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app has % forbidden TRUNCATE/REFERENCES/TRIGGER privileges', v_app_bad_privs;
    END IF;

    -- V1-V5 and V10 (20 tables): require SELECT, INSERT, UPDATE, DELETE (80 table-privilege pairs)
    WITH v1_v5_v10_tables(table_name) AS (
        VALUES
            ('matches'), ('innings'), ('ball_events'), ('replay_sessions'),
            ('players'), ('player_aliases'), ('player_matchup_stats'), ('historical_tactical_events'),
            ('reels'), ('reel_comments'), ('reel_user_states'), ('ai_conversations'),
            ('ai_messages'), ('fan_connect_reports'), ('user_preferences'),
            ('user_profiles'), ('creator_follows'),
            ('saved_matches'), ('saved_players'), ('user_notifications')
    )
    SELECT COUNT(*) INTO v_app_v1_v5_v10_count
    FROM v1_v5_v10_tables t
    JOIN information_schema.role_table_grants g
      ON g.table_schema = v_schema
     AND g.grantee = 'crickbro_app'
     AND g.table_name = t.table_name
     AND g.privilege_type IN ('SELECT', 'INSERT', 'UPDATE', 'DELETE');
    IF v_app_v1_v5_v10_count <> 80 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app missing required SELECT/INSERT/UPDATE/DELETE on V1-V5/V10 tables (found %/80)', v_app_v1_v5_v10_count;
    END IF;

    -- V6 and V7 (9 tables): require SELECT, INSERT, UPDATE (27 table-privilege pairs) and reject unexpected DELETE
    WITH v6_v7_tables(table_name) AS (
        VALUES
            ('teams'), ('venues'), ('competitions'), ('seasons'), ('dataset_versions'), ('ingestion_jobs'),
            ('ml_model_versions'), ('ml_evaluations'), ('ml_predictions')
    )
    SELECT COUNT(*) INTO v_app_v6_v7_count
    FROM v6_v7_tables t
    JOIN information_schema.role_table_grants g
      ON g.table_schema = v_schema
     AND g.grantee = 'crickbro_app'
     AND g.table_name = t.table_name
     AND g.privilege_type IN ('SELECT', 'INSERT', 'UPDATE');
    IF v_app_v6_v7_count <> 27 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app missing required SELECT/INSERT/UPDATE on V6/V7 tables (found %/27)', v_app_v6_v7_count;
    END IF;

    WITH v6_v7_tables(table_name) AS (
        VALUES
            ('teams'), ('venues'), ('competitions'), ('seasons'), ('dataset_versions'), ('ingestion_jobs'),
            ('ml_model_versions'), ('ml_evaluations'), ('ml_predictions')
    )
    SELECT COUNT(*) INTO v_app_v6_v7_delete_count
    FROM v6_v7_tables t
    WHERE pg_catalog.has_table_privilege('crickbro_app', format('%I.%I', v_schema, t.table_name), 'DELETE');
    IF v_app_v6_v7_delete_count > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app has % unexpected DELETE grant(s) on V6/V7 tables', v_app_v6_v7_delete_count;
    END IF;

    -- Sequence USAGE and SELECT
    SELECT COUNT(*) INTO v_seq_missing
    FROM information_schema.sequences s
    WHERE s.sequence_schema = v_schema
      AND NOT (
          pg_catalog.has_sequence_privilege('crickbro_app', format('%I.%I', s.sequence_schema, s.sequence_name), 'USAGE')
          AND pg_catalog.has_sequence_privilege('crickbro_app', format('%I.%I', s.sequence_schema, s.sequence_name), 'SELECT')
      );
    IF v_seq_missing > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app missing USAGE/SELECT on % sequence(s) in schema %', v_seq_missing, v_schema;
    END IF;

    -- EXECUTE on current_app_user_id()
    IF NOT pg_catalog.has_function_privilege('crickbro_app', format('%I.current_app_user_id()', v_schema), 'EXECUTE') THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app missing EXECUTE on %.current_app_user_id()', v_schema;
    END IF;

    -- Ownership check: neither crickbro_app nor crickbro_ml_ro may own tables, sequences, or functions in v_schema
    SELECT (
        (SELECT COUNT(*) FROM pg_tables WHERE schemaname = v_schema AND tableowner IN ('crickbro_app', 'crickbro_ml_ro'))
        + (SELECT COUNT(*) FROM pg_sequences WHERE schemaname = v_schema AND sequenceowner IN ('crickbro_app', 'crickbro_ml_ro'))
        + (SELECT COUNT(*)
           FROM pg_proc p
           JOIN pg_namespace n ON n.oid = p.pronamespace
           JOIN pg_roles r ON r.oid = p.proowner
           WHERE n.nspname = v_schema AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro'))
    ) INTO v_restricted_owned;
    IF v_restricted_owned > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: restricted role owns % object(s) in schema %', v_restricted_owned, v_schema;
    END IF;

    -- Nested role membership check via pg_auth_members (rejects pg_read_all_data, pg_write_all_data, cross-membership, etc.)
    WITH RECURSIVE role_tree AS (
        SELECT m.roleid, m.member
        FROM pg_auth_members m
        JOIN pg_roles r ON r.oid = m.member
        WHERE r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
        UNION ALL
        SELECT m.roleid, m.member
        FROM pg_auth_members m
        JOIN role_tree rt ON m.member = rt.roleid
    )
    SELECT COUNT(*) INTO v_unexpected_memberships FROM role_tree;
    IF v_unexpected_memberships > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_app or crickbro_ml_ro has % unexpected role membership(s) in pg_auth_members', v_unexpected_memberships;
    END IF;

    SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') INTO v_ml_exists;
    IF NOT v_ml_exists THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_ml_ro is NOT_PROVISIONED';
    END IF;

    SELECT EXISTS (
        SELECT 1 FROM pg_roles
        WHERE rolname = 'crickbro_ml_ro'
          AND NOT rolsuper AND NOT rolbypassrls AND NOT rolcreatedb AND NOT rolcreaterole
    ) INTO v_ml_ok;
    IF NOT v_ml_ok
       OR NOT pg_catalog.has_schema_privilege('crickbro_ml_ro', v_schema, 'USAGE')
       OR pg_catalog.has_schema_privilege('crickbro_ml_ro', v_schema, 'CREATE') THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_ml_ro violates NOSUPERUSER/NOBYPASSRLS/USAGE/no-CREATE';
    END IF;

    SELECT COUNT(*) INTO v_ml_select_count
    FROM (VALUES ('matches'), ('innings'), ('ball_events')) AS req(table_name)
    WHERE pg_catalog.has_table_privilege('crickbro_ml_ro', format('%I.%I', v_schema, req.table_name), 'SELECT');
    IF v_ml_select_count <> 3 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_ml_ro missing SELECT on matches/innings/ball_events (found %/3)', v_ml_select_count;
    END IF;

    SELECT COUNT(*) INTO v_ml_write_count
    FROM pg_class c
    JOIN pg_namespace n ON n.oid = c.relnamespace
    WHERE n.nspname = v_schema
      AND c.relkind = 'r'
      AND pg_catalog.has_table_privilege('crickbro_ml_ro', c.oid, 'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER');
    IF v_ml_write_count > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_ml_ro has % write/DDL privileges', v_ml_write_count;
    END IF;

    WITH expected_rls_tables(table_name) AS (
        VALUES
            ('user_profiles'), ('creator_follows'), ('user_preferences'), ('ai_conversations'),
            ('ai_messages'), ('reel_user_states'), ('fan_connect_reports'), ('reels'),
            ('matches'), ('innings'), ('ball_events'), ('replay_sessions'),
            ('teams'), ('venues'), ('competitions'), ('seasons'),
            ('dataset_versions'), ('ingestion_jobs'), ('ml_model_versions'), ('ml_evaluations'),
            ('ml_predictions'), ('saved_matches'), ('saved_players'), ('user_notifications')
    )
    SELECT COUNT(*) INTO v_rls_fail_count
    FROM expected_rls_tables e
    LEFT JOIN pg_tables t ON t.schemaname = v_schema AND t.tablename = e.table_name
    LEFT JOIN pg_namespace n ON n.nspname = v_schema
    LEFT JOIN pg_class c ON c.relnamespace = n.oid AND c.relname = e.table_name AND c.relkind = 'r'
    WHERE NOT (COALESCE(t.rowsecurity, FALSE) AND COALESCE(c.relforcerowsecurity, FALSE));

    IF v_rls_fail_count > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: % table(s) missing ENABLE or FORCE ROW LEVEL SECURITY in schema %', v_rls_fail_count, v_schema;
    END IF;

    SELECT COUNT(*) INTO v_forbidden_grants
    FROM information_schema.role_table_grants
    WHERE table_schema = v_schema
      AND grantee IN ('anon', 'authenticated', 'PUBLIC');
    IF v_forbidden_grants > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: found % forbidden table grant(s) for anon/authenticated/PUBLIC in schema %', v_forbidden_grants, v_schema;
    END IF;

    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        v_anon_usage := pg_catalog.has_schema_privilege('anon', v_schema, 'USAGE');
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        v_auth_usage := pg_catalog.has_schema_privilege('authenticated', v_schema, 'USAGE');
    END IF;
    IF v_anon_usage OR v_auth_usage THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: anon (%) or authenticated (%) retains USAGE on schema %', v_anon_usage, v_auth_usage, v_schema;
    END IF;
END
$$;
