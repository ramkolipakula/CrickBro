<#
.SYNOPSIS
    Executes scripts/supabase_role_security_audit.sql read-only over Session Pooler 5432.
#>
[CmdletBinding()]
param(
    [string]$TargetSchema = "crickbro",
    [string]$ExpectedProjectRef = "mmvsqckeoklyopzjsedi",
    [string]$ExpectedPoolerHost = "aws-0-eu-central-1.pooler.supabase.com"
)

$ErrorActionPreference = "Stop"

$migUrl  = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_URL")
$migUser = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_USERNAME")
$migPass = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_PASSWORD")

if ([string]::IsNullOrWhiteSpace($migUrl) -or [string]::IsNullOrWhiteSpace($migUser) -or [string]::IsNullOrWhiteSpace($migPass)) {
    throw "AUDIT BLOCKED: SUPABASE_MIGRATION_URL, SUPABASE_MIGRATION_USERNAME, and SUPABASE_MIGRATION_PASSWORD are required."
}
if ($migUrl -match ":6543/" -or $migUrl -notmatch ":5432/") {
    throw "AUDIT BLOCKED: SUPABASE_MIGRATION_URL must use Session Pooler port 5432, never 6543."
}
if ($migUrl -notmatch ("^jdbc:postgresql://" + [regex]::Escape($ExpectedPoolerHost) + ":5432/")) {
    throw "AUDIT BLOCKED: SUPABASE_MIGRATION_URL host must be '$ExpectedPoolerHost' on port 5432."
}
if ($migUser -ne "postgres.$ExpectedProjectRef") {
    throw "AUDIT BLOCKED: SUPABASE_MIGRATION_USERNAME must be postgres.$ExpectedProjectRef."
}

$auditSql = Join-Path $PSScriptRoot "supabase_role_security_audit.sql"
$preflightScript = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$migLibpq = & $preflightScript -TestConvertJdbcUrl $migUrl
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($migLibpq)) { throw "AUDIT BLOCKED: JDBC URL conversion failed (exit=$LASTEXITCODE)." }

$prevPw = $env:PGPASSWORD
$prevTo = $env:PGCONNECT_TIMEOUT
try {
    $env:PGPASSWORD = $migPass
    $env:PGCONNECT_TIMEOUT = "10"
    & psql $migLibpq -U $migUser -v "ON_ERROR_STOP=1" -v ("target_schema={0}" -f $TargetSchema) -f $auditSql
    if ($LASTEXITCODE -ne 0) {
        throw "Role security audit psql exited with code $LASTEXITCODE"
    }
    Write-Host "[PASS] Read-only staging role security audit passed (exit=0)."
} finally {
    if ($null -eq $prevPw) { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue } else { $env:PGPASSWORD = $prevPw }
    if ($null -eq $prevTo) { Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue } else { $env:PGCONNECT_TIMEOUT = $prevTo }
}
$global:LASTEXITCODE = 0
exit 0
