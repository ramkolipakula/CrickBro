<#
.SYNOPSIS
    CrickBro Stage 3 Live Supabase Preflight Verification Runner (Read-Only).
.DESCRIPTION
    Validates required environment variables, JDBC pooling/SSL configuration,
    timeout bounds, production CORS hygiene, JWKS ES256/RS256 availability,
    and optionally executes scripts/supabase_preflight.sql against a live
    PostgreSQL/Supabase instance. Never prints secrets, passwords, or tokens.
#>
[CmdletBinding()]
param(
    [string]$TargetSchema = "crickbro",
    [switch]$ExecuteSql,
    [switch]$DryRun,
    [switch]$AllowLocalCors,
    [string]$TestConvertJdbcUrl
)

$ErrorActionPreference = "Stop"

function ConvertTo-LibpqUrl {
    param(
        [Parameter(Mandatory = $true)]
        [string]$JdbcUrl
    )
    if ($JdbcUrl -notmatch "^jdbc:(postgresql://[^?]+)(?:\?(.*))?$") {
        throw "Invalid JDBC PostgreSQL URL format"
    }
    $base = $Matches[1]
    $rawQuery = $Matches[2]
    if ([string]::IsNullOrWhiteSpace($rawQuery)) {
        return $base
    }

    # Strip JDBC-specific parameters unsupported by libpq/psql (e.g. prepareThreshold)
    $jdbcOnlyKeys = @(
        "prepareThreshold", "preparedStatementCacheQueries", "preparedStatementCacheSizeMiB",
        "autosave", "reWriteBatchedInserts", "binaryTransfer", "binaryTransferEnable",
        "binaryTransferDisable", "loggerLevel", "loggerFile", "escapeSyntaxCallMode",
        "stringtype", "assumeMinServerVersion"
    )
    $keptParams = @()
    foreach ($pair in ($rawQuery -split "&")) {
        if ([string]::IsNullOrWhiteSpace($pair)) { continue }
        $kv = $pair -split "=", 2
        $key = $kv[0]
        if ($jdbcOnlyKeys -notcontains $key) {
            $keptParams += $pair
        }
    }
    if ($keptParams.Count -eq 0) {
        return $base
    }
    return "{0}?{1}" -f $base, ($keptParams -join "&")
}

if (-not [string]::IsNullOrWhiteSpace($TestConvertJdbcUrl)) {
    Write-Output (ConvertTo-LibpqUrl -JdbcUrl $TestConvertJdbcUrl)
    exit 0
}

$failures = 0

function Write-Check {
    param(
        [string]$Status,
        [string]$Name,
        [string]$Detail
    )
    Write-Host ("[{0}] {1}: {2}" -f $Status, $Name, $Detail)
}

function Test-TimeoutBounds {
    param(
        [string]$EnvName,
        [int]$DefaultMs,
        [int]$MinMs = 1000,
        [int]$MaxMs = 60000
    )
    $raw = [Environment]::GetEnvironmentVariable($EnvName)
    if ([string]::IsNullOrWhiteSpace($raw)) {
        Write-Check "PASS" ("TIMEOUT:{0}" -f $EnvName) ("Using safe default {0} ms (bounds {1}..{2} ms)" -f $DefaultMs, $MinMs, $MaxMs)
        return $true
    }
    $parsed = 0
    if (-not [int]::TryParse($raw.Trim(), [ref]$parsed)) {
        Write-Check "FAIL" ("TIMEOUT:{0}" -f $EnvName) ("Non-integer timeout value '{0}'" -f $raw)
        return $false
    }
    if ($parsed -lt $MinMs -or $parsed -gt $MaxMs) {
        Write-Check "FAIL" ("TIMEOUT:{0}" -f $EnvName) ("Value {0} ms outside safe production bounds [{1}..{2}]" -f $parsed, $MinMs, $MaxMs)
        return $false
    }
    Write-Check "PASS" ("TIMEOUT:{0}" -f $EnvName) ("Configured {0} ms (within {1}..{2} ms)" -f $parsed, $MinMs, $MaxMs)
    return $true
}

Write-Host "=== CrickBro Supabase Production Preflight ==="
Write-Host ("Mode: {0} | Target Schema: {1}" -f ($(if ($DryRun) { "DRY-RUN" } else { "LIVE-CHECK" }), $TargetSchema))

# 1. Required environment variables (presence only, never echo values)
$requiredVars = @(
    "SUPABASE_DB_URL",
    "SUPABASE_DB_USERNAME",
    "SUPABASE_DB_PASSWORD",
    "SUPABASE_JWKS_URI",
    "SUPABASE_JWT_ISSUER_URI",
    "CRICKBRO_CORS_ORIGINS"
)

foreach ($varName in $requiredVars) {
    $val = [Environment]::GetEnvironmentVariable($varName)
    if ([string]::IsNullOrWhiteSpace($val)) {
        Write-Check "FAIL" "ENV:$varName" "Missing or empty"
        $failures++
    } else {
        Write-Check "PASS" "ENV:$varName" ("Configured (length={0})" -f $val.Length)
    }
}

# 2. JDBC URL pooling & SSL validation (never print credentials)
$dbUrl = [Environment]::GetEnvironmentVariable("SUPABASE_DB_URL")
if (-not [string]::IsNullOrWhiteSpace($dbUrl)) {
    if ($dbUrl -notmatch "^jdbc:postgresql://([^/:?#]+)(?::(\d+))?/([^?]+)(?:\?(.*))?$") {
        Write-Check "FAIL" "JDBC_URL" "Does not match expected jdbc:postgresql://host:port/db format"
        $failures++
    } else {
        $dbHost = $Matches[1]
        $dbPort = if ($Matches[2]) { $Matches[2] } else { "5432" }
        $dbQuery = if ($Matches[4]) { $Matches[4] } else { "" }

        if ($dbPort -eq "6543") {
            if ($dbQuery -match "prepareThreshold=0") {
                Write-Check "PASS" "POOLING_MODE" "Transaction pooler (port 6543) with prepareThreshold=0 (role-level statement_timeout required)"
            } else {
                Write-Check "FAIL" "POOLING_MODE" "Port 6543 detected without prepareThreshold=0"
                $failures++
            }
        } elseif ($dbPort -eq "5432") {
            Write-Check "PASS" "POOLING_MODE" "Direct/Session mode (port 5432)"
        } else {
            Write-Check "WARN" "POOLING_MODE" ("Non-standard PostgreSQL port {0} on host {1}" -f $dbPort, $dbHost)
        }

        if ($dbQuery -match "sslmode=(require|verify-ca|verify-full)") {
            Write-Check "PASS" "DB_SSL" ("sslmode={0} enabled" -f $Matches[1])
        } else {
            Write-Check "FAIL" "DB_SSL" "sslmode=require (or verify-ca/verify-full) is missing from SUPABASE_DB_URL"
            $failures++
        }
    }
}

# 3. Timeout bounds validation (1000..60000 ms)
if (-not (Test-TimeoutBounds -EnvName "DB_QUERY_TIMEOUT_MS" -DefaultMs 10000)) { $failures++ }
if (-not (Test-TimeoutBounds -EnvName "DB_STATEMENT_TIMEOUT_MS" -DefaultMs 15000)) { $failures++ }

# 4. CORS production hygiene (reject wildcard/localhost unless -AllowLocalCors explicitly passed)
$cors = [Environment]::GetEnvironmentVariable("CRICKBRO_CORS_ORIGINS")
if (-not [string]::IsNullOrWhiteSpace($cors)) {
    if ($cors -match "localhost|127\.0\.0\.1|\[::1\]|\*") {
        if ($AllowLocalCors) {
            Write-Check "WARN" "CORS_ORIGINS" "Localhost/wildcard origin permitted via explicit -AllowLocalCors override"
        } else {
            Write-Check "FAIL" "CORS_ORIGINS" "Contains localhost or wildcard '*'; forbidden in production preflight"
            $failures++
        }
    } else {
        Write-Check "PASS" "CORS_ORIGINS" "Explicit non-localhost origins configured"
    }
}

# 5. ML feature flag safety check
$mlEnabled = [Environment]::GetEnvironmentVariable("CRICKBRO_ML_ENABLED")
if ([string]::IsNullOrWhiteSpace($mlEnabled) -or $mlEnabled.ToLowerInvariant() -eq "false") {
    Write-Check "PASS" "ML_FLAG" "crickbro.ml.enabled remains false"
} else {
    Write-Check "WARN" "ML_FLAG" ("CRICKBRO_ML_ENABLED={0}; confirm Stage 2 ML promotion gate passed" -f $mlEnabled)
}

# 6. JWKS ES256/RS256 endpoint check
$jwksUri = [Environment]::GetEnvironmentVariable("SUPABASE_JWKS_URI")
if ($DryRun) {
    Write-Check "SKIP" "JWKS_FETCH" "Skipped network fetch in -DryRun mode"
} elseif (-not [string]::IsNullOrWhiteSpace($jwksUri)) {
    try {
        if ($jwksUri -notmatch "^https://") {
            Write-Check "FAIL" "JWKS_URI" "Production JWKS URI must use https://"
            $failures++
        } else {
            $resp = Invoke-RestMethod -Uri $jwksUri -Method Get -TimeoutSec 10
            $keys = @($resp.keys)
            $validKeys = @($keys | Where-Object {
                ($_.alg -in @("ES256", "RS256") -or $_.kty -in @("EC", "RSA")) -and -not [string]::IsNullOrWhiteSpace($_.kid)
            })
            if ($validKeys.Count -gt 0) {
                $algs = ($validKeys | ForEach-Object { if ($_.alg) { $_.alg } else { $_.kty } } | Select-Object -Unique) -join ","
                Write-Check "PASS" "JWKS_FETCH" ("Found {0} asymmetric key(s) with kid ({1})" -f $validKeys.Count, $algs)
            } else {
                Write-Check "FAIL" "JWKS_FETCH" "No ES256/RS256 keys with kid found in JWKS response"
                $failures++
            }
        }
    } catch {
        Write-Check "FAIL" "JWKS_FETCH" ("Failed to fetch/parse JWKS: {0}" -f $_.Exception.Message)
        $failures++
    }
}

# 7. Optional read-only SQL preflight via psql
$sqlFile = Join-Path $PSScriptRoot "supabase_preflight.sql"
if (-not (Test-Path $sqlFile)) {
    Write-Check "FAIL" "SQL_FILE" ("Missing {0}" -f $sqlFile)
    $failures++
} elseif ($DryRun -or -not $ExecuteSql) {
    Write-Check "SKIP" "SQL_PREFLIGHT" ("Not executed. Run with -ExecuteSql when psql and live DB credentials are configured: psql -v ON_ERROR_STOP=1 -v target_schema={0} -f scripts/supabase_preflight.sql" -f $TargetSchema)
} else {
    $psql = Get-Command psql -ErrorAction SilentlyContinue
    if (-not $psql) {
        Write-Check "FAIL" "SQL_PREFLIGHT" "psql CLI not found on PATH"
        $failures++
    } elseif ([string]::IsNullOrWhiteSpace($dbUrl)) {
        Write-Check "FAIL" "SQL_PREFLIGHT" "SUPABASE_DB_URL is required for -ExecuteSql"
        $failures++
    } else {
        $libpqUrl = ConvertTo-LibpqUrl -JdbcUrl $dbUrl
        $dbUser = [Environment]::GetEnvironmentVariable("SUPABASE_DB_USERNAME")
        $env:PGPASSWORD = [Environment]::GetEnvironmentVariable("SUPABASE_DB_PASSWORD")
        try {
            & psql $libpqUrl -U $dbUser -v "ON_ERROR_STOP=1" -v ("target_schema={0}" -f $TargetSchema) -f $sqlFile
            if ($LASTEXITCODE -ne 0) {
                Write-Check "FAIL" "SQL_PREFLIGHT" ("psql exited with code {0}" -f $LASTEXITCODE)
                $failures++
            } else {
                Write-Check "PASS" "SQL_PREFLIGHT" "Read-only SQL preflight assertions passed"
            }
        } finally {
            Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
        }
    }
}

if ($failures -gt 0) {
    Write-Host ("=== Preflight FAILED ({0} check(s) failed) ===" -f $failures)
    exit 1
}

Write-Host "=== Preflight checks completed with 0 failures ==="
exit 0
