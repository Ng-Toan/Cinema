param([switch]$TestDatabase)
. "$PSScriptRoot/LocalEnvironment.ps1"
Import-CinemaEnvironment
$database = if ($TestDatabase) { 'QuanLiCinemaMappingTest' } else { 'QuanLiCinema' }
foreach ($name in @($env:CINEMA_DB_USERNAME, $env:CINEMA_FLYWAY_USERNAME)) {
    if ($name -notmatch '^[a-zA-Z][a-zA-Z0-9_]{0,63}$' -or $name -eq 'sa') { throw 'Use dedicated safe SQL login names, not sa.' }
}
$sql = [IO.File]::ReadAllText((Join-Path $CinemaRepoRoot 'database/bootstrap/create-database.sql'))
$values = @{
    Database = $database
    AppLogin = $env:CINEMA_DB_USERNAME
    MigrationLogin = $env:CINEMA_FLYWAY_USERNAME
    AppPassword = $env:CINEMA_DB_PASSWORD.Replace("'", "''")
    MigrationPassword = $env:CINEMA_FLYWAY_PASSWORD.Replace("'", "''")
}
foreach ($key in $values.Keys) { $sql = $sql.Replace('{{' + $key + '}}', $values[$key]) }
Invoke-CinemaSql $sql
Write-Host "Bootstrap completed: $database (schema remains managed by Flyway)."
