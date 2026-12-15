# SPDX-License-Identifier: GPL-3.0-only
$ErrorActionPreference = 'Stop'
$toolRoot = Join-Path (Split-Path $PSScriptRoot) '.raven-dev'

function Get-RavenPackage([string] $Source, [string] $File, [string] $Digest) {
    $parent = Split-Path $File
    New-Item -ItemType Directory -Force -Path $parent | Out-Null
    if (!(Test-Path -LiteralPath $File -PathType Leaf)) {
        Invoke-WebRequest -Uri $Source -OutFile "$File.part" -MaximumRetryCount 2
        if ((Get-FileHash -LiteralPath "$File.part").Hash -ne $Digest) {
            throw "Download verification failed for $File"
        }
        Move-Item -LiteralPath "$File.part" -Destination $File
    }
    if ((Get-FileHash -LiteralPath $File).Hash -ne $Digest) {
        throw "Package verification failed for $File"
    }
}

$python = Join-Path $toolRoot 'python'
$ffmpeg = Join-Path $toolRoot 'ffmpeg'
Get-RavenPackage 'https://www.python.org/ftp/python/3.13.11/python-3.13.11-embed-amd64.zip' "$python/python.zip" '1EC066FB61BA5E8C73E29E048CD07C26850F74585E3A116005135B31B8004890'
Get-RavenPackage 'https://www.gyan.dev/ffmpeg/builds/packages/ffmpeg-9.1-essentials_build.zip' "$ffmpeg/ffmpeg.zip" 'B9BBBB3ACECE000CBEEC994F856649354E52C773807841E78908374B24D658FD'
Get-RavenPackage 'https://nodejs.org/dist/v24.19.0/win-x64/node.exe' "$toolRoot/node/node.exe" '3602F2BB1A10F2CBAB4C36886218A33C1AB3DB87290E73B033C46C77147D0237'
$wheels = @(
    @('yt-dlp', '2026.12.12', '76B13E5485F34841BF10807BE1103BB9D8E0551C0AEF9AEDBFD0E8EB69D9D974'),
    @('yt-dlp-ejs', '0.9.0', '26645E3C6EF8CF9FE1ECD99FBBC56C4E2571EE00D0E405BF042B8CEEED55659B')
)
foreach ($wheel in $wheels) {
    $name, $version, $hash = $wheel
    $file = $name.Replace('-', '_') + "-$version-py3-none-any.whl"
    $url = "https://files.pythonhosted.org/packages/py3/y/$name/$file"
    Get-RavenPackage $url "$python/$file" $hash
}
Expand-Archive -LiteralPath "$python/python.zip" -DestinationPath $python -Force
Expand-Archive -LiteralPath "$ffmpeg/ffmpeg.zip" -DestinationPath $ffmpeg -Force
