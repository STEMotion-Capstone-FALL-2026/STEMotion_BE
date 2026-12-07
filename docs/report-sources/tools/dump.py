import sys, docx
from docx.document import Document as D
from docx.table import Table
from docx.text.paragraph import Paragraph
def blocks(doc):
    body=doc.element.body
    for ch in body.iterchildren():
        if ch.tag.endswith('}p'): yield Paragraph(ch,doc)
        elif ch.tag.endswith('}tbl'): yield Table(ch,doc)
d=docx.Document(sys.argv[1])
for b in blocks(d):
    if isinstance(b,Paragraph):
        t=b.text.strip()
        if not t: continue
        col=''
        for r in b.runs:
            if r.font.color is not None and r.font.color.rgb is not None: col=str(r.font.color.rgb); break
        print(f"[{b.style.name}{'|'+col if col else ''}] {t}")
    else:
        print('[TABLE]')
        for row in b.rows:
            cells=[]
            for c in row.cells:
                x=c.text.strip().replace('\n',' / ')
                if not cells or cells[-1]!=x: cells.append(x)
            print('  | '+' | '.join(cells))
