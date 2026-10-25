$ErrorActionPreference = 'Stop'
$CinemaRepoRoot = Split-Path $PSScriptRoot -Parent

function Import-CinemaEnvironment {
    $path = Join-Path $CinemaRepoRoot '.env'

    if (-not (Test-Path -LiteralPath $path)) {
        throw 'Run scripts/Initialize-LocalEnv.ps1 first.'
    }

    foreach ($line in [IO.File]::ReadAllLines($path)) {
        if ($line.Trim().Length -eq 0 -or $line.TrimStart().StartsWith('#')) {
            continue
        }

        if ($line -notmatch '^([A-Z][A-Z0-9_]*)=(.*)$') {
            throw 'Invalid .env format; use unquoted KEY=value lines.'
        }

        [Environment]::SetEnvironmentVariable(
            $Matches[1],
            $Matches[2],
            'Process'
        )
    }

    $requiredKeys = @(
        'MSSQL_SA_PASSWORD'
        'CINEMA_DB_USERNAME'
        'CINEMA_DB_PASSWORD'
        'CINEMA_FLYWAY_USERNAME'
        'CINEMA_FLYWAY_PASSWORD'
    )

    foreach ($key in $requiredKeys) {
        if ([string]::IsNullOrWhiteSpace(
            [Environment]::GetEnvironmentVariable($key, 'Process')
        )) {
            throw "Missing environment key: $key"
        }
    }
}

function Invoke-CinemaSql(
    [string]$Sql,
    [string]$Database = 'master'
) {
    if ($Database -notin @(
        'master'
        'QuanLiCinema'
        'QuanLiCinemaMappingTest'
    )) {
        throw 'Unapproved database target'
    }

    Push-Location -LiteralPath $CinemaRepoRoot

    try {
        $Sql | docker compose exec -T sqlserver bash -c 'export SQLCMDPASSWORD="$MSSQL_SA_PASSWORD"; exec /opt/mssql-tools18/bin/sqlcmd -S localhost -U sa -C -b -d "$1"' -- $Database

        if ($LASTEXITCODE -ne 0) {
            throw 'SQL execution failed in Cinema container.'
        }
    } finally {
        Pop-Location
    }
}

function Set-CinemaJava {
    if ($env:JAVA_HOME) {
        $java = Join-Path $env:JAVA_HOME 'bin/java.exe'

        if (-not (Test-Path -LiteralPath $java -PathType Leaf)) {
            throw 'JAVA_HOME must point to a JDK 21 installation containing bin/java.exe.'
        }
    } else {
        $command = Get-Command java `
            -CommandType Application `
            -ErrorAction SilentlyContinue |
            Select-Object -First 1

        if (-not $command) {
            throw 'Java 21 was not found. Set JAVA_HOME or add JDK 21 to PATH.'
        }

        $java = $command.Source
    }

    $startInfo = New-Object System.Diagnostics.ProcessStartInfo
    $startInfo.FileName = $java
    $startInfo.Arguments = '-XshowSettings:properties -version'
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true

    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $startInfo

    try {
        Write-Host 'Checking Java 21...'

        [void]$process.Start()

        # Read both streams concurrently to avoid blocking.
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()

        if (-not $process.WaitForExit(10000)) {
            $process.Kill()
            $process.WaitForExit()
            throw 'Java version check timed out after 10 seconds.'
        }

        $stdout = $stdoutTask.GetAwaiter().GetResult()
        $stderr = $stderrTask.GetAwaiter().GetResult()
        $version = $stdout + "`n" + $stderr

        if ($process.ExitCode -ne 0 -or
            $version -notmatch '(?m)^\s*java.specification.version\s*=\s*21\s*$') {
            throw 'Cinema requires Java 21. Select JDK 21 using JAVA_HOME or PATH, then retry.'
        }

        Write-Host 'Java 21 OK.'
    } finally {
        $process.Dispose()
    }

    if ($env:JAVA_HOME) {
        $javaBin = Join-Path $env:JAVA_HOME 'bin'
        $env:Path = "$javaBin;$env:Path"
    }
}