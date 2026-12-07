"""Replace the DOC_FOLDER_LINK placeholder with a clickable link. Usage: set_doc_link.py url file.docx [...]"""
import sys
import docx
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.opc.constants import RELATIONSHIP_TYPE as RT

url, files = sys.argv[1], sys.argv[2:]
for f in files:
    d = docx.Document(f)
    n = 0
    paras = [p for t in d.tables for r in t.rows for c in r.cells for p in c.paragraphs] + list(d.paragraphs)
    for p in paras:
        for r in p.runs:
            if 'DOC_FOLDER_LINK' in r.text:
                r.text = r.text.replace('DOC_FOLDER_LINK', url)
                rid = p.part.relate_to(url, RT.HYPERLINK, is_external=True)
                h = OxmlElement('w:hyperlink')
                h.set(qn('r:id'), rid)
                r._r.addprevious(h)
                h.append(r._r)
                r.font.underline = True
                n += 1
    d.save(f)
    print(f, n)
