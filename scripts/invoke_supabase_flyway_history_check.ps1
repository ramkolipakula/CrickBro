<#
.SYNOPSIS
    Read-only Flyway schema history & V1-V10 checksum verification over Session Pooler 5432.
    Computes Flyway-compatible signed 32-bit CRC32 checksums (UTF-8 line-normalized).
    Never passes credentials on command lines; restores PGPASSWORD and PGCONNECT_TIMEOUT.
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
    throw "FLYWAY CHECK BLOCKED: SUPABASE_MIGRATION_URL, SUPABASE_MIGRATION_USERNAME, and SUPABASE_MIGRATION_PASSWORD are required."
}
if ($migUrl -match ":6543/" -or $migUrl -notmatch ":5432/") {
    throw "FLYWAY CHECK BLOCKED: SUPABASE_MIGRATION_URL must use Session Pooler port 5432, never 6543."
}
if ($migUrl -notmatch ("^jdbc:postgresql://" + [regex]::Escape($ExpectedPoolerHost) + ":5432/")) {
    throw "FLYWAY CHECK BLOCKED: SUPABASE_MIGRATION_URL host must be '$ExpectedPoolerHost' on port 5432."
}
if ($migUrl -notmatch "sslmode=require") {
    throw "FLYWAY CHECK BLOCKED: SUPABASE_MIGRATION_URL must require TLS (sslmode=require)."
}
if ($migUser -ne "postgres.$ExpectedProjectRef") {
    throw "FLYWAY CHECK BLOCKED: SUPABASE_MIGRATION_USERNAME must be postgres.$ExpectedProjectRef."
}

if ($TargetSchema -notmatch '^[a-zA-Z_][a-zA-Z0-9_]*$') {
    throw "FLYWAY CHECK BLOCKED: Invalid TargetSchema identifier '$TargetSchema'."
}

$preflightScript = Join-Path $PSScriptRoot "supabase_preflight.ps1"
$migLibpq = & $preflightScript -TestConvertJdbcUrl $migUrl
if ($LASTEXITCODE -ne 0 -or [string]::IsNullOrWhiteSpace($migLibpq)) { throw "FLYWAY CHECK BLOCKED: JDBC URL conversion failed (exit=$LASTEXITCODE)." }

if (-not ("CrickBroFlywayCrc32" -as [type])) {
    Add-Type -TypeDefinition @"
using System;
using System.IO;
using System.Text;

public static class CrickBroFlywayCrc32 {
    private static readonly uint[] Table = BuildTable();
    private static uint[] BuildTable() {
        var t = new uint[256];
        for (uint i = 0; i < 256; i++) {
            uint c = i;
            for (int k = 0; k < 8; k++) {
                c = ((c & 1) != 0) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
            }
            t[i] = c;
        }
        return t;
    }

    public static int CalculateFileChecksum(string path) {
        uint crc = 0xFFFFFFFFu;
        using (var sr = new StreamReader(path, new UTF8Encoding(false), true)) {
            string line;
            bool first = true;
            while ((line = sr.ReadLine()) != null) {
                if (first && line.Length > 0 && line[0] == '\uFEFF') {
                    line = line.Substring(1);
                }
                first = false;
                byte[] bytes = Encoding.UTF8.GetBytes(line);
                for (int i = 0; i < bytes.Length; i++) {
                    crc = Table[(crc ^ bytes[i]) & 0xFF] ^ (crc >> 8);
                }
            }
        }
        return unchecked((int)(crc ^ 0xFFFFFFFFu));
    }
}
"@
}

$migrationDir = Join-Path (Split-Path $PSScriptRoot -Parent) "backend\src\main\resources\db\migration"
$localMigrations = Get-ChildItem -Path $migrationDir -Filter "V*.sql" | Sort-Object {
    if ($_.Name -match '^V(\d+)__') { [int]$matches[1] } else { 0 }
}

$expected = @{}
Write-Host "=== Local Migration Files ($($localMigrations.Count)) ==="
foreach ($m in $localMigrations) {
    if ($m.Name -match '^V(\d+)__(.+)\.sql$') {
        $ver = $matches[1]
        $desc = $matches[2] -replace '_', ' '
        $crc = [CrickBroFlywayCrc32]::CalculateFileChecksum($m.FullName)
        $expected[$ver] = [PSCustomObject]@{
            Version     = $ver
            Description = $desc
            Checksum    = $crc
            FileName    = $m.Name
        }
        Write-Host ("  V{0}: {1} (flyway_crc32={2})" -f $ver, $m.Name, $crc)
    }
}

$prevPw = $env:PGPASSWORD
$prevTo = $env:PGCONNECT_TIMEOUT
try {
    $env:PGPASSWORD = $migPass
    $env:PGCONNECT_TIMEOUT = "10"

    $probeSql = ("BEGIN TRANSACTION READ ONLY; SELECT CASE WHEN to_regclass('{0}.flyway_schema_history') IS NULL THEN 'ABSENT' ELSE 'PRESENT' END; COMMIT;" -f $TargetSchema)
    $probeOut = & psql $migLibpq -U $migUser -v "ON_ERROR_STOP=1" -tAc $probeSql
    if ($LASTEXITCODE -ne 0) {
        throw "Flyway history probe psql exited with code $LASTEXITCODE"
    }
    $state = ($probeOut | Out-String).Trim()
    if ($state -eq "ABSENT") {
        Write-Host ("FRESH_DATABASE - ALL MIGRATIONS PENDING ({0}.flyway_schema_history does not exist)." -f $TargetSchema)
        Write-Host "[PASS] Read-only Flyway history check completed (exit=0)."
        $global:LASTEXITCODE = 0
        exit 0
    }

    $selectSql = ("BEGIN TRANSACTION READ ONLY; SELECT concat_ws('|', installed_rank::text, COALESCE(version,''), COALESCE(description,''), COALESCE(type,''), COALESCE(checksum::text,''), COALESCE(installed_by,''), COALESCE(installed_on::text,''), success::text) FROM {0}.flyway_schema_history ORDER BY installed_rank; COMMIT;" -f $TargetSchema)
    $rowsOut = & psql $migLibpq -U $migUser -v "ON_ERROR_STOP=1" -tAc $selectSql
    if ($LASTEXITCODE -ne 0) {
        throw "Flyway history select psql exited with code $LASTEXITCODE"
    }

    $errors = New-Object System.Collections.Generic.List[string]
    $seenVersions = @{}
    $installedCount = 0

    foreach ($rawLine in ($rowsOut -split "`r?`n")) {
        $line = $rawLine.Trim()
        if ([string]::IsNullOrWhiteSpace($line)) { continue }
        $parts = $line -split '\|'
        if ($parts.Count -lt 8) { continue }

        $ver      = $parts[1].Trim()
        $desc     = $parts[2].Trim()
        $type     = $parts[3].Trim()
        $checksum = $parts[4].Trim()
        $success  = $parts[7].Trim()

        $installedCount++
        if ($success -notin @('t', 'true', 'TRUE', '1')) {
            $errors.Add("FAILED_MIGRATION: version=$ver ($desc) has success=$success")
        }
        if ($seenVersions.ContainsKey($ver)) {
            $errors.Add("DUPLICATE_VERSION: version=$ver appears multiple times")
        }
        $seenVersions[$ver] = $true

        if (-not $expected.ContainsKey($ver)) {
            $errors.Add("UNEXPECTED_VERSION: version=$ver ($desc) is not in local V1-V$($expected.Count)")
        } else {
            $exp = $expected[$ver]
            if ($type -ne 'SQL') {
                $errors.Add("UNEXPECTED_TYPE: version=$ver has type=$type (expected SQL)")
            }
            if ($checksum -ne $exp.Checksum.ToString()) {
                $errors.Add("CHECKSUM_MISMATCH: version=$ver db=$checksum expected=$($exp.Checksum)")
            }
        }
    }

    foreach ($ver in $expected.Keys) {
        if (-not $seenVersions.ContainsKey($ver)) {
            $errors.Add("MISSING_VERSION: version=$ver ($($expected[$ver].FileName)) not installed")
        }
    }

    if ($errors.Count -gt 0) {
        foreach ($e in $errors) { Write-Host "[FAIL] $e" }
        throw "FLYWAY HISTORY AUDIT FAILED ($($errors.Count) issue(s) detected)"
    }

    Write-Host "[PASS] Flyway history verified: $installedCount/$($expected.Count) migrations match V1-V$($expected.Count) checksums, types, and success=true (exit=0)."
} finally {
    if ($null -eq $prevPw) { Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue } else { $env:PGPASSWORD = $prevPw }
    if ($null -eq $prevTo) { Remove-Item Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue } else { $env:PGCONNECT_TIMEOUT = $prevTo }
}
$global:LASTEXITCODE = 0
exit 0
