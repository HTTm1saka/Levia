# SPDX-License-Identifier: GPL-3.0-only
param([Parameter(Mandatory)][string] $Baseline, [Parameter(Mandatory)][string] $Candidate)
$ErrorActionPreference='Stop'
$work = New-Item -ItemType Directory (Join-Path ([IO.Path]::GetTempPath()) ("Levia-Bench-"+[guid]::NewGuid()))
$source = Join-Path $work.FullName "source.mp4"
& "$Baseline/ffmpeg.exe" -loglevel error -f lavfi -i testsrc2=size=640x360:rate=24:duration=6 -f lavfi -i sine=duration=6 -c:v libx264 -c:a aac $source
if ($LASTEXITCODE) {throw "Fixture generation failed"}
$commands = @{
  gif = @("-filter_complex","fps=12,scale=320:-1:flags=lanczos,split[f][p];[p]palettegen=max_colors=256[c];[f][c]paletteuse=dither=sierra2_4a","-filter_complex_threads","1","-an","-loop","0")
  mkv = @("-map","0:V:0","-map","0:a:0","-c:v","copy","-c:a","copy")
  mp3 = @("-map","0:a:0","-vn","-c:a","libmp3lame","-b:a","320k")
}
foreach($ext in $commands.Keys){
    foreach($run in 0..3){
        foreach($dir in @($Baseline,$Candidate)){
            $name = if ($dir -eq $Baseline) {"beta"} else {"lean"}
            $target = Join-Path $work.FullName "$name-$run.$ext"
            $start = [Diagnostics.ProcessStartInfo]::new((Resolve-Path "$dir/ffmpeg.exe").Path)
            $start.CreateNoWindow=$true
            $start.UseShellExecute=$false
            foreach ($arg in (@("-nostdin","-loglevel","error","-i",$source)+$commands[$ext]+$target)) {$start.ArgumentList.Add($arg)}
            $timer=[Diagnostics.Stopwatch]::StartNew()
            $p=[Diagnostics.Process]::Start($start)
            $peak=0L
            while(!$p.WaitForExit(2)) {$p.Refresh(); $peak=[math]::Max($peak,$p.PeakWorkingSet64)}
            $timer.Stop()
            if($p.ExitCode){throw "Media benchmark failed"}
            [pscustomobject]@{Build=$name;Run=$run;Format=$ext;WallMs=$timer.ElapsedMilliseconds;CpuMs=$p.TotalProcessorTime.TotalMilliseconds;PeakBytes=$peak;SourceBytes=(Get-Item $source).Length;ResultBytes=(Get-Item $target).Length;Hash=(Get-FileHash $target).Hash}
            $p.Dispose()
        }
    }
}
