param([Parameter(Mandatory=$true)][string]$Directory)
$ErrorActionPreference='Stop'
# Windows PowerShell 5.1 uses .NET Framework, which has no PEM export APIs.
# Delegate before creating directories or touching any key files.
if ($PSVersionTable.PSVersion -lt [version]'7.2') {
    $command=Get-Command pwsh.exe -ErrorAction SilentlyContinue
    $candidates=@(
        $(if($command){$command.Source})
        (Join-Path $env:ProgramFiles 'PowerShell\7\pwsh.exe')
        (Join-Path $env:USERPROFILE '.cache\codex-runtimes\codex-primary-runtime\dependencies\native\powershell\pwsh.exe')
    )
    $runtime=$candidates | Where-Object {$_ -and (Test-Path -LiteralPath $_ -PathType Leaf)} | Select-Object -First 1
    if(-not $runtime){throw 'PowerShell 7.2+ is required. Install it, then run this script using pwsh -NoProfile -File.'}
    & $runtime -NoProfile -File $PSCommandPath -Directory $Directory
    if($LASTEXITCODE -ne 0){throw 'Key generation failed in PowerShell 7; existing keys were not overwritten.'}
    return
}
$target=[IO.Path]::GetFullPath($Directory)
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '..'))
if($target -eq $repo -or $target.StartsWith($repo+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw 'Store authentication keys outside the repository.'}
New-Item -ItemType Directory -Force -Path $target | Out-Null
$private=Join-Path $target 'cinema-private.pem'
$public=Join-Path $target 'cinema-public.pem'
if((Test-Path -LiteralPath $private) -or (Test-Path -LiteralPath $public)){throw 'Key files already exist; refusing to overwrite.'}
$rsa=[Security.Cryptography.RSA]::Create(3072)
try {
    [IO.File]::WriteAllText($private,$rsa.ExportPkcs8PrivateKeyPem())
    [IO.File]::WriteAllText($public,$rsa.ExportSubjectPublicKeyInfoPem())
} finally {$rsa.Dispose()}
Write-Host 'Created RSA PEM files. Configure CINEMA_AUTH_PRIVATE_KEY and CINEMA_AUTH_PUBLIC_KEY with their absolute paths. Keep the private file readable only by the backend user.'
