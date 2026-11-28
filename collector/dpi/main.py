"""Damascus Property Intelligence — collection engine.

    python -m dpi.main --state prev/state.json --out feed/ [--force] [--only SOURCE_ID]

1. reads the source directory (sources.yml + admin/sources_added.json) and the
   admin decisions (admin/overrides.json), the geography (shared/geo.json +
   admin/geo_additions.json) and the previous state;
2. runs every enabled source that is due, extracts each advertisement and keeps
   one *advertisement record* per published ad, with its own price history;
3. groups advertisements into *property records* (duplicate detection);
4. computes price history, market statistics per governorate / town /
   neighborhood, data-quality checks, and writes the public feed:

    meta.json        sources, counts, generation time, settings
    properties.json  one card per property
    p/<id>.json      full property record with all linked advertisements
    market.json      market statistics and their history
    review.json      possible duplicates, unlocated ads (admin queue)
    stats.json       data-quality statistics
    geo.json         effective geography (with admin additions)
    state.json       collector memory
"""
import argparse
import hashlib
import json
import logging
import os
import statistics
import sys
import time
import traceback
from collections import Counter, defaultdict
from datetime import datetime, timedelta, timezone

import yaml

from . import dedupe, extract, geo as geomod
from .connectors import REGISTRY, NotConfigured
from .connectors.base import Http, log
from .enrich import Llm, verify
from .images import Hasher, distance

HERE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ROOT = os.path.dirname(HERE)
SCHEMA = 1
EXTRACTOR_VERSION = 3      # bump to re-extract stored ads with improved rules
STALE_DAYS = 120           # an ad not seen/confirmed for this long no longer counts as active
DROP_DAYS = 400            # forget ads entirely after this long
MAX_FAILS = 3

CARD_FIELDS = ["type", "gov", "city", "hood", "sub", "area", "beds", "baths", "floor", "finish", "furnished", "deed",
               "owner", "elevator", "garage", "garden", "solar", "occupancy"]
CONSOLIDATE = [f for g in extract.FIELD_GROUPS.values() for f in g if f not in ("price", "cur")]
CONFLICT_NUM = {"area": 0.08, "beds": 0, "baths": 0, "floor": 0, "floors_total": 0}
CONFLICT_CAT = ["hood", "type", "deed", "finish", "furnished"]


def load_yaml(path, default):
    if not os.path.exists(path):
        return default
    with open(path, encoding="utf-8") as f:
        return yaml.safe_load(f) or default


def load_json(path, default):
    if not os.path.exists(path):
        return default
    try:
        with open(path, encoding="utf-8") as f:
            return json.load(f) or default
    except json.JSONDecodeError as e:
        log.error("invalid JSON in %s: %s", path, e)
        return default


def load_state(path):
    if path and os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            st = json.load(f)
        if st.get("schema") == SCHEMA:
            return st
    return {"schema": SCHEMA, "ads": {}, "img": {}, "sources": {}, "runs": [], "market_hist": {}, "rejected": []}


def iso(dt):
    return dt.isoformat() if dt else None


def parse_dt(s):
    if not s:
        return None
    try:
        d = datetime.fromisoformat(str(s).replace("Z", "+00:00"))
        return d if d.tzinfo else d.replace(tzinfo=timezone.utc)
    except ValueError:
        return None


def due(src, sstate, now, force):
    if force:
        return True
    last = parse_dt(sstate.get("last_run"))
    if not last:
        return True
    return now - last >= timedelta(minutes=int(src.get("interval_minutes", 30))) - timedelta(minutes=2)


def load_sources(cfg_path, admin_dir, ov):
    cfg = load_yaml(cfg_path, {"sources": []})
    added = load_json(os.path.join(admin_dir, "sources_added.json"), {}).get("sources", [])
    ids = {s["id"] for s in cfg.get("sources", [])}
    for s in added:
        if s.get("id") and s.get("type") and s["id"] not in ids:
            s.setdefault("added_by_admin", True)
            cfg["sources"].append(s)
    for s in cfg["sources"]:
        patch = (ov.get("sources") or {}).get(s["id"])
        if isinstance(patch, dict):
            s.update(patch)
        s.setdefault("source_kind", "agency" if s.get("agency") else "")
    return cfg


# ------------------------------------------------------------------ ad records
def upsert(ads, ad, now, src):
    """Insert or update an advertisement record, keeping its own price history."""
    nowi = iso(now)
    old = ads.get(ad["id"])
    ad["source_name"] = src.get("name", src["id"])
    ad["source_kind"] = src.get("platform") or src["type"]
    ad["last_seen"] = nowi
    ad["last_checked"] = nowi
    ad["status"] = "active"
    if old:
        ad["first_seen"] = old.get("first_seen", nowi)
        ad["price_hist"] = old.get("price_hist", [])
        ad["hashes"] = old.get("hashes") if old.get("images") == ad.get("images") else None
        for k in ("ai", "summary_ar", "summary_en", "translation_en", "translation_ar", "ai_fields"):
            if k in old and k not in ad:
                ad[k] = old[k]
        last = ad["price_hist"][-1] if ad["price_hist"] else None
        if ad.get("price") and (not last or last[1] != ad["price"] or last[2] != ad.get("cur")):
            ad["price_hist"].append([nowi, ad["price"], ad.get("cur")])
        changed = old.get("price") != ad.get("price") or old.get("text") != ad.get("text")
        ad["updated"] = nowi if changed else old.get("updated")
        ads[ad["id"]] = {k: v for k, v in ad.items() if v is not None}
        return "updated" if changed else "same"
    ad["first_seen"] = nowi
    start = ad.get("published") or nowi
    ad["price_hist"] = [[start, ad["price"], ad.get("cur")]] if ad.get("price") else []
    ads[ad["id"]] = {k: v for k, v in ad.items() if v is not None}
    return "new"


def collect_source(src, sstate, http, geo, llm, now, st, stats):
    cls = REGISTRY.get(src["type"])
    if cls is None:
        raise ValueError(f"unknown source type {src['type']}")
    conn = cls(src, http, sstate.setdefault("conn", {}))
    ads = st["ads"]
    counts = Counter()
    for raw in conn.fetch():
        ad, why = extract.extract(raw, src, geo, now)
        if why == "no_location" and ad:
            # kept for the admin queue: an administrator can set the location
            counts["unlocated"] += 1
            upsert(ads, ad, now, src)
            if not (ads[ad["id"]].get("admin_fields") and ads[ad["id"]].get("gov")):
                ads[ad["id"]]["status"] = "unlocated"
            continue
        if ad is None:
            counts["rejected_" + why] += 1
            continue
        if llm.enabled and ad["id"] not in ads and len(raw.text or "") > 60:
            got = llm.run(http, raw.text)
            if got and got.get("not_property"):
                counts["rejected_ai_not_property"] += 1
                continue
            if got:
                v = verify(got, raw.text, geo)
                filled = []
                for k in ("type", "area", "beds", "baths", "floor", "finish", "deed"):
                    if v.get(k) is not None and ad.get(k) is None:
                        ad[k] = v[k]
                        filled.append(k)
                if v.get("_loc") and not ad.get("hood") and not ad.get("city"):
                    r = v["_loc"]
                    if r["gov"] == ad["gov"] or not ad.get("gov"):
                        ad.update({k: r[k] for k in ("gov", "city", "hood", "sub", "loc") if r.get(k)})
                        ad["loc_conf"] = "medium"
                        filled.append("location")
                for k in ("summary_ar", "summary_en", "translation_en", "translation_ar"):
                    if v.get(k):
                        ad[k] = v[k]
                ad["ai"] = True
                if filled:
                    ad["ai_fields"] = filled
        counts[upsert(ads, ad, now, src)] += 1
    # re-check older ads of this source (removed? price changed?)
    mine = [a for a in ads.values() if a["source"] == src["id"] and a.get("status") == "active"]
    for raw in conn.recheck(mine):
        aid = extract.ad_id(raw.source_id, raw.native_id)
        if aid not in ads:
            continue
        if raw.gone:
            ads[aid]["status"] = "removed"
            ads[aid]["removed_at"] = iso(now)
            ads[aid]["last_checked"] = iso(now)
            counts["removed"] += 1
            continue
        ad, why = extract.extract(raw, src, geo, now)
        if ad is None:
            ads[aid]["last_checked"] = iso(now)
            continue
        counts["rechecked_" + upsert(ads, ad, now, src)] += 1
    stats[src["id"]] = dict(counts)
    return counts


def ad_usd(ad, fx):
    if not ad.get("price"):
        return None
    if ad.get("cur") == "USD":
        return float(ad["price"])
    if ad.get("cur") == "SYP" and ad.get("syp_new") and fx:
        return round(ad["syp_new"] / fx, 0)
    return None


def is_active(ad, now):
    if ad.get("hidden") or ad.get("status") == "removed":
        return False
    ref = parse_dt(ad.get("last_checked")) if ad.get("source_kind") == "website" else None
    ref = ref or parse_dt(ad.get("published")) or parse_dt(ad.get("first_seen"))
    return bool(ref and (now - ref).days <= STALE_DAYS)


def relocate(ads, geo, sources):
    """Re-run location recognition on stored ads, so new or corrected localities
    (admin/geo_additions.json) apply to ads collected earlier."""
    region = {s["id"]: s.get("region") for s in sources}
    moved = 0
    for a in ads.values():
        if isinstance(a.get("furnished"), bool):          # records written before v2 of the extractor
            a["furnished"] = "yes" if a["furnished"] else "no"
        no = extract.offer_no((a.get("title") or "") + "\n" + (a.get("text") or ""))
        if no:
            a["offer_no"] = no
        else:
            a.pop("offer_no", None)
        if a.get("admin_fields") and "gov" in a["admin_fields"]:
            continue
        r = geo.resolve(a.get("text") or "", a.get("title") or "", a.get("loc_text") or "", region.get(a["source"]))
        if r["out_of_scope"]:
            if a.get("status") != "out_of_scope":
                a["status"] = "out_of_scope"
                moved += 1
            continue
        if not r["gov"]:
            continue
        new = {k: r[k] for k in ("gov", "city", "hood", "sub", "loc")}
        if any(a.get(k) != v for k, v in new.items()):
            moved += 1
        for k, v in new.items():
            if v is None:
                a.pop(k, None)
            else:
                a[k] = v
        a["loc_conf"], a["loc_match"] = r["conf"], r["matched"]
        if a.get("status") in ("unlocated", "out_of_scope"):
            a["status"] = "active"
    return moved


def apply_ad_overrides(ads, ov):
    for aid, patch in (ov.get("ads") or {}).items():
        if aid in ads and isinstance(patch, dict):
            for k, v in patch.items():
                if k == "hide":
                    ads[aid]["hidden"] = bool(v)
                elif k in ("gov", "city", "hood", "sub", "type", "area", "beds", "baths", "floor", "price", "cur",
                           "deed", "finish", "syp_new"):
                    ads[aid][k] = v
                    ads[aid].setdefault("admin_fields", [])
                    if k not in ads[aid]["admin_fields"]:
                        ads[aid]["admin_fields"].append(k)
            if patch.get("gov") and ads[aid].get("status") == "unlocated":
                ads[aid]["status"] = "active"


# ------------------------------------------------------------------ properties
def pid_for(anchor):
    return "p" + hashlib.sha1(anchor.encode()).hexdigest()[:11]


def _day(ad):
    d = parse_dt(ad.get("published")) or parse_dt(ad.get("first_seen"))
    return d.timestamp() / 86400 if d else None


def build_properties(ads, ov, fx, now, img_cache):
    usable = {aid: a for aid, a in ads.items() if a.get("gov") and not a.get("hidden") and a.get("status") not in ("unlocated", "out_of_scope")}
    boiler_lines, boiler_hashes = dedupe.boilerplate(usable)
    for a in usable.values():
        a["_h"] = [h for h in (a.get("hashes") or []) if h not in boiler_hashes]
        a["_t"] = dedupe.text_key(a, boiler_lines.get(a["source"], frozenset()))
        a["_usd"] = ad_usd(a, fx)
        a["_day"] = _day(a)
        a["_active"] = is_active(a, now)
    groups, edges = dedupe.cluster(usable, ov.get("same") or [], ov.get("different") or [])
    props, ad_to_pid = {}, {}
    for g in groups:
        anchor = min(g, key=lambda i: (usable[i].get("first_seen") or "", i))
        pid = pid_for(anchor)
        for i in g:
            ad_to_pid[i] = pid
        props[pid] = {"id": pid, "anchor": anchor, "ads": g}
    # candidate (uncertain) matches between different properties
    cands = defaultdict(dict)
    link_conf = defaultdict(list)
    for (x, y), (conf, why, hard) in edges.items():
        px, py = ad_to_pid[x], ad_to_pid[y]
        if px == py:
            link_conf[px].append((conf, why))
            continue
        cur = cands[px].get(py)
        if not cur or conf > cur[0]:
            cands[px][py] = (conf, why, hard, x, y)
            cands[py][px] = (conf, why, hard, y, x)
    pov = ov.get("properties") or {}
    out = {}
    for pid, p in props.items():
        rec = consolidate(p, usable, pov.get(pid) or {}, now)
        if rec is None:
            continue
        rec["candidates"] = sorted(
            [{"id": q, "conf": c[0], "why": c[1], "conflicts": c[2], "ad": c[3], "other_ad": c[4]}
             for q, c in cands[pid].items()], key=lambda x: -x["conf"])[:6]
        lc = link_conf.get(pid)
        if lc:
            rec["match_conf"] = round(min(c for c, _ in lc), 3)
            rec["match_why"] = sorted({w for _, ws in lc for w in ws})
        out[pid] = rec
    for a in usable.values():
        for k in ("_h", "_t", "_usd", "_day", "_active"):
            a.pop(k, None)
    return out


def consolidate(p, ads, patch, now):
    members = [ads[i] for i in p["ads"]]
    members.sort(key=lambda a: (a["_active"], a.get("published") or a.get("first_seen") or ""), reverse=True)
    if patch.get("hide"):
        return None
    rec = {"id": p["id"], "anchor": p["anchor"]}
    fields, conflicts = {}, []
    admin_fields = patch.get("fields") or {}
    verified = set(patch.get("verified") or [])
    for f in CONSOLIDATE:
        if f in admin_fields:
            fields[f] = {"v": admin_fields[f], "src": "verified" if f in verified else "admin"}
            continue
        vals = [(a.get(f), a["id"]) for a in members if a.get(f) not in (None, [], "")]
        if not vals:
            continue
        if f in ("phones", "whatsapp", "telegram", "legal_notes"):
            merged = []
            for v, _ in vals:
                merged += [x for x in v if x not in merged]
            fields[f] = {"v": merged, "src": "verified" if f in verified else "ad"}
            continue
        v0, a0 = vals[0]
        fields[f] = {"v": v0, "src": "verified" if f in verified else ("admin" if f in (ads[a0].get("admin_fields") or []) else "ad"),
                     "ad": a0}
        if ads[a0].get("ai_fields") and f in ads[a0]["ai_fields"]:
            fields[f]["src"] = "ai"
        distinct = []
        for v, aid in vals:
            if f in CONFLICT_NUM and isinstance(v, (int, float)):
                tol = CONFLICT_NUM[f]
                if all(abs(v - d[0]) > (tol * max(v, d[0]) if tol else 0) for d in distinct):
                    distinct.append((v, aid))
            elif f in CONFLICT_CAT and all(v != d[0] for d in distinct):
                distinct.append((v, aid))
        if len(distinct) > 1:
            conflicts.append({"field": f, "values": [{"v": v, "ad": aid} for v, aid in distinct]})
    rec["fields"] = fields
    rec["conflicts"] = conflicts
    active = [a for a in members if a["_active"]]
    rec["status"] = "active" if active else "inactive"
    priced = [a for a in (active or members) if a.get("price")]
    if "price" in admin_fields:
        rec["price"], rec["cur"] = admin_fields["price"], admin_fields.get("cur", "USD")
        rec["usd"] = float(admin_fields["price"]) if rec["cur"] == "USD" else None
        rec["price_src"] = "verified" if "price" in verified else "admin"
    elif priced:
        latest = max(priced, key=lambda a: (a.get("published") or a.get("first_seen") or ""))
        rec["price"], rec["cur"] = latest["price"], latest.get("cur")
        rec["usd"] = latest["_usd"]
        rec["syp_new"] = latest.get("syp_new")
        rec["price_note"] = latest.get("price_note")
        rec["price_ad"] = latest["id"]
        rec["price_src"] = "ad"
    usds = [a["_usd"] for a in (active or members) if a.get("_usd")]
    if usds:
        rec["pmin"], rec["pmax"] = min(usds), max(usds)
    area = fields.get("area", {}).get("v")
    if rec.get("usd") and area:
        rec["ppm2"] = round(rec["usd"] / float(area))
    # price history across every linked ad
    hist = []
    for a in members:
        for at, price, cur in a.get("price_hist", []):
            usd = price if cur == "USD" else (a["_usd"] if price == a.get("price") else None)
            hist.append({"at": at, "price": price, "cur": cur, "usd": usd, "ad": a["id"], "source": a.get("source_name")})
    hist.sort(key=lambda h: h["at"])
    rec["history"] = hist
    seq = [h["usd"] for h in hist if h.get("usd")]
    drop = None
    for i in range(len(seq) - 1, 0, -1):
        if seq[i] < seq[i - 1]:
            drop = (seq[i - 1] - seq[i], [h for h in hist if h.get("usd")][i]["at"])
            break
        if seq[i] > seq[i - 1]:
            break
    if drop:
        rec["drop"], rec["drop_at"] = drop
    rec["reduced_text"] = any(a.get("price_reduced_text") for a in members) or None
    # images (skip near-identical photos across ads)
    imgs = []
    for a in members:
        for u in a.get("images", []):
            if u not in imgs:
                imgs.append(u)
    rec["images"] = imgs[:30]
    rec["videos"] = list(dict.fromkeys(v for a in members for v in a.get("videos", [])))[:6]
    rec["hashes"] = list(dict.fromkeys(h for a in members for h in (a.get("_h") or [])))[:12]   # placeholders already removed
    lat = next((a["lat"] for a in members if a.get("lat")), None)
    lon = next((a["lon"] for a in members if a.get("lon")), None)
    if lat and lon:
        rec["lat"], rec["lon"] = lat, lon
    rec["first_seen"] = min(a.get("first_seen") or iso(now) for a in members)
    rec["published"] = min((a.get("published") or a.get("first_seen")) for a in members)
    rec["last_seen"] = max(a.get("last_seen") or "" for a in members)
    rec["updated"] = max((a.get("updated") or a.get("first_seen") or "") for a in members)
    rec["title"] = next((a.get("title") for a in members if a.get("title")), None)
    rec["ad_list"] = [ad_public(a) for a in members]
    rec["platforms"] = sorted({a.get("platform") or a.get("source_kind") or "website" for a in members})
    rec["verified"] = sorted(verified)
    rec["loc_conf"] = next((a.get("loc_conf") for a in members if a.get("loc_conf")), None)
    rec["ai"] = any(a.get("ai") for a in members) or None
    return rec


def ad_public(a):
    keep = ["id", "source", "source_name", "source_kind", "platform", "url", "title", "text", "published", "first_seen",
            "last_seen", "last_checked", "status", "removed_at", "price", "cur", "syp_new", "price_note", "images",
            "videos", "phones", "whatsapp", "telegram", "seller", "agency", "owner", "summary_ar", "summary_en",
            "translation_en", "translation_ar", "ai", "ai_fields", "area", "beds", "baths", "floor", "hood", "city",
            "deed", "finish", "price_hist", "loc_match"]
    out = {k: a[k] for k in keep if a.get(k) not in (None, [], "")}
    out["usd"] = a.get("_usd")
    out["active"] = a.get("_active")
    return out


# ------------------------------------------------------------------ quality
SUSPICIOUS_TEXT = [
    ("advance_payment", r"(حواله مسبقه|حوالة مسبقة|تحويل مسبق|ارسل عربون|ادفع عربون|دفعه حجز قبل|دفعة حجز قبل|قبل المعاينه ادفع|عربون قبل المعاينه|عربون قبل المعاينة|western union|ويسترن يونيون)"),
    ("abroad_owner", r"(المالك مسافر|صاحب العقار خارج القطر|المالك خارج سوريا).{0,40}(حواله|حوالة|تحويل)"),
]


def quality(props, market):
    import re as _re
    from .normalize import normalize
    hash_index = defaultdict(list)
    for p in props.values():
        for h in p.get("hashes", []):
            hash_index[h >> 40].append((h, p["id"]))
    for p in props.values():
        f = {k: v["v"] for k, v in p["fields"].items()}
        flags = []
        txt = normalize(" ".join(a.get("text", "") for a in p["ad_list"]))
        for code, rx in SUSPICIOUS_TEXT:
            if _re.search(rx, txt):
                flags.append(code)
        key = f"hood:{f['hood']}" if f.get("hood") else (f"city:{f['city']}" if f.get("city") and f["city"] != "damascus_city" else None)
        m = market.get(key) if key else None
        if m and p.get("ppm2") and f.get("type") in ("apartment", "house") and (m.get("ppm2_n") or 0) >= 8 and m.get("ppm2_med"):
            if p["ppm2"] < 0.35 * m["ppm2_med"]:
                flags.append("price_far_below_area")
            elif p["ppm2"] > 3.5 * m["ppm2_med"]:
                flags.append("price_far_above_area")
        others = set()
        for h in p.get("hashes", []):
            for hh, q in hash_index.get(h >> 40, []):
                if q != p["id"] and distance(h, hh) <= 4:
                    others.add(q)
        for q in others:
            fq = {k: v["v"] for k, v in props[q]["fields"].items()}
            if fq.get("city") != f.get("city") or (fq.get("hood") and f.get("hood") and fq["hood"] != f["hood"]):
                flags.append("photos_used_elsewhere")
                p["photo_reuse"] = sorted(others)[:5]
                break
        if any(c["field"] in ("area", "beds", "floor", "hood") for c in p["conflicts"]):
            flags.append("conflicting_details")
        if not p["images"] and not f.get("hood") and not p.get("price"):
            flags.append("very_little_information")
        p["flags"] = sorted(set(flags))
        have = [k for k in extract.IMPORTANT if (k in f) or (k == "price" and p.get("price")) or (k == "images" and p["images"])]
        p["missing"] = [k for k in extract.IMPORTANT if k not in have]
        p["completeness"] = round(100 * len(have) / len(extract.IMPORTANT))


# ------------------------------------------------------------------ market
SIZE_BUCKETS = [(0, 60, "<60"), (60, 90, "60-90"), (90, 120, "90-120"), (120, 160, "120-160"), (160, 220, "160-220"), (220, 10 ** 9, "220+")]


def _stats(vals):
    if not vals:
        return {}
    vals = sorted(vals)
    return {"min": vals[0], "max": vals[-1], "avg": round(sum(vals) / len(vals)), "med": round(statistics.median(vals)), "n": len(vals)}


def market_stats(props, now, hist_store):
    keys = defaultdict(list)
    for p in props.values():
        if p["status"] != "active":
            continue
        f = {k: v["v"] for k, v in p["fields"].items()}
        keys[f"gov:{f['gov']}"].append(p)
        if f.get("city") and f["city"] != "damascus_city":
            keys[f"city:{f['city']}"].append(p)
        if f.get("hood"):
            keys[f"hood:{f['hood']}"].append(p)
        if f.get("sub"):
            keys[f"sub:{f['sub']}"].append(p)
    out = {}
    today = now.date().isoformat()
    cutoff30 = iso(now - timedelta(days=30))
    cutoff7 = iso(now - timedelta(days=7))
    for key, ps in keys.items():
        types = Counter(p["fields"].get("type", {}).get("v") or "unknown" for p in ps)
        usd = [p["usd"] for p in ps if p.get("usd")]
        ppm = [p["ppm2"] for p in ps if p.get("ppm2")]
        areas = [p["fields"]["area"]["v"] for p in ps if p["fields"].get("area")]
        sizes = Counter()
        for a in areas:
            for lo, hi, lab in SIZE_BUCKETS:
                if lo <= a < hi:
                    sizes[lab] += 1
        apt = [p for p in ps if p["fields"].get("type", {}).get("v") == "apartment"]
        s = {
            "n": len(ps), "types": dict(types), "usd_n": len(usd), "price": _stats(usd),
            "ppm2": _stats(ppm), "ppm2_n": len(ppm), "ppm2_med": round(statistics.median(ppm)) if ppm else None,
            "area_avg": round(sum(areas) / len(areas)) if areas else None, "sizes": dict(sizes),
            "dups": sum(1 for p in ps if len(p["ad_list"]) > 1),
            "drops30": sum(1 for p in ps if p.get("drop_at") and p["drop_at"] >= cutoff30),
            "new7": sum(1 for p in ps if (p.get("first_seen") or "") >= cutoff7),
            "no_usd": len(ps) - len(usd),
            "apt_price": _stats([p["usd"] for p in apt if p.get("usd")]),
            "apt_ppm2": _stats([p["ppm2"] for p in apt if p.get("ppm2")]),
        }
        h = hist_store.setdefault(key, [])
        point = [today, len(ps), s["price"].get("med"), s["ppm2_med"]]
        if h and h[-1][0] == today:
            h[-1] = point
        else:
            h.append(point)
        hist_store[key] = h[-400:]
        s["hist"] = hist_store[key]
        out[key] = s
    return out


# ------------------------------------------------------------------ main
def main(argv=None):
    ap = argparse.ArgumentParser()
    ap.add_argument("--sources", default=os.path.join(HERE, "sources.yml"))
    ap.add_argument("--admin", default=os.path.join(ROOT, "admin"))
    ap.add_argument("--state", default=None)
    ap.add_argument("--out", required=True)
    ap.add_argument("--force", action="store_true")
    ap.add_argument("--only", default=None)
    ap.add_argument("--offline", action="store_true", help="skip collection; rebuild the feed from the state")
    a = ap.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(levelname)s %(message)s")

    now = datetime.now(timezone.utc).replace(microsecond=0)
    ov = load_json(os.path.join(a.admin, "overrides.json"), {})
    cfg = load_sources(a.sources, a.admin, ov)
    geo = geomod.load(os.path.join(a.admin, "geo_additions.json"))
    st = load_state(a.state)
    if st.get("extractor") != EXTRACTOR_VERSION:
        for s_ in st["sources"].values():
            s_.pop("conn", None)
            s_.pop("last_run", None)
        st["extractor"] = EXTRACTOR_VERSION
    fx = (ov.get("fx") or {}).get("syp_new_per_usd") or (cfg.get("fx") or {}).get("syp_new_per_usd")
    http = Http(delay=float(cfg.get("request_delay_seconds", 1.5)))
    llm = Llm(budget=int(cfg.get("llm_budget_per_run", 40)))
    run = {"at": iso(now), "sources": {}}
    stats_by_src = {}
    if not a.offline:
        for src in cfg.get("sources", []):
            sid = src["id"]
            sstate = st["sources"].setdefault(sid, {})
            if not src.get("enabled", True):
                sstate["status"] = "disabled"
                continue
            if a.only and sid != a.only:
                continue
            if not due(src, sstate, now, a.force):
                continue
            t0 = time.time()
            try:
                c = collect_source(src, sstate, http, geo, llm, now, st, stats_by_src)
                sstate.update(last_ok=iso(now), fails=0, last_error=None, status="ok")
                run["sources"][sid] = {"ok": True, **dict(c), "secs": round(time.time() - t0, 1)}
                log.info("%s: %s", sid, dict(c))
            except NotConfigured as e:
                sstate.update(status="needs_config", last_error=str(e))
                run["sources"][sid] = {"ok": False, "needs_config": True, "error": str(e)}
            except Exception as e:
                sstate["fails"] = int(sstate.get("fails", 0)) + 1
                sstate["last_error"] = f"{type(e).__name__}: {e}"[:300]
                sstate["status"] = "error"
                run["sources"][sid] = {"ok": False, "error": sstate["last_error"]}
                log.error("%s failed: %s", sid, e)
                log.debug(traceback.format_exc())
            sstate["last_run"] = iso(now)

    ads = st["ads"]
    # forget very old ads
    for aid in [i for i, ad in ads.items()
                if (now - (parse_dt(ad.get("last_seen")) or now)).days > DROP_DAYS]:
        ads.pop(aid, None)
    # image fingerprints
    hasher = Hasher(Http(delay=0.25), st.setdefault("img", {}), budget=int(cfg.get("image_budget_per_run", 500)))
    for ad in sorted(ads.values(), key=lambda x: x.get("first_seen") or "", reverse=True):
        if ad.get("hashes") is None and ad.get("images"):
            hs = hasher.hashes(ad["images"])
            if hasher.budget > 0 or hs:
                ad["hashes"] = hs
    if len(st["img"]) > 60000:
        st["img"] = dict(list(st["img"].items())[-40000:])
    run["relocated"] = relocate(ads, geo, cfg.get("sources", []))
    apply_ad_overrides(ads, ov)
    props = build_properties(ads, ov, fx, now, st["img"])
    market = market_stats(props, now, st.setdefault("market_hist", {}))
    quality(props, market)
    run["properties"] = len(props)
    st["runs"] = (st.get("runs", []) + [run])[-200:]
    publish(a.out, st, cfg, ov, geo, props, market, now, fx, llm, stats_by_src)
    write_summary(run, props)
    return 0


CARD_KEEP = ["price", "cur", "usd", "syp_new", "price_note", "ppm2", "pmin", "pmax", "drop", "drop_at", "reduced_text",
             "status", "first_seen", "published", "updated", "lat", "lon", "completeness", "flags", "verified", "loc_conf"]


def card(p):
    f = {k: v["v"] for k, v in p["fields"].items()}
    c = {"id": p["id"], "title": p.get("title")}
    for k in CARD_FIELDS:
        if f.get(k) not in (None, ""):
            c[k] = f[k]
    for k in CARD_KEEP:
        if p.get(k) not in (None, [], ""):
            c[k] = p[k]
    c["ads"] = len(p["ad_list"])
    c["active_ads"] = sum(1 for a in p["ad_list"] if a.get("active"))
    c["platforms"] = p["platforms"]
    c["sources"] = sorted({a.get("source") for a in p["ad_list"]})
    if p["images"]:
        c["img"] = p["images"][0]
        c["imgs"] = len(p["images"])
    if p.get("candidates"):
        c["cand"] = len(p["candidates"])
    if p.get("match_conf"):
        c["match"] = p["match_conf"]
    c["q"] = " ".join(filter(None, [p.get("title"), (p["ad_list"][0].get("text") or "")[:300]]))
    return c


def publish(out, st, cfg, ov, geo, props, market, now, fx, llm, stats_by_src):
    os.makedirs(os.path.join(out, "p"), exist_ok=True)
    visible = sorted(props.values(), key=lambda p: p.get("published") or p["first_seen"], reverse=True)
    cards = [card(p) for p in visible]
    _dump(os.path.join(out, "properties.json"), {"schema": SCHEMA, "generated_at": iso(now), "items": cards})
    keep = set()
    for p in visible:
        name = p["id"] + ".json"
        keep.add(name)
        detail = {k: v for k, v in p.items() if k not in ("hashes",)}
        _dump(os.path.join(out, "p", name), detail)
    for fname in os.listdir(os.path.join(out, "p")):
        if fname not in keep:
            os.remove(os.path.join(out, "p", fname))
    srcs = []
    counts = Counter(s for c in cards for s in c["sources"])
    for src in cfg.get("sources", []):
        s = st["sources"].get(src["id"], {})
        status = s.get("status") or ("disabled" if not src.get("enabled", True) else "pending")
        if src["type"] == "facebook" and status != "ok":
            status = "needs_config"
        srcs.append({
            "id": src["id"], "name": src.get("name", src["id"]), "type": src["type"],
            "platform": src.get("platform") or src["type"], "region": src.get("region"),
            "url": src.get("public_url") or src.get("url") or (src.get("lists") or [None])[0],
            "enabled": bool(src.get("enabled", True)), "status": status, "note": src.get("note"),
            "count": counts.get(src["id"], 0), "last_ok": s.get("last_ok"), "last_error": s.get("last_error"),
            "added_by_admin": src.get("added_by_admin"),
        })
    meta = {"schema": SCHEMA, "generated_at": iso(now), "count": len(cards),
            "active": sum(1 for c in cards if c.get("status") == "active"), "sources": srcs,
            "fx": {"syp_new_per_usd": fx}, "ai_enabled": bool(llm.key), "geo_version": geo.data.get("version", 1)}
    _dump(os.path.join(out, "meta.json"), meta)
    _dump(os.path.join(out, "market.json"), {"generated_at": iso(now), "locs": market})
    pairs, seen = [], set()
    for p in visible:
        for c in p.get("candidates", []):
            k = frozenset((p["id"], c["id"]))
            if k in seen or c["id"] not in props:
                continue
            seen.add(k)
            pairs.append({"a": p["id"], "b": c["id"], "conf": c["conf"], "why": c["why"], "conflicts": c["conflicts"],
                          "a_ad": c["ad"], "b_ad": c["other_ad"]})
    pairs.sort(key=lambda x: -x["conf"])
    unloc = [{"id": a["id"], "source": a["source"], "url": a.get("url"), "text": extract.excerpt(a.get("text", ""), 400),
              "at": a.get("first_seen")}
             for a in st["ads"].values() if a.get("status") == "unlocated" and not a.get("hidden")]
    unloc = sorted(unloc, key=lambda x: x["at"] or "", reverse=True)[:150]
    _dump(os.path.join(out, "review.json"), {"generated_at": iso(now), "pairs": pairs[:400], "unlocated": unloc,
                                             "conflicts": [p["id"] for p in visible if p["conflicts"]][:300],
                                             "flagged": [p["id"] for p in visible if p.get("flags")][:300]})
    _dump(os.path.join(out, "stats.json"), data_stats(st, visible, cards, pairs, now, stats_by_src))
    _dump(os.path.join(out, "geo.json"), geo.data)
    _dump(os.path.join(out, "state.json"), st)


def data_stats(st, visible, cards, pairs, now, stats_by_src):
    runs = st.get("runs", [])[-96:]
    attempts = sum(len(r["sources"]) for r in runs)
    oks = sum(1 for r in runs for s in r["sources"].values() if s.get("ok"))
    today = now.date().isoformat()
    ads = st["ads"]
    field_cov = {}
    for f in ["type", "hood", "price", "area", "beds", "baths", "floor", "finish", "deed", "images", "phones"]:
        if f == "price":
            n = sum(1 for c in cards if c.get("price"))
        elif f == "images":
            n = sum(1 for c in cards if c.get("img"))
        elif f == "phones":
            n = sum(1 for p in visible if p["fields"].get("phones"))
        else:
            n = sum(1 for c in cards if c.get(f) is not None)
        field_cov[f] = round(n / len(cards), 3) if cards else 0
    rej = Counter()
    for r in runs:
        for s in r["sources"].values():
            for k, v in s.items():
                if k.startswith("rejected_"):
                    rej[k[9:]] += v
    return {
        "generated_at": iso(now),
        "properties": len(visible), "active": sum(1 for p in visible if p["status"] == "active"),
        "ads": len(ads), "ads_active": sum(1 for a in ads.values() if a.get("status") == "active"),
        "ads_removed": sum(1 for a in ads.values() if a.get("status") == "removed"),
        "collected_today": sum(1 for a in ads.values() if (a.get("first_seen") or "").startswith(today)),
        "multi_ad_properties": sum(1 for p in visible if len(p["ad_list"]) > 1),
        "possible_duplicates": len(pairs),
        "with_conflicts": sum(1 for p in visible if p["conflicts"]),
        "flagged": sum(1 for p in visible if p.get("flags")),
        "unlocated": sum(1 for a in ads.values() if a.get("status") == "unlocated"),
        "avg_completeness": round(sum(p["completeness"] for p in visible) / len(visible)) if visible else 0,
        "field_coverage": field_cov,
        "by_gov": Counter(c.get("gov") for c in cards).most_common(),
        "by_type": Counter(c.get("type") or "unknown" for c in cards).most_common(),
        "by_source": Counter(s for c in cards for s in c["sources"]).most_common(),
        "rejected_24h": rej.most_common(),
        "collection_success_rate": round(oks / attempts, 3) if attempts else None,
        "source_errors": {sid: s.get("last_error") for sid, s in st["sources"].items() if s.get("last_error")},
        "last_run": runs[-1] if runs else None,
    }


def write_summary(run, props):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if not path:
        return
    lines = ["## Damascus Property collection", "", f"**Properties:** {len(props)}", "",
             "| Source | Result |", "|---|---|"]
    for sid, r in run["sources"].items():
        res = "✅ " + ", ".join(f"{k} {v}" for k, v in r.items() if k not in ("ok", "secs")) if r.get("ok") else "❌ " + r.get("error", "")
        lines.append(f"| {sid} | {res} |")
    with open(path, "a", encoding="utf-8") as f:
        f.write("\n".join(lines) + "\n")


def _dump(path, obj):
    with open(path, "w", encoding="utf-8") as f:
        json.dump(obj, f, ensure_ascii=False, separators=(",", ":"))


if __name__ == "__main__":
    sys.exit(main())
