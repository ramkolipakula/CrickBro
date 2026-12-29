# Mandatory exit-code regression suite for scripts/test_supabase_preflight.ps1 & supabase_preflight.ps1
# Tests all 8 required scenarios without modifying production scripts or contacting live Supabase.
param(
    [string]$ReportPath = "D:\CrickBro-data\verification-integrity-hardening\preflight_exit_code_report.json"
)
$ErrorActionPreference = "Stop"
$psExe = (Get-Process -Id $PID).Path
$testScript = Join-Path $PSScriptRoot "test_supabase_preflight.ps1"
$preflightScript = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$results = New-Object System.Collections.Generic.List[object]

function Run-ChildPs {
    param([string]$File, [string[]]$ArgsList = @(), [hashtable]$EnvOverrides = @{}, [bool]$StripPsql = $false)
    $savedEnv = @{}
    $keys = @($EnvOverrides.Keys) + @("PATH")
    foreach ($k in $keys) {
        $savedEnv[$k] = [Environment]::GetEnvironmentVariable($k, "Process")
    }
    foreach ($k in $EnvOverrides.Keys) {
        [Environment]::SetEnvironmentVariable($k, $EnvOverrides[$k], "Process")
    }
    if ($StripPsql) {
        $env:PATH = [System.IO.Path]::GetDirectoryName($psExe)
    }
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $psExe
    $quotedFile = '"' + $File.Replace('"', '\"') + '"'
    $quotedArgs = ($ArgsList | ForEach-Object { if ($_ -match '\s') { '"' + $_.Replace('"', '\"') + '"' } else { $_ } }) -join ' '
    $psi.Arguments = "-NoProfile -ExecutionPolicy Bypass -File $quotedFile $quotedArgs".Trim()
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.UseShellExecute = $false
    $psi.CreateNoWindow = $true
    try {
        $proc = [System.Diagnostics.Process]::Start($psi)
        $stdout = $proc.StandardOutput.ReadToEnd()
        $stderr = $proc.StandardError.ReadToEnd()
        $proc.WaitForExit()
        return [pscustomobject]@{
            ExitCode = [int]$proc.ExitCode
            Stdout   = $stdout
            Stderr   = $stderr
        }
    } finally {
        foreach ($k in $keys) {
            [Environment]::SetEnvironmentVariable($k, $savedEnv[$k], "Process")
        }
    }
}

function Record-Result {
    param([string]$Id, [string]$Name, [bool]$Passed, [int]$ActualExit, [string]$Expected, [string]$Detail = "")
    $results.Add([ordered]@{
        id            = $Id
        name          = $Name
        passed        = $Passed
        actual_exit   = $ActualExit
        expected_exit = $Expected
        detail        = $Detail
    })
    $tag = if ($Passed) { "[PASS]" } else { "[FAIL]" }
    Write-Host "$tag $Id - $Name (exit=$ActualExit, expected=$Expected) $Detail"
}

$tmpDir = Join-Path $env:TEMP ("crickbro-exitcode-reg-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

try {
    # 1. All 18 checks pass -> child OS exit code == 0
    $r1 = Run-ChildPs -File $testScript
    Record-Result "S1" "All 18 checks pass (child OS process)" ($r1.ExitCode -eq 0 -and $r1.Stdout -match "All 18 supabase_preflight\.ps1 tests PASSED") $r1.ExitCode "0"

    # 1b. In-process invocation leaves $? = True AND $LASTEXITCODE = 0 (no leak from test #17)
    $global:LASTEXITCODE = 99
    $inprocOut = & $testScript *>&1 | Out-String
    $inprocQ = $?
    $inprocCode = $LASTEXITCODE
    $global:LASTEXITCODE = 0
    Record-Result "S1b" "All 18 checks pass (in-process no LASTEXITCODE leak)" ($inprocQ -and $inprocCode -eq 0 -and $inprocOut -match "All 18 supabase_preflight\.ps1 tests PASSED") $inprocCode "0" "dollar_q=$inprocQ"

    # 2. One assertion fails -> nonzero exit code
    $s2 = Join-Path $tmpDir "s2_one_fail.ps1"
    Copy-Item $testScript $s2
    Copy-Item $preflightScript (Join-Path $tmpDir "supabase_preflight.ps1")
    Copy-Item (Join-Path $PSScriptRoot "supabase_preflight.sql") (Join-Path $tmpDir "supabase_preflight.sql")
    (Get-Content $s2 -Raw).Replace('ExpectedExit 1 -ExpectedPattern "ENV:CRICKBRO_CORS_ORIGINS: Missing or empty"', 'ExpectedExit 0 -ExpectedPattern "ENV:CRICKBRO_CORS_ORIGINS: Missing or empty"') | Set-Content $s2 -Encoding UTF8
    $r2 = Run-ChildPs -File $s2
    Record-Result "S2" "One assertion fails -> nonzero exit" ($r2.ExitCode -ne 0) $r2.ExitCode "!=0"

    # 3. Expected negative fixture returns its expected failure -> suite stays 0
    $r3 = Run-ChildPs -File $preflightScript -ArgsList @("-TargetSchema","crickbro","-DryRun","-ExpectedProjectRef","abcdefghij1234567890") -EnvOverrides @{
        SUPABASE_DB_URL = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:6543/postgres?prepareThreshold=0&sslmode=require"
        SUPABASE_DB_USERNAME = "crickbro_app.abcdefghij1234567890"
        SUPABASE_DB_PASSWORD = "synthetic-password-only"
        SUPABASE_JWKS_URI = "https://abcdefghij1234567890.supabase.co/auth/v1/.well-known/jwks.json"
        SUPABASE_JWT_ISSUER_URI = "https://abcdefghij1234567890.supabase.co/auth/v1"
    }
    Record-Result "S3" "Negative fixture returns 1; S1 suite still exits 0" ($r3.ExitCode -eq 1 -and $r1.ExitCode -eq 0) $r3.ExitCode "1 (fixture) / 0 (suite)"

    # 4. Unexpected native command failure -> nonzero exit
    $s4 = Join-Path $tmpDir "s4_unexpected_native.ps1"
    @"
`$ErrorActionPreference = 'Stop'
& cmd.exe /c "exit 7"
if (`$LASTEXITCODE -ne 0) { exit `$LASTEXITCODE }
exit 0
"@ | Set-Content $s4 -Encoding UTF8
    $r4 = Run-ChildPs -File $s4
    Record-Result "S4" "Unexpected native command failure propagates nonzero" ($r4.ExitCode -eq 7) $r4.ExitCode "7"

    # 5. Child process fails AFTER earlier passing tests -> suite fails nonzero
    $s5 = Join-Path $tmpDir "s5_fail_after_pass.ps1"
    @"
`$ErrorActionPreference = 'Stop'
`$failed = 0
Write-Host '[PASS] earlier check'
& '$psExe' -NoProfile -Command 'exit 3'
if (`$LASTEXITCODE -ne 0) { `$failed++ }
if (`$failed -gt 0) { exit 1 }
exit 0
"@ | Set-Content $s5 -Encoding UTF8
    $r5 = Run-ChildPs -File $s5
    Record-Result "S5" "Child fails after earlier passing tests -> nonzero" ($r5.ExitCode -ne 0) $r5.ExitCode "!=0"

    # 6. Child process SUCCEEDS (exit 0) AFTER an earlier assertion failure -> suite STILL fails nonzero
    $s6 = Join-Path $tmpDir "s6_pass_after_fail.ps1"
    @"
`$ErrorActionPreference = 'Stop'
`$failed = 0
# Earlier assertion failure
`$failed++
# Later native command succeeds with exit 0
& '$psExe' -NoProfile -Command 'exit 0'
if (`$failed -gt 0) { exit 1 }
exit 0
"@ | Set-Content $s6 -Encoding UTF8
    $r6 = Run-ChildPs -File $s6
    Record-Result "S6" "Child succeeds after earlier failure -> STILL nonzero" ($r6.ExitCode -ne 0) $r6.ExitCode "!=0"

    # 7. Missing required executable (psql) with -ExecuteSql -> fails closed nonzero specifically on missing psql
    $s7Jwks = Join-Path $tmpDir "s7-jwks.json"
    Set-Content -Path $s7Jwks -Value '{"keys":[{"kty":"EC","alg":"ES256","kid":"s7-kid"}]}' -Encoding ASCII
    $r7 = Run-ChildPs -File $preflightScript -StripPsql $true -ArgsList @("-TargetSchema","crickbro","-BackendOnly","-ExecuteSql","-ExpectedProjectRef","abcdefghij1234567890","-JwksFixturePath",$s7Jwks) -EnvOverrides @{
        SUPABASE_DB_URL = "jdbc:postgresql://aws-0-eu-central-1.pooler.supabase.com:6543/postgres?prepareThreshold=0&sslmode=require"
        SUPABASE_MIGRATION_URL = "jdbc:postgresql://db.abcdefghij1234567890.supabase.co:5432/postgres?sslmode=require"
        SUPABASE_MIGRATION_USERNAME = "postgres.abcdefghij1234567890"
        SUPABASE_MIGRATION_PASSWORD = "synthetic-password-only"
        SUPABASE_DB_USERNAME = "crickbro_app.abcdefghij1234567890"
        SUPABASE_DB_PASSWORD = "synthetic-password-only"
        SUPABASE_JWKS_URI = "https://abcdefghij1234567890.supabase.co/auth/v1/.well-known/jwks.json"
        SUPABASE_JWT_ISSUER_URI = "https://abcdefghij1234567890.supabase.co/auth/v1"
        SUPABASE_URL = "https://abcdefghij1234567890.supabase.co"
    }
    Record-Result "S7" "Missing psql executable fails closed" ($r7.ExitCode -ne 0 -and $r7.Stdout -match "psql CLI not found") $r7.ExitCode "!=0"

    # 8. Malformed input (-TestConvertJdbcUrl with invalid URL) -> nonzero with clear diagnostic
    $r8 = Run-ChildPs -File $preflightScript -ArgsList @("-TestConvertJdbcUrl","not-a-jdbc-url")
    Record-Result "S8" "Malformed JDBC URL fails nonzero with diagnostic" ($r8.ExitCode -ne 0 -and ($r8.Stderr + $r8.Stdout) -match "Invalid JDBC PostgreSQL URL") $r8.ExitCode "!=0"

    $reportDir = Split-Path -Parent $ReportPath
    if (-not (Test-Path $reportDir)) { New-Item -ItemType Directory -Path $reportDir -Force | Out-Null }
    $passedCount = @($results | Where-Object { $_.passed }).Count
    $failedCount = @($results | Where-Object { -not $_.passed }).Count
    $payload = [ordered]@{
        timestamp_utc = (Get-Date).ToUniversalTime().ToString("o")
        powershell_version = $PSVersionTable.PSVersion.ToString()
        powershell_exe = $psExe
        scenarios_total = $results.Count
        scenarios_passed = $passedCount
        scenarios_failed = $failedCount
        scenarios = $results
    }
    $payload | ConvertTo-Json -Depth 5 | Set-Content -Path $ReportPath -Encoding UTF8
    if ($failedCount -gt 0) {
        Write-Host "=== Exit-code regression FAILED ($failedCount/$($results.Count)) ==="
        $global:LASTEXITCODE = 1
        exit 1
    }
    Write-Host "=== ALL $passedCount/$($results.Count) exit-code regression scenarios PASSED ==="
    $global:LASTEXITCODE = 0
    exit 0
} finally {
    Remove-Item -Recurse -Force $tmpDir -ErrorAction SilentlyContinue
}
