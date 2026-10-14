. "$PSScriptRoot/LocalEnvironment.ps1"
$path = Join-Path $CinemaRepoRoot '.env'
if (Test-Path -LiteralPath $path) {
    Import-CinemaEnvironment
    Write-Host 'Existing .env retained; no passwords changed.'
    return
}
function New-CinemaPassword {
    $bytes = New-Object byte[] 32
    [Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
    return 'Aa1!' + [Convert]::ToHexString($bytes)
}
$content = @(
    'MSSQL_SA_PASSWORD=' + (New-CinemaPassword)
    'CINEMA_DB_USERNAME=cinema_app'
    'CINEMA_DB_PASSWORD=' + (New-CinemaPassword)
    'CINEMA_FLYWAY_USERNAME=cinema_migration'
    'CINEMA_FLYWAY_PASSWORD=' + (New-CinemaPassword)
) -join "`n"
$stream = [IO.File]::Open($path, [IO.FileMode]::CreateNew, [IO.FileAccess]::Write, [IO.FileShare]::None)
try {
    $bytes = [Text.UTF8Encoding]::new($false).GetBytes($content + "`n")
    $stream.Write($bytes, 0, $bytes.Length)
} finally { $stream.Dispose() }
Write-Host 'Created ignored .env with three independent generated passwords.'
