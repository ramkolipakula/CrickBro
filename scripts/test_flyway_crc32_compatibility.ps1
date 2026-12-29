# Independent Flyway 10.20.1 CRC32 compatibility audit & regression test
$ErrorActionPreference = "Stop"

$jar = Join-Path $env:USERPROFILE ".m2\repository\org\flywaydb\flyway-core\10.20.1\flyway-core-10.20.1.jar"
if (-not (Test-Path $jar)) {
    throw "Missing resolved flyway-core JAR at $jar"
}

$src = Get-Content (Join-Path $PSScriptRoot "invoke_supabase_flyway_history_check.ps1") -Raw
if ($src -match '(?s)Add-Type -TypeDefinition @"\r?\n(.+?)\r?\n"@') {
    if (-not ("CrickBroFlywayCrc32" -as [type])) {
        Add-Type -TypeDefinition $matches[1]
    }
} else {
    throw "Could not extract CrickBroFlywayCrc32 from invoke_supabase_flyway_history_check.ps1"
}

$tmp = Join-Path $env:TEMP ("flyway-crc-audit-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmp -Force | Out-Null

try {
    $fixtures = [ordered]@{
        "lf"             = [System.Text.Encoding]::UTF8.GetBytes("SELECT 1;`nSELECT 2;`n")
        "crlf"           = [System.Text.Encoding]::UTF8.GetBytes("SELECT 1;`r`nSELECT 2;`r`n")
        "utf8_bom"       = [byte[]](0xEF,0xBB,0xBF) + [System.Text.Encoding]::UTF8.GetBytes("SELECT 1;`n")
        "empty_lines"    = [System.Text.Encoding]::UTF8.GetBytes("SELECT 1;`n`n`nSELECT 2;`n")
        "trailing_nl"    = [System.Text.Encoding]::UTF8.GetBytes("SELECT 1;`nSELECT 2;`n`n")
        "non_ascii_utf8" = [System.Text.Encoding]::UTF8.GetBytes("-- CrickBro cafe naive`nSELECT '🏏';`n")
    }

    $fixturePaths = @()
    foreach ($k in $fixtures.Keys) {
        $p = Join-Path $tmp "$k.sql"
        [System.IO.File]::WriteAllBytes($p, $fixtures[$k])
        $fixturePaths += $p
    }

    $javaCode = @'
import java.nio.charset.StandardCharsets;
import org.flywaydb.core.internal.resource.filesystem.FileSystemResource;
import org.flywaydb.core.internal.resolver.ChecksumCalculator;

public class CheckCrc {
    public static void main(String[] args) {
        for (String path : args) {
            FileSystemResource res = new FileSystemResource(null, path, StandardCharsets.UTF_8, false);
            int crc = ChecksumCalculator.calculate(res);
            System.out.println(path + "|" + crc);
        }
    }
}
'@
    $javaFile = Join-Path $tmp "CheckCrc.java"
    Set-Content -Path $javaFile -Value $javaCode -Encoding ASCII

    & javac -cp $jar $javaFile
    if ($LASTEXITCODE -ne 0) { throw "javac failed with exit code $LASTEXITCODE" }

    $migDir = Join-Path (Split-Path $PSScriptRoot -Parent) "backend\src\main\resources\db\migration"
    $migFiles = Get-ChildItem $migDir -Filter "V*.sql" | Sort-Object {
        if ($_.Name -match '^V(\d+)__') { [int]$matches[1] } else { 0 }
    } | Select-Object -ExpandProperty FullName

    $allFiles = $fixturePaths + $migFiles
    $javaOut = & java -cp "$tmp;$jar" CheckCrc @allFiles
    if ($LASTEXITCODE -ne 0) { throw "java failed with exit code $LASTEXITCODE" }

    $mismatches = 0
    $negativeCount = 0
    foreach ($line in $javaOut) {
        $parts = $line -split '\|'
        $f = $parts[0]
        $flywayCrc = [int]$parts[1]
        $customCrc = [CrickBroFlywayCrc32]::CalculateFileChecksum($f)
        $name = Split-Path $f -Leaf
        $match = ($flywayCrc -eq $customCrc)
        if (-not $match) { $mismatches++ }
        if ($flywayCrc -lt 0) { $negativeCount++ }
        Write-Host ("  {0,-45} Flyway={1,12} Custom={2,12} Match={3}" -f $name, $flywayCrc, $customCrc, $match)
    }

    if ($mismatches -gt 0) { throw "FAIL: $mismatches checksum mismatch(es) detected" }
    if ($negativeCount -eq 0) { throw "FAIL: expected at least one negative signed Int32 checksum" }
    Write-Host "=== ALL $($allFiles.Count) FILES ($($fixturePaths.Count) fixtures + $($migFiles.Count) migrations, $negativeCount negative Int32) MATCHED FLYWAY 10.20.1 EXACTLY ==="
    $global:LASTEXITCODE = 0
} finally {
    Remove-Item -Recurse -Force $tmp -ErrorAction SilentlyContinue
}
exit 0
