-- CrickBro Supabase Role & Schema Bootstrap (Idempotent & Safe Convergence)
--
-- MANDATORY EXECUTION ORDER (Direct port 5432 as Supabase postgres/admin owner):
--   1. Run this script BEFORE Flyway to create schema & roles (requires :app_password & :ml_ro_password).
--   2. Run Flyway V1-V10 over port 5432 (V5-V10 grant DML to existing crickbro_app).
--   3. Re-run this script (passwords optional if roles already exist) to apply/verify
--      crickbro_ml_ro SELECT grants on newly migrated V1-V10 canonical tables.
--
-- NEVER commit real passwords or pass -v app_password=... on the CLI.
-- Use the secure stdin wrapper:
--   .\scripts\invoke_supabase_bootstrap.ps1 -TargetSchema crickbro -ExpectedProjectRef <project-ref>

\if :{?target_schema}
\else
\set target_schema 'crickbro'
\endif

\if :{?app_password}
\else
\set app_password ''
\endif

\if :{?ml_ro_password}
\else
\set ml_ro_password ''
\endif

SELECT set_config('crickbro.bootstrap_schema', :'target_schema', false) AS _ \gset
SELECT set_config('crickbro.bootstrap_app_pw', :'app_password', false) AS _ \gset
SELECT set_config('crickbro.bootstrap_ml_pw', :'ml_ro_password', false) AS _ \gset

DO $$
DECLARE
    v_schema TEXT := current_setting('crickbro.bootstrap_schema', true);
    v_app_pw TEXT := current_setting('crickbro.bootstrap_app_pw', true);
    v_ml_pw  TEXT := current_setting('crickbro.bootstrap_ml_pw', true);
    v_tbl    TEXT;
    v_bad_memberships INT;
    v_owned_objects   INT;
    v_ml_tables TEXT[] := ARRAY[
        'matches', 'innings', 'ball_events', 'teams', 'venues',
        'competitions', 'seasons', 'dataset_versions', 'ml_model_versions', 'ml_evaluations',
        'match_replacements'
    ];
BEGIN
    -- 1. Create target schema owned by current migration owner
    EXECUTE format('CREATE SCHEMA IF NOT EXISTS %I', v_schema);

    -- 2. Provision or safely converge crickbro_app (never silently rotate existing password)
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_app') THEN
        IF v_app_pw IS NULL OR length(trim(v_app_pw)) < 16 THEN
            RAISE EXCEPTION 'BOOTSTRAP FAIL: app_password (min 16 chars) is required to create new role crickbro_app';
        END IF;
        EXECUTE format(
            'CREATE ROLE crickbro_app LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS',
            v_app_pw
        );
    ELSE
        ALTER ROLE crickbro_app WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
    END IF;
    EXECUTE 'ALTER ROLE crickbro_app SET statement_timeout = ''15s''';
    EXECUTE format('ALTER ROLE crickbro_app SET search_path = %I, public', v_schema);

    -- 3. Provision or safely converge crickbro_ml_ro (never silently rotate existing password)
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'crickbro_ml_ro') THEN
        IF v_ml_pw IS NULL OR length(trim(v_ml_pw)) < 16 THEN
            RAISE EXCEPTION 'BOOTSTRAP FAIL: ml_ro_password (min 16 chars) is required to create new role crickbro_ml_ro';
        END IF;
        EXECUTE format(
            'CREATE ROLE crickbro_ml_ro LOGIN PASSWORD %L NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS',
            v_ml_pw
        );
    ELSE
        ALTER ROLE crickbro_ml_ro WITH LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS;
    END IF;
    EXECUTE 'ALTER ROLE crickbro_ml_ro SET statement_timeout = ''15s''';
    EXECUTE format('ALTER ROLE crickbro_ml_ro SET search_path = %I, public', v_schema);

    -- 4. Fail safely if existing roles have incompatible memberships or object ownership
    SELECT COUNT(*) INTO v_bad_memberships
    FROM pg_auth_members m
    JOIN pg_roles r ON r.oid = m.member
    WHERE r.rolname IN ('crickbro_app', 'crickbro_ml_ro');
    IF v_bad_memberships > 0 THEN
        RAISE EXCEPTION 'BOOTSTRAP FAIL: crickbro_app or crickbro_ml_ro has % unexpected role membership(s)', v_bad_memberships;
    END IF;

    SELECT (
        (SELECT COUNT(*) FROM pg_tables WHERE schemaname = v_schema AND tableowner IN ('crickbro_app', 'crickbro_ml_ro'))
        + (SELECT COUNT(*) FROM pg_sequences WHERE schemaname = v_schema AND sequenceowner IN ('crickbro_app', 'crickbro_ml_ro'))
    ) INTO v_owned_objects;
    IF v_owned_objects > 0 THEN
        RAISE EXCEPTION 'BOOTSTRAP FAIL: crickbro_app or crickbro_ml_ro owns % object(s) in schema %', v_owned_objects, v_schema;
    END IF;

    -- 5. Lock down schema from PostgREST anon/authenticated/PUBLIC
    EXECUTE format('REVOKE ALL ON SCHEMA %I FROM PUBLIC', v_schema);
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'anon') THEN
        EXECUTE format('REVOKE ALL ON SCHEMA %I FROM anon', v_schema);
    END IF;
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'authenticated') THEN
        EXECUTE format('REVOKE ALL ON SCHEMA %I FROM authenticated', v_schema);
    END IF;

    -- 6. Grant schema USAGE only (never CREATE) to runtime & ML roles
    EXECUTE format('GRANT USAGE ON SCHEMA %I TO crickbro_app', v_schema);
    EXECUTE format('GRANT USAGE ON SCHEMA %I TO crickbro_ml_ro', v_schema);

    -- 7. Grant SELECT on canonical ML read tables if already migrated
    FOREACH v_tbl IN ARRAY v_ml_tables LOOP
        IF EXISTS (
            SELECT 1 FROM information_schema.tables
            WHERE table_schema = v_schema AND table_name = v_tbl
        ) THEN
            EXECUTE format('GRANT SELECT ON TABLE %I.%I TO crickbro_ml_ro', v_schema, v_tbl);
        END IF;
    END LOOP;
END
$$;
