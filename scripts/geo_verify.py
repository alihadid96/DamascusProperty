"""Checks every locality's approximate map position against OpenStreetMap
(Nominatim, 1 request/second as its usage policy asks) and writes
shared/geo_verified.json. Positions farther than 15 km from the dataset's
approximation are reported, not applied, so a wrong match cannot move a town."""
import json
import math
import os
import sys
import time

import requests

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
UA = "DamascusPropertyBot/1.0 (+https://github.com/alihadid96/DamascusProperty)"


def km(a, b):
    la1, lo1, la2, lo2 = map(math.radians, (a[0], a[1], b[0], b[1]))
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 12742 * math.asin(math.sqrt(h))


def main():
    geo = json.load(open(os.path.join(ROOT, "shared", "geo.json"), encoding="utf-8"))
    add = json.load(open(os.path.join(ROOT, "admin", "geo_additions.json"), encoding="utf-8"))
    locs = geo["localities"] + add.get("localities", [])
    govname = {"damascus": "دمشق", "rural": "ريف دمشق"}
    out, report = {}, []
    s = requests.Session()
    s.headers["User-Agent"] = UA
    for l in locs:
        q = f"{l['ar']}, {govname[l['gov']]}, سوريا"
        try:
            r = s.get("https://nominatim.openstreetmap.org/search", params={
                "q": q, "format": "json", "limit": 3, "countrycodes": "sy", "accept-language": "ar"}, timeout=30).json()
        except Exception as e:
            report.append(f"| {l['id']} | error {e} |")
            time.sleep(1.2)
            continue
        time.sleep(1.2)
        if not r:
            report.append(f"| {l['id']} | not found in OpenStreetMap |")
            continue
        approx = l.get("c")
        best = min(r, key=lambda x: km(approx, (float(x["lat"]), float(x["lon"])))) if approx else r[0]
        c = [round(float(best["lat"]), 5), round(float(best["lon"]), 5)]
        d = km(approx, c) if approx else 0
        if d <= 15:
            out[l["id"]] = {"c": c, "osm": best.get("display_name", "")[:120], "moved_km": round(d, 2)}
            report.append(f"| {l['id']} | ✅ {d:.1f} km |")
        else:
            report.append(f"| {l['id']} | ⚠️ OSM result {d:.0f} km away — not applied ({best.get('display_name','')[:60]}) |")
    json.dump(out, open(os.path.join(ROOT, "shared", "geo_verified.json"), "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    summ = os.environ.get("GITHUB_STEP_SUMMARY")
    text = "## Geo check\n\n| Locality | Result |\n|---|---|\n" + "\n".join(report) + "\n"
    if summ:
        open(summ, "a", encoding="utf-8").write(text)
    print(text)
    return 0


if __name__ == "__main__":
    sys.exit(main())
