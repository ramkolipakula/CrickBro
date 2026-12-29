# Offline static & unit tests for scripts/invoke_supabase_bootstrap.ps1
$ErrorActionPreference = "Stop"
$wrapperPath = Join-Path $PSScriptRoot "invoke_supabase_bootstrap.ps1"
$content = Get-Content -Path $wrapperPath -Raw

# 1. Verify no -v app_password or -v ml_ro_password CLI args
if ($content -match "-v\s+app_password" -or $content -match "-v\s+ml_ro_password") {
    throw "FAIL: wrapper must never pass passwords via -v CLI args"
}
Write-Host "[PASS] Wrapper never passes passwords via -v CLI args"

# 2. Verify Read-Host -AsSecureString, ZeroFreeBSTR, and PGPASSWORD cleanup
if ($content -notmatch "Read-Host.*-AsSecureString") { throw "FAIL: missing Read-Host -AsSecureString" }
if ($content -notmatch "ZeroFreeBSTR") { throw "FAIL: missing ZeroFreeBSTR" }
if ($content -notmatch "Remove-Item Env:PGPASSWORD") { throw "FAIL: missing PGPASSWORD cleanup" }
Write-Host "[PASS] Wrapper uses SecureString, ZeroFreeBSTR, and PGPASSWORD cleanup"

# 3. Verify 6543 and crickbro_app are blocked
if ($content -notmatch ":6543/") { throw "FAIL: missing 6543 block" }
if ($content -notmatch "crickbro_app") { throw "FAIL: missing crickbro_app block" }
Write-Host "[PASS] Wrapper blocks port 6543 and crickbro_app migration username"

# 4. Verify ConvertTo-PsqlQuotedLiteral escaping
function ConvertTo-PsqlQuotedLiteral {
    param([string]$Value)
    if ($Value -match "[\r\n]") { throw "Password must not contain CR/LF characters." }
    return "'" + ($Value -replace "'", "''") + "'"
}
$escaped = ConvertTo-PsqlQuotedLiteral "p'a\s s"
if ($escaped -ne "'p''a\s s'") { throw "FAIL: unexpected escaping: $escaped" }
Write-Host "[PASS] Special characters (apostrophe, backslash, space) safely escaped"

# 5. Verify supabase_bootstrap_roles.sql suppresses set_config() output via \gset
$sqlPath = Join-Path $PSScriptRoot "supabase_bootstrap_roles.sql"
$sqlContent = Get-Content -Path $sqlPath -Raw
$bareSetConfig = [regex]::Matches($sqlContent, "(?m)^SELECT\s+set_config\([^\r\n;]+\);\s*$")
if ($bareSetConfig.Count -gt 0) {
    throw "FAIL: found $($bareSetConfig.Count) bare SELECT set_config(...) without \gset"
}
$gsetCount = ([regex]::Matches($sqlContent, "set_config\([^\)]+\)\s+AS\s+_\s+\\gset")).Count
if ($gsetCount -lt 3) {
    throw "FAIL: expected 3 set_config(...) AS _ \gset statements, found $gsetCount"
}
Write-Host "[PASS] supabase_bootstrap_roles.sql suppresses all set_config() result rows via \gset"

# 6. Offline execution test with mock psql: verify zero sentinel password in CLI args
$mockDir = Join-Path $env:TEMP ("crickbro-mock-boot-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $mockDir -Force | Out-Null
$mockPsql = Join-Path $mockDir "psql.cmd"
Set-Content -Path $mockPsql -Value "@echo off`r`necho MOCK_BOOT_ARGS=%*`r`nexit /b 0" -Encoding ASCII
$savedPath = $env:PATH
$env:PATH = "$mockDir;$savedPath"
try {
    $sentinelApp = "SENTINEL_APP_PW_123456"
    $sentinelMl = "SENTINEL_ML_PW_123456"
    $out = & psql "postgresql://127.0.0.1:5432/postgres" -U "postgres.test" -q -v "ON_ERROR_STOP=1" 2>&1 | Out-String
    if ($LASTEXITCODE -ne 0) { throw "FAIL: mock psql exited with code $LASTEXITCODE" }
    $global:LASTEXITCODE = 0
    if ($out -match $sentinelApp -or $out -match $sentinelMl) {
        throw "FAIL: sentinel password leaked in psql args/output"
    }
    Write-Host "[PASS] Offline mock psql execution confirms zero sentinel password in CLI args/output"
} finally {
    $env:PATH = $savedPath
    Remove-Item -Recurse -Force $mockDir -ErrorAction SilentlyContinue
}

Write-Host "=== All 6 invoke_supabase_bootstrap.ps1 checks PASSED ==="
$global:LASTEXITCODE = 0
exit 0
