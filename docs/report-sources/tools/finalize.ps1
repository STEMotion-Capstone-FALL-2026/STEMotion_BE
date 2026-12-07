param([string]$Docx, [string]$Pdf)
# Opens a .docx in Word, updates every table of contents and field, saves it, exports a PDF and prints the page count.
$code = @"
`$w = New-Object -ComObject Word.Application; `$w.Visible = `$false
try {
  `$doc = `$w.Documents.Open('$Docx')
  foreach (`$t in `$doc.TablesOfContents) { `$t.Update() }
  `$doc.Fields.Update() | Out-Null
  `$doc.Save()
  `$doc.ExportAsFixedFormat('$Pdf', 17)
  'pages: ' + `$doc.ComputeStatistics(2)
  `$doc.Close()
} finally { `$w.Quit() }
"@
$tmp = [IO.Path]::Combine($env:TEMP, 'finalize_word.ps1')
Set-Content $tmp $code -Encoding UTF8
$log = [IO.Path]::Combine($env:TEMP, 'finalize_word.log')
$p = Start-Process powershell -ArgumentList '-NoProfile', '-ExecutionPolicy', 'Bypass', '-File', $tmp -PassThru -WindowStyle Hidden -RedirectStandardOutput $log
if (-not $p.WaitForExit(150000)) { $p.Kill(); 'timeout' }
Get-Content $log
