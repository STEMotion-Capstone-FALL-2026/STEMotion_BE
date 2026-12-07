param([string]$Template, [string]$Final, [string]$Out, [string]$Spec)
$ErrorActionPreference = 'Stop'
$cfg = Get-Content $Spec -Raw -Encoding UTF8 | ConvertFrom-Json
Copy-Item $Template $Out -Force
$word = New-Object -ComObject Word.Application
$word.Visible = $false; $word.DisplayAlerts = 0
function Find-Para($doc, [string]$text, [int]$level) {
  $hit = $null
  foreach ($p in $doc.Paragraphs) { if ($p.OutlineLevel -eq $level -and $p.Range.Text.Trim() -eq $text) { $hit = $p } }
  return $hit
}
function Next-H1Start($doc, $para) {
  $r = $doc.Range($para.Range.End, $doc.Content.End)
  foreach ($p in $r.Paragraphs) { if ($p.OutlineLevel -eq 1) { return $p.Range.Start } }
  return $doc.Content.End - 1
}
try {
  $doc = $word.Documents.Open($Out)
  # ---- cover
  $f = $doc.Content.Find
  foreach ($pair in $cfg.replace) { $f.ClearFormatting(); $f.Replacement.ClearFormatting(); [void]$f.Execute($pair[0], $false, $false, $false, $false, $false, $true, 1, $false, $pair[1], 2) }
  $members = @(); foreach ($p in $doc.Paragraphs) { if ($p.Range.Text -like '*<Member name>*') { $members += $p } }
  for ($i = 0; $i -lt $members.Count; $i++) { $r = $members[$i].Range; $r.MoveEnd(1, -1) | Out-Null; $r.Text = $(if ($i -lt $cfg.members.Count) { [string]$cfg.members[$i] } else { '' }) }
  $t3 = $doc.Tables.Item(3)
  for ($row = 1; $row -le $t3.Rows.Count; $row++) {
    $label = $t3.Cell($row, 1).Range.Text.Trim([char]13, [char]7, ' ')
    foreach ($kv in $cfg.coverCells) { if ($label -like "$($kv[0])*") { $t3.Cell($row, 2).Range.Text = [string]$kv[1] } }
  }
  # ---- acknowledgement
  foreach ($p in $doc.Paragraphs) { if ($p.Range.Text -like '*Fill team*acknowledgement*') { $r = $p.Range; $r.MoveEnd(1, -1) | Out-Null; $r.Text = [string]$cfg.ack; break } }
  foreach ($p in $doc.Paragraphs) { if ($p.Range.Text -like '*Fill all the definitions*') { $r = $p.Range; $r.MoveEnd(1, -1) | Out-Null; $r.Text = 'The acronyms and terms used in this document are listed below.'; break } }
  # ---- acronyms (table 4)
  $t4 = $doc.Tables.Item(4)
  while ($t4.Rows.Count -gt 2) { $t4.Rows.Item($t4.Rows.Count).Delete() }
  $row = 2
  foreach ($a in $cfg.acronyms) {
    if ($row -gt $t4.Rows.Count) { $t4.Rows.Add() | Out-Null }
    $t4.Cell($row, 1).Range.Text = [string]$a[0]; $t4.Cell($row, 2).Range.Text = [string]$a[1]; $row++
  }
  # ---- sections, last first so earlier positions stay valid
  $sections = $cfg.sections
  for ($k = $sections.Count - 1; $k -ge 0; $k--) {
    $s = $sections[$k]
    $h = Find-Para $doc $s.target 1
    if (-not $h) { throw "target heading not found: $($s.target)" }
    $start = $h.Range.End
    $end = Next-H1Start $doc $h
    $doc.Range($start, $end).Delete() | Out-Null
    $src = $word.Documents.Open((Join-Path $Final $s.file), $false, $true)
    $a = Find-Para $src $s.anchor $s.anchorLevel
    if (-not $a) { throw "source anchor not found: $($s.anchor) in $($s.file)" }
    $from = $(if ($s.includeAnchor) { $a.Range.Start } else { $a.Range.End })
    $srcRange = $src.Range($from, $src.Content.End)
    $dst = $doc.Range($start, $start)
    $dst.InsertParagraphBefore()
    $dst = $doc.Range($start, $start)
    $dst.FormattedText = $srcRange.FormattedText
    $insEnd = $dst.End
    $src.Close($false)
    if ($s.renumber) {
      $n = 0
      foreach ($p in $doc.Range($start, $insEnd).Paragraphs) {
        if ($p.OutlineLevel -eq 2) {
          $txt = $p.Range.Text.Trim()
          if ($txt -match '^(I|II|III|IV|V|VI|VII|VIII|IX|X)\.\s+(.*)$') { $n++; $r = $p.Range; $r.MoveEnd(1, -1) | Out-Null; $r.Text = "$n. " + $Matches[2] }
        }
      }
    }
    "section " + $s.target + " <- " + $s.file
  }
  # ---- appendix
  $sel = $word.Selection
  $sel.EndKey(6) | Out-Null
  $sel.TypeParagraph()
  $styleOf = @{ h1 = -2; h2 = -3; h3 = -4; p = -1 }
  foreach ($b in $cfg.appendix) { $sel.Style = $doc.Styles.Item($styleOf[$b.t]); $sel.TypeText([string]$b.x); $sel.TypeParagraph() }
  foreach ($toc in $doc.TablesOfContents) { $toc.Update() }
  $doc.Save()
  "pages=" + $doc.ComputeStatistics(2) + " tables=" + $doc.Tables.Count + " shapes=" + $doc.InlineShapes.Count
  $doc.Close()
} finally { $word.Quit() }
