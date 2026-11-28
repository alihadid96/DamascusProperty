import json
import os
import sys
from datetime import datetime, timezone

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from dpi import dedupe, extract, geo as geomod, main  # noqa: E402
from dpi.connectors.base import Robots  # noqa: E402
from dpi.connectors.telegram import Telegram  # noqa: E402
from dpi.connectors.web import parse_detail  # noqa: E402
from dpi.models import RawAd  # noqa: E402

FX = os.path.join(os.path.dirname(__file__), "fixtures")
G = geomod.load()
NOW = datetime(2026, 11, 28, 12, 0, tzinfo=timezone.utc)


def ex(text, **kw):
    src = {"id": "t", "name": "t", **kw.pop("src", {})}
    return extract.extract(RawAd("t", kw.pop("nid", "1"), "https://x", text=text, **kw), src, G, NOW)


def fixture(name):
    with open(os.path.join(FX, name), encoding="utf-8") as f:
        return f.read()


# ---------------------------------------------------------------- geography
def test_geo_levels():
    r = G.resolve("شقة للبيع في جرمانا حي الوحدة")
    assert (r["gov"], r["city"], r["hood"]) == ("rural", "jaramana", "jaramana_wahda")
    r = G.resolve("للبيع شقة بالمزة فيلات غربية")
    assert (r["gov"], r["hood"], r["sub"]) == ("damascus", "mezzeh", "mezzeh_west_villas")
    assert G.resolve("apartment for sale in Mazzeh 86")["sub"] == "mezzeh_86"


def test_geo_spellings_and_scope():
    assert G.resolve("شقة في كفر سوسه")["hood"] == "kafr_sousa"
    assert G.resolve("Kafarsouseh apartment")["hood"] == "kafr_sousa"
    assert G.resolve("شقة للبيع في حلب الفرقان")["out_of_scope"]
    assert G.resolve("شقة في ريف دمشق")["gov"] == "rural"


def test_kisweh_is_not_finishing():
    r = G.resolve("شقة للبيع الكسوة: سوبر ديلوكس طابق ثاني", "شقة في ركن الدين")
    assert r["hood"] == "rukn_aldin"
    assert G.resolve("فيلا للبيع في الكسوة")["city"] == "kisweh"


# ---------------------------------------------------------------- extraction
SANDY = """تم تنزيل السعر
للبيع شقة بارقى مكان بمنطقة المزة
فيلات غربية ...  شارع تشيلي
الطابق الثالث اخير بدون مصعد
المساحة 170 متر
التوزيع :  4 غرف و صالون و مطبخ و حمامين و بلكونين
الكسوة قديمة
الاتجاه قبلي غربي شمالي
الملكية طابو اخضر بريء الذمة
جوال او واتس اب  : 0958975618
جوال للاتصال فقط :  0936701816"""


def test_extract_full_ad():
    ad, why = ex(SANDY)
    assert why is None
    assert ad["type"] == "apartment" and ad["hood"] == "mezzeh" and ad["sub"] == "mezzeh_west_villas"
    assert ad["area"] == 170 and ad["beds"] == 4 and ad["baths"] == 2 and ad["balconies"] == 2
    assert ad["floor"] == 3 and ad["floor_label"] == "last" and ad["elevator"] is False
    assert ad["deed"] == "green_tapu" and ad["finish"] == "needs_renovation" and ad["orientation"] == "SWN"
    assert "price" not in ad                       # the ad states no price: nothing is invented
    assert ad["phones"] == ["+963958975618", "+963936701816"] and ad["whatsapp"] == ["+963958975618"]
    assert ad["price_reduced_text"]


def test_prices():
    assert extract.parse_price("السعر 90.000 $ منهي")["amount"] == 90000
    assert extract.parse_price("بسعر منهي ٤٥ ألف دولار")["amount"] == 45000
    p = extract.parse_price("700,000,000 ليرة")
    assert p["cur"] == "SYP" and p["syp_new"] == 7_000_000
    p = extract.parse_price("السعر 500 مليون")
    assert p["cur"] == "SYP" and p["note"] == "currency_inferred"
    assert extract.parse_price("دفعة أولى 10 آلاف دولار") is None
    assert extract.parse_price("للتواصل 0958975618") is None
    assert extract.parse_price("السعر 75 ألف")["cur"] is None          # currency not stated stays unknown


def test_rent_wanted_out_of_scope_rejected():
    assert ex("#للاجار منزل بدمشق في المهاجرين 150م")[1] == "rent"
    assert ex("مطلوب شقة للشراء في المزة 100 متر")[1] == "wanted"
    assert ex("شقة للبيع في حمص الوعر 120 م السعر 30 ألف دولار")[1] == "out_of_scope"


def test_unlocated_kept_for_review():
    ad, why = ex("شقة للبيع 120 م طابق ثاني السعر 50 ألف دولار")
    assert why == "no_location" and ad and "gov" not in ad
    ad, why = ex("شقة للبيع 120 م طابق ثاني السعر 50 ألف دولار", src={"region": "damascus"})
    assert why is None and ad["gov"] == "damascus"


def test_rooms_words_and_floor_words():
    ad, _ = ex("بيت للبيع في دمر غرفتين وصالون طابق ارضي مع حديقة 90 م")
    assert ad["beds"] == 2 and ad["floor"] == 0 and ad["garden"] is True


# ---------------------------------------------------------------- connectors
class FakeHttp:
    def __init__(self, pages):
        self.pages = pages

    def get(self, url, **kw):
        class R:
            pass
        r = R()
        r.text = self.pages.get(url, "")
        r.status_code = 200
        r.url = url
        return r


def test_telegram_preview():
    http = FakeHttp({"https://t.me/s/RealEstatesandysy": fixture("telegram_sandy.html")})
    cfg = {"id": "tg", "channel": "RealEstatesandysy", "pages": 1, "initial_pages": 1}
    got = list(Telegram(cfg, http, {}).fetch())
    assert got and all(g.url.startswith("https://t.me/RealEstatesandysy/") for g in got)
    sale = [extract.extract(g, {"id": "tg", "region": "damascus"}, G, NOW) for g in got]
    assert any(a and a.get("hood") == "mezzeh" for a, w in sale)


def test_websites_jsonld():
    ad = parse_detail(fixture("doushesh_ad.html"), "https://doushesh.com/listing/x", {"id": "d", "body": ["#details"],
                      "location": "div.text-xs.font-semibold.text-gray-500"})
    assert ad.price == 19000 and ad.currency == "USD" and "جرمانا" in ad.location
    e, why = extract.extract(ad, {"id": "d"}, G, NOW)
    assert why is None and e["city"] == "jaramana" and e["area"] == 80 and e["price"] == 19000
    ad = parse_detail(fixture("syriaprime_ad.html"), "https://www.syria-prime.com/for-sale/x", {"id": "s"})
    e, _ = extract.extract(ad, {"id": "s"}, G, NOW)
    assert e["hood"] == "barzeh" and e["price"] == 47000 and e["area"] == 60
    ad = parse_detail(fixture("tamalk_ad.html"), "https://tamalk.com/property/x", {"id": "t", "body": [".property-description__text"]})
    e, _ = extract.extract(ad, {"id": "t"}, G, NOW)
    assert e["price"] == 60000 and e["area"] == 110 and e["beds"] == 2


def test_robots_wildcards():
    r = Robots("User-agent: *\nDisallow: /*?page=\nDisallow: /*/ar/*\nAllow: /\n")
    assert r.allowed("/properties") and not r.allowed("/properties?page=2")
    assert r.allowed("/ar/search/1") and not r.allowed("/x/ar/y")


# ---------------------------------------------------------------- duplicates
def _prep(ad, usd=None, hashes=None):
    ad = dict(ad)
    ad["_h"] = hashes or []
    ad["_t"] = dedupe.text_key(ad)
    ad["_usd"] = usd
    ad["_day"] = 0
    return ad


def test_same_photos_link_but_conflicts_do_not():
    base = {"gov": "rural", "city": "jaramana", "type": "apartment", "area": 120, "beds": 3, "floor": 2,
            "source": "a", "native": "1", "text": "شقة للبيع في جرمانا"}
    a = _prep({**base, "id": "a1"}, 75000, [0x0F0F0F0F0F0F0F0F])
    b = _prep({**base, "id": "b1", "source": "b", "text": "للبيع شقة جرمانا الكباس"}, 72000, [0x0F0F0F0F0F0F0F0E])
    c = _prep({**base, "id": "c1", "source": "c", "area": 180, "text": "شقة جرمانا"}, 80000, [0x0F0F0F0F0F0F0F0F])
    conf, why, hard = dedupe.score(a, b)
    assert conf >= dedupe.AUTO and "same_photos" in why and not hard
    conf, why, hard = dedupe.score(a, c)
    assert conf < dedupe.AUTO and "area" in hard
    groups, edges = dedupe.cluster({"a1": a, "b1": b, "c1": c})
    sizes = sorted(len(g) for g in groups)
    assert sizes == [1, 2]


def test_admin_decisions_win():
    base = {"gov": "damascus", "city": "damascus_city", "hood": "mezzeh", "type": "apartment", "area": 100,
            "beds": 2, "floor": 1, "text": "شقة للبيع في المزة"}
    a = _prep({**base, "id": "x", "source": "s1", "native": "1"}, hashes=[0xAAAA00005555FFFF])
    b = _prep({**base, "id": "y", "source": "s2", "native": "2"}, hashes=[0xAAAA00005555FFFF])
    assert len(dedupe.cluster({"x": a, "y": b})[0]) == 1
    assert len(dedupe.cluster({"x": a, "y": b}, different=[["x", "y"]])[0]) == 2
    c = _prep({**base, "id": "z", "source": "s3", "native": "3", "area": 300})
    assert len(dedupe.cluster({"x": a, "z": c}, same=[["x", "z"]])[0]) == 1


# ---------------------------------------------------------------- full pipeline (offline)
def test_pipeline_offline(tmp_path):
    now = main.iso(NOW)
    ads = {}
    src = {"id": "tg", "name": "TG", "type": "telegram", "platform": "telegram"}
    src2 = {"id": "web", "name": "Web", "type": "web", "platform": "website"}
    t1 = "شقة للبيع في جرمانا 120 م2 3 غرف طابق ثاني سوبر ديلوكس طابو اخضر السعر 75 ألف دولار 0944123456"
    t2 = "للبيع شقة جرمانا مساحة 120 متر ثلاث غرف الطابق الثاني ديلوكس السعر 72000$ واتس 0944123456"
    for i, (t, s) in enumerate([(t1, src), (t2, src2)]):
        ad, _ = extract.extract(RawAd(s["id"], str(i), f"https://x/{i}", text=t, published=now), s, G, NOW)
        ad["hashes"] = [0x1234567890ABCDEF]
        main.upsert(ads, ad, NOW, s)
    st = main.load_state(None)
    st["ads"] = ads
    p = tmp_path / "state.json"
    p.write_text(json.dumps(st))
    out = tmp_path / "feed"
    adm = tmp_path / "admin"
    adm.mkdir()
    (adm / "overrides.json").write_text(json.dumps({"fx": {"syp_new_per_usd": 110}}))
    assert main.main(["--state", str(p), "--out", str(out), "--admin", str(adm), "--offline"]) == 0
    props = json.loads((out / "properties.json").read_text())["items"]
    assert len(props) == 1
    c = props[0]
    assert c["ads"] == 2 and c["city"] == "jaramana" and c["pmin"] == 72000 and c["pmax"] == 75000
    d = json.loads((out / "p" / (c["id"] + ".json")).read_text())
    assert {a["source"] for a in d["ad_list"]} == {"tg", "web"}
    assert any(x["field"] == "finish" for x in d["conflicts"])
    m = json.loads((out / "market.json").read_text())["locs"]
    assert m["city:jaramana"]["n"] == 1 and m["gov:rural"]["price"]["min"] in (72000, 75000)
    meta = json.loads((out / "meta.json").read_text())
    assert meta["fx"]["syp_new_per_usd"] == 110


def test_offer_numbers_and_boilerplate():
    base = {"gov": "rural", "city": "babbila", "type": "apartment", "area": 125, "floor": 4, "source": "tg", "phones": ["+963941837740"],
            "text": "شقة للبيع بدون فرش الموقع ببيلا سوق الشرائي على الشارع العام للسوق 4 غرف"}
    a = _prep({**base, "id": "a", "native": "1", "offer_no": "413"}, 85000)
    b = _prep({**base, "id": "b", "native": "2", "offer_no": "416"}, 86000)
    conf, why, hard = dedupe.score(a, b)
    assert "offer_number" in hard and conf < dedupe.AUTO
    ads = {f"x{i}": {"id": f"x{i}", "source": "site", "text": f"شقة {i}\nشاهد الصور والتفاصيل على مسكن", "hashes": [7]} for i in range(5)}
    lines, hashes = dedupe.boilerplate(ads)
    assert 7 in hashes and dedupe.normalize("شاهد الصور والتفاصيل على مسكن") in lines["site"]
    assert extract.offer_no("العرض رقم ( 431 ) منزل للبيع") == "431"
