"""Geographic hierarchy and location recognition for Damascus and Rural Damascus.

Hierarchy:  governorate → city/town → neighborhood → area
  * Damascus:        damascus → damascus_city → neighborhood (e.g. mezzeh) → area (e.g. mezzeh_86)
  * Rural Damascus:  rural → town (e.g. jaramana) → neighborhood/area (e.g. jaramana_wahda)

The dataset lives in shared/geo.json (initial list) plus admin/geo_additions.json
(localities added or moved from the admin panel). Recognition works on
normalized Arabic/English text with every alias and spelling variant; a place
is never assigned to a district unless it is listed in the dataset.
"""
import json
import os
import re

from .normalize import has_arabic, normalize

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
GEO_PATH = os.path.join(ROOT, "shared", "geo.json")
ADDITIONS_PATH = os.path.join(ROOT, "admin", "geo_additions.json")
VERIFIED_PATH = os.path.join(ROOT, "shared", "geo_verified.json")

CONTEXT = re.compile(r"(في|فى|منطقه|منطقة|حي|بلده|بلدة|مدينه|مدينة|قريه|قرية|ضاحيه|ضاحية|ريف دمشق|دمشق|موقع|الموقع|العنوان|بمنطقه|in|at|area)\s*[:\-–]?\s*$")
FINISH_AFTER = re.compile(r"^\s*[:\-–]|^\s*(سوبر|ديلوكس|دولوكس|جيده|جيدة|نظاميه|نظامية|عاديه|عادية|حديثه|حديثة|قديمه|قديمة|جديده|جديدة|ممتازه|ممتازة|لوكس|راقيه|راقية|كامله|كاملة)")


class Geo:
    def __init__(self, data: dict):
        self.data = data
        self.govs = {g["id"]: g for g in data["governorates"]}
        self.cities = {c["id"]: c for c in data.get("cities", [])}
        self.groups = {g["id"]: g for g in data.get("groups", [])}
        self.locs = {l["id"]: l for l in data["localities"] if not l.get("hidden")}
        self._patterns = []
        for l in self.locs.values():
            names = {l["ar"], l["en"], *l.get("aliases", [])}
            for n in names:
                nn = normalize(n)
                if len(nn) < 3:
                    continue
                self._patterns.append((self._regex(nn), nn, l["id"]))
        self._gov_patterns = []
        for g in self.govs.values():
            for n in {g["ar"], g["en"], *g.get("aliases", [])}:
                nn = normalize(n)
                if nn:
                    self._gov_patterns.append((self._regex(nn), nn, g["id"]))
        self._oos = [(self._regex(normalize(n)), n) for n in data.get("out_of_scope", []) if normalize(n)]

    @staticmethod
    def _regex(nn: str):
        esc = re.escape(nn).replace(r"\ ", r"\s+")
        if has_arabic(nn):
            # optional Arabic prefixes: و ب ل ف and their combinations with ال
            pre = r"(?:(?<=\s)|^)(?:و|ب|ل|ف|وب|وال|بال|فال)?"
            if nn.startswith("ال"):
                # «للمزة» = ل + لمزة
                alt = re.escape(nn[2:]).replace(r"\ ", r"\s+")
                return re.compile(pre + r"(?:" + esc + r"|ل" + alt + r")(?=\s|$)")
            return re.compile(pre + esc + r"(?=\s|$)")
        return re.compile(r"(?<![a-z0-9])" + esc + r"(?![a-z0-9])")

    # ---------- hierarchy helpers
    def loc(self, lid):
        return self.locs.get(lid)

    def ancestors(self, lid):
        out, cur, guard = [], self.locs.get(lid), 0
        while cur and guard < 6:
            out.append(cur["id"])
            cur = self.locs.get(cur.get("parent")) if cur.get("parent") else None
            guard += 1
        return out

    def place(self, lid):
        """→ dict(gov, city, hood, sub) for a locality id."""
        l = self.locs.get(lid)
        if not l:
            return {}
        chain = list(reversed(self.ancestors(lid)))        # top → leaf
        gov = l["gov"]
        res = {"gov": gov, "city": None, "hood": None, "sub": None}
        if gov == "damascus":
            res["city"] = "damascus_city"
            levels = ["hood", "sub"]
        else:
            levels = ["city", "hood", "sub"]
        for i, cid in enumerate(chain[: len(levels)]):
            res[levels[i]] = cid
        return res

    def name(self, lid, ar=True):
        for d in (self.locs, self.govs, self.cities, self.groups):
            if lid in d:
                return d[lid]["ar" if ar else "en"]
        return lid

    # ---------- recognition
    def resolve(self, text: str, title: str = "", location: str = "", default_gov=None):
        """Find the most specific known locality mentioned in an ad.

        Returns dict: gov, city, hood, sub, loc (leaf id or None), conf (high|medium|low|none),
        matched (alias), out_of_scope (bool)."""
        # a breadcrumb ("ريف دمشق > مركز ريف دمشق > جرمانا") is most specific at its end;
        # the earlier parts are administrative districts and must not outrank the title
        fields = []
        if location and re.search(r"[>›»]", location):
            parts = [p for p in re.split(r"[>›»]", location) if p.strip()]
            fields.append((normalize(parts[-1]), 6))
            fields.append((normalize(" ".join(parts[:-1])), 2))
        else:
            fields.append((normalize(location), 6))
        fields.append((normalize(title), 4))
        body = normalize(text)
        fields += [(body[:400], 3), (body[400:], 1)]
        cands = {}
        for ftxt, base in fields:
            if not ftxt:
                continue
            for rx, alias, lid in self._patterns:
                for m in rx.finditer(ftxt):
                    l = self.locs[lid]
                    if l.get("strict") and base < 4:
                        before = ftxt[max(0, m.start() - 14): m.start()]
                        after = ftxt[m.end(): m.end() + 16]
                        if not CONTEXT.search(before) or FINISH_AFTER.search(after):
                            continue
                    if l.get("strict") and base >= 4 and FINISH_AFTER.search(ftxt[m.end(): m.end() + 16]):
                        continue
                    score = base + len(alias) / 25 - (1.5 if l.get("weak") else 0)
                    if score > cands.get(lid, (0, ""))[0]:
                        cands[lid] = (score, alias)
                    break
        # gov mentions
        govs = {}
        for ftxt, base in fields:
            if not ftxt:
                continue
            for rx, alias, gid in self._gov_patterns:
                for m in rx.finditer(ftxt):
                    # «ريف دمشق» also contains «دمشق»: skip the inner match
                    if gid == "damascus" and re.search(r"ريف\s*$", ftxt[max(0, m.start() - 5): m.start()]):
                        continue
                    if gid == "damascus" and alias in ("دمشق",) and re.search(r"^\s*(ريف)", ftxt[m.end():m.end() + 5]):
                        continue
                    govs[gid] = max(govs.get(gid, 0), base)
                    break
        oos = 0
        head = " ".join(f for f, b in fields if f and b >= 2)[:900]
        for rx, n in self._oos:
            if rx.search(head):
                oos += 1

        if cands:
            # prefer specificity (depth) when the deeper match is consistent with others
            def key(item):
                lid, (sc, _) = item
                depth = len(self.ancestors(lid))
                support = sum(1 for a in self.ancestors(lid)[1:] if a in cands)
                gov_bonus = 1.0 if self.locs[lid]["gov"] in govs else 0
                return sc + depth * 0.6 + support * 1.2 + gov_bonus
            lid, (sc, alias) = max(cands.items(), key=key)
            strong_head = sc >= 3 and not self.locs[lid].get("weak")
            if oos and not strong_head:
                return self._out(True)
            res = self.place(lid)
            # an explicit governorate that contradicts the locality lowers confidence
            other = [g for g in govs if g != res["gov"]]
            conf = "high" if sc >= 4 else "medium" if sc >= 2.5 else "low"
            if other and govs.get(res["gov"], 0) < max(govs[g] for g in other):
                conf = "low"
            res.update(loc=lid, conf=conf, matched=alias, out_of_scope=False)
            return res
        if oos:
            return self._out(True)
        if "rural" in govs or "damascus" in govs:
            g = "rural" if govs.get("rural", 0) >= govs.get("damascus", 0) and "rural" in govs else "damascus"
            return {"gov": g, "city": "damascus_city" if g == "damascus" else None, "hood": None, "sub": None,
                    "loc": None, "conf": "low", "matched": None, "out_of_scope": False}
        if default_gov in ("damascus", "rural"):
            return {"gov": default_gov, "city": "damascus_city" if default_gov == "damascus" else None,
                    "hood": None, "sub": None, "loc": None, "conf": "none", "matched": None, "out_of_scope": False}
        return self._out(False)

    @staticmethod
    def _out(oos):
        return {"gov": None, "city": None, "hood": None, "sub": None, "loc": None, "conf": "none",
                "matched": None, "out_of_scope": oos}


def load(additions_path=ADDITIONS_PATH, geo_path=GEO_PATH) -> Geo:
    with open(geo_path, encoding="utf-8") as f:
        data = json.load(f)
    if os.path.exists(VERIFIED_PATH):
        with open(VERIFIED_PATH, encoding="utf-8") as f:
            ver = json.load(f) or {}
        for l in data["localities"]:
            v = ver.get(l["id"])
            if v and isinstance(v.get("c"), list):
                l["c"], l["approx"] = v["c"], False
    if additions_path and os.path.exists(additions_path):
        with open(additions_path, encoding="utf-8") as f:
            add = json.load(f) or {}
        by_id = {l["id"]: l for l in data["localities"]}
        for l in add.get("localities", []):
            if l.get("id") and l.get("gov") in ("damascus", "rural") and l.get("ar"):
                l.setdefault("kind", "city" if l["gov"] == "rural" and not l.get("parent") else "neighborhood")
                if l["gov"] == "damascus" and not l.get("parent"):
                    l["parent"] = "damascus_city"
                l.setdefault("aliases", [])
                l["added"] = True
                by_id[l["id"]] = {**by_id.get(l["id"], {}), **l}
        for lid, patch in (add.get("edits") or {}).items():
            if lid in by_id and isinstance(patch, dict):
                by_id[lid].update(patch)
        for lid in add.get("hidden", []):
            if lid in by_id:
                by_id[lid]["hidden"] = True
        verified = add.get("verified_coords") or {}
        for lid, c in verified.items():
            if lid in by_id and isinstance(c, list) and len(c) == 2:
                by_id[lid]["c"] = c
                by_id[lid]["approx"] = False
        data["localities"] = list(by_id.values())
        if os.path.exists(VERIFIED_PATH):
            with open(VERIFIED_PATH, encoding="utf-8") as f:
                ver = json.load(f) or {}
            for l in data["localities"]:
                if l.get("added") and l["id"] in ver and l["id"] not in verified:
                    l["c"], l["approx"] = ver[l["id"]]["c"], False
    return Geo(data)
