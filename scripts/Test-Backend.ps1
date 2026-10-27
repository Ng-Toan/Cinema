param([string]$ReportDirectory = (Join-Path $env:TEMP 'Cinema-test-results'))
$ErrorActionPreference = 'Stop'
# Path/link APIs below require modern .NET. Delegate before loading configuration.
if ($PSVersionTable.PSVersion -lt [version]'7.2') {
    $command = Get-Command pwsh.exe -CommandType Application -ErrorAction SilentlyContinue
    $candidates = @(
        $(if ($command) { $command.Source })
        (Join-Path $env:ProgramFiles 'PowerShell\7\pwsh.exe')
        (Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\native\powershell\pwsh.exe')
    )
    $runtime = $null
    foreach ($candidate in ($candidates | Select-Object -Unique)) {
        if (-not $candidate -or -not (Test-Path -LiteralPath $candidate -PathType Leaf)) { continue }
        try {
            $version = & $candidate -NoProfile -Command '$PSVersionTable.PSVersion.ToString()' 2>$null
            if ($LASTEXITCODE -eq 0 -and [version]($version | Select-Object -Last 1) -ge [version]'7.2') {
                $runtime = $candidate
                break
            }
        } catch { continue }
    }
    if (-not $runtime) { throw 'PowerShell 7.2+ is required. Install it, then run this script using pwsh -NoProfile -File.' }
    & $runtime -NoProfile -File $PSCommandPath -ReportDirectory $ReportDirectory
    if ($LASTEXITCODE -ne 0) { throw 'Backend verification failed. See the test output above.' }
    return
}
. "$PSScriptRoot/LocalEnvironment.ps1"

# Resolve existing ancestors too: an outside-repo junction may point into the repo.
function Resolve-ReportPath([string]$Path) {
    $full = [IO.Path]::GetFullPath($Path)
    $resolved = [IO.Path]::GetPathRoot($full)
    foreach ($part in $full.Substring($resolved.Length).Split([char[]]'\/', [StringSplitOptions]::RemoveEmptyEntries)) {
        $resolved = Join-Path $resolved $part
        $item = Get-Item -LiteralPath $resolved -Force -ErrorAction SilentlyContinue
        if ($item) {
            if (-not $item.PSIsContainer) { throw 'Report path must be a directory.' }
            if ($item.Attributes -band [IO.FileAttributes]::ReparsePoint) {
                $target = $item.ResolveLinkTarget($true)
                if (-not $target -or -not $target.Exists) { throw 'Cannot safely resolve report directory link.' }
                $resolved = $target.FullName
            }
        }
    }
    return [IO.Path]::TrimEndingDirectorySeparator($resolved)
}

$ReportDirectory = Resolve-ReportPath $ReportDirectory
$repo = Resolve-ReportPath $CinemaRepoRoot
if ($ReportDirectory -eq $repo -or $ReportDirectory.StartsWith($repo + '\', [StringComparison]::OrdinalIgnoreCase)) {
    throw 'Test reports must be outside the repository.'
}
Import-CinemaEnvironment
Set-CinemaJava
$savedResults = Join-Path $ReportDirectory ('verify-' + [Guid]::NewGuid().ToString('N'))
$aliasDirectory = Join-Path ([IO.Path]::GetTempPath()) ('cinema-tests-' + [Guid]::NewGuid().ToString('N'))
$reportStage = Join-Path $aliasDirectory 'reports'
try {
    New-Item -ItemType Directory -Path $savedResults -Force | Out-Null
    New-Item -ItemType Directory -Path $aliasDirectory | Out-Null
    # Keep an ASCII report argument: Maven's Windows .cmd launcher corrupts Unicode.
    New-Item -ItemType Junction -Path $reportStage -Target $savedResults | Out-Null
    & "$PSScriptRoot/Bootstrap-Database.ps1" -TestDatabase
    $env:CINEMA_TEST_JDBC_URL = 'jdbc:sqlserver://localhost:14330;databaseName=QuanLiCinemaMappingTest;encrypt=true;trustServerCertificate=true'
    Push-Location -LiteralPath (Join-Path $CinemaRepoRoot 'backend')
    try {
        & .\mvnw.cmd clean verify "-Dcinema.test.reports-directory=$reportStage"
        if ($LASTEXITCODE -ne 0) { throw "Maven verify failed (exit $LASTEXITCODE). Reports: $savedResults" }
    } finally { Pop-Location }
    # Maven owns the local result. CI additionally requires named suites and no skips.
    Write-Host "Maven verify completed; results saved: $savedResults"
} finally {
    $link = Get-Item -LiteralPath $reportStage -Force -ErrorAction SilentlyContinue
    if ($link -and $link.LinkType -eq 'Junction' -and $link.ResolveLinkTarget($true).FullName -eq $savedResults) {
        [IO.Directory]::Delete($reportStage) # Remove the link only, never its target.
    }
    if ((Test-Path -LiteralPath $aliasDirectory) -and @(Get-ChildItem -LiteralPath $aliasDirectory -Force).Count -eq 0) {
        [IO.Directory]::Delete($aliasDirectory)
    }
}
