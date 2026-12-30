"""Place boxes on grid slots so that straight lines between them do not cross, do not run through another box and stay short.
Simulated annealing over the slots: move a box to a free slot or swap two boxes. Every line may carry a box in its middle
(a Chen relationship diamond) that must not touch anything either."""
import math, random


def _bbox_far(p, q, x, y, rx, ry):
    return min(p[0], q[0]) > x + rx or max(p[0], q[0]) < x - rx or min(p[1], q[1]) > y + ry or max(p[1], q[1]) < y - ry


def _seg_rect(p, q, x, y, hw, hh):
    """does segment p-q enter the rectangle centred at x, y with half sizes hw, hh (Liang-Barsky)"""
    if _bbox_far(p, q, x, y, hw, hh):
        return False
    x0, y0 = p
    dx, dy = q[0] - p[0], q[1] - p[1]
    t0, t1 = 0.0, 1.0
    for pp, qq in ((-dx, x0 - (x - hw)), (dx, (x + hw) - x0), (-dy, y0 - (y - hh)), (dy, (y + hh) - y0)):
        if abs(pp) < 1e-12:
            if qq < 0:
                return False
        else:
            t = qq / pp
            if pp < 0:
                t0 = max(t0, t)
            else:
                t1 = min(t1, t)
            if t0 > t1:
                return False
    return True


def _cross(p1, p2, p3, p4):
    if max(p1[0], p2[0]) < min(p3[0], p4[0]) or max(p3[0], p4[0]) < min(p1[0], p2[0]) \
            or max(p1[1], p2[1]) < min(p3[1], p4[1]) or max(p3[1], p4[1]) < min(p1[1], p2[1]):
        return False

    def o(a, b, c):
        v = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])
        return (v > 1e-9) - (v < -1e-9)
    o1, o2, o3, o4 = o(p1, p2, p3), o(p1, p2, p4), o(p3, p4, p1), o(p3, p4, p2)
    if o1 != o2 and o3 != o4 and 0 not in (o1, o2, o3, o4):
        return True
    if o1 == o2 == o3 == o4 == 0:
        ov = lambda a, b, c, d: max(min(a, b), min(c, d)) < min(max(a, b), max(c, d)) - 1
        return ov(p1[0], p2[0], p3[0], p4[0]) or ov(p1[1], p2[1], p3[1], p4[1])
    return False


class Layout:
    def __init__(self, sizes, slots, edges, fixed=None, margin=12, mid=None, seed=1, length_weight=0.01, ellipse=(), domain=None):
        """sizes {name: (w, h)}; slots [(x, y)] centres; edges [(a, b)]; fixed {name: (x, y)}; mid (w, h) of the box in the
        middle of every line or None"""
        self.r = random.Random(seed)
        self.sizes, self.slots, self.edges, self.margin, self.mid, self.lw = sizes, slots, edges, margin, mid, length_weight
        self.ellipse = set(ellipse)
        self.fixed = dict(fixed or {})
        self.movable = [n for n in sizes if n not in self.fixed]
        self.pos = dict(self.fixed)
        # domain {name: slot indices it may take}; the others take any slot outside every domain
        self.domain = dict(domain or {})
        taken = {s for d in self.domain.values() for s in d}
        general = [s for s in range(len(slots)) if s not in taken]
        for n in self.movable:
            self.domain.setdefault(n, general)
        self.group = {n: id(self.domain[n]) for n in self.movable}
        free = set(range(len(slots)))
        self.slot = {}
        for n in sorted(self.movable, key=lambda n: len(self.domain[n])):
            s = self.r.choice([s for s in self.domain[n] if s in free])
            free.discard(s)
            self.slot[n] = s
            self.pos[n] = slots[s]
        self.empty = free
        self.inc = {n: [] for n in sizes}
        for i, (a, b) in enumerate(edges):
            self.inc[a].append(i)
            self.inc[b].append(i)

    # -- penalties
    def _thru(self, p, q, n):
        x, y = self.pos[n]
        w, h = self.sizes[n]
        m = self.margin
        if n in self.ellipse:
            a, b = w / 2 + m, h / 2 + m
            if _bbox_far(p, q, x, y, a, b):
                return False
            ax, ay, bx, by = (p[0] - x) / a, (p[1] - y) / b, (q[0] - x) / a, (q[1] - y) / b
            dx, dy = bx - ax, by - ay
            L = dx * dx + dy * dy
            t = 0 if L == 0 else max(0, min(1, -(ax * dx + ay * dy) / L))
            return math.hypot(ax + t * dx, ay + t * dy) < 1
        return _seg_rect(p, q, x, y, w / 2 + m, h / 2 + m)

    def _midpt(self, i):
        a, b = self.edges[i]
        return ((self.pos[a][0] + self.pos[b][0]) / 2, (self.pos[a][1] + self.pos[b][1]) / 2)

    def seg_cost(self, i, against=None):
        a, b = self.edges[i]
        p, q = self.pos[a], self.pos[b]
        c = math.hypot(p[0] - q[0], p[1] - q[1]) * self.lw
        for n in (against if against is not None else self.sizes):
            if n != a and n != b and self._thru(p, q, n):
                c += 1000
        if self.mid:
            mx, my = self._midpt(i)
            mw, mh = self.mid[0] / 2 + self.margin, self.mid[1] / 2 + self.margin
            for n in (against if against is not None else self.sizes):
                w, h = self.sizes[n]
                if abs(self.pos[n][0] - mx) < mw + w / 2 and abs(self.pos[n][1] - my) < mh + h / 2:
                    c += 1000
        return c

    def pair_cost(self, i, j):
        a, b = self.edges[i]
        c, d = self.edges[j]
        cost = 0
        if len({a, b, c, d}) == 4 and _cross(self.pos[a], self.pos[b], self.pos[c], self.pos[d]):
            cost += 1000
        if self.mid:
            (mx, my), (nx, ny) = self._midpt(i), self._midpt(j)
            if abs(mx - nx) < self.mid[0] + self.margin and abs(my - ny) < self.mid[1] + self.margin:
                cost += 1000
            # a line through the diamond of another line
            mw, mh = self.mid[0] / 2 + 4, self.mid[1] / 2 + 4
            if _seg_rect(self.pos[c], self.pos[d], mx, my, mw, mh) or _seg_rect(self.pos[a], self.pos[b], nx, ny, mw, mh):
                cost += 1000
        return cost

    def total(self):
        E = range(len(self.edges))
        return sum(self.seg_cost(i) for i in E) + sum(self.pair_cost(i, j) for i in E for j in E if j > i)

    def partial(self, moved):
        S = sorted({i for v in moved for i in self.inc[v]})
        Ss = set(S)
        t = 0
        for i in S:
            t += self.seg_cost(i)
            for j in range(len(self.edges)):
                if j != i and (j not in Ss or j > i):
                    t += self.pair_cost(i, j)
        for j in range(len(self.edges)):
            if j not in Ss:
                t += self.seg_cost(j, against=moved) - len(moved) * 0  # only the boxes that moved
                a, b = self.edges[j]
                t -= math.hypot(self.pos[a][0] - self.pos[b][0], self.pos[a][1] - self.pos[b][1]) * self.lw
        return t

    def run(self, iters, t0=400.0, t1=0.5, log=None):
        cost = self.total()
        for it in range(iters):
            T = t0 * (t1 / t0) ** (it / iters)
            u = self.r.choice(self.movable)
            s_old = self.slot[u]
            other = None
            if self.r.random() < 0.5:
                s_new = self.r.choice(self.domain[u])
                if s_new not in self.empty:
                    continue
            else:
                other = self.r.choice(self.movable)
                if other == u or self.group[other] != self.group[u]:
                    continue
                s_new = self.slot[other]
            moved = [u] + ([other] if other else [])
            before = self.partial(moved)
            self._put(u, other, s_old, s_new)
            delta = self.partial(moved) - before
            if delta <= 0 or self.r.random() < math.exp(-delta / T):
                cost += delta
            else:
                self._put(u, other, s_new, s_old)
            if log and it % 50000 == 0:
                log(it, round(cost))
        return self.total()

    def _put(self, u, other, s_from, s_to):
        self.slot[u] = s_to
        self.pos[u] = self.slots[s_to]
        if other:
            self.slot[other] = s_from
            self.pos[other] = self.slots[s_from]
        else:
            self.empty.discard(s_to)
            self.empty.add(s_from)

    def problems(self):
        E = range(len(self.edges))
        out = [('cross', self.edges[i], self.edges[j]) for i in E for j in E if j > i and self.pair_cost(i, j)]
        for i in E:
            a, b = self.edges[i]
            for n in self.sizes:
                if n not in (a, b) and self._thru(self.pos[a], self.pos[b], n):
                    out.append(('through', self.edges[i], n))
            if self.mid:
                mx, my = self._midpt(i)
                for n in self.sizes:
                    w, h = self.sizes[n]
                    if abs(self.pos[n][0] - mx) < self.mid[0] / 2 + self.margin + w / 2 and abs(self.pos[n][1] - my) < self.mid[1] / 2 + self.margin + h / 2:
                        out.append(('diamond on box', self.edges[i], n))
        return out
