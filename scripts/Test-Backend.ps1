param([string]$ReportDirectory = (Join-Path $env:TEMP 'Cinema-test-results'))
. "$PSScriptRoot/LocalEnvironment.ps1"
Import-CinemaEnvironment
Set-CinemaJava
$ReportDirectory = [IO.Path]::GetFullPath($ReportDirectory)
if ($ReportDirectory.StartsWith($CinemaRepoRoot + '\', [StringComparison]::OrdinalIgnoreCase)) { throw 'Test reports must be outside the repository.' }
New-Item -ItemType Directory -Path $ReportDirectory -Force | Out-Null
# Use an ASCII junction for Maven's .cmd launcher; all report data is physically
# written to the requested outside-repo directory, including during execution.
$stamp = [DateTimeOffset]::UtcNow.ToOffset([TimeSpan]::FromHours(7)).ToString('yyyyMMdd-HHmmss')
$savedResults = Join-Path $ReportDirectory ('verify-' + $stamp)
if (Test-Path -LiteralPath $savedResults) { $savedResults += '-' + [Guid]::NewGuid().ToString('N') }
New-Item -ItemType Directory -Path $savedResults | Out-Null
$aliasDirectory = Join-Path ([IO.Path]::GetTempPath()) ('cinema-tests-' + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $aliasDirectory | Out-Null
$reportStage = Join-Path $aliasDirectory 'reports'
New-Item -ItemType Junction -Path $reportStage -Target $savedResults | Out-Null
& "$PSScriptRoot/Bootstrap-Database.ps1" -TestDatabase
$env:CINEMA_TEST_JDBC_URL = 'jdbc:sqlserver://localhost:14330;databaseName=QuanLiCinemaMappingTest;encrypt=true;trustServerCertificate=true'
Push-Location -LiteralPath (Join-Path $CinemaRepoRoot 'backend')
try {
    & .\mvnw.cmd clean verify "-Dcinema.test.reports-directory=$reportStage"
    if ($LASTEXITCODE -ne 0) { throw 'Maven verify failed.' }
    $results = @(Get-ChildItem -LiteralPath $reportStage -Filter 'TEST-*.xml')
    if ($results.Count -eq 0) { throw 'No test XML produced; do not accept zero executed tests.' }
    $testCount = 0
    $executedSuites = @()
    foreach ($result in $results) {
        [xml]$xml = [IO.File]::ReadAllText($result.FullName)
        $testCount += [int]$xml.testsuite.tests
        if ([int]$xml.testsuite.tests -gt 0) { $executedSuites += [string]$xml.testsuite.name }
        if ([int]$xml.testsuite.failures -ne 0 -or [int]$xml.testsuite.errors -ne 0 -or [int]$xml.testsuite.skipped -ne 0) { throw 'Tests failed or were skipped.' }
    }
    if ($testCount -le 0) { throw 'No tests were executed.' }
    foreach ($suite in @('com.ngtoan.cinema.CinemaApplicationTests','com.ngtoan.cinema.PersistenceMappingTests','com.ngtoan.cinema.SchemaContractTests')) {
        if ($suite -notin $executedSuites) { throw "Required integration suite did not run: $suite" }
    }
    Write-Host "Verified $testCount tests with no failures/errors/skips; results saved: $savedResults"
} finally {
    Pop-Location
    $link = Get-Item -LiteralPath $reportStage -ErrorAction SilentlyContinue
    if ($link -and $link.LinkType -eq 'Junction' -and $link.Target -eq $savedResults) {
        Remove-Item -LiteralPath $reportStage
    }
    if (Test-Path -LiteralPath $aliasDirectory) {
        if (@(Get-ChildItem -LiteralPath $aliasDirectory -Force).Count -eq 0) { Remove-Item -LiteralPath $aliasDirectory }
    }
}
