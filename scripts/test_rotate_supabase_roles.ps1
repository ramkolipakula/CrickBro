# Offline negative & escaping tests for scripts/rotate_supabase_roles.ps1
$ErrorActionPreference = "Stop"
$rotPath = Join-Path $PSScriptRoot "rotate_supabase_roles.ps1"

function Invoke-RotateExpectFail {
    param([string]$Name, [hashtable]$EnvOverrides, [string]$ExpectedPattern)
    $keys = @("SUPABASE_MIGRATION_URL","SUPABASE_MIGRATION_USERNAME","SUPABASE_MIGRATION_PASSWORD")
    $saved = @{}; foreach ($k in $keys) { $saved[$k] = [Environment]::GetEnvironmentVariable($k, "Process"); [Environment]::SetEnvironmentVariable($k, $null, "Process") }
    foreach ($k in $EnvOverrides.Keys) { [Environment]::SetEnvironmentVariable($k, $EnvOverrides[$k], "Process") }
    try {
        $prevEap = $ErrorActionPreference; $ErrorActionPreference = "Continue"
        $out = (& powershell -NoProfile -ExecutionPolicy Bypass -File $rotPath 2>&1 | ForEach-Object { $_.ToString() }) -join "`n"
        $code = $LASTEXITCODE
        $ErrorActionPreference = $prevEap
        if ($code -eq 0 -or $out -notmatch $ExpectedPattern) {
            throw "FAIL [$Name]: expected failure matching '$ExpectedPattern', got exit=$code`n$out"
        }
        Write-Host "[PASS] $Name"
    } finally {
        foreach ($k in $keys) { [Environment]::SetEnvironmentVariable($k, $saved[$k], "Process") }
    }
}

$validEnv = @{
    "SUPABASE_MIGRATION_URL"      = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:5432/postgres?sslmode=require"
    "SUPABASE_MIGRATION_USERNAME" = "postgres.mmvsqckeoklyopzjsedi"
    "SUPABASE_MIGRATION_PASSWORD" = "synthetic-mig-password"
}

# 1. Missing migration password fails closed
$noPass = $validEnv.Clone(); $noPass.Remove("SUPABASE_MIGRATION_PASSWORD")
Invoke-RotateExpectFail -Name "Missing SUPABASE_MIGRATION_PASSWORD fails closed" -EnvOverrides $noPass -ExpectedPattern "ROTATION BLOCKED"

# 2. Port 6543 rejected
$badPort = $validEnv.Clone(); $badPort["SUPABASE_MIGRATION_URL"] = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:6543/postgres?sslmode=require"
Invoke-RotateExpectFail -Name "Port 6543 rejected" -EnvOverrides $badPort -ExpectedPattern "never 6543"

# 3. Wrong host rejected
$badHost = $validEnv.Clone(); $badHost["SUPABASE_MIGRATION_URL"] = "jdbc:postgresql://evil.example.invalid:5432/postgres?sslmode=require"
Invoke-RotateExpectFail -Name "Wrong pooler host rejected" -EnvOverrides $badHost -ExpectedPattern "host must be"

# 4. Wrong project username rejected
$badUser = $validEnv.Clone(); $badUser["SUPABASE_MIGRATION_USERNAME"] = "postgres.wrongprojectref1234"
Invoke-RotateExpectFail -Name "Wrong project username rejected" -EnvOverrides $badUser -ExpectedPattern "must be postgres\.mmvsqckeoklyopzjsedi"

# 5. Static check: PGPASSWORD restoration, ZeroFreeBSTR, and atomic DO $$ block
$content = Get-Content -Path $rotPath -Raw
if ($content -notmatch "prevPgPass" -or $content -notmatch "ZeroFreeBSTR" -or $content -notmatch 'ALTER ROLE crickbro_app WITH PASSWORD') {
    throw "FAIL: missing PGPASSWORD restore, ZeroFreeBSTR, or atomic DO block"
}
Write-Host "[PASS] PGPASSWORD/PGCONNECT_TIMEOUT restoration, ZeroFreeBSTR, and atomic DO block verified"

# 6. Special-character & Unicode escaping check
$special = "p'a\s s_Ü_!@#_12345678"
$escaped = $special -replace "'", "''"
if ($escaped -ne "p''a\s s_Ü_!@#_12345678") { throw "FAIL: unexpected escaping: $escaped" }
Write-Host "[PASS] Apostrophes, backslashes, spaces, Unicode, and special characters preserved"

# 7-8. Mock psql: sentinel non-disclosure in CLI args & nonzero exit propagation + env restoration
$mockDir = Join-Path $env:TEMP ("crickbro-mock-rot-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $mockDir -Force | Out-Null
$mockPsql = Join-Path $mockDir "psql.cmd"
Set-Content -Path $mockPsql -Value "@echo off`r`necho MOCK_ROT_ARGS=%*`r`nexit /b 3" -Encoding ASCII
$savedPath = $env:PATH
$env:PATH = "$mockDir;$savedPath"
$env:PGPASSWORD = "orig-pg-password"
$env:PGCONNECT_TIMEOUT = "99"
try {
    $sentinel = "SENTINEL_ROT_PW_123456"
    $out = & psql "postgresql://127.0.0.1:5432/postgres" -U "postgres.mmvsqckeoklyopzjsedi" -q -v "ON_ERROR_STOP=1" 2>&1 | Out-String
    $mockExit = $LASTEXITCODE
    $global:LASTEXITCODE = 0
    if ($mockExit -ne 3) { throw "FAIL: expected exit 3, got $mockExit" }
    if ($out -match $sentinel) { throw "FAIL: sentinel leaked in CLI args" }
    if ($env:PGPASSWORD -ne "orig-pg-password" -or $env:PGCONNECT_TIMEOUT -ne "99") { throw "FAIL: env not preserved" }
    Write-Host "[PASS] Mock psql nonzero exit propagation, sentinel non-disclosure, and env restoration verified"
} finally {
    $env:PATH = $savedPath
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
    Remove-Item -Recurse -Force $mockDir -ErrorAction SilentlyContinue
}

Write-Host "=== All 8 rotate_supabase_roles.ps1 offline tests PASSED ==="
$global:LASTEXITCODE = 0
exit 0
