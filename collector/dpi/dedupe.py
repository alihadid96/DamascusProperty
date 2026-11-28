"""Duplicate detection: which advertisements describe the same real property.

Every pair of ads in the same governorate/town is scored on photographs,
description, location, area, rooms, floor, building details, public contact
numbers and dates. The result is a confidence between 0 and 1:

  ≥ AUTO      linked automatically into one property (admins can split it)
  ≥ CANDIDATE shown as a *possible* match for admin review; never merged
  below       separate properties

Hard contradictions (different neighborhood, area off by >12 %, different
room count or floor) cap the confidence below the automatic threshold, so an
uncertain match is never merged on its own. Admin decisions in
admin/overrides.json (`same` / `different`) always win.
"""
import re
from collections import defaultdict

from rapidfuzz import fuzz

from .images import min_distance
from .normalize import normalize

AUTO = 0.85
CANDIDATE = 0.55

_NOISE = re.compile(r"(\+?\d[\d\s\-]{6,}\d|https?://\S+|@\w+|#\w+)")


def text_key(ad, boiler=frozenset()):
    lines = [normalize(x) for x in ((ad.get("title") or "") + "\n" + (ad.get("text") or "")).splitlines()]
    t = " ".join(x for x in lines if x and x not in boiler)
    t = _NOISE.sub(" ", t)
    return t[:900]


def boilerplate(ads):
    """Per source: text lines and photos repeated across many ads (site
    slogans, agency signatures, placeholder images) are not evidence that two
    ads describe the same property."""
    from collections import Counter
    by_src = defaultdict(list)
    for a in ads.values():
        by_src[a["source"]].append(a)
    lines, hashes = {}, set()
    hcount = Counter()
    for src, lst in by_src.items():
        c = Counter()
        hc = Counter()
        for a in lst:
            for x in {normalize(x) for x in ((a.get("title") or "") + "\n" + (a.get("text") or "")).splitlines()}:
                if x:
                    c[x] += 1
            for h in set(a.get("hashes") or []):
                hc[h] += 1
                hcount[h] += 1
        n = len(lst)
        lines[src] = frozenset(x for x, k in c.items() if k >= 3 and k >= 0.25 * n)
        hashes |= {h for h, k in hc.items() if k >= 3}
    hashes |= {h for h, k in hcount.items() if k >= 5}
    return lines, hashes


def _rel(a, b):
    return abs(a - b) / max(a, b) if a and b else None


def score(a, b):
    """→ (confidence 0..1, reasons list, hard_conflicts list)"""
    s = 0.0
    why, hard = [], []
    if a.get("hood") and b.get("hood"):
        if a["hood"] == b["hood"]:
            s += 0.08
            why.append("same_neighborhood")
        else:
            hard.append("neighborhood")
    if a.get("type") and b.get("type") and a["type"] != b["type"]:
        resid = {"apartment", "house"}
        if not ({a["type"], b["type"]} <= resid):
            hard.append("type")
    if a["source"] == b["source"] and a.get("offer_no") and b.get("offer_no"):
        if a["offer_no"] != b["offer_no"]:
            hard.append("offer_number")
        else:
            s += 0.5
            why.append("same_offer_number")
    d = min_distance(a.get("_h") or [], b.get("_h") or []) if a.get("_h") and b.get("_h") else 65
    strong = "same_offer_number" in why
    if d <= 4:
        s += 0.5; why.append("same_photos"); strong = True
    elif d <= 8:
        s += 0.4; why.append("similar_photos"); strong = True
    elif d <= 12:
        s += 0.18; why.append("possibly_similar_photos")
    ta, tb = a.get("_t") or "", b.get("_t") or ""
    if len(ta) > 40 and len(tb) > 40:
        r = fuzz.token_set_ratio(ta, tb)
        if r >= 95:
            s += 0.35; why.append("same_description")
            strong = strong or True
        elif r >= 88:
            s += 0.25; why.append("very_similar_description")
        elif r >= 75:
            s += 0.12; why.append("similar_description")
    ra = _rel(a.get("area"), b.get("area"))
    if ra is not None:
        if ra <= 0.03:
            s += 0.15; why.append("same_area")
        elif ra <= 0.08:
            s += 0.08; why.append("close_area")
        elif ra > 0.12:
            hard.append("area")
    if a.get("beds") and b.get("beds"):
        if a["beds"] == b["beds"]:
            s += 0.06; why.append("same_rooms")
        else:
            hard.append("rooms")
    if a.get("baths") and b.get("baths") and a["baths"] == b["baths"]:
        s += 0.03
    if a.get("floor") is not None and b.get("floor") is not None:
        if a["floor"] == b["floor"]:
            s += 0.08; why.append("same_floor")
        else:
            hard.append("floor")
    for k in ("finish", "deed", "orientation", "floors_total"):
        if a.get(k) and b.get(k) and a[k] == b[k]:
            s += 0.02
    if set(a.get("phones") or []) & set(b.get("phones") or []):
        s += 0.1; why.append("same_contact")
    pa, pb = a.get("_usd"), b.get("_usd")
    rp = _rel(pa, pb)
    if rp is not None:
        if rp <= 0.10:
            s += 0.06; why.append("close_price")
        elif rp <= 0.25:
            s += 0.03
        elif rp > 0.6:
            s -= 0.1
    da, db = a.get("_day"), b.get("_day")
    if da is not None and db is not None and abs(da - db) > 150:
        s -= 0.1
    conf = max(0.0, min(1.0, s))
    if hard:
        conf = min(conf, AUTO - 0.06)
    if "neighborhood" in hard or "type" in hard or "offer_number" in hard or len(hard) >= 2:
        conf = min(conf, CANDIDATE - 0.1)     # contradicting on these is not worth an admin's time
    if not strong:
        # without matching photos or an identical description an automatic link needs everything to agree
        everything = all(x in why for x in ("same_area", "same_neighborhood")) and "same_contact" in why and \
            ("same_rooms" in why or "same_floor" in why)
        if not everything:
            conf = min(conf, AUTO - 0.01)
    return round(conf, 3), why, hard


class UF:
    def __init__(self):
        self.p = {}

    def find(self, x):
        self.p.setdefault(x, x)
        while self.p[x] != x:
            self.p[x] = self.p[self.p[x]]
            x = self.p[x]
        return x

    def union(self, a, b):
        ra, rb = self.find(a), self.find(b)
        if ra != rb:
            self.p[rb] = ra


def cluster(ads: dict, same=(), different=()):
    """ads: id → ad dict (with _h, _t, _usd, _day prepared).
    Returns (groups: list[list[ad_id]], edges: dict[(a,b)] → (conf, why, hard))."""
    diff = {frozenset(p) for p in different if len(p) == 2}
    blocks = defaultdict(list)
    for aid, ad in ads.items():
        blocks[(ad.get("gov"), ad.get("city") or "?")].append(aid)
    # ads with an unknown town are compared with every town of their governorate
    by_gov = defaultdict(list)
    for (g, c), ids in blocks.items():
        by_gov[g].append((c, ids))
    pairs = []
    for g, lst in by_gov.items():
        unknown = [i for c, ids in lst if c == "?" for i in ids]
        for c, ids in lst:
            group = ids if c == "?" else ids + unknown
            n = len(group)
            for i in range(n):
                a = ads[group[i]]
                for j in range(i + 1, n):
                    if c != "?" and group[i] in unknown and group[j] in unknown:
                        continue
                    b = ads[group[j]]
                    if a["source"] == b["source"] and a.get("native") == b.get("native"):
                        continue
                    pairs.append((group[i], group[j]))
    edges = {}
    for x, y in pairs:
        if frozenset((x, y)) in diff:
            continue
        conf, why, hard = score(ads[x], ads[y])
        if conf >= CANDIDATE:
            edges[(x, y)] = (conf, why, hard)
    uf = UF()
    for aid in ads:
        uf.find(aid)
    members = defaultdict(set)
    for aid in ads:
        members[uf.find(aid)].add(aid)

    def can_join(ra, rb):
        A, B = members[ra], members[rb]
        for x in A:
            for y in B:
                if frozenset((x, y)) in diff:
                    return False
                e = edges.get((x, y)) or edges.get((y, x))
                if e and e[2]:
                    return False
                ax, by = ads[x], ads[y]
                if ax.get("hood") and by.get("hood") and ax["hood"] != by["hood"]:
                    return False
                r = _rel(ax.get("area"), by.get("area"))
                if r is not None and r > 0.12:
                    return False
        return True

    def join(x, y):
        ra, rb = uf.find(x), uf.find(y)
        if ra == rb:
            return
        uf.union(ra, rb)
        r = uf.find(ra)
        members[r] = members.pop(ra, set()) | members.pop(rb, set()) | members.get(r, set())

    for p in same:
        if len(p) == 2 and p[0] in ads and p[1] in ads:
            join(p[0], p[1])
    for (x, y), (conf, why, hard) in sorted(edges.items(), key=lambda kv: -kv[1][0]):
        if conf >= AUTO and not hard:
            ra, rb = uf.find(x), uf.find(y)
            if ra != rb and can_join(ra, rb):
                join(x, y)
    groups = defaultdict(list)
    for aid in ads:
        groups[uf.find(aid)].append(aid)
    return list(groups.values()), edges
