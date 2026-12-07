"""Contact sheets of a PDF, four pages per image: sheets.py file.pdf outprefix"""
import sys
import pymupdf as f

src = f.open(sys.argv[1])
out = f.open()
for s in range(0, len(src), 4):
    pages = [src[s + i] for i in range(4) if s + i < len(src)]
    W = sum(p.rect.width for p in pages)
    H = max(p.rect.height for p in pages)
    pg = out.new_page(width=W, height=H)
    x = 0
    for i, p in enumerate(pages):
        pg.show_pdf_page(f.Rect(x, 0, x + p.rect.width, p.rect.height), src, s + i)
        x += p.rect.width
for i, p in enumerate(out):
    p.get_pixmap(dpi=45).save(f'{sys.argv[2]}{i + 1}.png')
print(len(src), 'pages,', len(out), 'sheets')
