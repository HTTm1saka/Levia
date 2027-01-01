# SPDX-License-Identifier: GPL-3.0-only
param([Parameter(Mandatory)][string]$Jdk, [Parameter(Mandatory)][string]$OutputFile)
$ErrorActionPreference = 'Stop'
$source = Join-Path $PSScriptRoot '../windowsApp/src/main/QuickEntry.c'
New-Item -ItemType Directory -Force -Path (Split-Path $OutputFile) | Out-Null
& gcc -m64 -std=c11 -O2 -Wall -Wextra -Werror -shared -static-libgcc -s `
    "-I$Jdk/include" "-I$Jdk/include/win32" $source -o $OutputFile -luser32 -lgdi32 -lshell32
if ($LASTEXITCODE) { throw 'Quick entry compilation failed' }
