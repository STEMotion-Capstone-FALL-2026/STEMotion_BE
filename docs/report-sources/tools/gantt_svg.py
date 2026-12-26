"""Gantt chart for Report 2 section 3: iterations with demo goals and report deadlines (from the schedule workbook)."""
import sys
from datetime import date, timedelta

START, END = date(2026, 9, 14), date(2026, 12, 27)
ITER = [  # id, start, end, demo goal, colour
    ('It1', date(2026, 9, 14), date(2026, 9, 25), 'Sign-in and role checks run (foundation of WF-01)', '#4a78b5'),
    ('It2', date(2026, 9, 28), date(2026, 10, 9), 'WF-02 core: write a script, submit, review, approve', '#4a78b5'),
    ('It3', date(2026, 10, 12), date(2026, 10, 30), 'AI assistance and Vietnamese narration in the editor', '#4a78b5'),
    ('It4', date(2026, 11, 2), date(2026, 11, 13), 'WF-03 runs end to end: composition rendered to MP4', '#4a78b5'),
    ('It5', date(2026, 11, 16), date(2026, 11, 27), 'WF-04 publishes; STEM checks and collaboration on host', '#4a78b5'),
    ('It6', date(2026, 11, 30), date(2026, 12, 11), 'WF-01 to WF-04 pass on the hosted system; Report 5', '#4a78b5'),
    ('It7', date(2026, 12, 14), date(2026, 12, 18), 'Release tag, user guide and final report', '#4a78b5'),
    ('It8', date(2026, 12, 18), date(2026, 12, 26), 'Main flow without the Admin; one outcome per project', '#4a78b5'),
]
EXTRA = [  # work packages added after Review 2 and after the first defense of 11/12/2026
    ('Package 9 STEM integration', date(2026, 11, 9), date(2026, 11, 27), '#c9652a', 'added after Review 2'),
    ('Package 10 Collaboration', date(2026, 11, 16), date(2026, 11, 27), '#c9652a', 'added after Review 2'),
    ('Package 12 Committee feedback, applications', date(2026, 12, 10), date(2026, 12, 16), '#c9652a',
     'committee feedback of 12/12, after the first defense'),
    ('Package 13 Changes after the first defense', date(2026, 12, 18), date(2026, 12, 26), '#c9652a', 'council feedback of the first defense'),
]
MILES = [
    (date(2026, 9, 25), 'Report 1'), (date(2026, 9, 26), 'Review 1'), (date(2026, 10, 2), 'Report 2'),
    (date(2026, 10, 16), 'Report 3'), (date(2026, 10, 30), 'Report 4'), (date(2026, 11, 3), 'Review 2'),
    (date(2026, 11, 19), 'Package to supervisor'), (date(2026, 11, 28), 'Hosted smoke tests'),
    (date(2026, 12, 11), 'Report 5, first defense'), (date(2026, 12, 18), 'Reports 6 and 7, slides'),
]

W, LEFT, RIGHT, TOP, ROW = 1700, 470, 120, 70, 50
days = (END - START).days
H = TOP + ROW * (len(ITER) + len(EXTRA)) + 190


def span(s, e):
    """Bar label; a bar shorter than ten days shows the days only."""
    if (e - s).days < 10 and s.month == e.month:
        return f'{s.day}–{e.strftime("%d/%m")}'
    return f'{s.strftime("%d/%m")}–{e.strftime("%d/%m")}'


def x(d):
    return LEFT + (d - START).days * (W - LEFT - RIGHT) / days


o = [f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" font-family="Segoe UI, Arial, sans-serif">',
     f'<rect width="{W}" height="{H}" fill="#fff"/>']
# week grid
d, wk = START, 1
while d < END:
    xx = x(d)
    o.append(f'<line x1="{xx:.1f}" y1="{TOP - 30}" x2="{xx:.1f}" y2="{H - 150}" stroke="#e3e6ea"/>')
    o.append(f'<text x="{xx + 4:.1f}" y="{TOP - 36}" font-size="14" fill="#555">W{wk}</text>')
    o.append(f'<text x="{xx + 4:.1f}" y="{TOP - 16}" font-size="12" fill="#888">{d.strftime("%d/%m")}</text>')
    d += timedelta(days=7)
    wk += 1
for d, _ in MILES:
    xx = x(d) + (W - LEFT - RIGHT) / days / 2
    o.append(f'<line x1="{xx:.1f}" y1="{TOP - 4}" x2="{xx:.1f}" y2="{H - 170}" stroke="#b00020" stroke-dasharray="4 4" stroke-width="1.4"/>')


def bar(s, e, y, col):
    wide = x(e + timedelta(days=1)) - x(s)
    o.append(f'<rect x="{x(s):.1f}" y="{y + 4}" width="{wide:.1f}" height="26" rx="4" fill="{col}"/>')
    text = span(s, e)
    if wide > 8 * len(text) + 10:
        o.append(f'<text x="{x(s) + 6:.1f}" y="{y + 22}" font-size="14" fill="#fff">{text}</text>')
    else:
        o.append(f'<text x="{x(e + timedelta(days=1)) + 6:.1f}" y="{y + 22}" font-size="14" fill="{col}">{text}</text>')


y = TOP
for name, s, e, goal, col in ITER:
    o.append(f'<text x="16" y="{y + 20}" font-size="17" font-weight="700" fill="#14233a">{name}</text>')
    o.append(f'<text x="62" y="{y + 20}" font-size="14" fill="#333">{goal}</text>')
    bar(s, e, y, col)
    y += ROW
for name, s, e, col, why in EXTRA:
    o.append(f'<text x="16" y="{y + 20}" font-size="15" font-weight="700" fill="#7a3b00">{name}</text>')
    o.append(f'<text x="16" y="{y + 38}" font-size="12" fill="#7a3b00">{why}</text>')
    bar(s, e, y, col)
    y += ROW
# milestones row
y += 10
o.append(f'<text x="16" y="{y + 24}" font-size="17" font-weight="700" fill="#14233a">Gates and deadlines</text>')
o.append(f'<text x="16" y="{y + 44}" font-size="13" fill="#333">Reports 1 to 7, reviews, first defense</text>')
labels = []
for i, (d, label) in enumerate(MILES):
    xx = x(d) + (W - LEFT - RIGHT) / days / 2
    o.append(f'<path d="M{xx:.1f},{y + 4} l9,12 l-9,12 l-9,-12 z" fill="#b00020"/>')
    ly = y + 50 + (i % 3) * 30
    o.append(f'<line x1="{xx:.1f}" y1="{y + 28}" x2="{xx:.1f}" y2="{ly - 14}" stroke="#b00020" stroke-width="1"/>')
    labels.append(f'<text x="{xx:.1f}" y="{ly}" font-size="14" text-anchor="middle" fill="#b00020" stroke="#fff" stroke-width="5" paint-order="stroke">{label} {d.strftime("%d/%m")}</text>')
o += labels
o.append(f'<text x="16" y="{H - 16}" font-size="13" fill="#555">Blue: iterations, each ending with the demo goal on the left. Orange: packages added after Review 2 and after the first defense of 11/12/2026. Red diamonds: report deadlines, reviews and the first defense. Source: Report2_Project_Schedule.xlsx.</text>')
o.append('</svg>')
open(sys.argv[1], 'w', encoding='utf-8').write('\n'.join(o))

