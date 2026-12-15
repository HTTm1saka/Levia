# SPDX-License-Identifier: GPL-3.0-only
#requires -Version 7.4
# Build the published sources locally. No installation, upload, or key export.
[CmdletBinding()]
param(
    [ValidateSet('Android','Windows','Both')][string]$Target = 'Both',
    [string]$SourceZip,
    [string]$ToolCache,
    [switch]$Offline,
    [string]$OutputDirectory = (Join-Path $PWD 'Levia-local')
)
$ErrorActionPreference = 'Stop'
if (!$IsWindows -or [Runtime.InteropServices.RuntimeInformation]::OSArchitecture -ne 'X64') {
    throw 'Use Windows x64 and PowerShell 7.4+.'
}
if (!$env:JAVA_HOME -or !(Test-Path "$env:JAVA_HOME/bin/jpackage.exe") -or
    !(Select-String -LiteralPath "$env:JAVA_HOME/release" -Pattern '^JAVA_VERSION="17[."]' -Quiet)) {
    throw 'Set JAVA_HOME to a full JDK 17 installation.'
}
if (!$env:ANDROID_HOME -or !(Test-Path "$env:ANDROID_HOME/platforms/android-37.0/android.jar") -or
    !(Test-Path "$env:ANDROID_HOME/build-tools/36.0.0/apksigner.bat")) {
    throw 'Set ANDROID_HOME and install platforms;android-37.0 and build-tools;36.0.0.'
}
$sha = '7855687313672f78e29118e8c8a698b33232c5571bb8c874da0555f0b0640f6e'
$work = Join-Path ([IO.Path]::GetTempPath()) ('Levia-' + [guid]::NewGuid().ToString('N').Substring(0,10))
New-Item -ItemType Directory -Path $work | Out-Null
Write-Host "Build workspace (retained): $work"
if (!$SourceZip) {
    if ($Offline) { throw 'Offline builds require -SourceZip.' }
    $SourceZip = Join-Path $work 'source.zip'
    Invoke-WebRequest 'https://github.com/HTTm1saka/Levia/releases/download/v0.1.0-beta/Levia-0.1.0-beta-source.zip' -OutFile $SourceZip -MaximumRetryCount 2
}
if ((Get-FileHash -LiteralPath $SourceZip -Algorithm SHA256).Hash -ne $sha) { throw 'Unexpected source SHA-256.' }
Expand-Archive -LiteralPath $SourceZip -DestinationPath $work
$output = (New-Item -ItemType Directory -Force -Path $OutputDirectory).FullName
$tasks = @('--max-workers=4','-Pcompact')
if ($Offline) { $tasks += '--offline' }
if ($Target -ne 'Windows') { $tasks += ':androidApp:assembleDebug' }
if ($Target -ne 'Android') {
    $tasks += ':windowsApp:packageMsi'
    foreach ($name in 'ffmpeg/ffmpeg.zip','node/node.exe','python/python.zip','python/yt_dlp-2026.12.12-py3-none-any.whl','python/yt_dlp_ejs-0.9.0-py3-none-any.whl') {
        if ($ToolCache -and (Test-Path -LiteralPath (Join-Path $ToolCache $name))) {
            $dest = Join-Path "$work/.raven-dev" $name
            New-Item -ItemType Directory -Force -Path (Split-Path $dest) | Out-Null
            Copy-Item -LiteralPath (Join-Path $ToolCache $name) -Destination $dest
        } elseif ($Offline) { throw "Missing -ToolCache file: $name" }
    }
    # The pinned script checks all five hashes, including cached files, before extraction.
    & "$work/scripts/Prepare-Windows.ps1"
}
Push-Location -LiteralPath $work
try {
    & ./gradlew.bat @tasks
    if ($LASTEXITCODE) { throw 'Gradle build failed.' }
    $files = @()
    if ($Target -ne 'Windows') {
        $apk = 'androidApp/build/outputs/apk/debug/androidApp-debug.apk'
        & "$env:ANDROID_HOME/build-tools/36.0.0/apksigner.bat" verify $apk
        if ($LASTEXITCODE) { throw 'APK signature check failed.' }
        $info = & "$env:ANDROID_HOME/build-tools/36.0.0/aapt.exe" dump badging $apk
        if ($LASTEXITCODE -or !($info -match "^native-code: 'arm64-v8a'\s*$") -or !($info -match "versionName='0.1.0-beta'")) { throw 'Unexpected APK.' }
        $files += Copy-Item $apk (Join-Path $output 'Levia-0.1.0-beta-arm64-local-debug.apk') -PassThru
    }
    if ($Target -ne 'Android') {
        $msi = @(Get-ChildItem 'windowsApp/build/compose/binaries/main/msi/*.msi')
        if ($msi.Count -ne 1) { throw 'Expected one Windows MSI.' }
        $files += Copy-Item $msi[0].FullName (Join-Path $output 'Levia-0.1.0-beta-x64-local.msi') -PassThru
    }
    foreach ($file in $files) { Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256 }
} finally { Pop-Location }

