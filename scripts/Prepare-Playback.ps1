# SPDX-License-Identifier: GPL-3.0-only
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$tools = Join-Path $root '.raven-dev/playback'
$package = Join-Path $root '.raven-dev/webview2-1.0.2903.40.nupkg'
$hash = 'EF128016DD1E51C59178C827ED5B8AA3322C57AFA8675D930F8109505542AD74'
New-Item -ItemType Directory -Force $tools | Out-Null
if (!(Test-Path -LiteralPath $package)) {
    Invoke-WebRequest 'https://api.nuget.org/v3-flatcontainer/microsoft.web.webview2/1.0.2903.40/microsoft.web.webview2.1.0.2903.40.nupkg' -OutFile "$package.part"
    if ((Get-FileHash "$package.part").Hash -ne $hash) { throw 'WebView2 SDK hash mismatch' }
    Move-Item -LiteralPath "$package.part" -Destination $package
}
if ((Get-FileHash $package).Hash -ne $hash) { throw 'WebView2 SDK hash mismatch' }
$zip = [IO.Compression.ZipFile]::OpenRead($package)
try {
    foreach ($entry in 'lib/net462/Microsoft.Web.WebView2.Core.dll','lib/net462/Microsoft.Web.WebView2.WinForms.dll','runtimes/win-x64/native/WebView2Loader.dll','LICENSE.txt','NOTICE.txt') {
        [IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry($entry), (Join-Path $tools (Split-Path $entry -Leaf)), $true)
    }
} finally { $zip.Dispose() }
Copy-Item "$root/shared/src/main/engine/douyin-playback.js" $tools -Force
& "$env:WINDIR/Microsoft.NET/Framework64/v4.0.30319/csc.exe" /nologo /target:winexe /platform:x64 /optimize+ "/out:$tools\Playback.exe" "/reference:$tools\Microsoft.Web.WebView2.Core.dll" "/reference:$tools\Microsoft.Web.WebView2.WinForms.dll" "$root\windowsApp\src\main\Playback.cs"
if ($LASTEXITCODE) { throw 'Playback helper compilation failed' }
