"""Generic connector for Syrian property websites.

Configured entirely in sources.yml (no code per site):

  - id: doushesh
    type: web
    lists: [https://doushesh.com/flats-for-sale/damascus]   # listing pages
    page_url: "{url}?page={n}"     # optional paging pattern
    pages: 3                       # listing pages per run
    link_pattern: "/listing/"      # regex for ad links (ItemList JSON-LD is also used)
    body: ["#details"]             # optional CSS selectors with the ad text / spec table
    location: "div.breadcrumb"     # optional CSS selector with the ad's location text
    image_pattern: "cdn-eu.doushesh.com/.+/conversions/image_\\d+-thumb-md"   # optional filter
    max_new_per_run: 40
    recheck_per_run: 15            # re-open older ads to see if they were removed / changed

Ad details come from schema.org JSON-LD (Product / Offer / RealEstateListing /
Apartment / House / Residence), Open Graph tags, key/value tables and the
configured selectors. robots.txt is obeyed for every request.
"""
import json
import re
from urllib.parse import urljoin, urlparse, urlunparse

from bs4 import BeautifulSoup

from ..models import RawAd
from .base import Connector, log

LD_TYPES = {"product", "offer", "realestatelisting", "apartment", "house", "residence", "singlefamilyresidence",
            "accommodation", "place", "landform", "store", "offerforpurchase"}


def canon(url: str) -> str:
    p = urlparse(url)
    return urlunparse((p.scheme, p.netloc.lower(), p.path.rstrip("/") or "/", "", "", ""))


def _walk(obj):
    if isinstance(obj, dict):
        yield obj
        for v in obj.values():
            yield from _walk(v)
    elif isinstance(obj, list):
        for v in obj:
            yield from _walk(v)


def _types(d):
    t = d.get("@type")
    ts = t if isinstance(t, list) else [t]
    return {str(x).lower() for x in ts if x}


def jsonld(soup):
    out = []
    for s in soup.find_all("script", type="application/ld+json"):
        try:
            out.append(json.loads(s.string or s.get_text() or "{}"))
        except Exception:
            continue
    return out


def _first(*vals):
    for v in vals:
        if v not in (None, "", [], {}):
            return v
    return None


def _img(v):
    if isinstance(v, str):
        return [v]
    if isinstance(v, dict):
        return [x for x in [v.get("contentUrl") or v.get("url")] if x]
    if isinstance(v, list):
        out = []
        for x in v:
            out += _img(x)
        return out
    return []


def _num(v):
    if isinstance(v, dict):
        v = v.get("value")
    try:
        return float(str(v).replace(",", ""))
    except (TypeError, ValueError):
        return None


def parse_detail(html: str, url: str, cfg: dict) -> RawAd:
    soup = BeautifulSoup(html, "lxml")
    title = desc = pub = loc = cur = None
    price = None
    images, structured, texts = [], {}, []
    for blob in jsonld(soup):
        for d in _walk(blob):
            ts = _types(d)
            if not ts & LD_TYPES:
                continue
            title = title or d.get("name")
            desc = _first(desc, d.get("description"))
            pub = _first(pub, d.get("datePosted"), d.get("datePublished"), d.get("uploadDate"))
            images += _img(d.get("image")) + _img(d.get("photo"))
            offers = d.get("offers")
            if isinstance(offers, list):
                offers = offers[0] if offers else None
            if isinstance(offers, dict) and price is None:
                price = _num(offers.get("price"))
                cur = offers.get("priceCurrency")
            if "offer" in ts and price is None:
                price = _num(d.get("price"))
                cur = d.get("priceCurrency")
            addr = d.get("address") or (d.get("about") or {}).get("address") if isinstance(d.get("about"), dict) else d.get("address")
            if isinstance(addr, dict):
                parts = [addr.get("streetAddress"), addr.get("addressLocality"), addr.get("addressRegion")]
                l = " ، ".join(str(p) for p in parts if p)
                loc = loc or l or None
            if d.get("numberOfRooms") and "beds" not in structured:
                n = _num(d.get("numberOfRooms"))
                if n:
                    structured["beds"] = int(n)
            for k in ("numberOfBathroomsTotal", "numberOfBathrooms"):
                if d.get(k) and "baths" not in structured:
                    n = _num(d.get(k))
                    if n:
                        structured["baths"] = int(n)
            if d.get("floorSize") and "area" not in structured:
                n = _num(d.get("floorSize"))
                if n:
                    structured["area"] = n
            for prop in d.get("additionalProperty") or []:
                if isinstance(prop, dict) and prop.get("name"):
                    texts.append(f"{prop['name']}: {prop.get('value')}")
            geo = d.get("geo")
            if isinstance(geo, dict) and cfg.get("trust_coordinates"):
                structured["lat"], structured["lon"] = _num(geo.get("latitude")), _num(geo.get("longitude"))
    og = {m.get("property"): m.get("content") for m in soup.find_all("meta") if m.get("property", "").startswith("og:")}
    title = _first(title, og.get("og:title"), soup.title.get_text(strip=True) if soup.title else None)
    ogd = og.get("og:description")
    if ogd and (not desc or (ogd[:40] not in desc and desc[:40] not in ogd)):
        desc = ogd if not desc else desc + "\n" + ogd
    if og.get("og:image"):
        images.append(og["og:image"])
    for sc in soup(["script", "style", "noscript"]):
        sc.decompose()
    for sel in cfg.get("body") or []:
        for node in soup.select(sel)[:2]:
            rows = []
            for tr in node.select("tr"):
                cells = [c.get_text(" ", strip=True) for c in tr.find_all(["td", "th"])]
                if len(cells) >= 2:
                    rows.append(f"{cells[0]}: {' '.join(cells[1:])}")
            for dt in node.select("dt"):
                dd = dt.find_next_sibling("dd")
                if dd:
                    rows.append(f"{dt.get_text(' ', strip=True)}: {dd.get_text(' ', strip=True)}")
            if rows:
                texts += rows
            else:
                for br in node.find_all("br"):
                    br.replace_with("\n")
                texts.append(node.get_text("\n", strip=True))
    if cfg.get("location"):
        n = soup.select_one(cfg["location"])
        if n:
            loc = n.get_text(" ", strip=True) + (" ، " + loc if loc else "")
    if cfg.get("image_selector"):
        for im in soup.select(cfg["image_selector"]):
            u = im.get("data-src") or im.get("src")
            if u:
                images.append(urljoin(url, u))
    elif cfg.get("image_pattern"):
        for im in soup.find_all("img"):
            u = im.get("data-src") or im.get("src") or ""
            if re.search(cfg["image_pattern"], u):
                images.append(urljoin(url, u))
    images = [urljoin(url, i) for i in dict.fromkeys(images) if i and not i.endswith(".svg")]
    text = "\n".join(x for x in [title, desc, *texts] if x)
    return RawAd(source_id=cfg["id"], native_id=canon(url), url=url, text=text, title=title, published=pub,
                 image_urls=images[:20], location=loc, price=price, currency=cur, structured=structured,
                 lat=structured.pop("lat", None), lon=structured.pop("lon", None), platform="website")


class Web(Connector):
    kind = "web"

    def _list_links(self, url):
        html = self.http.get(url).text
        soup = BeautifulSoup(html, "lxml")
        links = []
        for blob in jsonld(soup):
            for d in _walk(blob):
                if "itemlist" in _types(d):
                    for el in d.get("itemListElement") or []:
                        if isinstance(el, dict):
                            u = el.get("url") or (el.get("item") if isinstance(el.get("item"), str) else None)
                            if not u and isinstance(el.get("item"), dict):
                                it = el["item"]
                                u = it.get("url") or (it.get("itemOffered") or {}).get("url") if isinstance(it.get("itemOffered"), dict) else it.get("url")
                            if u:
                                links.append(urljoin(url, u))
        pat = self.cfg.get("link_pattern")
        if pat:
            for a in soup.find_all("a", href=True):
                if re.search(pat, a["href"]):
                    links.append(urljoin(url, a["href"]))
        host = urlparse(url).netloc
        return [u for u in dict.fromkeys(canon(l) for l in links) if urlparse(u).netloc == host]

    def fetch(self):
        seen = set(self.state.get("seen", []))
        found = []
        errors = 0
        for base in self.cfg.get("lists", []):
            for n in range(1, int(self.cfg.get("pages", 1)) + 1):
                url = base if n == 1 or not self.cfg.get("page_url") else self.cfg["page_url"].format(url=base, n=n)
                try:
                    links = self._list_links(url)
                except PermissionError as e:
                    log.warning("%s", e)
                    break
                except Exception as e:
                    errors += 1
                    log.warning("list page failed %s: %s", url, e)
                    break
                fresh = [l for l in links if l not in seen and l not in found]
                found += fresh
                if not fresh:
                    break
        if not found and errors:
            raise RuntimeError("no listing page could be read")
        if not found and not seen:
            raise RuntimeError("listing pages had no ad links (layout may have changed)")
        limit = int(self.cfg.get("max_new_per_run", 40))
        for link in found[:limit]:
            try:
                r = self.http.get(link)
            except PermissionError:
                continue
            except Exception as e:
                log.warning("ad page failed %s: %s", link, e)
                continue
            seen.add(link)
            yield parse_detail(r.text, link, self.cfg)
        self.state["seen"] = list(seen)[-5000:]

    def recheck(self, ads):
        n = int(self.cfg.get("recheck_per_run", 15))
        for ad in sorted(ads, key=lambda a: a.get("last_checked") or "")[:n]:
            try:
                r = self.http.get(ad["url"], ok_status=(404, 410))
            except PermissionError:
                continue
            except Exception as e:
                log.warning("recheck failed %s: %s", ad["url"], e)
                continue
            if r.status_code in (404, 410):
                yield RawAd(source_id=self.cfg["id"], native_id=ad["native"], url=ad["url"], gone=True)
                continue
            if canon(r.url) != canon(ad["url"]) and urlparse(r.url).path.rstrip("/") in ("", "/"):
                yield RawAd(source_id=self.cfg["id"], native_id=ad["native"], url=ad["url"], gone=True)
                continue
            yield parse_detail(r.text, ad["url"], self.cfg)
