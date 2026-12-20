# SPDX-License-Identifier: GPL-3.0-only
param([string]$AppRoot = '')
$ErrorActionPreference = 'Stop'
$project = Split-Path $PSScriptRoot
if (!$AppRoot) { $AppRoot = Join-Path $project 'windowsApp/build/compose/binaries/main/app' }
$executable = (Resolve-Path (Join-Path $AppRoot 'Levia/Levia.exe')).Path
$resources = Join-Path (Split-Path $executable) 'app/resources/components'
$python = Join-Path $resources 'python/python.exe'
$ffmpeg = Join-Path $resources 'media'
& $python -V
if ($LASTEXITCODE) { throw 'Python unavailable' }
& "$ffmpeg/ffprobe.exe" -version | Select-Object -First 1
if ($LASTEXITCODE) { throw 'FFprobe unavailable' }
& "$ffmpeg/ffmpeg.exe" -version | Select-Object -First 1
if ($LASTEXITCODE) { throw 'FFmpeg unavailable' }
& "$resources/node/node.exe" --version
if ($LASTEXITCODE) { throw 'Node unavailable' }

$testRoot = Join-Path $project '.raven-dev/desktop-check'
New-Item -ItemType Directory -Force -Path $testRoot | Out-Null
$launcher = Start-Process -FilePath $executable -PassThru -WindowStyle Hidden -Environment @{LOCALAPPDATA=$testRoot}
$limit = [DateTime]::UtcNow.AddSeconds(45)
do {
    $childIds = Get-CimInstance Win32_Process -Filter "ParentProcessId=$($launcher.Id)" |
        Where-Object ExecutablePath -eq $executable | Select-Object -ExpandProperty ProcessId
    $window = Get-Process -Id (@($launcher.Id) + @($childIds | Where-Object { $_ })) -ErrorAction SilentlyContinue |
        Where-Object { $_.MainWindowTitle -eq 'Levia' -and $_.Responding } | Select-Object -First 1
    if ($window) { break }
    Start-Sleep -Milliseconds 250
} while ([DateTime]::UtcNow -lt $limit -and !$launcher.HasExited)
if (!$window) { throw 'Levia window did not become responsive' }
if (!$window.CloseMainWindow()) { throw 'Levia did not accept a close request' }
if (!$launcher.WaitForExit(15000)) { throw 'Levia did not exit in time' }
if ($launcher.ExitCode -ne 0) { throw "Levia exited with code $($launcher.ExitCode)" }
Write-Output 'Levia started and closed normally.'
