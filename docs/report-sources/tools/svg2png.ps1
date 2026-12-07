param([string]$Svg, [string]$Png, [int]$Width = 1700, [int]$Height = 1060)
# Renders an SVG to PNG with headless Edge (1.5x scale for print quality).
$edge = @("C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", "C:\Program Files\Microsoft\Edge\Application\msedge.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
Remove-Item $Png -ErrorAction SilentlyContinue
$uri = "file:///" + ((Resolve-Path $Svg).Path -replace '\\', '/')
$p = Start-Process $edge -ArgumentList "--headless=new", "--disable-gpu", "--hide-scrollbars", "--force-device-scale-factor=1.5", "--window-size=$Width,$Height", "--screenshot=$Png", $uri -PassThru -WindowStyle Hidden
$p.WaitForExit(60000) | Out-Null
if (Test-Path $Png) { "ok $Png" } else { "FAILED $Png" }
