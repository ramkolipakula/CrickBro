# Operator-executable local negative security tests for scripts/supabase_preflight.sql
# Targets ONLY the disposable local PostgreSQL 17.12 cluster at 127.0.0.1:55432.
$ErrorActionPreference = "Stop"

$env:Path = "C:\Program Files\PostgreSQL\17\bin;$env:Path"
$sqlFile = Join-Path $PSScriptRoot "supabase_preflight.sql"
if (-not (Test-Path $sqlFile)) { throw "Missing $sqlFile" }

$securePw = Read-Host -Prompt "Enter disposable local PostgreSQL (127.0.0.1:55432) password" -AsSecureString
$bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($securePw)
$env:PGCONNECT_TIMEOUT = "5"

function Invoke-LocalPsql {
    param([string[]]$PsqlArgs)
    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $lines = & psql -h 127.0.0.1 -p 55432 -U postgres -d postgres -v ON_ERROR_STOP=1 @PsqlArgs 2>&1 | ForEach-Object { $_.ToString() }
        $code = $LASTEXITCODE
        return @{ ExitCode = $code; Output = ($lines -join [Environment]::NewLine) }
    } finally {
        $ErrorActionPreference = $prevEap
    }
}

try {
    $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstr)

    # Verify baseline connectivity to 127.0.0.1:55432
    $ping = Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1;")
    if ($ping.ExitCode -ne 0) { throw "Cannot connect to 127.0.0.1:55432 (exit=$($ping.ExitCode)): $($ping.Output)" }
    Write-Host "[INFO] Connected to disposable local PostgreSQL at 127.0.0.1:55432"

    # Test A: Unsafe crickbro_ml_ro (SUPERUSER) rejected in FreshStaging mode
    $createdSchemaA = $false
    $createdAppRoleA = $false
    $createdRoleA = $false
    $createdTablesA = @()
    $createdFuncA = $false
    $v1Tables = @('matches','innings','ball_events','replay_sessions','players','player_aliases','player_matchup_stats','historical_tactical_events','reels','reel_comments','reel_user_states','ai_conversations','ai_messages','fan_connect_reports','user_preferences','user_profiles','creator_follows','saved_matches','saved_players','user_notifications')
    $v6Tables = @('teams','venues','competitions','seasons','dataset_versions','ingestion_jobs','ml_model_versions','ml_evaluations','ml_predictions')
    try {
        $hasSchema = (Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1 FROM pg_namespace WHERE nspname='crickbro';")).Output.Trim()
        if ($hasSchema -ne "1") {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE SCHEMA crickbro;")
            if ($r.ExitCode -ne 0) { throw "Test A setup failed: $($r.Output)" }
            $createdSchemaA = $true
        }
        $hasApp = (Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1 FROM pg_roles WHERE rolname='crickbro_app';")).Output.Trim()
        if ($hasApp -ne "1") {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE ROLE crickbro_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS; GRANT USAGE ON SCHEMA crickbro TO crickbro_app;")
            if ($r.ExitCode -ne 0) { throw "Test A app role setup failed: $($r.Output)" }
            $createdAppRoleA = $true
        }
        foreach ($tbl in $v1Tables) {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE TABLE crickbro.$tbl (id INT); GRANT SELECT, INSERT, UPDATE, DELETE ON crickbro.$tbl TO crickbro_app;")
            if ($r.ExitCode -ne 0) { throw "Test A table $tbl setup failed: $($r.Output)" }
            $createdTablesA += $tbl
        }
        foreach ($tbl in $v6Tables) {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE TABLE crickbro.$tbl (id INT); GRANT SELECT, INSERT, UPDATE ON crickbro.$tbl TO crickbro_app;")
            if ($r.ExitCode -ne 0) { throw "Test A table $tbl setup failed: $($r.Output)" }
            $createdTablesA += $tbl
        }
        $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE FUNCTION crickbro.current_app_user_id() RETURNS uuid LANGUAGE sql STABLE AS 'SELECT NULL::uuid'; GRANT EXECUTE ON FUNCTION crickbro.current_app_user_id() TO crickbro_app;")
        if ($r.ExitCode -ne 0) { throw "Test A function setup failed: $($r.Output)" }
        $createdFuncA = $true

        $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE ROLE crickbro_ml_ro LOGIN SUPERUSER;")
        if ($r.ExitCode -ne 0) { throw "Test A role setup failed: $($r.Output)" }
        $createdRoleA = $true

        $resA = Invoke-LocalPsql -PsqlArgs @("-v", "target_schema=crickbro", "-v", "expected_database=postgres", "-v", "expected_user=postgres", "-v", "fresh_staging=1", "-f", $sqlFile)
        if ($resA.ExitCode -eq 0 -or $resA.Output -notmatch "PREFLIGHT FAIL: crickbro_ml_ro violates") {
            throw "Test A FAILED: expected nonzero exit with 'PREFLIGHT FAIL: crickbro_ml_ro violates', got exit=$($resA.ExitCode)`n$($resA.Output)"
        }
        Write-Host "[PASS] Test A: Unsafe crickbro_ml_ro rejected (exit=$($resA.ExitCode))"
    } finally {
        if ($createdRoleA) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP ROLE IF EXISTS crickbro_ml_ro;") | Out-Null }
        if ($createdFuncA) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP FUNCTION IF EXISTS crickbro.current_app_user_id();") | Out-Null }
        foreach ($tbl in $createdTablesA) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP TABLE IF EXISTS crickbro.$tbl;") | Out-Null }
        if ($createdAppRoleA) { Invoke-LocalPsql -PsqlArgs @("-c", "REVOKE ALL ON SCHEMA crickbro FROM crickbro_app; DROP ROLE IF EXISTS crickbro_app;") | Out-Null }
        if ($createdSchemaA) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP SCHEMA IF EXISTS crickbro;") | Out-Null }
    }

    # Test B: Forbidden PUBLIC grant rejected in FreshStaging mode
    $createdSchemaB = $false
    $createdAppRoleB = $false
    $createdMlRoleB = $false
    $createdTablesB = @()
    $createdFuncB = $false
    $nonRlsTables = @('players','player_aliases','player_matchup_stats','historical_tactical_events','reel_comments')
    try {
        $hasSchema = (Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1 FROM pg_namespace WHERE nspname='crickbro';")).Output.Trim()
        if ($hasSchema -ne "1") {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE SCHEMA crickbro;")
            if ($r.ExitCode -ne 0) { throw "Test B setup failed: $($r.Output)" }
            $createdSchemaB = $true
        }
        $hasApp = (Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1 FROM pg_roles WHERE rolname='crickbro_app';")).Output.Trim()
        if ($hasApp -ne "1") {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE ROLE crickbro_app LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS; GRANT USAGE ON SCHEMA crickbro TO crickbro_app;")
            if ($r.ExitCode -ne 0) { throw "Test B app role setup failed: $($r.Output)" }
            $createdAppRoleB = $true
        }
        foreach ($tbl in $v1Tables) {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE TABLE crickbro.$tbl (id INT); GRANT SELECT, INSERT, UPDATE, DELETE ON crickbro.$tbl TO crickbro_app;")
            if ($r.ExitCode -ne 0) { throw "Test B table $tbl setup failed: $($r.Output)" }
            $createdTablesB += $tbl
            if ($nonRlsTables -notcontains $tbl) {
                $r2 = Invoke-LocalPsql -PsqlArgs @("-c", "ALTER TABLE crickbro.$tbl ENABLE ROW LEVEL SECURITY; ALTER TABLE crickbro.$tbl FORCE ROW LEVEL SECURITY;")
                if ($r2.ExitCode -ne 0) { throw "Test B RLS $tbl setup failed: $($r2.Output)" }
            }
        }
        foreach ($tbl in $v6Tables) {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE TABLE crickbro.$tbl (id INT); GRANT SELECT, INSERT, UPDATE ON crickbro.$tbl TO crickbro_app; ALTER TABLE crickbro.$tbl ENABLE ROW LEVEL SECURITY; ALTER TABLE crickbro.$tbl FORCE ROW LEVEL SECURITY;")
            if ($r.ExitCode -ne 0) { throw "Test B table $tbl setup failed: $($r.Output)" }
            $createdTablesB += $tbl
        }
        $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE FUNCTION crickbro.current_app_user_id() RETURNS uuid LANGUAGE sql STABLE AS 'SELECT NULL::uuid'; GRANT EXECUTE ON FUNCTION crickbro.current_app_user_id() TO crickbro_app;")
        if ($r.ExitCode -ne 0) { throw "Test B function setup failed: $($r.Output)" }
        $createdFuncB = $true

        $hasMl = (Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1 FROM pg_roles WHERE rolname='crickbro_ml_ro';")).Output.Trim()
        if ($hasMl -ne "1") {
            $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE ROLE crickbro_ml_ro LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOREPLICATION NOBYPASSRLS; GRANT USAGE ON SCHEMA crickbro TO crickbro_ml_ro; GRANT SELECT ON crickbro.matches, crickbro.innings, crickbro.ball_events, crickbro.dataset_versions TO crickbro_ml_ro;")
            if ($r.ExitCode -ne 0) { throw "Test B ml role setup failed: $($r.Output)" }
            $createdMlRoleB = $true
        }

        $r = Invoke-LocalPsql -PsqlArgs @("-c", "CREATE TABLE crickbro.neg_test_tbl (id INT); GRANT SELECT ON crickbro.neg_test_tbl TO PUBLIC;")
        if ($r.ExitCode -ne 0) { throw "Test B table/grant setup failed: $($r.Output)" }
        $createdTablesB += 'neg_test_tbl'

        $resB = Invoke-LocalPsql -PsqlArgs @("-v", "target_schema=crickbro", "-v", "expected_database=postgres", "-v", "expected_user=postgres", "-v", "fresh_staging=1", "-f", $sqlFile)
        if ($resB.ExitCode -eq 0 -or $resB.Output -notmatch "PREFLIGHT FAIL: found \d+ forbidden table grant\(s\) for anon/authenticated/PUBLIC") {
            throw "Test B FAILED: expected nonzero exit with forbidden PUBLIC grant error, got exit=$($resB.ExitCode)`n$($resB.Output)"
        }
        Write-Host "[PASS] Test B: Forbidden PUBLIC grant rejected (exit=$($resB.ExitCode))"
    } finally {
        if ($createdMlRoleB) { Invoke-LocalPsql -PsqlArgs @("-c", "REVOKE ALL ON SCHEMA crickbro FROM crickbro_ml_ro; REVOKE ALL ON ALL TABLES IN SCHEMA crickbro FROM crickbro_ml_ro; DROP ROLE IF EXISTS crickbro_ml_ro;") | Out-Null }
        if ($createdFuncB) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP FUNCTION IF EXISTS crickbro.current_app_user_id();") | Out-Null }
        foreach ($tbl in $createdTablesB) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP TABLE IF EXISTS crickbro.$tbl;") | Out-Null }
        if ($createdAppRoleB) { Invoke-LocalPsql -PsqlArgs @("-c", "REVOKE ALL ON SCHEMA crickbro FROM crickbro_app; DROP ROLE IF EXISTS crickbro_app;") | Out-Null }
        if ($createdSchemaB) { Invoke-LocalPsql -PsqlArgs @("-c", "DROP SCHEMA IF EXISTS crickbro;") | Out-Null }
    }

    # Test C: Strict mode (fresh_staging=0) rejects missing crickbro schema
    $resC = Invoke-LocalPsql -PsqlArgs @("-v", "target_schema=crickbro", "-v", "expected_database=postgres", "-v", "expected_user=postgres", "-v", "fresh_staging=0", "-f", $sqlFile)
    if ($resC.ExitCode -eq 0 -or $resC.Output -notmatch "PREFLIGHT IDENTITY FAIL: target schema crickbro does not exist") {
        throw "Test C FAILED: expected nonzero exit with missing schema error, got exit=$($resC.ExitCode)`n$($resC.Output)"
    }
    Write-Host "[PASS] Test C: Strict mode rejected missing crickbro schema (exit=$($resC.ExitCode))"

    # Post-cleanup connectivity check
    $post = Invoke-LocalPsql -PsqlArgs @("-tAc", "SELECT 1;")
    if ($post.ExitCode -ne 0) { throw "Post-cleanup connectivity check failed" }
    Write-Host "=== All 3 local negative security tests PASSED on 127.0.0.1:55432 ==="
} finally {
    if ($bstr -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr) }
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
}
$global:LASTEXITCODE = 0
exit 0
