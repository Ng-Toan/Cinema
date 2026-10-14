. "$PSScriptRoot/LocalEnvironment.ps1"
Import-CinemaEnvironment
Set-CinemaJava
$env:SPRING_PROFILES_ACTIVE = 'local'
Push-Location -LiteralPath (Join-Path $CinemaRepoRoot 'backend')
try {
    & .\mvnw.cmd spring-boot:run '-Dspring-boot.run.jvmArguments=-Duser.timezone=UTC'
    if ($LASTEXITCODE -ne 0) { throw 'Backend startup failed.' }
} finally { Pop-Location }
