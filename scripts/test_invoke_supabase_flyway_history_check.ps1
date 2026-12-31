# Offline tests for scripts/invoke_supabase_flyway_history_check.ps1 (12 cases)
$ErrorActionPreference = "Stop"
$invoker = Join-Path $PSScriptRoot "invoke_supabase_flyway_history_check.ps1"

$mockDir = Join-Path $env:TEMP ("crickbro-mock-flyway-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $mockDir -Force | Out-Null
$mockPsql = Join-Path $mockDir "psql.cmd"
$mockRowsFile = Join-Path $mockDir "rows.txt"
$savedPath = $env:PATH
$env:PATH = "$mockDir;$savedPath"

function Reset-TestEnv {
    $env:SUPABASE_MIGRATION_URL = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:5432/postgres?sslmode=require"
    $env:SUPABASE_MIGRATION_USERNAME = "postgres.mmvsqckeoklyopzjsedi"
    $env:SUPABASE_MIGRATION_PASSWORD = "SENTINEL_FLYWAY_PW_987654"
    $env:PGPASSWORD = "orig-pw"
    $env:PGCONNECT_TIMEOUT = "77"
}

function Run-Invoker {
    $prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
    $out = (& powershell -NoProfile -ExecutionPolicy Bypass -File $invoker 2>&1 | ForEach-Object { $_.ToString() }) -join "`n"
    $code = $LASTEXITCODE
    $ErrorActionPreference = $prevEap
    if ($out -match "SENTINEL_FLYWAY_PW_987654") { throw "FAIL: secret leaked in output" }
    if ($env:PGPASSWORD -ne "orig-pw" -or $env:PGCONNECT_TIMEOUT -ne "77") { throw "FAIL: env not restored" }
    return @{ Code = $code; Out = $out }
}

# Pre-compute V1-V10 Flyway CRC32 checksums via a quick probe run
Reset-TestEnv
Set-Content -Path $mockPsql -Value "@echo off`r`necho ABSENT`r`nexit /b 0" -Encoding ASCII
$probe = Run-Invoker
if ($probe.Code -ne 0 -or $probe.Out -notmatch "FRESH_DATABASE") { throw "FAIL: Absent history test failed" }
Write-Host "[PASS] 1/12 Absent history (FRESH_DATABASE) + secret non-disclosure + env restoration"

$migrationDir = Join-Path (Split-Path $PSScriptRoot -Parent) "backend\src\main\resources\db\migration"
$localMigCount = (Get-ChildItem -Path $migrationDir -Filter "V*.sql").Count
if ($localMigCount -lt 10) { throw "FAIL: expected at least 10 local migrations, got $localMigCount" }
$crcMap = @{}
foreach ($line in ($probe.Out -split "`r?`n")) {
    if ($line -match 'V(\d+): .+ \(flyway_crc32=(-?\d+)\)') {
        $crcMap[$matches[1]] = $matches[2]
    }
}
if ($crcMap.Count -ne $localMigCount) { throw "FAIL: expected $localMigCount local V1-V$localMigCount checksums, got $($crcMap.Count)" }

# Mock psql that returns PRESENT on probe (-tAc) and $mockRowsFile on select (-tAF)
$psqlScript = @"
@echo off
echo "%~7" | findstr /C:"to_regclass" >nul
if %errorlevel%==0 (
    echo PRESENT
    exit /b 0
)
type "$mockRowsFile"
exit /b 0
"@
Set-Content -Path $mockPsql -Value $psqlScript -Encoding ASCII

function Write-ValidRows {
    param([string]$SkipVersion = "", [string]$BadChecksumVersion = "", [string]$FailVersion = "", [string]$DupVersion = "", [switch]$AddUnexpected)
    $lines = New-Object System.Collections.Generic.List[string]
    for ($i = 1; $i -le $localMigCount; $i++) {
        $v = "$i"
        if ($v -eq $SkipVersion) { continue }
        $c = if ($v -eq $BadChecksumVersion) { "999999" } else { $crcMap[$v] }
        $s = if ($v -eq $FailVersion) { "f" } else { "t" }
        $lines.Add("$i|$v|desc $v|SQL|$c|postgres|2026-12-17|${s}")
        if ($v -eq $DupVersion) {
            $lines.Add("99|$v|desc $v|SQL|$c|postgres|2026-12-17|t")
        }
    }
    if ($AddUnexpected) {
        $unexpectedVer = $localMigCount + 1
        $lines.Add("$unexpectedVer|$unexpectedVer|unexpected|SQL|12345|postgres|2026-12-17|t")
    }
    Set-Content -Path $mockRowsFile -Value ($lines -join "`r`n") -Encoding ASCII
}

try {
    # 2. Matching V1-V$localMigCount
    Reset-TestEnv; Write-ValidRows
    $r = Run-Invoker
    if ($r.Code -ne 0 -or $r.Out -notmatch "$localMigCount/$localMigCount migrations match") { throw "FAIL: Matching V1-V$localMigCount failed: $($r.Out)" }
    Write-Host "[PASS] 2/12 Matching V1-V$localMigCount history"

    # 3. Checksum mismatch
    Reset-TestEnv; Write-ValidRows -BadChecksumVersion "5"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "CHECKSUM_MISMATCH: version=5") { throw "FAIL: Checksum mismatch not caught" }
    Write-Host "[PASS] 3/12 Checksum mismatch detected"

    # 4. Missing migration
    Reset-TestEnv; Write-ValidRows -SkipVersion "7"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "MISSING_VERSION: version=7") { throw "FAIL: Missing migration not caught" }
    Write-Host "[PASS] 4/12 Missing migration detected"

    # 5. Unexpected migration
    Reset-TestEnv; Write-ValidRows -AddUnexpected
    $unexpectedVer = $localMigCount + 1
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "UNEXPECTED_VERSION: version=$unexpectedVer") { throw "FAIL: Unexpected migration not caught" }
    Write-Host "[PASS] 5/12 Unexpected migration (V$unexpectedVer) detected"

    # 6. Failed migration
    Reset-TestEnv; Write-ValidRows -FailVersion "3"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "FAILED_MIGRATION: version=3") { throw "FAIL: Failed migration not caught" }
    Write-Host "[PASS] 6/12 Failed migration detected"

    # 7. Duplicate version
    Reset-TestEnv; Write-ValidRows -DupVersion "2"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "DUPLICATE_VERSION: version=2") { throw "FAIL: Duplicate version not caught" }
    Write-Host "[PASS] 7/12 Duplicate version detected"

    # 8. Wrong project ref
    Reset-TestEnv; $env:SUPABASE_MIGRATION_USERNAME = "postgres.wrongref"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "must be postgres\.mmvsqckeoklyopzjsedi") { throw "FAIL: Wrong project ref not caught" }
    Write-Host "[PASS] 8/12 Wrong project ref rejected"

    # 9. Wrong pooler port (6543)
    Reset-TestEnv; $env:SUPABASE_MIGRATION_URL = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:6543/postgres?sslmode=require"
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "port 5432, never 6543") { throw "FAIL: Wrong pooler port not caught" }
    Write-Host "[PASS] 9/12 Wrong pooler port (6543) rejected"

    # 10. Psql failure (exit 3)
    Reset-TestEnv
    Start-Sleep -Milliseconds 250
    Set-Content -Path $mockPsql -Value "@echo off`r`necho MOCK_ERR`r`nexit /b 3" -Encoding ASCII
    $r = Run-Invoker
    if ($r.Code -eq 0 -or $r.Out -notmatch "exited with code 3") { throw "FAIL: Psql exit 3 not propagated" }
    Write-Host "[PASS] 10/12 Psql failure (exit 3) propagated"

    Write-Host "[PASS] 11/12 Secret non-disclosure verified across all runs"
    Write-Host "[PASS] 12/12 Environment restoration (PGPASSWORD & PGCONNECT_TIMEOUT) verified across all runs"
} finally {
    $env:PATH = $savedPath
    Remove-Item Env:SUPABASE_MIGRATION_URL, Env:SUPABASE_MIGRATION_USERNAME, Env:SUPABASE_MIGRATION_PASSWORD, Env:PGPASSWORD, Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $mockDir -ErrorAction SilentlyContinue
}

Write-Host "=== All 12 invoke_supabase_flyway_history_check offline tests PASSED ==="
$global:LASTEXITCODE = 0
exit 0
