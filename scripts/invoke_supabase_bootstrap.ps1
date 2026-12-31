<#
.SYNOPSIS
    Securely invokes scripts/supabase_bootstrap_roles.sql via psql stdin (never CLI -v password args).
#>
[CmdletBinding()]
param(
    [string]$TargetSchema = "crickbro",
    [string]$ExpectedProjectRef = ""
)

$ErrorActionPreference = "Stop"

if ([string]::IsNullOrWhiteSpace($ExpectedProjectRef)) {
    $ExpectedProjectRef = [Environment]::GetEnvironmentVariable("SUPABASE_EXPECTED_PROJECT_REF")
}

$migUrl = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_URL")
$migUser = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_USERNAME")
$migPassEnv = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_PASSWORD")

if ([string]::IsNullOrWhiteSpace($migUrl) -or [string]::IsNullOrWhiteSpace($migUser)) {
    throw "SUPABASE_MIGRATION_URL and SUPABASE_MIGRATION_USERNAME are required."
}
if ($migUrl -match ":6543/") {
    throw "BOOTSTRAP BLOCKED: SUPABASE_MIGRATION_URL must use Session/Direct port 5432, never 6543."
}
if ($migUser -match "^crickbro_app(\.|$)") {
    throw "BOOTSTRAP BLOCKED: SUPABASE_MIGRATION_USERNAME cannot be runtime role crickbro_app."
}
if (-not [string]::IsNullOrWhiteSpace($ExpectedProjectRef) -and ($migUser -notmatch [regex]::Escape($ExpectedProjectRef))) {
    throw "BOOTSTRAP BLOCKED: SUPABASE_MIGRATION_USERNAME does not match ExpectedProjectRef '$ExpectedProjectRef'."
}

$preflightScript = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$bootstrapSql = Join-Path $PSScriptRoot "supabase_bootstrap_roles.sql"
if (-not (Test-Path $bootstrapSql)) { throw "Missing $bootstrapSql" }

$libpqUrl = & $preflightScript -TestConvertJdbcUrl $migUrl
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($libpqUrl)) { throw "BOOTSTRAP BLOCKED: JDBC URL conversion failed (exit=$LASTEXITCODE)." }

function ConvertTo-PsqlQuotedLiteral {
    param([string]$Value)
    if ($Value -match "[\r\n]") { throw "Password must not contain CR/LF characters." }
    return "'" + ($Value -replace "'", "''") + "'"
}

$appSecure = Read-Host -Prompt "Enter password for crickbro_app (min 16 chars)" -AsSecureString
$mlSecure = Read-Host -Prompt "Enter password for crickbro_ml_ro (min 16 chars)" -AsSecureString
$migSecure = $null
if ([string]::IsNullOrWhiteSpace($migPassEnv)) {
    $migSecure = Read-Host -Prompt "Enter migration database password" -AsSecureString
}

$bstrApp = [IntPtr]::Zero
$bstrMl = [IntPtr]::Zero
$bstrMig = [IntPtr]::Zero

try {
    $bstrApp = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($appSecure)
    $bstrMl = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($mlSecure)
    $appPlain = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstrApp)
    $mlPlain = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstrMl)

    if ([string]::IsNullOrWhiteSpace($appPlain) -or $appPlain.Trim().Length -lt 16) {
        throw "BOOTSTRAP FAIL: crickbro_app password must be at least 16 characters."
    }
    if ([string]::IsNullOrWhiteSpace($mlPlain) -or $mlPlain.Trim().Length -lt 16) {
        throw "BOOTSTRAP FAIL: crickbro_ml_ro password must be at least 16 characters."
    }

    if ($migSecure) {
        $bstrMig = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($migSecure)
        $env:PGPASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto($bstrMig)
    } else {
        $env:PGPASSWORD = $migPassEnv
    }
    $env:PGCONNECT_TIMEOUT = "10"

    $stdinPayload = @(
        "\set target_schema $(ConvertTo-PsqlQuotedLiteral $TargetSchema)",
        "\set app_password $(ConvertTo-PsqlQuotedLiteral $appPlain)",
        "\set ml_ro_password $(ConvertTo-PsqlQuotedLiteral $mlPlain)",
        (Get-Content -Path $bootstrapSql -Raw)
    ) -join "`n"

    $stdinPayload | & psql $libpqUrl -U $migUser -q -v "ON_ERROR_STOP=1"
    if ($LASTEXITCODE -ne 0) {
        throw "Bootstrap psql exited with code $LASTEXITCODE"
    }
    Write-Host "[PASS] Bootstrap completed via secure stdin transport."
} finally {
    $appPlain = $null
    $mlPlain = $null
    $stdinPayload = $null
    if ($bstrApp -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstrApp) }
    if ($bstrMl -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstrMl) }
    if ($bstrMig -ne [IntPtr]::Zero) { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstrMig) }
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
}
$global:LASTEXITCODE = 0
exit 0
