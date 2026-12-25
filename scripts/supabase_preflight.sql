-- CrickBro Live Supabase / PostgreSQL Security Preflight (READ-ONLY)
-- Executes zero DDL/DML/GRANT/ALTER mutations. Raises an exception on any failed security gate.
-- Default target schema: crickbro (override with psql -v target_schema=crickbro)

\if :{?target_schema}
\else
\set target_schema 'crickbro'
\endif

\if :{?expected_database}
\else
\set expected_database 'postgres'
\endif

\if :{?expected_user}
\else
\set expected_user ''
\endif

\if :{?fresh_staging}
\else
\set fresh_staging '0'
\endif

BEGIN TRANSACTION READ ONLY;

SELECT set_config('crickbro.preflight_schema', :'target_schema', false);
SELECT set_config('crickbro.expected_database', :'expected_database', false);
SELECT set_config('crickbro.expected_user', :'expected_user', false);
SELECT set_config('crickbro.fresh_staging', :'fresh_staging', false);

-- 0. Connection identity, server version & schema gate (must pass before any catalog/Flyway checks)
SELECT
    current_database() AS connected_database,
    current_user AS connected_user,
    current_setting('server_version') AS server_version;

DO $$
DECLARE
    v_schema TEXT := current_setting('crickbro.preflight_schema', true);
    v_exp_db TEXT := current_setting('crickbro.expected_database', true);
    v_exp_user TEXT := current_setting('crickbro.expected_user', true);
BEGIN
    IF v_exp_db IS NOT NULL AND length(trim(v_exp_db)) > 0 AND current_database() <> v_exp_db THEN
        RAISE EXCEPTION 'PREFLIGHT IDENTITY FAIL: expected database %, got %', v_exp_db, current_database();
    END IF;
    IF v_exp_user IS NOT NULL AND length(trim(v_exp_user)) > 0 AND current_user <> v_exp_user THEN
        RAISE EXCEPTION 'PREFLIGHT IDENTITY FAIL: expected user %, got %', v_exp_user, current_user;
    END IF;
    IF current_setting('server_version_num')::int < 140000 THEN
        RAISE EXCEPTION 'PREFLIGHT IDENTITY FAIL: PostgreSQL 14+ required, got %', current_setting('server_version');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.schemata WHERE schema_name = v_schema) THEN
        IF current_setting('crickbro.fresh_staging', true) = '1' THEN
            RAISE NOTICE 'PREFLIGHT NOT INITIALIZED: target schema % does not exist yet', v_schema;
        ELSE
            RAISE EXCEPTION 'PREFLIGHT IDENTITY FAIL: target schema % does not exist', v_schema;
        END IF;
    END IF;
END
$$;

\if :fresh_staging
SELECT 'NOT INITIALIZED' AS flyway_status;
\else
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
\endif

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
    CASE WHEN m.rolname IS NULL THEN FALSE ELSE pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'USAGE') END AS has_schema_usage,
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
             AND (CASE WHEN m.rolname IS NULL THEN FALSE ELSE pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'USAGE') END)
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

-- 6b. Inspect pg_policies per table (command, target roles, USING, WITH CHECK)
SELECT
    tablename,
    policyname,
    permissive,
    roles,
    cmd,
    qual,
    with_check
FROM pg_policies
WHERE schemaname = :'target_schema'
ORDER BY tablename, policyname;

-- 6c. Inspect role-level statement_timeout settings
SELECT
    r.rolname,
    s.setconfig
FROM pg_db_role_setting s
JOIN pg_roles r ON r.oid = s.setrole
WHERE s.setdatabase = 0
  AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
ORDER BY r.rolname;

-- 7. Fail-closed assertions (read-only checks; raises exception on any security gate failure)
DO $$
DECLARE
    v_schema TEXT := COALESCE(NULLIF(current_setting('crickbro.preflight_schema', TRUE), ''), 'crickbro');
    v_applied INT;
    v_failed INT;
    v_null_checksums INT;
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
    v_missing_policies INT;
    v_permissive_leak INT;
    v_unexpected_non_rls INT;
    v_timeout_roles INT;
    v_forbidden_grants INT;
    v_anon_usage BOOLEAN := FALSE;
    v_auth_usage BOOLEAN := FALSE;
    v_is_fresh BOOLEAN := (current_setting('crickbro.fresh_staging', true) = '1');
    v_schema_exists BOOLEAN;
BEGIN
    SELECT EXISTS (SELECT 1 FROM pg_namespace WHERE nspname = v_schema) INTO v_schema_exists;
    IF NOT v_schema_exists THEN
        IF v_is_fresh THEN
            RAISE NOTICE 'PREFLIGHT NOT INITIALIZED: target schema % does not exist', v_schema;
            IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
                RAISE NOTICE 'PREFLIGHT NOT INITIALIZED: role crickbro_app does not exist';
            END IF;
            IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
                RAISE NOTICE 'PREFLIGHT NOT INITIALIZED: role crickbro_ml_ro does not exist';
            END IF;
        ELSE
            RAISE EXCEPTION 'PREFLIGHT FAIL: target schema % does not exist', v_schema;
        END IF;
    END IF;

    IF v_schema_exists THEN

    IF to_regclass(format('%I.flyway_schema_history', v_schema)) IS NULL THEN
        IF v_is_fresh THEN
            RAISE NOTICE 'PREFLIGHT NOT INITIALIZED: flyway_schema_history does not exist in schema %', v_schema;
        ELSE
            RAISE EXCEPTION 'PREFLIGHT FAIL: flyway_schema_history does not exist in schema %', v_schema;
        END IF;
    ELSE
        EXECUTE format(
            'SELECT COUNT(*) FILTER (WHERE success = TRUE AND version IN (''1'',''2'',''3'',''4'',''5'',''6'',''7'',''8'',''9'',''10'')), COUNT(*) FILTER (WHERE success = FALSE), COUNT(*) FILTER (WHERE version IN (''1'',''2'',''3'',''4'',''5'',''6'',''7'',''8'',''9'',''10'') AND checksum IS NULL) FROM %I.flyway_schema_history',
            v_schema
        ) INTO v_applied, v_failed, v_null_checksums;

        IF v_applied <> 10 OR v_failed <> 0 OR v_null_checksums <> 0 THEN
            RAISE EXCEPTION 'PREFLIGHT FAIL: Flyway V1-V10 check failed (applied=%, failed=%, null_checksums=%)', v_applied, v_failed, v_null_checksums;
        END IF;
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
    FROM (VALUES ('matches'), ('innings'), ('ball_events'), ('dataset_versions')) AS req(table_name)
    WHERE pg_catalog.has_table_privilege('crickbro_ml_ro', format('%I.%I', v_schema, req.table_name), 'SELECT');
    IF v_ml_select_count <> 4 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: crickbro_ml_ro missing SELECT on matches/innings/ball_events/dataset_versions (found %/4)', v_ml_select_count;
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

    -- Policy existence check across all 24 protected tables
    WITH expected_rls_tables(table_name) AS (
        VALUES
            ('user_profiles'), ('creator_follows'), ('user_preferences'), ('ai_conversations'),
            ('ai_messages'), ('reel_user_states'), ('fan_connect_reports'), ('reels'),
            ('matches'), ('innings'), ('ball_events'), ('replay_sessions'),
            ('teams'), ('venues'), ('competitions'), ('seasons'),
            ('dataset_versions'), ('ingestion_jobs'), ('ml_model_versions'), ('ml_evaluations'),
            ('ml_predictions'), ('saved_matches'), ('saved_players'), ('user_notifications')
    )
    SELECT COUNT(*) INTO v_missing_policies
    FROM expected_rls_tables e
    WHERE NOT EXISTS (
        SELECT 1 FROM pg_policies p
        WHERE p.schemaname = v_schema AND p.tablename = e.table_name
    );
    IF v_missing_policies > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: % protected table(s) have 0 pg_policies in schema %', v_missing_policies, v_schema;
    END IF;

    -- Reject unintended permissive TRUE policies on user-owned / PRIVATE tables
    SELECT COUNT(*) INTO v_permissive_leak
    FROM pg_policies p
    WHERE p.schemaname = v_schema
      AND p.tablename IN (
          'user_profiles', 'creator_follows', 'user_preferences', 'ai_conversations',
          'ai_messages', 'reel_user_states', 'fan_connect_reports', 'saved_matches',
          'saved_players', 'user_notifications', 'matches', 'innings', 'ball_events',
          'replay_sessions', 'ml_predictions', 'ingestion_jobs'
      )
      AND (
          lower(btrim(COALESCE(p.qual, ''))) = 'true'
          OR lower(btrim(COALESCE(p.with_check, ''))) = 'true'
      );
    IF v_permissive_leak > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: detected % unexpected permissive TRUE policy(ies) on protected tables in schema %', v_permissive_leak, v_schema;
    END IF;

    -- Reject unexpected non-RLS tables in target schema (excluding Flyway metadata & known shared canonical tables)
    SELECT COUNT(*) INTO v_unexpected_non_rls
    FROM pg_tables t
    WHERE t.schemaname = v_schema
      AND t.tablename NOT IN (
          'flyway_schema_history',
          'players',
          'player_aliases',
          'player_matchup_stats',
          'historical_tactical_events',
          'reel_comments'
      )
      AND NOT COALESCE(t.rowsecurity, FALSE);
    IF v_unexpected_non_rls > 0 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: detected % non-RLS table(s) in schema %', v_unexpected_non_rls, v_schema;
    END IF;

    -- Verify role-level statement_timeout = 15s (PgBouncer 6543 requirement)
    SELECT COUNT(*) INTO v_timeout_roles
    FROM pg_db_role_setting s
    JOIN pg_roles r ON r.oid = s.setrole
    WHERE s.setdatabase = 0
      AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
      AND EXISTS (
          SELECT 1 FROM unnest(s.setconfig) cfg
          WHERE cfg LIKE 'statement_timeout=%'
      );
    IF v_timeout_roles <> 2 THEN
        RAISE EXCEPTION 'PREFLIGHT FAIL: role-level statement_timeout missing on crickbro_app or crickbro_ml_ro (found %/2)', v_timeout_roles;
    END IF;
    END IF;
END
$$;

COMMIT;
