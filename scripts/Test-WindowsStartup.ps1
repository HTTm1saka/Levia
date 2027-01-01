# SPDX-License-Identifier: GPL-3.0-only
param([Parameter(Mandatory)][string]$AppRoot, [int]$Rounds = 3)
$ErrorActionPreference = 'Stop'
$exe = (Resolve-Path (Join-Path $AppRoot 'Levia/Levia.exe')).Path
$profileDir = New-Item -ItemType Directory -Force -Path "$PSScriptRoot/../build/entry-test"
Add-Type -TypeDefinition @'
using System;
using System.Runtime.InteropServices;
using System.Diagnostics;

public static class EntryTest {
    [DllImport("user32.dll", CharSet=CharSet.Unicode)]
    static extern IntPtr FindWindowEx(IntPtr parent, IntPtr after, string type, string title);
    [DllImport("user32.dll")]
    static extern uint GetWindowThreadProcessId(IntPtr window, out int pid);
    [DllImport("user32.dll")]
    static extern bool IsWindowVisible(IntPtr window);
    [DllImport("user32.dll", CharSet=CharSet.Unicode)]
    static extern IntPtr SendMessage(IntPtr window, int message, IntPtr wp, string text);

    [DllImport("user32.dll")]
    public static extern bool ShowWindowAsync(IntPtr window, int command);
    [DllImport("user32.dll")]
    public static extern bool IsIconic(IntPtr window);

    public static int Probe(string type, DateTime since, string path) {
        IntPtr h = IntPtr.Zero;
        while ((h = FindWindowEx(IntPtr.Zero, h, type, "Levia")) != IntPtr.Zero) {
            int pid;
            GetWindowThreadProcessId(h, out pid);
            if (!IsWindowVisible(h)) continue;
            using (var p = Process.GetProcessById(pid)) {
                if (p.StartTime < since || !String.Equals(p.MainModule.FileName, path, StringComparison.OrdinalIgnoreCase)) continue;
                if (type == "LeviaQuickEntry") {
                    IntPtr edit = FindWindowEx(h, IntPtr.Zero, "Edit", null);
                    if (edit == IntPtr.Zero || !IsWindowVisible(edit)) continue;
                    string sample = "启动测试\r\nLevia";
                    if (SendMessage(edit, 12, IntPtr.Zero, sample) == IntPtr.Zero ||
                        SendMessage(edit, 14, IntPtr.Zero, null).ToInt32() != sample.Length)
                        throw new Exception("Edit did not accept text");
                }
                return pid;
            }
        }
        return 0;
    }
}
'@
for ($i = 1; $i -le $Rounds; $i++) {
    $info = [Diagnostics.ProcessStartInfo]::new($exe)
    $info.UseShellExecute = $false
    $info.Environment['LOCALAPPDATA'] = $profileDir.FullName
    $since = Get-Date
    $clock = [Diagnostics.Stopwatch]::StartNew()
    $launcher = [Diagnostics.Process]::Start($info)
    $first = $null
    do {
        if (!$first -and [EntryTest]::Probe('LeviaQuickEntry', $since, $exe)) {
            $first = $clock.ElapsedMilliseconds
        }
        $frame = [EntryTest]::Probe('SunAwtFrame', $since, $exe)
        if ($frame) { break }
        Start-Sleep -Milliseconds 8
    } while ($clock.Elapsed.TotalSeconds -lt 45 -and !$launcher.HasExited)
    if (!$frame) { throw "No desktop window, edit time $first" }
    $full = $clock.ElapsedMilliseconds
    $window = Get-Process -Id $frame
    if (!$window.Responding) { throw 'Unresponsive frame' }
    Start-Sleep -Milliseconds 450
    if ([EntryTest]::Probe('LeviaQuickEntry', $since, $exe)) { throw 'Input window still visible' }
    $window.Refresh()
    $handle = $window.MainWindowHandle
    [EntryTest]::ShowWindowAsync($handle, 6) | Out-Null
    Start-Sleep -Milliseconds 200
    if (![EntryTest]::IsIconic($handle)) { throw 'Failed to minimize test window' }
    $clock.Restart()
    $second = [Diagnostics.Process]::Start($info)
    while ([EntryTest]::IsIconic($handle) -and $clock.ElapsedMilliseconds -lt 7000) {
        Start-Sleep -Milliseconds 8
    }
    $restore = $clock.ElapsedMilliseconds
    if (!$second.WaitForExit(5000) -or $second.ExitCode -or [EntryTest]::IsIconic($handle)) {
        throw 'Second launch did not restore original window'
    }
    if (!$window.CloseMainWindow() -or !$launcher.WaitForExit(15000) -or $launcher.ExitCode) {
        throw 'Unclean exit'
    }
    "Round $i edit=$first ms desktop=$full ms restore=$restore ms"
    if (!$first) { throw 'Missing quick entry' }
}
