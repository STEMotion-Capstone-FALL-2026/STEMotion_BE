"""Post-process the assembled R7: black text for the acknowledgement and acronym intro, one References heading."""
import sys
import docx
from docx.text.paragraph import Paragraph

path = sys.argv[1]
d = docx.Document(path)
for p in d.paragraphs:
    t = p.text.strip()
    if t.startswith('We thank our supervisor') or t.startswith('The acronyms and terms used'):
        for r in p.runs:
            r.font.color.rgb = None
            r.italic = False
refs = [p for p in d.paragraphs if p.style.name == 'Heading 1' and p.text.strip() == 'References']
if len(refs) > 1:
    first = refs[0]
    el = first._element.getnext()
    while el is not None and el.tag.endswith('}p') and el is not refs[1]._element:
        nxt = el.getnext()
        if Paragraph(el, d).text.strip().startswith('[Only sources'):
            el.getparent().remove(el)
        el = nxt
    refs[1]._element.getparent().remove(refs[1]._element)
# Sections copied from Reports 1-6 keep their own page size (Report 4 is Letter); use the A4 size and side margins of R7.
from docx.oxml.ns import qn
secs = list(d.element.body.iter(qn('w:sectPr')))
final = secs[-1]
fw, fh = final.find(qn('w:pgSz')).get(qn('w:w')), final.find(qn('w:pgSz')).get(qn('w:h'))
fm = final.find(qn('w:pgMar'))
changed = 0
for sp in secs[:-1]:
    pg, m = sp.find(qn('w:pgSz')), sp.find(qn('w:pgMar'))
    land = pg.get(qn('w:orient')) == 'landscape'
    want = (fh, fw) if land else (fw, fh)
    if (pg.get(qn('w:w')), pg.get(qn('w:h'))) != want:
        pg.set(qn('w:w'), want[0]); pg.set(qn('w:h'), want[1]); changed += 1
    for k in ('left', 'right'):
        m.set(qn('w:' + k), fm.get(qn('w:' + k)))
print('sections normalised to A4:', changed)
d.save(path)
print('fixed', len(refs), 'References headings found')
