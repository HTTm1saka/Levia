# SPDX-License-Identifier: GPL-3.0-only
# PowerShell 7 on Windows. Run after :androidApp:assembleRelease.
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$apk = Join-Path $root 'androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk'
$version = (Get-Content "$root/gradle.properties" | Where-Object { $_ -match '^leviaVersion=' }) -replace '^leviaVersion=', ''
if ($version -notmatch '^\d+\.\d+\.\d+$') { throw 'Invalid version' }
$meta = Get-Content (Join-Path (Split-Path $apk) 'output-metadata.json') -Raw | ConvertFrom-Json
if ($meta.applicationId -ne 'org.ravenmedia.android' -or $meta.variantName -ne 'release' -or
    $meta.elements.Count -ne 1 -or $meta.elements[0].versionName -ne $version -or
    $meta.elements[0].outputFile -ne (Split-Path $apk -Leaf)) { throw 'Unexpected APK metadata' }
$dir = Join-Path $env:LOCALAPPDATA 'LeviaSigning/Android'
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
$jar = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0/lib/apksigner.jar'
$expected = '936a5f377b5b6db3c800b3b548035589b1abd58c17374be5c3d09922d60c83a3'
$out = New-Item -ItemType Directory -Force "$root/build/signed"
$temp = Join-Path $out.FullName ("{0}.apk" -f [guid]::NewGuid())
$target = Join-Path $out.FullName "Levia-$version-arm64.apk"
try {
    $pass = Get-Content "$dir/password.dpapi" | ConvertTo-SecureString
    [Net.NetworkCredential]::new('', $pass).Password | & $java -jar $jar sign --ks "$dir/levia.p12" --ks-key-alias levia --ks-pass stdin --v4-signing-enabled false --out $temp $apk
    if ($LASTEXITCODE) { throw 'APK signing failed' }
    $report = & $java -jar $jar verify --verbose --print-certs $temp
    $report
    if ($LASTEXITCODE -or !($report -match "^Signer #1 certificate SHA-256 digest: $expected$") -or
        !($report -match '^Number of signers: 1$')) { throw 'Unexpected APK signature' }
    [IO.File]::Move($temp, $target, $true)
    Get-FileHash -LiteralPath $target
} finally {
    if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp }
}
