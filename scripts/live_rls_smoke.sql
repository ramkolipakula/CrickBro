-- CrickBro Live PgBouncer (6543) & RLS Smoke Verification
-- Run against Staging PgBouncer port 6543 as crickbro_app.
-- Every condition is asserted via RAISE EXCEPTION; synthetic User A data is rolled back
-- so zero test rows persist in Staging.

\if :{?target_schema}
\else
\set target_schema 'crickbro'
\endif

SELECT set_config('crickbro.smoke_schema', :'target_schema', false);

-- 1. Verify runtime role and statement_timeout
DO $$
BEGIN
    IF current_user <> 'crickbro_app' THEN
        RAISE EXCEPTION 'SMOKE FAIL: expected current_user=crickbro_app, got %', current_user;
    END IF;
    IF current_setting('statement_timeout') <> '15s' THEN
        RAISE EXCEPTION 'SMOKE FAIL: expected statement_timeout=15s, got %', current_setting('statement_timeout');
    END IF;
END
$$;

-- 2. Verify transaction-local identity cleanup after COMMIT
BEGIN;
SELECT set_config('app.current_user_id', '11111111-1111-1111-1111-111111111111', true);
DO $$
BEGIN
    IF current_setting('app.current_user_id', true) <> '11111111-1111-1111-1111-111111111111' THEN
        RAISE EXCEPTION 'SMOKE FAIL: failed to set app.current_user_id inside COMMIT test tx';
    END IF;
END
$$;
COMMIT;

DO $$
BEGIN
    IF NULLIF(current_setting('app.current_user_id', true), '') IS NOT NULL THEN
        RAISE EXCEPTION 'SMOKE FAIL: app.current_user_id leaked after COMMIT (%)', current_setting('app.current_user_id', true);
    END IF;
END
$$;

-- 3. Synthetic User A row within a rolled-back transaction: User A sees 1, User B sees 0
BEGIN;
DO $$
DECLARE
    v_schema TEXT := current_setting('crickbro.smoke_schema', true);
    v_user_a UUID := '11111111-1111-1111-1111-111111111111';
    v_user_b UUID := '22222222-2222-2222-2222-222222222222';
    v_row_id UUID := '99999999-9999-9999-9999-999999999999';
    v_cnt_a INT;
    v_cnt_b INT;
BEGIN
    PERFORM set_config('app.current_user_id', v_user_a::text, true);

    EXECUTE format(
        'INSERT INTO %I.user_profiles (id, email, display_name, created_at, updated_at) VALUES ($1, $2, $3, now(), now()) ON CONFLICT (id) DO NOTHING',
        v_schema
    ) USING v_user_a, 'smoke-a@crickbro.invalid', 'Smoke User A';

    EXECUTE format(
        'INSERT INTO %I.saved_matches (id, owner_user_id, match_id, match_source, title, created_at) VALUES ($1, $2, $3, $4, $5, now())',
        v_schema
    ) USING v_row_id, v_user_a, 'smoke-match-1', 'LOCAL', 'Smoke Isolation Check';

    EXECUTE format(
        'SELECT COUNT(*) FROM %I.saved_matches WHERE id = $1',
        v_schema
    ) INTO v_cnt_a USING v_row_id;

    IF v_cnt_a <> 1 THEN
        RAISE EXCEPTION 'SMOKE FAIL: User A expected 1 synthetic row, saw %', v_cnt_a;
    END IF;

    -- Switch to User B inside the same transaction
    PERFORM set_config('app.current_user_id', v_user_b::text, true);

    EXECUTE format(
        'SELECT COUNT(*) FROM %I.saved_matches WHERE id = $1',
        v_schema
    ) INTO v_cnt_b USING v_row_id;

    IF v_cnt_b <> 0 THEN
        RAISE EXCEPTION 'SMOKE FAIL: User B expected 0 rows, saw % (RLS LEAK)', v_cnt_b;
    END IF;
END
$$;
ROLLBACK;

-- 4. Verify ROLLBACK cleared identity AND rolled back synthetic row
BEGIN;
DO $$
DECLARE
    v_schema TEXT := current_setting('crickbro.smoke_schema', true);
    v_row_id UUID := '99999999-9999-9999-9999-999999999999';
    v_cnt INT;
BEGIN
    IF NULLIF(current_setting('app.current_user_id', true), '') IS NOT NULL THEN
        RAISE EXCEPTION 'SMOKE FAIL: subsequent tx inherited app.current_user_id (%) after ROLLBACK', current_setting('app.current_user_id', true);
    END IF;

    PERFORM set_config('app.current_user_id', '11111111-1111-1111-1111-111111111111', true);
    EXECUTE format(
        'SELECT COUNT(*) FROM %I.saved_matches WHERE id = $1',
        v_schema
    ) INTO v_cnt USING v_row_id;

    IF v_cnt <> 0 THEN
        RAISE EXCEPTION 'SMOKE FAIL: rolled-back synthetic row persisted (%)', v_cnt;
    END IF;
END
$$;
COMMIT;

-- 5. Repeated transaction execution over PgBouncer 6543
BEGIN;
DO $$
BEGIN
    IF NULLIF(current_setting('app.current_user_id', true), '') IS NOT NULL THEN
        RAISE EXCEPTION 'SMOKE FAIL: repeated tx inherited previous identity (%)', current_setting('app.current_user_id', true);
    END IF;
END
$$;
COMMIT;
