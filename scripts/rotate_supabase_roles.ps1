<#
.SYNOPSIS
    Atomically rotates crickbro_app and crickbro_ml_ro passwords on staging via Session Pooler 5432.
#>
[CmdletBinding()]
param(
    [string]$ExpectedProjectRef = "mmvsqckeoklyopzjsedi",
    [string]$ExpectedPoolerHost = "aws-0-eu-central-1.pooler.supabase.com"
)

$ErrorActionPreference = "Stop"

$migUrl  = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_URL")
$migUser = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_USERNAME")
$migPass = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_PASSWORD")

if ([string]::IsNullOrWhiteSpace($migUrl) -or [string]::IsNullOrWhiteSpace($migUser) -or [string]::IsNullOrWhiteSpace($migPass)) {
    throw "ROTATION BLOCKED: SUPABASE_MIGRATION_URL, SUPABASE_MIGRATION_USERNAME, and SUPABASE_MIGRATION_PASSWORD are required."
}
if ($migUrl -match ":6543/" -or $migUrl -notmatch ":5432/") {
    throw "ROTATION BLOCKED: SUPABASE_MIGRATION_URL must use Session Pooler port 5432, never 6543."
}
if ($migUrl -notmatch ("^jdbc:postgresql://" + [regex]::Escape($ExpectedPoolerHost) + ":5432/")) {
    throw "ROTATION BLOCKED: SUPABASE_MIGRATION_URL host must be '$ExpectedPoolerHost' on port 5432."
}
if ($migUser -ne "postgres.$ExpectedProjectRef") {
    throw "ROTATION BLOCKED: SUPABASE_MIGRATION_USERNAME must be postgres.$ExpectedProjectRef."
}

$preflightScript = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$migLibpq = & $preflightScript -TestConvertJdbcUrl $migUrl
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($migLibpq)) { throw "ROTATION BLOCKED: JDBC URL conversion failed (exit=$LASTEXITCODE)." }

$appSec = Read-Host -Prompt "New crickbro_app password (min 16 chars)" -AsSecureString
$mlSec  = Read-Host -Prompt "New crickbro_ml_ro password (min 16 chars)" -AsSecureString

$bApp = [IntPtr]::Zero
$bMl  = [IntPtr]::Zero
$rawApp = $null; $rawMl = $null; $appPw = $null; $mlPw = $null; $sql = $null
$prevPgPass = $env:PGPASSWORD
$prevPgTimeout = $env:PGCONNECT_TIMEOUT

try {
    $bApp = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($appSec)
    $bMl  = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($mlSec)
    $rawApp = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bApp)
    $rawMl  = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bMl)

    if ($rawApp -match "[\r\n]" -or $rawMl -match "[\r\n]" -or $rawApp.Trim().Length -lt 16 -or $rawMl.Trim().Length -lt 16) {
        throw "ROTATION FAIL: passwords must be >= 16 chars and contain no CR/LF."
    }

    $appPw = $rawApp -replace "'", "''"
    $mlPw  = $rawMl  -replace "'", "''"
    $sql = @"
\set app_pw '$appPw'
\set ml_pw '$mlPw'
SELECT set_config('crickbro.rot_app', :'app_pw', false) AS _ \gset
SELECT set_config('crickbro.rot_ml', :'ml_pw', false) AS _ \gset
DO `$`$
BEGIN
  EXECUTE format('ALTER ROLE crickbro_app WITH PASSWORD %L', current_setting('crickbro.rot_app', true));
  EXECUTE format('ALTER ROLE crickbro_ml_ro WITH PASSWORD %L', current_setting('crickbro.rot_ml', true));
END `$`$;
"@

    $env:PGPASSWORD = $migPass
    $env:PGCONNECT_TIMEOUT = "10"
    $sql | & psql $migLibpq -U $migUser -q -v "ON_ERROR_STOP=1"
    if ($LASTEXITCODE -ne 0) {
        throw "Rotation psql exited with code $LASTEXITCODE"
    }
    Write-Host "[PASS] Staging role passwords rotated atomically (exit=0)."
} finally {
    $rawApp = $null; $rawMl = $null; $appPw = $null; $mlPw = $null; $sql = $null
    if ($bApp -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bApp) }
    if ($bMl  -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bMl) }
    if ($null -eq $prevPgPass) { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue } else { $env:PGPASSWORD = $prevPgPass }
    if ($null -eq $prevPgTimeout) { Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue } else { $env:PGCONNECT_TIMEOUT = $prevPgTimeout }
}
$global:LASTEXITCODE = 0
exit 0
