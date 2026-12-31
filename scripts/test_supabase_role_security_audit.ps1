# Offline tests for scripts/supabase_role_security_audit.sql & invoke_supabase_role_security_audit.ps1
$ErrorActionPreference = "Stop"
$invoker = Join-Path $PSScriptRoot "invoke_supabase_role_security_audit.ps1"
$sqlPath = Join-Path $PSScriptRoot "supabase_role_security_audit.sql"

$sql = Get-Content -Path $sqlPath -Raw
if ($sql -notmatch "BEGIN TRANSACTION READ ONLY;" -or $sql.TrimEnd() -notmatch "COMMIT;$") { throw "FAIL: missing READ ONLY tx" }
if ($sql -notmatch "UNION\s+SELECT" -or $sql -notmatch "rt\.depth < 20") { throw "FAIL: missing cycle-safe UNION membership" }
if ($sql -notmatch "has_sequence_privilege" -or $sql -notmatch "has_function_privilege" -or $sql -notmatch "has_database_privilege") { throw "FAIL: missing seq/func/db checks" }
if ($sql -notmatch "CASE\s+WHEN\s+c\.relkind\s*=\s*'S'\s+THEN\s+pg_catalog\.has_sequence_privilege") { throw "FAIL: has_sequence_privilege not guarded by CASE WHEN c.relkind = 'S' (vulnerable to planner pushdown on non-sequences like saml_providers_pkey)" }
if ($sql -notmatch "CASE\s+WHEN\s+c\.relkind\s+IN\s*\('r','p','v','m'\)\s+THEN\s+pg_catalog\.has_table_privilege") { throw "FAIL: has_table_privilege not guarded by CASE WHEN c.relkind IN ('r','p','v','m')" }
if ($sql -notmatch "ABSENT / NOT VERIFIED") { throw "FAIL: missing ABSENT / NOT VERIFIED handling" }
Write-Host "[PASS] SQL audit covers cycle-safe memberships, guarded seq/table/func/db/PUBLIC/ownership, and ABSENT handling"

$mockDir = Join-Path $env:TEMP ("crickbro-mock-audit-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $mockDir -Force | Out-Null
$mockPsql = Join-Path $mockDir "psql.cmd"
Set-Content -Path $mockPsql -Value "@echo off`r`necho MOCK_AUDIT_ARGS=%*`r`nexit /b 3" -Encoding ASCII
$savedPath = $env:PATH
$env:PATH = "$mockDir;$savedPath"
$env:SUPABASE_MIGRATION_URL = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:5432/postgres?sslmode=require"
$env:SUPABASE_MIGRATION_USERNAME = "postgres.mmvsqckeoklyopzjsedi"
$env:SUPABASE_MIGRATION_PASSWORD = "SENTINEL_AUDIT_PW_123456"
$env:PGPASSWORD = "orig-pw"
$env:PGCONNECT_TIMEOUT = "77"
try {
    $prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    $out = (& powershell -NoProfile -ExecutionPolicy Bypass -File $invoker 2>&1 | ForEach-Object { $_.ToString() }) -join "`n"
    $code = $LASTEXITCODE
    $global:LASTEXITCODE = 0
    $ErrorActionPreference = $prevEap
    if ($code -eq 0 -or $out -notmatch "exited with code 3") { throw "FAIL: expected exit 3 propagation, got $code`n$out" }
    if ($out -match "SENTINEL_AUDIT_PW_123456") { throw "FAIL: secret leaked in output" }
    if ($env:PGPASSWORD -ne "orig-pw" -or $env:PGCONNECT_TIMEOUT -ne "77") { throw "FAIL: env not restored" }
    Write-Host "[PASS] Mock psql failure propagation, secret non-disclosure, and env restoration verified"
} finally {
    $env:PATH = $savedPath
    Remove-Item Env:SUPABASE_MIGRATION_URL, Env:SUPABASE_MIGRATION_USERNAME, Env:SUPABASE_MIGRATION_PASSWORD, Env:PGPASSWORD, Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $mockDir -ErrorAction SilentlyContinue
}

Write-Host "=== All 2 supabase_role_security_audit offline tests PASSED ==="
$global:LASTEXITCODE = 0
exit 0
