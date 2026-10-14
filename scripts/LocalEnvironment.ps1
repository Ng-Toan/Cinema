$ErrorActionPreference = 'Stop'
$CinemaRepoRoot = Split-Path $PSScriptRoot -Parent

function Import-CinemaEnvironment {
    $path = Join-Path $CinemaRepoRoot '.env'
    if (-not (Test-Path -LiteralPath $path)) { throw 'Run scripts/Initialize-LocalEnv.ps1 first.' }
    foreach ($line in [IO.File]::ReadAllLines($path)) {
        if ($line.Trim().Length -eq 0 -or $line.TrimStart().StartsWith('#')) { continue }
        if ($line -notmatch '^([A-Z][A-Z0-9_]*)=(.*)$') { throw 'Invalid .env format; use unquoted KEY=value lines.' }
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
    foreach ($key in @('MSSQL_SA_PASSWORD','CINEMA_DB_USERNAME','CINEMA_DB_PASSWORD','CINEMA_FLYWAY_USERNAME','CINEMA_FLYWAY_PASSWORD')) {
        if ([string]::IsNullOrWhiteSpace([Environment]::GetEnvironmentVariable($key))) { throw "Missing environment key: $key" }
    }
}

function Invoke-CinemaSql([string]$Sql, [string]$Database = 'master') {
    if ($Database -notin @('master','QuanLiCinema','QuanLiCinemaMappingTest')) { throw 'Unapproved database target' }
    Push-Location -LiteralPath $CinemaRepoRoot
    try {
        $Sql | docker compose exec -T sqlserver bash -c 'export SQLCMDPASSWORD="$MSSQL_SA_PASSWORD"; exec /opt/mssql-tools18/bin/sqlcmd -S localhost -U sa -C -b -d "$1"' -- $Database
        if ($LASTEXITCODE -ne 0) { throw 'SQL execution failed in Cinema container.' }
    } finally { Pop-Location }
}

function Set-CinemaJava {
    if (-not $env:JAVA_HOME) {
        $candidate = 'C:\Program Files\Java\jdk-21.0.10'
        if (Test-Path -LiteralPath (Join-Path $candidate 'bin/java.exe')) { $env:JAVA_HOME = $candidate }
    }
    if (-not $env:JAVA_HOME) { throw 'Set JAVA_HOME to JDK 21.' }
    $env:Path = "$env:JAVA_HOME\bin;$env:Path"
}
