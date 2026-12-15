# SPDX-License-Identifier: GPL-3.0-only
# Run after :windowsApp:createDistributable and Test-Windows.ps1.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$inputDir = Join-Path $root 'windowsApp/build/compose/binaries/main/app'
$outputDir = Join-Path $root 'build/compact/windows'
$archive = Join-Path $outputDir 'Levia-0.1.0-compact-x64.7z'
if (!(Test-Path -LiteralPath (Join-Path $inputDir 'Levia/Levia.exe'))) {
    throw 'Build the Windows distribution first.'
}
New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
$staged = Join-Path $outputDir ("Levia-" + [guid]::NewGuid().ToString('N') + '.7z')
Push-Location -LiteralPath $inputDir
try {
    # The dictionary spans both media executables, which contain much of the same code.
    & 7z.exe a -t7z -mx=5 -md=128m -mmt=2 -ms=on -mqs=on -bsp0 $staged 'Levia'
    if ($LASTEXITCODE) { throw 'Archive failed' }
    & 7z.exe t -bsp0 $staged
    if ($LASTEXITCODE) { throw 'Archive verification failed' }
    [IO.File]::Move($staged, $archive, $true)
    Get-FileHash -LiteralPath $archive -Algorithm SHA256
} finally {
    Pop-Location
}
