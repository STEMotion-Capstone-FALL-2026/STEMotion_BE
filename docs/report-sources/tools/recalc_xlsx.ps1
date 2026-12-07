param([string[]]$Files)
# Opens each workbook in Excel, recalculates every formula and saves it so cached values exist for readers.
$code = @"
`$x = New-Object -ComObject Excel.Application; `$x.Visible = `$false; `$x.DisplayAlerts = `$false
try {
  foreach (`$f in @('$($Files -join "','")')) { `$wb = `$x.Workbooks.Open(`$f); `$x.CalculateFull(); `$wb.Save(); `$wb.Close(`$false); "recalculated `$f" }
} finally { `$x.Quit() }
"@
$tmp = [IO.Path]::Combine($env:TEMP, 'recalc_xlsx_run.ps1')
Set-Content $tmp $code -Encoding UTF8
$log = [IO.Path]::Combine($env:TEMP, 'recalc_xlsx_run.log')
$p = Start-Process powershell -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $tmp -PassThru -WindowStyle Hidden -RedirectStandardOutput $log
if (-not $p.WaitForExit(180000)) { $p.Kill(); 'timeout' }
Get-Content $log
