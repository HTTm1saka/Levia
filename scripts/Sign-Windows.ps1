# SPDX-License-Identifier: GPL-3.0-only
# PowerShell 7, Windows SDK SignTool on PATH
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$Msi,
    [Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{40}$')][string]$Thumbprint,
    [Parameter(Mandatory)][uri]$TimestampUrl
)
$ErrorActionPreference = 'Stop'
$source = Get-Item -LiteralPath $Msi
if ($source.Extension -ne '.msi' -or $TimestampUrl.Scheme -ne 'https') { throw 'Expected MSI and HTTPS timestamp URL' }
$cert = Get-ChildItem Cert:\CurrentUser\My -CodeSigningCert |
    Where-Object Thumbprint -eq $Thumbprint
if (!$cert.HasPrivateKey -or !$cert.Verify()) { throw 'Trusted code signing certificate with private key required' }
$tool = (Get-Command signtool.exe -CommandType Application).Source
$temp = Join-Path $source.DirectoryName ("{0}.msi" -f [guid]::NewGuid())
try {
    Copy-Item -LiteralPath $source.FullName -Destination $temp
    & $tool sign /sha1 $Thumbprint /fd SHA256 /tr $TimestampUrl.AbsoluteUri /td SHA256 $temp
    if ($LASTEXITCODE) { throw 'MSI signing failed' }
    $sig = Get-AuthenticodeSignature -LiteralPath $temp
    if ($sig.Status -ne 'Valid' -or !$sig.TimeStamperCertificate -or $sig.SignerCertificate.Thumbprint -ne $Thumbprint) {
        throw 'MSI signature verification failed'
    }
    [IO.File]::Move($temp, $source.FullName, $true)
    Get-FileHash -LiteralPath $source.FullName
} finally {
    if (Test-Path -LiteralPath $temp) { Remove-Item -LiteralPath $temp }
}
