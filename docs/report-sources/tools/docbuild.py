"""Shared helpers to fill the SEP490 template v2 reports (python-docx)."""
import copy
import docx
from docx.shared import Cm, Pt
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.text.paragraph import Paragraph
from docx.table import Table


class Doc:
    def __init__(self, template):
        self.d = docx.Document(template)
        self.body = self.d.element.body

    # ------------------------------------------------------------ iteration
    def blocks(self):
        for ch in list(self.body.iterchildren()):
            if ch.tag == qn('w:p'):
                yield Paragraph(ch, self.d)
            elif ch.tag == qn('w:tbl'):
                yield Table(ch, self.d)

    @staticmethod
    def is_blue(p):
        return any(r.font.color is not None and r.font.color.rgb is not None and str(r.font.color.rgb) == '0000FF'
                   for r in p.runs)

    def heading(self, text):
        for b in self.blocks():
            if isinstance(b, Paragraph) and b.style.name.startswith('Heading') and b.text.strip() == text:
                return b
        raise KeyError(text)

    def next_table(self, after):
        el = after._element.getnext()
        while el is not None and el.tag != qn('w:tbl'):
            el = el.getnext()
        return Table(el, self.d)

    # ------------------------------------------------------------ cleanup
    def cover(self, place_date='Ho Chi Minh City, November 2026'):
        for b in self.blocks():
            if isinstance(b, Paragraph) and '<Campus>' in b.text:
                for r in b.runs[1:]:
                    r._element.getparent().remove(r._element)
                b.runs[0].text = f'– {place_date} –'
                return

    def drop_guidance(self):
        in_sample = False
        for b in self.blocks():
            if not isinstance(b, Paragraph):
                continue
            t = b.text.strip()
            if t.startswith('<<Sample'):
                in_sample = not t.endswith('>>')
                b._element.getparent().remove(b._element)
            elif in_sample:
                in_sample = not t.endswith('>>')
                b._element.getparent().remove(b._element)
            elif self.is_blue(b):
                b._element.getparent().remove(b._element)

    # ------------------------------------------------------------ cells and tables
    @staticmethod
    def set_cell(cell, text, bold=False):
        paras = cell.paragraphs
        for extra in paras[1:]:
            extra._element.getparent().remove(extra._element)
        p = paras[0]
        for r in list(p.runs):
            r._element.getparent().remove(r._element)
        run = p.add_run(text)
        run.bold = bold

    def fill_table(self, tbl, rows, start=1):
        need = start + len(rows)
        while len(tbl.rows) < need:
            tbl._tbl.append(copy.deepcopy(tbl.rows[-1]._tr))
        while len(tbl.rows) > need:
            tbl._tbl.remove(tbl.rows[-1]._tr)
        for i, vals in enumerate(rows):
            cells, uniq = tbl.rows[start + i].cells, []
            for c in cells:
                if not uniq or c._tc is not uniq[-1]._tc:
                    uniq.append(c)
            for c, v in zip(uniq, vals):
                self.set_cell(c, v)

    def fill_record(self, rows):
        roc = self.next_table(self.heading('I. Record of Changes'))
        self.set_widths(roc, [2.4, 1.3, 2.8, 9.4])
        for i, vals in enumerate(rows):
            for c, v in zip(roc.rows[1 + i].cells, vals):
                self.set_cell(c, v)

    @staticmethod
    def set_widths(tbl, cms, total=15.9):
        tot = sum(cms)
        cms = [c * total / tot for c in cms]
        for gc, w in zip(tbl._tbl.tblGrid.findall(qn('w:gridCol')), cms):
            gc.set(qn('w:w'), str(int(w * 567)))
        tblPr = tbl._tbl.tblPr
        lay = tblPr.find(qn('w:tblLayout'))
        if lay is None:
            lay = OxmlElement('w:tblLayout')
            tblPr.append(lay)
        lay.set(qn('w:type'), 'fixed')
        for row in tbl.rows:
            for c, w in zip(row.cells, cms):
                c.width = Cm(w)

    @staticmethod
    def add_column(tbl):
        grid = tbl._tbl.tblGrid
        cols = grid.findall(qn('w:gridCol'))
        grid.append(copy.deepcopy(cols[-1]))
        for tr in tbl._tbl.findall(qn('w:tr')):
            tcs = tr.findall(qn('w:tc'))
            tr.append(copy.deepcopy(tcs[-1]))

    def set_header(self, tbl, headers):
        cells, uniq = tbl.rows[0].cells, []
        for c in cells:
            if not uniq or c._tc is not uniq[-1]._tc:
                uniq.append(c)
        for c, v in zip(uniq, headers):
            self.set_cell(c, v, bold=True)

    # ------------------------------------------------------------ paragraphs
    def para_after(self, el, text='', style='Normal', italic=False, bold_prefix=None):
        el = getattr(el, '_element', getattr(el, '_tbl', el))
        p = self.d.add_paragraph(style=style)
        if bold_prefix:
            r = p.add_run(bold_prefix)
            r.bold = True
        r = p.add_run(text)
        r.italic = italic
        el.addnext(p._element)
        return p

    def paras_after(self, el, items, style='Normal'):
        """items: list of str or (bold_prefix, text). Returns last paragraph."""
        last = el
        for it in items:
            if isinstance(it, tuple):
                last = self.para_after(last, it[1], style=style, bold_prefix=it[0])
            else:
                last = self.para_after(last, it, style=style)
        return last

    def caption_before(self, tbl, text):
        p = self.d.add_paragraph(style='Normal')
        r = p.add_run(text)
        r.italic = True
        r.font.size = Pt(10)
        p.paragraph_format.keep_with_next = True
        tbl._tbl.addprevious(p._element)
        return p

    def figure_after(self, el, image, width_cm, caption):
        pic = self.para_after(el, '')
        pic.alignment = 1
        pic.runs[0].add_picture(image, width=Cm(width_cm))
        pic.paragraph_format.keep_with_next = True
        cap = self.para_after(pic, caption, italic=True)
        cap.alignment = 1
        return pic, cap

    def end_section_at(self, par, landscape):
        final = self.body.find(qn('w:sectPr'))
        sp = copy.deepcopy(final)
        t = sp.find(qn('w:type'))
        if t is None:
            t = OxmlElement('w:type')
            sp.insert(0, t)
        t.set(qn('w:val'), 'nextPage')
        if landscape:
            pg = sp.find(qn('w:pgSz'))
            w_, h_ = pg.get(qn('w:w')), pg.get(qn('w:h'))
            pg.set(qn('w:w'), h_)
            pg.set(qn('w:h'), w_)
            pg.set(qn('w:orient'), 'landscape')
            mar = sp.find(qn('w:pgMar'))
            for k in ('top', 'bottom'):
                mar.set(qn('w:' + k), '1134')
        par._element.get_or_add_pPr().append(sp)

    def save(self, out):
        self.d.save(out)
