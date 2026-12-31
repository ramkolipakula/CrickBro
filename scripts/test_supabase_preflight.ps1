# Automated tests for scripts/supabase_preflight.ps1 (-BackendOnly vs Full Preflight)
$ErrorActionPreference = "Stop"
$scriptPath = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$testRef = "abcdefghij1234567890"
$psExe = (Get-Process -Id $PID).Path
if (-not (Test-Path -LiteralPath $psExe)) {
    Write-Host "[FAIL] Cannot resolve current PowerShell executable at '$psExe'"
    exit 1
}

$script:passed = 0
$script:failed = 0

function Invoke-PreflightCase {
    param(
        [string]$Name,
        [hashtable]$EnvOverrides,
        [string[]]$ArgsList,
        [int]$ExpectedExit,
        [string]$ExpectedPattern = ""
    )

    $saved = @{}
    $keys = @(
        "SUPABASE_EXPECTED_PROJECT_REF", "SUPABASE_DB_URL", "SUPABASE_MIGRATION_URL",
        "SUPABASE_MIGRATION_USERNAME", "SUPABASE_MIGRATION_PASSWORD",
        "SUPABASE_DB_USERNAME", "SUPABASE_DB_PASSWORD", "SUPABASE_JWKS_URI",
        "SUPABASE_JWT_ISSUER_URI", "SUPABASE_URL", "CRICKBRO_CORS_ORIGINS"
    )
    foreach ($k in $keys) {
        $saved[$k] = [Environment]::GetEnvironmentVariable($k, "Process")
        [Environment]::SetEnvironmentVariable($k, $null, "Process")
    }
    foreach ($k in $EnvOverrides.Keys) {
        [Environment]::SetEnvironmentVariable($k, $EnvOverrides[$k], "Process")
    }

    $prevEap = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        $global:LASTEXITCODE = 0
        $output = & $psExe -NoProfile -ExecutionPolicy Bypass -File $scriptPath @ArgsList 2>&1 | Out-String
        $code = $LASTEXITCODE
        # Clear captured child exit code so an expected negative fixture cannot leak out of this runner.
        $global:LASTEXITCODE = 0
        if ($code -ne $ExpectedExit) {
            $script:failed++
            Write-Host "[FAIL] $Name`: expected exit $ExpectedExit, got $code`n$output"
            throw "FAIL [$Name]: expected exit $ExpectedExit, got $code`n$output"
        }
        if ($ExpectedPattern -and ($output -notmatch $ExpectedPattern)) {
            $script:failed++
            Write-Host "[FAIL] $Name`: output did not match '$ExpectedPattern'`n$output"
            throw "FAIL [$Name]: output did not match '$ExpectedPattern'`n$output"
        }
        $script:passed++
        Write-Host "[PASS] $Name (exit=$code)"
        return $output
    } finally {
        $ErrorActionPreference = $prevEap
        foreach ($k in $keys) {
            [Environment]::SetEnvironmentVariable($k, $saved[$k], "Process")
        }
    }
}

$baseEnv = @{
    "SUPABASE_EXPECTED_PROJECT_REF" = $testRef
    "SUPABASE_DB_URL"               = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:6543/postgres?prepareThreshold=0&sslmode=require"
    "SUPABASE_MIGRATION_URL"        = "jdbc:postgresql://db.$testRef.supabase.co:5432/postgres?sslmode=require"
    "SUPABASE_DB_USERNAME"          = "crickbro_app.$testRef"
    "SUPABASE_DB_PASSWORD"          = "synthetic-test-password-only"
    "SUPABASE_JWKS_URI"             = "https://$testRef.supabase.co/auth/v1/.well-known/jwks.json"
    "SUPABASE_JWT_ISSUER_URI"       = "https://$testRef.supabase.co/auth/v1"
    "SUPABASE_URL"                  = "https://$testRef.supabase.co"
}

try {
    # 1. Full preflight fails when CRICKBRO_CORS_ORIGINS is missing
    $null = Invoke-PreflightCase -Name "Full preflight missing CORS fails" -EnvOverrides $baseEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-ExpectedProjectRef", $testRef) `
        -ExpectedExit 1 -ExpectedPattern "ENV:CRICKBRO_CORS_ORIGINS: Missing or empty"

    # 2. Full preflight fails when CRICKBRO_CORS_ORIGINS is localhost
    $localCorsEnv = $baseEnv.Clone(); $localCorsEnv["CRICKBRO_CORS_ORIGINS"] = "http://localhost:3000"
    $null = Invoke-PreflightCase -Name "Full preflight localhost CORS fails" -EnvOverrides $localCorsEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-ExpectedProjectRef", $testRef) `
        -ExpectedExit 1 -ExpectedPattern "\[FAIL\] CORS_ORIGINS"

    # 3. Full preflight passes with valid HTTPS CORS
    $validCorsEnv = $baseEnv.Clone(); $validCorsEnv["CRICKBRO_CORS_ORIGINS"] = "https://staging.example.invalid"
    $null = Invoke-PreflightCase -Name "Full preflight valid HTTPS CORS passes" -EnvOverrides $validCorsEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-ExpectedProjectRef", $testRef) `
        -ExpectedExit 0 -ExpectedPattern "\[PASS\] CORS_ORIGINS"

    # 4. Backend-only preflight passes when CORS is missing and reports BLOCKED / NOT TESTED
    $null = Invoke-PreflightCase -Name "Backend-only missing CORS passes with BLOCKED/NOT TESTED" -EnvOverrides $baseEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-BackendOnly", "-ExpectedProjectRef", $testRef) `
        -ExpectedExit 0 -ExpectedPattern "BLOCKED / NOT TESTED"

    # 5. Backend-only preflight still fails if invalid localhost CORS is provided
    $null = Invoke-PreflightCase -Name "Backend-only invalid localhost CORS still fails" -EnvOverrides $localCorsEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-BackendOnly", "-ExpectedProjectRef", $testRef) `
        -ExpectedExit 1 -ExpectedPattern "\[FAIL\] CORS_ORIGINS"

    # 6. Backend-only preflight still enforces ExpectedProjectRef parity
    $null = Invoke-PreflightCase -Name "Backend-only mismatched ExpectedProjectRef fails" -EnvOverrides $baseEnv `
        -ArgsList @("-TargetSchema", "crickbro", "-DryRun", "-BackendOnly", "-ExpectedProjectRef", "wrongprojectref12345") `
        -ExpectedExit 1 -ExpectedPattern "\[FAIL\] PROJECT_REF"

    # 7-17. -ExecuteSql migration credential selection, fail-closed, no password leak, and ref-mismatch abort
    $mockDir = Join-Path $env:TEMP ("crickbro-mock-psql-" + [guid]::NewGuid().ToString("N"))
    New-Item -ItemType Directory -Path $mockDir -Force | Out-Null
    $validJwks = Join-Path $mockDir "jwks-valid.json"
    $badJwks = Join-Path $mockDir "jwks-bad.json"
    Set-Content -Path $validJwks -Value '{"keys":[{"kty":"EC","alg":"ES256","kid":"test-kid-1"}]}' -Encoding ASCII
    Set-Content -Path $badJwks -Value '{"keys":[{"kty":"oct","alg":"HS256"}]}' -Encoding ASCII
    $mockPsql = Join-Path $mockDir "psql.cmd"
    Set-Content -Path $mockPsql -Value "@echo off`r`nif `"%MOCK_PSQL_MODE%`"==`"WRONG_DB`" (echo PREFLIGHT IDENTITY FAIL: expected database postgres, got wrongdb & exit /b 1)`r`nif `"%MOCK_PSQL_MODE%`"==`"WRONG_USER`" (echo PREFLIGHT IDENTITY FAIL: expected user postgres, got wronguser & exit /b 1)`r`nif `"%MOCK_PSQL_MODE%`"==`"FRESH_OK`" (echo PREFLIGHT NOT INITIALIZED: target schema crickbro does not exist yet & exit /b 0)`r`nif `"%MOCK_PSQL_MODE%`"==`"PUBLIC_GRANT`" (echo PREFLIGHT FAIL: found 1 forbidden table grant for anon or PUBLIC & exit /b 1)`r`nif `"%MOCK_PSQL_MODE%`"==`"MISSING_SCHEMA_PUBLIC_GRANT`" (echo PREFLIGHT NOT INITIALIZED: target schema crickbro does not exist & echo PREFLIGHT FAIL: found 1 forbidden PUBLIC grant & exit /b 1)`r`nif `"%MOCK_PSQL_MODE%`"==`"PERMISSIVE_RLS`" (echo PREFLIGHT FAIL: detected 1 unexpected permissive TRUE policy & exit /b 1)`r`nif `"%MOCK_PSQL_MODE%`"==`"TIMEOUT`" (echo psql: error: connection to server timed out & exit /b 2)`r`necho MOCK_PSQL_ARGS=%*`r`nif defined PGPASSWORD (echo MOCK_PGPASSWORD_SET=1) else (echo MOCK_PGPASSWORD_SET=0)`r`nexit /b 0" -Encoding ASCII
    $savedPath = $env:PATH
    $env:PATH = "$mockDir;$savedPath"
    try {
        # 7. Missing migration credentials fail closed (never falls back to runtime credentials)
        $null = Invoke-PreflightCase -Name "ExecuteSql missing migration credentials fails closed" -EnvOverrides $baseEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", $testRef) `
            -ExpectedExit 1 -ExpectedPattern "never falls back to runtime credentials"

        # 8. Migration credentials selected when configured; explicitly assert exit 0 + password not in args/output
        $migEnv = $baseEnv.Clone()
        $migEnv["SUPABASE_MIGRATION_USERNAME"] = "postgres.$testRef"
        $migEnv["SUPABASE_MIGRATION_PASSWORD"] = "synthetic-migration-secret-only"
        $migOut = Invoke-PreflightCase -Name "ExecuteSql selects migration credentials without exposing password" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 0 -ExpectedPattern "MOCK_PGPASSWORD_SET=1"
        if ($migOut -notmatch "MOCK_PSQL_ARGS=.*-U postgres\.$testRef") {
            $script:failed++
            throw "FAIL [ExecuteSql uses migration username]: $migOut"
        }
        if ($migOut -match "synthetic-migration-secret-only") {
            $script:failed++
            throw "FAIL [ExecuteSql leaked password in output]"
        }

        # 9. Project-reference mismatch prevents SQL execution
        $null = Invoke-PreflightCase -Name "ExecuteSql project-ref mismatch prevents SQL execution" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", "wrongprojectref12345", "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "Aborted SQL execution because earlier preflight checks failed"

        # 10. Wrong database identity fails closed
        $env:MOCK_PSQL_MODE = "WRONG_DB"
        $null = Invoke-PreflightCase -Name "ExecuteSql wrong database identity fails closed" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 1"

        # 11. Wrong connected user fails closed
        $env:MOCK_PSQL_MODE = "WRONG_USER"
        $null = Invoke-PreflightCase -Name "ExecuteSql wrong connected user fails closed" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 1"

        # 12. Connection failure / timeout fails closed
        $env:MOCK_PSQL_MODE = "TIMEOUT"
        $null = Invoke-PreflightCase -Name "ExecuteSql connection timeout fails closed" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 2"

        # 13. Fresh staging DB reports NOT INITIALIZED and passes with -FreshStaging
        $env:MOCK_PSQL_MODE = "FRESH_OK"
        $null = Invoke-PreflightCase -Name "ExecuteSql FreshStaging reports NOT INITIALIZED" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-FreshStaging", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 0 -ExpectedPattern "PREFLIGHT NOT INITIALIZED"

        # 14. Insecure PUBLIC grants still fail in FreshStaging
        $env:MOCK_PSQL_MODE = "PUBLIC_GRANT"
        $null = Invoke-PreflightCase -Name "ExecuteSql FreshStaging fails on insecure PUBLIC grants" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-FreshStaging", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 1"

        # 15. Permissive RLS policies still fail in FreshStaging
        $env:MOCK_PSQL_MODE = "PERMISSIVE_RLS"
        $null = Invoke-PreflightCase -Name "ExecuteSql FreshStaging fails on permissive RLS policies" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-FreshStaging", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 1"

        # 16. Malformed JWKS fixture fails closed
        $env:MOCK_PSQL_MODE = "FRESH_OK"
        $null = Invoke-PreflightCase -Name "Malformed JWKS fixture fails closed" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-FreshStaging", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $badJwks) `
            -ExpectedExit 1 -ExpectedPattern "\[FAIL\] JWKS_FETCH"

        # 17. Missing schema + independent PUBLIC grant violation still fails
        $env:MOCK_PSQL_MODE = "MISSING_SCHEMA_PUBLIC_GRANT"
        $null = Invoke-PreflightCase -Name "Missing schema plus independent PUBLIC grant violation fails" -EnvOverrides $migEnv `
            -ArgsList @("-TargetSchema", "crickbro", "-BackendOnly", "-FreshStaging", "-ExecuteSql", "-ExpectedProjectRef", $testRef, "-JwksFixturePath", $validJwks) `
            -ExpectedExit 1 -ExpectedPattern "psql exited with code 1"
    } finally {
        Remove-Item Env:MOCK_PSQL_MODE -ErrorAction SilentlyContinue
        $env:PATH = $savedPath
        Remove-Item -Recurse -Force $mockDir -ErrorAction SilentlyContinue
    }

    # 18. Static safety check: supabase_preflight.sql uses exactly ONE BEGIN TRANSACTION READ ONLY ... COMMIT at end
    $sqlContent = Get-Content (Join-Path $PSScriptRoot "supabase_preflight.sql") -Raw
    if ($sqlContent -notmatch "BEGIN TRANSACTION READ ONLY;") { $script:failed++; throw "FAIL [Read-only tx]: missing BEGIN TRANSACTION READ ONLY;" }
    $commitMatches = [regex]::Matches($sqlContent, "(?m)^\s*COMMIT;")
    if ($commitMatches.Count -ne 1) { $script:failed++; throw "FAIL [Read-only tx]: expected exactly 1 COMMIT;, found $($commitMatches.Count)" }
    if ($sqlContent.TrimEnd() -notmatch "COMMIT;$") { $script:failed++; throw "FAIL [Read-only tx]: missing trailing COMMIT;" }
    $script:passed++
    Write-Host "[PASS] supabase_preflight.sql wraps all queries in single BEGIN TRANSACTION READ ONLY ... COMMIT"

    if ($script:failed -gt 0 -or $script:passed -ne 18) {
        Write-Host "=== FAILED: passed=$($script:passed) failed=$($script:failed) ==="
        $global:LASTEXITCODE = 1
        exit 1
    }

    Write-Host "=== All $($script:passed) supabase_preflight.ps1 tests PASSED ==="
    $global:LASTEXITCODE = 0
    exit 0
} catch {
    Write-Host "[FATAL] $($_.Exception.Message)"
    $global:LASTEXITCODE = 1
    exit 1
}
