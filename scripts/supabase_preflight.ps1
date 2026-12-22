<#
.SYNOPSIS
    CrickBro Stage 5 Live Supabase Preflight Verification Runner (Read-Only).
.DESCRIPTION
    Validates required environment variables, <project-ref> parity across DB/JWKS/Issuer/API URLs,
    JDBC pooling/SSL configuration (6543 vs 5432), timeout bounds, Phase 22 production hygiene,
    JWKS ES256/RS256 availability, and optionally executes scripts/supabase_preflight.sql against
    a live PostgreSQL/Supabase instance. Never prints secrets, passwords, tokens, or full URLs.
#>
[CmdletBinding()]
param(
    [string]$TargetSchema = "crickbro",
    [string]$ExpectedProjectRef = "",
    [switch]$ExecuteSql,
    [switch]$DryRun,
    [switch]$BackendOnly,
    [switch]$FreshStaging,
    [switch]$AllowLocalCors,
    [string]$TestConvertJdbcUrl,
    [string]$JwksFixturePath = ""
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

function Extract-SupabaseProjectRef {
    param(
        [string]$SourceType,
        [string]$Value
    )
    if ([string]::IsNullOrWhiteSpace($Value)) {
        return $null
    }
    if ($SourceType -eq "HTTPS") {
        if ($Value -match "^https://([a-z0-9]{10,40})\.supabase\.co(?:/|$)") {
            return $Matches[1]
        }
        return $null
    }
    if ($SourceType -eq "JDBC") {
        if ($Value -match "db\.([a-z0-9]{10,40})\.supabase\.co") {
            return $Matches[1]
        }
        return $null
    }
    if ($SourceType -eq "USERNAME") {
        if ($Value -match "^[a-zA-Z0-9_]+\.([a-z0-9]{10,40})$") {
            return $Matches[1]
        }
        return $null
    }
    return $null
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
        Write-Check "FAIL" ("TIMEOUT:{0}" -f $EnvName) ("Non-integer timeout value")
        return $false
    }
    if ($parsed -lt $MinMs -or $parsed -gt $MaxMs) {
        Write-Check "FAIL" ("TIMEOUT:{0}" -f $EnvName) ("Value {0} ms outside safe production bounds [{1}..{2}]" -f $parsed, $MinMs, $MaxMs)
        return $false
    }
    Write-Check "PASS" ("TIMEOUT:{0}" -f $EnvName) ("Configured {0} ms (within {1}..{2} ms)" -f $parsed, $MinMs, $MaxMs)
    return $true
}

if ([string]::IsNullOrWhiteSpace($ExpectedProjectRef)) {
    $ExpectedProjectRef = [Environment]::GetEnvironmentVariable("SUPABASE_EXPECTED_PROJECT_REF")
}

Write-Host "=== CrickBro Supabase Production Preflight ==="
Write-Host ("Mode: {0} | Scope: {1} | Target Schema: {2}" -f ($(if ($DryRun) { "DRY-RUN" } else { "LIVE-CHECK" }), $(if ($BackendOnly) { "BACKEND-ONLY" } else { "FULL" }), $TargetSchema))

# 1. Required environment variables (presence only, never echo values)
$requiredVars = @(
    "SUPABASE_DB_URL",
    "SUPABASE_DB_USERNAME",
    "SUPABASE_DB_PASSWORD",
    "SUPABASE_JWKS_URI",
    "SUPABASE_JWT_ISSUER_URI"
)
if (-not $BackendOnly) {
    $requiredVars += "CRICKBRO_CORS_ORIGINS"
}

foreach ($varName in $requiredVars) {
    $val = [Environment]::GetEnvironmentVariable($varName)
    if ([string]::IsNullOrWhiteSpace($val)) {
        Write-Check "FAIL" "ENV:$varName" "Missing or empty"
        $failures++
    } else {
        Write-Check "PASS" "ENV:$varName" ("Configured (length={0})" -f $val.Length)
    }
}

if ($BackendOnly) {
    $corsVal = [Environment]::GetEnvironmentVariable("CRICKBRO_CORS_ORIGINS")
    if ([string]::IsNullOrWhiteSpace($corsVal)) {
        Write-Check "BLOCKED" "ENV:CRICKBRO_CORS_ORIGINS" "Not configured (backend-only mode; staging frontend not yet deployed)"
    } else {
        Write-Check "PASS" "ENV:CRICKBRO_CORS_ORIGINS" ("Configured (length={0})" -f $corsVal.Length)
    }
}

# 2. Project-reference identity parity (prevent staging/prod cross-wiring)
$dbUrl = [Environment]::GetEnvironmentVariable("SUPABASE_DB_URL")
$dbUser = [Environment]::GetEnvironmentVariable("SUPABASE_DB_USERNAME")
$migUrl = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_URL")
$jwksUri = [Environment]::GetEnvironmentVariable("SUPABASE_JWKS_URI")
$issuerUri = [Environment]::GetEnvironmentVariable("SUPABASE_JWT_ISSUER_URI")
$apiSupaUrl = [Environment]::GetEnvironmentVariable("SUPABASE_URL")

$refs = @{}
$rJwks = Extract-SupabaseProjectRef -SourceType "HTTPS" -Value $jwksUri
if ($rJwks) { $refs["SUPABASE_JWKS_URI"] = $rJwks }
$rIssuer = Extract-SupabaseProjectRef -SourceType "HTTPS" -Value $issuerUri
if ($rIssuer) { $refs["SUPABASE_JWT_ISSUER_URI"] = $rIssuer }
$rApi = Extract-SupabaseProjectRef -SourceType "HTTPS" -Value $apiSupaUrl
if ($rApi) { $refs["SUPABASE_URL"] = $rApi }
$rDb = Extract-SupabaseProjectRef -SourceType "JDBC" -Value $dbUrl
if ($rDb) { $refs["SUPABASE_DB_URL"] = $rDb }
$rMig = Extract-SupabaseProjectRef -SourceType "JDBC" -Value $migUrl
if ($rMig) { $refs["SUPABASE_MIGRATION_URL"] = $rMig }
$rUser = Extract-SupabaseProjectRef -SourceType "USERNAME" -Value $dbUser
if ($rUser) { $refs["SUPABASE_DB_USERNAME"] = $rUser }

$uniqueRefs = @($refs.Values | Select-Object -Unique)
if ($uniqueRefs.Count -eq 0) {
    Write-Check "FAIL" "PROJECT_REF" "Could not extract any Supabase project-ref from configured URIs"
    $failures++
} elseif ($uniqueRefs.Count -gt 1) {
    Write-Check "FAIL" "PROJECT_REF" ("Cross-wired Supabase project refs detected across env vars ({0})" -f ($refs.Keys -join ", "))
    $failures++
} else {
    $detectedRef = $uniqueRefs[0]
    if (-not [string]::IsNullOrWhiteSpace($ExpectedProjectRef)) {
        if ($detectedRef -ne $ExpectedProjectRef.Trim()) {
            Write-Check "FAIL" "PROJECT_REF" ("Detected project-ref '{0}' does not match ExpectedProjectRef '{1}'" -f $detectedRef, $ExpectedProjectRef.Trim())
            $failures++
        } else {
            Write-Check "PASS" "PROJECT_REF" ("All configured endpoints match ExpectedProjectRef '{0}'" -f $detectedRef)
        }
    } elseif ($ExecuteSql) {
        Write-Check "FAIL" "PROJECT_REF" "ExpectedProjectRef (or SUPABASE_EXPECTED_PROJECT_REF) is required for live -ExecuteSql"
        $failures++
    } else {
        Write-Check "PASS" "PROJECT_REF" ("Consistent project-ref '{0}' across {1} configured source(s)" -f $detectedRef, $refs.Count)
    }
}

# 3. JDBC URL pooling & SSL validation (never print credentials)
if (-not [string]::IsNullOrWhiteSpace($dbUrl)) {
    if ($dbUrl -notmatch "^jdbc:postgresql://([^/:?#]+)(?::(\d+))?/([^?]+)(?:\?(.*))?$") {
        Write-Check "FAIL" "JDBC_URL" "Does not match expected jdbc:postgresql://host:port/db format"
        $failures++
    } else {
        $dbPort = if ($Matches[2]) { $Matches[2] } else { "5432" }
        $dbQuery = if ($Matches[4]) { $Matches[4] } else { "" }

        if ($dbPort -eq "6543") {
            if ($dbQuery -match "prepareThreshold=0") {
                Write-Check "PASS" "POOLING_MODE" "Transaction pooler (port 6543) with prepareThreshold=0"
            } else {
                Write-Check "FAIL" "POOLING_MODE" "Port 6543 detected without prepareThreshold=0"
                $failures++
            }
        } elseif ($dbPort -eq "5432") {
            Write-Check "PASS" "POOLING_MODE" "Direct/Session mode (port 5432)"
        } else {
            Write-Check "WARN" "POOLING_MODE" ("Non-standard PostgreSQL port {0}" -f $dbPort)
        }

        if ($dbQuery -match "sslmode=(require|verify-ca|verify-full)") {
            Write-Check "PASS" "DB_SSL" ("sslmode={0} enabled" -f $Matches[1])
        } else {
            Write-Check "FAIL" "DB_SSL" "sslmode=require (or verify-ca/verify-full) is missing from SUPABASE_DB_URL"
            $failures++
        }
    }
}

if (-not [string]::IsNullOrWhiteSpace($migUrl)) {
    if ($migUrl -match ":6543/") {
        Write-Check "FAIL" "MIGRATION_URL" "SUPABASE_MIGRATION_URL must use Direct port 5432, never PgBouncer 6543"
        $failures++
    } else {
        Write-Check "PASS" "MIGRATION_URL" "Migration endpoint does not target PgBouncer 6543"
    }
}

# 4. Timeout bounds validation (1000..60000 ms)
if (-not (Test-TimeoutBounds -EnvName "DB_QUERY_TIMEOUT_MS" -DefaultMs 10000)) { $failures++ }
if (-not (Test-TimeoutBounds -EnvName "DB_STATEMENT_TIMEOUT_MS" -DefaultMs 15000)) { $failures++ }

# 5. CORS & Phase 22 Proxy / Quota hygiene
$cors = [Environment]::GetEnvironmentVariable("CRICKBRO_CORS_ORIGINS")
if ([string]::IsNullOrWhiteSpace($cors)) {
    if ($BackendOnly) {
        Write-Check "NOT TESTED" "CORS_ORIGINS" "BLOCKED / NOT TESTED: no actual staging frontend origin exists (backend-only mode)"
    }
} else {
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

$trustedCidrs = [Environment]::GetEnvironmentVariable("CRICKBRO_TRUSTED_PROXY_CIDRS")
if (-not [string]::IsNullOrWhiteSpace($trustedCidrs) -and ($trustedCidrs -match "/0(\s|,|$)|\*")) {
    Write-Check "FAIL" "PROXY_CIDRS" "CRICKBRO_TRUSTED_PROXY_CIDRS contains forbidden /0 or * wildcard"
    $failures++
} else {
    Write-Check "PASS" "PROXY_CIDRS" "No wildcard /0 proxy CIDR configured"
}

$pollingEnabled = [Environment]::GetEnvironmentVariable("CRICKET_API_POLLING_ENABLED")
if ([string]::IsNullOrWhiteSpace($pollingEnabled) -or $pollingEnabled.ToLowerInvariant() -eq "false") {
    Write-Check "PASS" "CRICAPI_POLLING" "CRICKET_API_POLLING_ENABLED remains false"
} else {
    Write-Check "WARN" "CRICAPI_POLLING" "CRICKET_API_POLLING_ENABLED=true; ensure single-poller leadership & shared budget"
}

# 6. ML feature flag safety check
$mlEnabled = [Environment]::GetEnvironmentVariable("CRICKBRO_ML_ENABLED")
if ([string]::IsNullOrWhiteSpace($mlEnabled) -or $mlEnabled.ToLowerInvariant() -eq "false") {
    Write-Check "PASS" "ML_FLAG" "crickbro.ml.enabled remains false"
} else {
    Write-Check "WARN" "ML_FLAG" ("CRICKBRO_ML_ENABLED={0}; confirm ML promotion gate passed" -f $mlEnabled)
}

# 7. JWKS ES256/RS256 endpoint check
if ($DryRun) {
    Write-Check "SKIP" "JWKS_FETCH" "Skipped network fetch in -DryRun mode"
} elseif (-not [string]::IsNullOrWhiteSpace($jwksUri)) {
    try {
        if ($jwksUri -notmatch "^https://") {
            Write-Check "FAIL" "JWKS_URI" "Production JWKS URI must use https://"
            $failures++
        } else {
            if (-not [string]::IsNullOrWhiteSpace($JwksFixturePath)) {
                $resp = Get-Content -Path $JwksFixturePath -Raw | ConvertFrom-Json
            } else {
                $resp = Invoke-RestMethod -Uri $jwksUri -Method Get -TimeoutSec 10
            }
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

# 8. Optional read-only SQL preflight via psql
$sqlFile = Join-Path $PSScriptRoot "supabase_preflight.sql"
if (-not (Test-Path $sqlFile)) {
    Write-Check "FAIL" "SQL_FILE" ("Missing {0}" -f $sqlFile)
    $failures++
} elseif ($DryRun -or -not $ExecuteSql) {
    Write-Check "SKIP" "SQL_PREFLIGHT" ("Not executed. Run with -ExecuteSql when psql and live DB credentials are configured.")
} else {
    $migExecUrl = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_URL")
    $migExecUser = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_USERNAME")
    $migExecPass = [Environment]::GetEnvironmentVariable("SUPABASE_MIGRATION_PASSWORD")
    $psql = Get-Command psql -ErrorAction SilentlyContinue
    if (-not $psql) {
        Write-Check "FAIL" "SQL_PREFLIGHT" "psql CLI not found on PATH"
        $failures++
    } elseif ([string]::IsNullOrWhiteSpace($migExecUrl) -or [string]::IsNullOrWhiteSpace($migExecUser) -or [string]::IsNullOrWhiteSpace($migExecPass)) {
        Write-Check "FAIL" "SQL_PREFLIGHT" "SUPABASE_MIGRATION_URL, SUPABASE_MIGRATION_USERNAME, and SUPABASE_MIGRATION_PASSWORD are required for -ExecuteSql (never falls back to runtime credentials)"
        $failures++
    } elseif ($failures -gt 0) {
        Write-Check "FAIL" "SQL_PREFLIGHT" "Aborted SQL execution because earlier preflight checks failed"
    } else {
        $libpqUrl = ConvertTo-LibpqUrl -JdbcUrl $migExecUrl
        $expectedDb = if ($migExecUrl -match "^jdbc:postgresql://[^/]+/([^?]+)") { $Matches[1] } else { "postgres" }
        $expectedPgUser = ($migExecUser -replace '\.[a-z0-9]{10,40}$', '')
        $env:PGPASSWORD = $migExecPass
        $env:PGCONNECT_TIMEOUT = "10"
        $freshFlag = if ($FreshStaging) { "1" } else { "0" }
        try {
            & psql $libpqUrl -U $migExecUser -v "ON_ERROR_STOP=1" -v ("target_schema={0}" -f $TargetSchema) -v ("expected_database={0}" -f $expectedDb) -v ("expected_user={0}" -f $expectedPgUser) -v ("fresh_staging={0}" -f $freshFlag) -f $sqlFile
            if ($LASTEXITCODE -ne 0) {
                Write-Check "FAIL" "SQL_PREFLIGHT" ("psql exited with code {0}" -f $LASTEXITCODE)
                $failures++
            } else {
                Write-Check "PASS" "SQL_PREFLIGHT" "Read-only SQL preflight assertions passed"
            }
        } finally {
            Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
            Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
        }
    }
}

if ($failures -gt 0) {
    Write-Host ("=== Preflight FAILED ({0} check(s) failed) ===" -f $failures)
    exit 1
}

Write-Host "=== Preflight checks completed with 0 failures ==="
exit 0
