-- CrickBro Phase 23 — Comprehensive Read-Only Role Security Audit
\if :{?target_schema}
\else
\set target_schema 'crickbro'
\endif

BEGIN TRANSACTION READ ONLY;

SELECT set_config('crickbro.audit_schema', :'target_schema', false) AS _ \gset

-- 1. Role attributes & statement_timeout=15s
SELECT
    r.rolname,
    r.rolcanlogin,
    r.rolsuper,
    r.rolcreatedb,
    r.rolcreaterole,
    r.rolreplication,
    r.rolbypassrls,
    COALESCE((
        SELECT cfg FROM pg_db_role_setting s, unnest(s.setconfig) cfg
        WHERE s.setrole = r.oid AND s.setdatabase = 0 AND cfg LIKE 'statement_timeout=%'
        LIMIT 1
    ), 'UNSET') AS statement_timeout_setting,
    CASE
        WHEN r.rolcanlogin AND NOT r.rolsuper AND NOT r.rolcreatedb AND NOT r.rolcreaterole
             AND NOT r.rolreplication AND NOT r.rolbypassrls
             AND EXISTS (
                 SELECT 1 FROM pg_db_role_setting s, unnest(s.setconfig) cfg
                 WHERE s.setrole = r.oid AND s.setdatabase = 0 AND cfg = 'statement_timeout=15s'
             )
        THEN 'PASS' ELSE 'FAIL'
    END AS role_attr_gate
FROM pg_roles r
WHERE r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
ORDER BY r.rolname;

-- 2. Cycle-safe role membership audit (UNION deduplicates & terminates on cycles)
WITH RECURSIVE role_tree AS (
    SELECT m.roleid, m.member, 1 AS depth
    FROM pg_auth_members m
    JOIN pg_roles r ON r.oid = m.member
    WHERE r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
    UNION
    SELECT m.roleid, m.member, rt.depth + 1
    FROM pg_auth_members m
    JOIN role_tree rt ON m.member = rt.roleid
    WHERE rt.depth < 20
)
SELECT COUNT(*) AS unexpected_memberships FROM role_tree;

-- 3. Schema, database, and PUBLIC ACL audit
SELECT
    pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'USAGE') AS app_schema_usage,
    pg_catalog.has_schema_privilege('crickbro_app', :'target_schema', 'CREATE') AS app_schema_create,
    pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'USAGE') AS ml_schema_usage,
    pg_catalog.has_schema_privilege('crickbro_ml_ro', :'target_schema', 'CREATE') AS ml_schema_create,
    pg_catalog.has_database_privilege('crickbro_app', current_database(), 'CREATE') AS app_db_create,
    pg_catalog.has_database_privilege('crickbro_ml_ro', current_database(), 'CREATE') AS ml_db_create,
    (SELECT COUNT(*) FROM pg_namespace n, aclexplode(COALESCE(n.nspacl, '{}'::aclitem[])) a
     WHERE n.nspname = :'target_schema' AND a.grantee = 0) AS public_schema_acl_count;

-- 4. ML read-only effective privilege audit (tables, sequences, functions)
SELECT
    (SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
     WHERE n.nspname = :'target_schema' AND c.relkind IN ('r','p','v','m')
       AND CASE WHEN c.relkind IN ('r','p','v','m')
                THEN pg_catalog.has_table_privilege('crickbro_ml_ro', c.oid, 'INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER')
                ELSE false END) AS ml_write_table_privs,
    (SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
     WHERE n.nspname = :'target_schema' AND c.relkind = 'S'
       AND CASE WHEN c.relkind = 'S'
                THEN pg_catalog.has_sequence_privilege('crickbro_ml_ro', c.oid, 'USAGE, SELECT, UPDATE')
                ELSE false END) AS ml_seq_privs,
    (SELECT COUNT(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
     WHERE n.nspname = :'target_schema'
       AND pg_catalog.has_function_privilege('crickbro_ml_ro', p.oid, 'EXECUTE')) AS ml_func_exec_privs;

-- 5. Object ownership audit (tables, sequences, views, matviews, functions, types, schemas)
SELECT
    (SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace JOIN pg_roles r ON r.oid = c.relowner
     WHERE n.nspname = :'target_schema' AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')) +
    (SELECT COUNT(*) FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace JOIN pg_roles r ON r.oid = p.proowner
     WHERE n.nspname = :'target_schema' AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')) +
    (SELECT COUNT(*) FROM pg_type t JOIN pg_namespace n ON n.oid = t.typnamespace JOIN pg_roles r ON r.oid = t.typowner
     WHERE n.nspname = :'target_schema' AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')) +
    (SELECT COUNT(*) FROM pg_namespace n JOIN pg_roles r ON r.oid = n.nspowner
     WHERE n.nspname = :'target_schema' AND r.rolname IN ('crickbro_app', 'crickbro_ml_ro')) AS restricted_owned_objects;

-- 6. anon / authenticated PostgREST role audit
SELECT
    t.r_name AS role_name,
    CASE WHEN NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = t.r_name) THEN 'ABSENT / NOT VERIFIED'
         WHEN pg_catalog.has_schema_privilege(t.r_name, :'target_schema', 'USAGE') THEN 'FAIL (schema USAGE)'
         ELSE 'PASS (no schema USAGE)' END AS schema_status
FROM (VALUES ('anon'), ('authenticated')) AS t(r_name);

-- 7. Fail-closed gate
DO $$
DECLARE
    v_schema TEXT := current_setting('crickbro.audit_schema', true);
    v_bad_roles INT;
    v_memberships INT;
    v_owned INT;
    v_public_acl INT;
BEGIN
    SELECT COUNT(*) INTO v_bad_roles FROM pg_roles r
    WHERE r.rolname IN ('crickbro_app', 'crickbro_ml_ro')
      AND (NOT r.rolcanlogin OR r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls
           OR NOT EXISTS (SELECT 1 FROM pg_db_role_setting s, unnest(s.setconfig) cfg
                          WHERE s.setrole = r.oid AND s.setdatabase = 0 AND cfg = 'statement_timeout=15s'));
    IF v_bad_roles > 0 OR (SELECT COUNT(*) FROM pg_roles WHERE rolname IN ('crickbro_app','crickbro_ml_ro')) <> 2 THEN
        RAISE EXCEPTION 'ROLE AUDIT FAIL: missing role or invalid attributes/statement_timeout';
    END IF;

    WITH RECURSIVE rt AS (
        SELECT m.roleid, m.member, 1 AS d FROM pg_auth_members m JOIN pg_roles r ON r.oid = m.member WHERE r.rolname IN ('crickbro_app','crickbro_ml_ro')
        UNION
        SELECT m.roleid, m.member, rt.d + 1 FROM pg_auth_members m JOIN rt ON m.member = rt.roleid WHERE rt.d < 20
    )
    SELECT COUNT(*) INTO v_memberships FROM rt;
    IF v_memberships > 0 THEN RAISE EXCEPTION 'ROLE AUDIT FAIL: % unexpected role membership(s)', v_memberships; END IF;

    SELECT COUNT(*) INTO v_public_acl FROM pg_namespace n, aclexplode(COALESCE(n.nspacl, '{}'::aclitem[])) a WHERE n.nspname = v_schema AND a.grantee = 0;
    IF v_public_acl > 0 THEN RAISE EXCEPTION 'ROLE AUDIT FAIL: PUBLIC has % ACL(s) on schema %', v_public_acl, v_schema; END IF;

    SELECT (SELECT COUNT(*) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace JOIN pg_roles r ON r.oid = c.relowner WHERE n.nspname = v_schema AND r.rolname IN ('crickbro_app','crickbro_ml_ro'))
    INTO v_owned;
    IF v_owned > 0 THEN RAISE EXCEPTION 'ROLE AUDIT FAIL: restricted role owns % object(s)', v_owned; END IF;
END
$$;

COMMIT;
