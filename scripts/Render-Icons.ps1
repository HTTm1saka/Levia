# SPDX-License-Identifier: GPL-3.0-only
$ErrorActionPreference = "Stop"
Add-Type -AssemblyName System.Drawing
$artwork = Join-Path (Split-Path $PSScriptRoot) 'artwork'
Add-Type -AssemblyName PresentationCore
[xml]$svg = Get-Content (Join-Path $artwork 'raven.svg') -Raw
$visual = [Windows.Media.DrawingVisual]::new()
$ctx = $visual.RenderOpen()
$ctx.PushTransform([Windows.Media.MatrixTransform]::new(8,0,0,8,-152,-144))
foreach ($path in $svg.svg.path) {
    $color = [Windows.Media.ColorConverter]::ConvertFromString($path.fill)
    $ctx.DrawGeometry([Windows.Media.SolidColorBrush]::new($color), $null, [Windows.Media.Geometry]::Parse($path.d))
}
$ctx.Pop()
$ctx.Close()
$bitmap = [Windows.Media.Imaging.RenderTargetBitmap]::new(576,576,96,96,[Windows.Media.PixelFormats]::Pbgra32)
$bitmap.Render($visual)
$encoder = [Windows.Media.Imaging.PngBitmapEncoder]::new()
$encoder.Frames.Add([Windows.Media.Imaging.BitmapFrame]::Create($bitmap))
$stream = [IO.File]::Create((Join-Path $artwork 'raven.png'))
try { $encoder.Save($stream) } finally { $stream.Dispose() }
$master = [Drawing.Image]::FromFile((Join-Path $artwork 'raven.png'))
$sizes = @(16,24,32,48,64,128,256)
$images = [Collections.Generic.List[byte[]]]::new()
foreach ($size in $sizes) {
    $bitmap = [Drawing.Bitmap]::new($size,$size)
    $surface = [Drawing.Graphics]::FromImage($bitmap)
    $surface.SmoothingMode = [Drawing.Drawing2D.SmoothingMode]::AntiAlias
    $surface.InterpolationMode = [Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
    $surface.DrawImage($master, 0, 0, $size, $size)
    $png = [IO.MemoryStream]::new()
    $bitmap.Save($png, [Drawing.Imaging.ImageFormat]::Png)
    $images.Add($png.ToArray())
    $surface.Dispose()
    $png.Dispose()
    $bitmap.Dispose()
}
$master.Dispose()
$writer = [IO.BinaryWriter]::new([IO.File]::Create((Join-Path $artwork 'raven.ico')))
try {
    $writer.Write([uint16]0)
    $writer.Write([uint16]1)
    $writer.Write([uint16]$sizes.Length)
    $offset = 6 + 16 * $sizes.Length
    for ($i = 0; $i -lt $sizes.Length; $i++) {
        $edge = [byte]($sizes[$i] % 256)
        $writer.Write([byte[]]@($edge,$edge,0,0))
        $writer.Write([uint16]1)
        $writer.Write([uint16]32)
        $writer.Write([int]$images[$i].Length)
        $writer.Write([int]$offset)
        $offset += $images[$i].Length
    }
    foreach ($image in $images) { $writer.Write($image) }
} finally {
    $writer.Dispose()
}

