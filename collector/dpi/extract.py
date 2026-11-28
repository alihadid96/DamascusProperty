"""Rule-based extraction of property details from free-text ads (Arabic incl.
Syrian dialect, English, mixed). Every value is taken from the ad text or from
structured fields published by the source; anything not found stays empty.
Nothing is guessed.
"""
import hashlib
import json
import os
import re
from datetime import datetime, timezone

from .normalize import clean_spaces, fix_digits, normalize

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
with open(os.path.join(ROOT, "shared", "lexicon.json"), encoding="utf-8") as _f:
    LEX = json.load(_f)


def ad_id(source_id: str, native_id: str) -> str:
    return "a" + hashlib.sha1(f"{source_id}|{native_id}".encode()).hexdigest()[:13]


def _terms(group):
    out = []
    for key, v in LEX[group].items():
        for t in v["terms"]:
            out.append((normalize(t), key))
    out.sort(key=lambda x: -len(x[0]))       # longest first
    return out


TYPE_TERMS = _terms("types")
DEED_TERMS = _terms("deeds")
FINISH_TERMS = _terms("finishes")

NEG = re.compile(r"(لا يوجد|لايوجد|لا يتوفر|بدون|بلا|غير|ما في|مافي|ماف|ليس|no|without|not)\s*$")
AR_NUM = {"واحد": 1, "واحده": 1, "واحدة": 1, "اثنين": 2, "اثنان": 2, "تنين": 2, "ثلاث": 3, "ثلاثه": 3, "تلات": 3,
          "تلاته": 3, "اربع": 4, "اربعه": 4, "خمس": 5, "خمسه": 5, "ست": 6, "سته": 6, "سبع": 7, "سبعه": 7,
          "ثمان": 8, "ثماني": 8, "تمن": 8, "تسع": 9, "تسعه": 9, "عشر": 10, "عشره": 10}
ORD = {"ارضي": 0, "الارضي": 0, "ارضيه": 0, "قبو": -1, "القبو": -1, "سفلي": -1, "اول": 1, "الاول": 1, "اولى": 1,
       "ثاني": 2, "الثاني": 2, "تاني": 2, "ثالث": 3, "الثالث": 3, "تالت": 3, "رابع": 4, "الرابع": 4,
       "خامس": 5, "الخامس": 5, "سادس": 6, "السادس": 6, "سابع": 7, "السابع": 7, "ثامن": 8, "الثامن": 8,
       "تامن": 8, "تاسع": 9, "التاسع": 9, "عاشر": 10, "العاشر": 10}

SALE = re.compile(r"(للبيع|لل بيع|بيع|يباع|مباع|فرصه للبيع|عرض بيع|for sale|sale|selling)")
RENT = re.compile(r"(للايجار|للاجار|للأجار|ايجار|اجار|إيجار|استئجار|استثمار شهري|شهريا|سنويا|اسبوعي|يومي|for rent|rent|rental|lease)")
WANTED = re.compile(r"^(مطلوب|نبحث عن|ابحث عن|بدي|يرغب|wanted|looking for)")
PARTNER = re.compile(r"(للمشاركه|للمشاركة|مشاركه|مقاولة|مقاوله)")


def num(s: str):
    """'75,000' '75.000' '1,305,000,000' '٧٥' '12.5' → float"""
    s = fix_digits(s).replace("٬", ",").replace("،", ",").strip()
    if re.fullmatch(r"\d{1,3}([,.]\d{3})+", s):
        return float(re.sub(r"[,.]", "", s))
    s = s.replace(",", "")
    try:
        return float(s)
    except ValueError:
        return None


# ------------------------------------------------------------------ price
CUR_USD = r"(?:\$|دولار|دولا|دولارات|usd|us\$|dollars?)"
CUR_SYP = r"(?:ليره|ليرة|ليرات|ل\s?س|ل\.س|syp|s\.p|sp)"
MULT = r"(?:الف|ألف|آلاف|الاف|الآف|k|مليون|ملايين|مليار|million|billion|m)"
NUMBER = r"\d{1,3}(?:[,.٬]\d{3})+|\d+(?:\.\d+)?"
PRICE_RX = re.compile(
    r"(?P<pre>" + CUR_USD + r"|" + CUR_SYP + r")?\s*(?P<n>" + NUMBER + r")\s*(?P<mult>" + MULT + r")?\s*(?P<cur>" + CUR_USD + r"|" + CUR_SYP + r")?",
    re.I)
PRICE_KW = re.compile(r"(السعر|بسعر|سعر|المطلوب|السعر المطلوب|price|asking|بمبلغ|مبلغ|ب\s*$)\s*[:\-–]?\s*$", re.I)
NOT_PRICE_KW = re.compile(r"((?:دفعه|دفعة)\s*(?:اولى|أولى|اولي|اوليه|أولية)?|مقدم|قسط|اقساط|عربون|تامين|تأمين|عموله|عمولة|ايجار|اجار|شهري|سعر المتر|المتر)\s*[:\-–]?\s*$")
PPM2_RX = re.compile(r"(?:سعر المتر|المتر بسعر|المتر ب|price per (?:m2|meter))\s*[:\-–]?\s*(" + NUMBER + r")\s*(" + CUR_USD + r")?", re.I)


def parse_price(text: str):
    """→ dict(amount, cur, note, syp_new, ppm2_quoted) or None.
    cur is 'USD', 'SYP' or None (stated without currency)."""
    t = fix_digits(text or "")
    tl = t.lower()
    best = None
    for m in PRICE_RX.finditer(tl):
        n = num(m.group("n"))
        if n is None or n == 0:
            continue
        pre, cur, mult = m.group("pre"), m.group("cur"), (m.group("mult") or "").lower()
        before = tl[max(0, m.start() - 22): m.start()]
        after = tl[m.end(): m.end() + 12]
        if NOT_PRICE_KW.search(before):
            continue
        if re.match(r"\s*(م2|م²|م\b|متر|m2|sqm|طابق|غرف|غرفه|حمام|درج|كم|km|دقيق|سنه|سنة|سنوات|شخص|%)", after):
            continue
        if re.search(r"(0?9\d{8})", m.group("n").replace(" ", "")) or len(re.sub(r"\D", "", m.group("n"))) >= 9 and not (cur or pre or mult):
            continue      # phone numbers
        c = None
        cs = (pre or "") + (cur or "")
        if re.search(CUR_USD, cs, re.I):
            c = "USD"
        elif re.search(CUR_SYP, cs, re.I):
            c = "SYP"
        val = n
        if mult in ("الف", "ألف", "آلاف", "الاف", "الآف", "k"):
            val *= 1_000
        elif mult in ("مليون", "ملايين", "million", "m"):
            if mult == "m" and not c:
                continue
            val *= 1_000_000
        elif mult in ("مليار", "billion"):
            val *= 1_000_000_000
        note = None
        if not c and mult in ("مليون", "ملايين", "مليار", "million", "billion") and val >= 20_000_000:
            c, note = "SYP", "currency_inferred"      # no property sells for millions of dollars at this scale
        kw = bool(PRICE_KW.search(before))
        if not (c or kw or mult):
            continue
        if c == "USD" and not (1_000 <= val <= 50_000_000):
            continue
        if c is None and not (1_000 <= val <= 50_000_000_000):
            continue
        score = (2 if c else 0) + (2 if kw else 0) + (1 if mult else 0)
        if best is None or score > best[0]:
            best = (score, val, c, note)
    if not best:
        return None
    _, val, c, note = best
    out = {"amount": round(val), "cur": c}
    if note:
        out["note"] = note
    if c == "SYP":
        out["syp_new"] = syp_to_new(val, t)
    pm = PPM2_RX.search(tl)
    if pm:
        out["ppm2_quoted"] = num(pm.group(1))
    return out


def syp_to_new(amount: float, text: str):
    """Syria removed two zeros from the pound on 1 Jan 2026 (100 old = 1 new).
    Returns the amount in new pounds, or None when it cannot be told apart."""
    t = normalize(text)
    if re.search(r"(جديده|جديدة|الجديده|الجديدة|ل س ج|new syp|new pound)", t):
        return round(amount)
    if re.search(r"(قديمه|قديمة|القديمه|القديمة|old syp)", t):
        return round(amount / 100)
    if amount >= 100_000_000:
        return round(amount / 100)       # old notes
    if amount <= 60_000_000:
        return round(amount)             # new notes
    return None


# ------------------------------------------------------------------ numbers in text
def _int_word(w):
    w = normalize(w)
    if w.isdigit():
        return int(w)
    return AR_NUM.get(w)


_NUMW = r"(?:(?<=\s)|^)(\d+|" + "|".join(AR_NUM) + r")"
ROOMS_RX = [
    re.compile(r"(?:غرف النوم|عدد غرف النوم|عدد الغرف|bedrooms)\s*[:\-–]?\s*(\d+)"),
    re.compile(_NUMW + r"\s*(?:غرف|غرفه|غرفة)\s*(?:نوم)?"),
    re.compile(r"(?:غرف)\s*[:\-–]?\s*(\d+)"),
    re.compile(r"(\d)\s*\+\s*(?:صالون|صاله|صالة|1|صالتين)"),
    re.compile(r"(\d+)\s*(?:bed(?:room)?s?|br)\b"),
]
DUAL = {"غرفتين": 2, "غرفتان": 2, "حمامين": 2, "حمامان": 2, "صالونين": 2, "صالتين": 2, "برندتين": 2,
        "بلكونين": 2, "بلكونتين": 2, "شرفتين": 2, "تراسين": 2, "مطبخين": 2}


def rooms(nt: str):
    if re.search(r"(غرفتين|غرفتان)(?!\s*و?\s*نصف)", nt):
        two = 2
    else:
        two = None
    for rx in ROOMS_RX:
        m = rx.search(nt)
        if m:
            v = _int_word(m.group(1))
            if v and 0 < v <= 15:
                return v
    if two:
        return two
    if re.search(r"(غرفه نوم|غرفة نوم|غرفه وصالون|غرفة وصالون|استوديو|ستوديو|studio)", nt):
        return 1
    return None


def baths(nt: str):
    m = re.search(r"(?:عدد الحمامات|الحمامات|bathrooms)\s*[:\-–]?\s*(\d+)", nt)
    if m and 0 < int(m.group(1)) <= 10:
        return int(m.group(1))
    m = re.search(_NUMW + r"\s*(?:حمامات|حمام|bath(?:room)?s?)(?:\s|$)", nt)
    if m:
        v = _int_word(m.group(1))
        if v and v <= 10:
            return v
    if re.search(r"حمامين|حمامان", nt):
        return 2
    if re.search(r"(^|\s)(و|ب)?حمام(\s|$)", nt):
        return 1
    return None


def living(nt: str):
    m = re.search(r"(\d+)\s*(?:صالون|صالات|صالونات)", nt)
    if m and int(m.group(1)) <= 6:
        return int(m.group(1))
    if re.search(r"(صالتين|صالونين|2 صاله|صالون وصاله|صاله وصالون|صالون وقعده|صالون وسفره)", nt):
        return 2
    if re.search(r"(صالون|صاله|صالة|ليوان|قعده|living)", nt):
        return 1
    return None


def floor(nt: str):
    m = re.search(r"(?:(?:^|\s)(?:ال|ب|بال)?طابق\s*[:\-–]?\s*(?:رقم\s*)?|(?:^|\s)ط\s?)(\d{1,2})(?!\d|\s*(?:طوابق|طابق))", nt)
    if m:
        return int(m.group(1))
    m = re.search(r"(?:^|\s)(?:ال|ب|بال)?طابق\s*[:\-–]?\s*(" + "|".join(sorted(ORD, key=len, reverse=True)) + r")(?:\s|$)", nt)
    if m:
        return ORD[m.group(1)]
    m = re.search(r"(?:^|\s)(" + "|".join(sorted(ORD, key=len, reverse=True)) + r")\s+(?:فني|طابق)", nt)
    if m:
        return ORD[m.group(1)]
    if re.search(r"(شقه|شقة)\s+(ارضيه|ارضي|ارضية)|(^|\s)(ارضي|ارضيه) مع حديقه", nt):
        return 0
    if re.search(r"(^|\s)(قبو|القبو)(\s|$)", nt) and not re.search(r"قبو خدمات|مع قبو", nt):
        return -1
    if re.search(r"\b(floor)\s*(\d+)", nt):
        return int(re.search(r"\b(floor)\s*(\d+)", nt).group(2))
    return None


def floor_label(nt: str):
    if re.search(r"(روف|ملحق|شقه سطح|شقة سطح|penthouse|roof)", nt):
        return "roof"
    if re.search(r"(اخير|الاخير|الأخير|last floor|top floor)", nt):
        return "last"
    if re.search(r"(دوبلكس|duplex)", nt):
        return "duplex"
    return None


def floors_total(nt: str):
    m = re.search(r"(?:بناء|بنايه|بناية|عماره|عمارة|مؤلف|مكون|مؤلفه|مكونه)\s*(?:مؤلف|مكون|مؤلفه|مكونه)?\s*من\s*(\d+|" + "|".join(AR_NUM) + r")\s*(?:طوابق|طابق)", nt)
    if m:
        v = _int_word(m.group(1))
        if v and v <= 40:
            return v
    m = re.search(r"(\d+)\s*طوابق", nt)
    if m and int(m.group(1)) <= 40:
        return int(m.group(1))
    return None


def area(nt: str):
    """→ (area_m2, net_area_m2, land_area_m2)"""
    unit = r"(?:م2|م²|م ²|م\s?2|متر مربع|مترمربع|متر|مترا|م|m2|m²|sqm|sq\.? ?m|meters?)"
    lab = re.search(r"(?:المساحه|المساحة|مساحه|مساحة|بمساحه|بمساحة|area|size)\s*(?:الطابقيه|الطابقية|الاجماليه|الإجمالية|الكليه|الكلية|البناء|الشقه|الشقة|الطابق)?\s*[:\-–]?\s*(?:حوالي|تقريبا|تقريباً)?\s*(\d{2,6}(?:[.,]\d+)?)", nt)
    m_any = re.search(r"(\d{2,6}(?:[.,]\d+)?)\s*" + unit + r"(?![a-zء-ي])", nt)
    land = None
    ml = re.search(r"(?:مساحه|مساحة)\s*(?:الارض|الأرض|العقار)\s*[:\-–]?\s*(\d{2,7})", nt)
    if ml:
        land = num(ml.group(1))
    md = re.search(r"(\d+(?:[.,]\d+)?)\s*(?:دونم|دونمات|dunams?)", nt)
    if md:
        land = (num(md.group(1)) or 0) * 1000 or land
    net = None
    mn = re.search(r"(\d{2,4})\s*(?:م2|م²|م|متر)?\s*(?:صافي|نت|net)", nt)
    if mn:
        net = num(mn.group(1))
    val = None
    if lab:
        val = num(lab.group(1))
    elif m_any:
        val = num(m_any.group(1))
    if val is not None and not (12 <= val <= 200_000):
        val = None
    if land and val and land == val:
        land = None
    return val, net, land


def building_age(nt: str):
    m = re.search(r"(?:عمر البناء|عمر البنايه|عمر البناية|عمره|بناء عمره)\s*[:\-–]?\s*(\d{1,3})\s*(?:سنه|سنة|سنوات|عام|اعوام)?", nt)
    if m and int(m.group(1)) <= 150:
        return int(m.group(1))
    m = re.search(r"(?:سنه|سنة|تاريخ) البناء\s*[:\-–]?\s*((?:19|20)\d\d)", nt)
    if m:
        return max(0, datetime.now(timezone.utc).year - int(m.group(1)))
    return None


def count_feature(nt: str, words, dual_words):
    for d in dual_words:
        if d in nt:
            return 2
    m = re.search(r"(\d+)\s*(?:" + "|".join(words) + r")", nt)
    if m and int(m.group(1)) <= 8:
        return int(m.group(1))
    for w in words:
        if re.search(r"(^|\s)(و|ب|مع)?" + w + r"(\s|$)", nt):
            pre = nt[: nt.find(w)][-14:]
            return 0 if NEG.search(pre) else 1
    return None


def feature(nt: str, terms):
    """True when mentioned, False when negated («لا يوجد مصعد»), None when absent."""
    for t in terms:
        for m in re.finditer(r"(?:^|\s)(?:و|ب|مع|ال)?" + re.escape(t), nt):
            pre = nt[max(0, m.start() - 16): m.start() + 1]
            if NEG.search(pre.rstrip()):
                return False
            return True
    return None


def lex_match(nt: str, terms, earliest=False):
    """First lexicon key found. Longest term wins by default; with earliest=True
    the term that appears first in the text wins (used for the property type)."""
    best = None
    for t, key in terms:
        m = re.search(r"(?:^|\s)(?:و|ب|ال|لل)?" + re.escape(t) + r"(?:\s|$)(?!\s*[:\-–]?\s*(?:لا|no|غير)(?:\s|$))", nt)
        if m:
            if not earliest:
                return key
            if best is None or m.start() < best[0]:
                best = (m.start(), key)
    return best[1] if best else None


def prop_type(title_n: str, nt: str, loc_alias=None):
    for txt in (title_n, nt[:200], nt):
        if loc_alias:
            txt = txt.replace(loc_alias, " ")
        k = lex_match(txt, TYPE_TERMS, earliest=True)
        if k:
            if k == "land" and re.search(r"(شقه|شقة|فيلا|منزل|بيت)", txt[:120]) and txt is not title_n:
                continue
            return k
    return None


PHONE_RX = re.compile(r"(?:\+|00)?(?:963[\s\-]?)?0?9[\s\-]?\d(?:[\s\-]?\d){7}")


def phones(text: str):
    t = fix_digits(text)
    out = []
    for m in PHONE_RX.finditer(t):
        d = re.sub(r"\D", "", m.group(0))
        if d.startswith("00963"):
            d = d[5:]
        elif d.startswith("963"):
            d = d[3:]
        if d.startswith("0"):
            d = d[1:]
        if len(d) == 9 and d.startswith("9"):
            p = "+963" + d
            if p not in out:
                out.append(p)
    return out


def contacts(text: str, phs):
    t = text or ""
    tl = normalize(t)
    wa = []
    if re.search(r"(واتس|واتساب|whatsapp|wa\.me|واتس اب)", tl):
        for m in re.finditer(r"(?:واتس|واتساب|whatsapp|واتس اب)[^\n]{0,40}", fix_digits(t), re.I):
            wa += [p for p in phones(m.group(0)) if p not in wa]
        for m in re.finditer(r"wa\.me/(\d{9,15})", t):
            d = m.group(1)
            p = "+" + d if d.startswith("963") else None
            if p and p not in wa:
                wa.append(p)
        if not wa and len(phs) == 1:
            wa = list(phs)
    tg = sorted({h for h in re.findall(r"(?:^|\s)@([A-Za-z][A-Za-z0-9_]{4,31})", t)})
    tg += sorted({h for h in re.findall(r"t\.me/([A-Za-z][A-Za-z0-9_]{4,31})(?:\s|$)", t) if h.lower() not in ("s", "joinchat")})
    return wa, list(dict.fromkeys(tg))


SELLER_RX = re.compile(r"(?:للتواصل|التواصل|للاستفسار|تواصل|اتصال|الاسم|المالك)\s*(?:مع)?\s*[:\-–]?\s*((?:ابو|أبو|ام|أم|الاستاذ|الأستاذ|المهندس|م\.)?\s*[ء-ي]{2,12}(?:\s[ء-ي]{2,12})?)\s*[:\-–]?\s*(?:\+|0)?9")


def seller_name(text: str):
    m = SELLER_RX.search(fix_digits(text or ""))
    if m:
        name = m.group(1).strip()
        stop = {"جوال", "موبايل", "رقم", "هاتف", "واتس", "اب", "على", "عبر", "الرقم", "او", "فقط", "حصرا", "مباشره", "مباشرة",
                "الاتصال", "اتصال", "للاتصال", "التواصل", "مع", "المكتب", "الهاتف", "الجوال", "لدى", "عن", "طريق", "خاص", "الخاص"}
        if not any(w in stop for w in normalize(name).split()):
            return name
    return None


def owner_kind(nt: str, source_kind: str):
    if re.search(r"(من المالك|المالك مباشره|المالك مباشرة|صاحب العقار|صاحب العلاقه|صاحب العلاقة|بدون وسيط|بلا وسيط|بدون عموله|بدون عمولة|from owner|by owner|no agent)", nt):
        return "owner"
    if source_kind == "agency" or re.search(r"(مكتب عقاري|مكتب|للعقارات|عقارات\s|وسيط|عموله|عمولة|سمسار|agency|agent|realty|real estate)", nt):
        return "agent"
    return None


def negotiable(nt: str):
    if re.search(r"(غير قابل للتفاوض|غير قابل للنقاش|بدون بازار|نهائي|منهي|السعر نهائي|fixed|final price|non negotiable)", nt):
        return False
    if re.search(r"(قابل للتفاوض|قابل للنقاش|بازار|مع بازار|تفاوض|negotiable)", nt):
        return True
    return None


DIRS = {"قبلي": "S", "جنوبي": "S", "شمالي": "N", "شرقي": "E", "غربي": "W"}


def orientation(nt: str):
    m = re.search(r"(?:الاتجاه|الاتجاهات|اتجاه|الواجهه|الواجهة|واجهه|واجهة|direction)\s*[:\-–]?\s*((?:(?:قبلي|جنوبي|شمالي|شرقي|غربي)\s*(?:و)?\s*){1,4})", nt)
    if not m:
        return None
    ds = []
    for w in re.findall(r"قبلي|جنوبي|شمالي|شرقي|غربي", m.group(1)):
        d = DIRS[w]
        if d not in ds:
            ds.append(d)
    return "".join(ds) or None


LEGAL_RX = re.compile(r"[^\n.]*(?:اشاره|إشارة|اشارة|حجز|رهن|دعوى|استملاك|مستملك|منطقه تنظيم|منطقة تنظيم|مخالفه|مخالفة|بريء الذمه|بريء الذمة|بريئ الذمه|خالي من|خاليه من|رخصه|رخصة|ترخيص|مرخص)[^\n.]*")


def legal_notes(text: str):
    out = []
    for m in LEGAL_RX.finditer(text or ""):
        s = re.sub(r"\s+", " ", m.group(0)).strip(" -–:•*")
        if 4 < len(s) <= 160 and s not in out:
            out.append(s)
    return out[:4]


def permit(nt: str):
    if re.search(r"(غير مرخص|بدون ترخيص|بدون رخصه|مخالفه|مخالفة)", nt):
        return "none"
    if re.search(r"(رخصه بناء|رخصة بناء|مرخص|مرخصه|ترخيص نظامي|محضر مرخص)", nt):
        return "licensed"
    return None


EMOJI = re.compile("[\U0001F000-\U0001FFFF☀-➿️‍⬀-⯿]+")


TYPE_AR = {k: v["ar"] for k, v in LEX["types"].items()}


def make_title(text: str, ptype, place_name, area_v):
    composed = None
    if ptype and place_name:
        composed = f"{TYPE_AR.get(ptype, '')} للبيع في {place_name}" + (f" · {int(area_v)} م²" if area_v else "")
    for ln in (text or "").splitlines():
        s = EMOJI.sub(" ", ln)
        s = re.sub(r"#\S+", lambda m: m.group(0)[1:].replace("_", " "), s)
        s = re.sub(r"[*•●▪◾️✅☑️🔸🔹]+", " ", s)
        s = re.sub(r"\s+", " ", s).strip(" -–:.|")
        if len(s) >= 8 and not re.fullmatch(r"[\d\s+()-]+", s) and not re.search(r"^(العرض رقم|رقم الاعلان|رقم الإعلان|عرض رقم|السلام عليكم)", s):
            if len(s) > 80 and composed:
                return composed
            if re.search(r"(تم تنزيل السعر|تخفيض|فرصه|فرصة|عاجل|لقطه|لقطة)\W*$", s) and composed:
                return composed
            return s[:110]
    return composed


def extract(raw, src: dict, geo, now: datetime):
    """RawAd → ad dict, or (None, reason) when it is not a for-sale property ad
    in Damascus / Rural Damascus."""
    text = clean_spaces(raw.text or "")
    title_in = (raw.title or "").strip()
    full = (title_in + "\n" + text) if title_in and title_in not in text else text
    nt = normalize(full)
    nh = normalize(title_in) or nt[:160]
    if len(nt) < 15:
        return None, "empty"
    if WANTED.search(nh) or WANTED.search(nt[:40]):
        return None, "wanted"
    sale, rent = SALE.search(nh) or SALE.search(nt[:200]), RENT.search(nh) or RENT.search(nt[:200])
    st = raw.structured or {}
    if st.get("offer") == "rent":
        return None, "rent"
    if rent and not sale:
        return None, "rent"
    if rent and sale and rent.start() < sale.start() and not SALE.search(nh):
        return None, "rent"
    if PARTNER.search(nh) and not sale:
        return None, "partnership"
    loc = geo.resolve(full, title_in, raw.location or "", src.get("region"))
    if loc["out_of_scope"]:
        return None, "out_of_scope"
    ptype = st.get("type") or prop_type(nh, nt, loc.get("matched"))
    a, net, land = area(nt)
    a = st.get("area") or a
    pr = None
    if raw.price:
        cur = (raw.currency or "").upper() or None
        cur = "USD" if cur in ("USD", "$", "US$") else "SYP" if cur in ("SYP", "SP", "S.P") else cur
        pr = {"amount": round(raw.price), "cur": cur}
        if cur == "SYP":
            pr["syp_new"] = syp_to_new(raw.price, full)
    else:
        pr = parse_price((raw.price_text or "") + "\n" + full)
    if not ptype and not a:
        return None, "not_property"
    if not (pr or a or sale):
        return None, "not_property"
    unlocated = not loc["gov"]

    phs = list(dict.fromkeys((raw.phones or []) + phones(full)))
    wa, tg = contacts(full, phs)
    leaf = loc["sub"] or loc["hood"] or loc["city"]
    place_ar = geo.name(leaf, True) if leaf and leaf != "damascus_city" else (geo.name(loc["gov"], True) if loc["gov"] else None)
    if loc["sub"] and loc["hood"]:
        place_ar = geo.name(loc["hood"], True) + " – " + place_ar
    ptitle = (title_in or make_title(text, ptype, place_ar, a) or "").strip()
    finish = lex_match(nt, FINISH_TERMS)
    deed = lex_match(nt, DEED_TERMS)
    if deed == "tapu" and re.search(r"اخضر", nt):
        deed = "green_tapu"
    furnished = None
    if re.search(r"(غير مفروشه|غير مفروشة|بدون فرش|بدون عفش|unfurnished|فارغه|فارغة)", nt):
        furnished = "no"
    elif re.search(r"(امكانيه البيع مع الفرش|إمكانية البيع مع الفرش|مع او بدون فرش|مع الفرش او بدون)", nt):
        furnished = "optional"
    elif re.search(r"(مفروشه|مفروشة|مع الفرش|بالفرش|مع العفش|furnished|مفروش)", nt):
        furnished = "yes"
    occ = None
    if re.search(r"(لم تسكن|لم يسكن|اول ساكن|أول ساكن|اول سكن|جديده لم|جديدة لم|brand new|never lived)", nt):
        occ = "new"
    elif re.search(r"(مسكونه|مسكونة|مستعمله|مستعملة|مؤجره|مؤجرة)", nt):
        occ = "occupied"
    constr = None
    if re.search(r"(بناء حجر|حجر|stone)", nt):
        constr = "stone"
    elif re.search(r"(بيتون|باطون|اسمنت مسلح|خرسان|concrete)", nt):
        constr = "concrete"
    elif ptype == "house" and re.search(r"(بيت عربي|دار عربيه|دار عربية)", nt):
        constr = "traditional"

    ad = {
        "id": ad_id(raw.source_id, raw.native_id),
        "source": raw.source_id,
        "url": raw.url,
        "native": str(raw.native_id),
        "platform": raw.platform or src.get("platform"),
        "title": ptitle or None,
        "text": text if src.get("store_full_text", True) else excerpt(text),
        "published": raw.published,
        "type": ptype,
        "gov": loc["gov"], "city": loc["city"], "hood": loc["hood"], "sub": loc["sub"],
        "loc": loc["loc"], "loc_conf": loc["conf"], "loc_match": loc["matched"], "loc_text": raw.location,
        "price": pr["amount"] if pr else None,
        "cur": pr["cur"] if pr else None,
        "price_note": pr.get("note") if pr else None,
        "syp_new": pr.get("syp_new") if pr else None,
        "ppm2_quoted": pr.get("ppm2_quoted") if pr else None,
        "area": a, "area_net": net, "land_area": land,
        "beds": st.get("beds") or rooms(nt),
        "living": living(nt),
        "baths": st.get("baths") or baths(nt),
        "kitchen": True if re.search(r"مطبخ|kitchen", nt) else None,
        "kitchen_kind": "american" if re.search(r"مطبخ (امريكي|أمريكي|مفتوح)|american kitchen|open kitchen", nt) else None,
        "floor": st.get("floor") if st.get("floor") is not None else floor(nt),
        "floor_label": floor_label(nt),
        "floors_total": floors_total(nt),
        "age": building_age(nt),
        "balconies": count_feature(nt, ["برندات", "برنده", "برندة", "بلكونات", "بلكون", "بلكونه", "شرفات", "شرفه", "شرفة", "تراس", "تراسات"], [k for k in DUAL if k.startswith(("برند", "بلكون", "شرف", "تراس"))]),
        "garden": feature(nt, ["حديقه", "حديقة", "جنينه", "جنينة", "garden"]),
        "garage": feature(nt, ["كراج", "موقف سياره", "موقف سيارة", "مراب", "مرآب", "باركينغ", "garage", "parking"]),
        "elevator": feature(nt, ["مصعد", "اسانسير", "أسانسير", "elevator", "lift"]),
        "storage": feature(nt, ["سقيفه", "سقيفة", "غرفه خدمه", "غرفة خدمة", "مخزن", "مستودع", "storage"]) if ptype != "commercial" else None,
        "furnished": furnished,
        "occupancy": occ,
        "finish": finish,
        "construction": constr,
        "heating": feature(nt, ["تدفئه", "تدفئة", "شوفاج", "مدفاه", "مدفأة", "heating"]),
        "cooling": feature(nt, ["تكييف", "مكيف", "مكيفات", "سبليت", "تبريد", "air condition", "ac"]),
        "electricity": feature(nt, ["امبيرات", "أمبيرات", "امبير", "خط ساخن", "خط معفى", "كهرباء 24", "كهرباء دائمه", "كهرباء دائمة", "عداد كهرباء", "electricity"]),
        "solar": feature(nt, ["طاقه شمسيه", "طاقة شمسية", "الواح شمسيه", "ألواح شمسية", "منظومه شمسيه", "منظومة شمسية", "طاقه", "solar"]),
        "water": feature(nt, ["خزان", "خزانات", "بئر", "مياه دائمه", "مياه دائمة", "مياه 24", "عداد مياه", "water"]),
        "internet": feature(nt, ["انترنت", "إنترنت", "adsl", "الياف", "ألياف", "فايبر", "wifi", "internet"]),
        "view": feature(nt, ["اطلاله", "إطلالة", "اطلالة", "مطله", "مطلة", "فيو", "بانوراميه", "بانورامية", "view"]),
        "lighting": feature(nt, ["مشمسه", "مشمسة", "شمس", "اضاءه طبيعيه", "إضاءة طبيعية", "منوره", "منورة", "sunny"]),
        "orientation": orientation(nt),
        "deed": deed,
        "permit": permit(nt),
        "legal_notes": legal_notes(full),
        "negotiable": negotiable(nt),
        "owner": owner_kind(nt, src.get("source_kind", "")),
        "seller": raw.seller or seller_name(full),
        "agency": raw.agency or (src.get("name") if src.get("source_kind") == "agency" else None),
        "phones": phs if src.get("store_contacts", True) else [],
        "whatsapp": wa if src.get("store_contacts", True) else [],
        "telegram": tg if src.get("store_contacts", True) else [],
        "images": list(dict.fromkeys(raw.image_urls or []))[:20],
        "videos": list(dict.fromkeys(raw.video_urls or []))[:5] if src.get("store_videos", True) else [],
        "lat": raw.lat, "lon": raw.lon,
        "lang": "ar" if re.search(r"[؀-ۿ]", full) else "en",
        "offer_no": offer_no(full),
        "price_reduced_text": bool(re.search(r"(تم تنزيل السعر|تخفيض|نزل السعر|سعر مخفض|price reduced|reduced)", nt)),
    }
    return {k: v for k, v in ad.items() if v not in (None, [], "")}, ("no_location" if unlocated else None)


OFFER_RX = re.compile(
    r"(?:(?:العرض|عرض|الاعلان|الإعلان|اعلان|إعلان)\s*(?:رقم|no\.?|#)|رقم\s*(?:العرض|الاعلان|الإعلان|اعلان|إعلان)|(?:كود|الكود|ref|code)\s*(?:رقم|no\.?|#)?)"
    r"\s*[:(\[#]?\s*(\d{2,7})(?!\d)", re.I)


def offer_no(text: str):
    """The advertiser's own listing number («العرض رقم ( 416 )»)."""
    m = OFFER_RX.search(fix_digits(text or ""))
    return m.group(1) if m else None


def excerpt(text: str, n=280):
    t = re.sub(r"\s+", " ", text or "").strip()
    return t if len(t) <= n else t[:n].rsplit(" ", 1)[0] + "…"


# fields shown on the property page, in order, with the group they belong to
FIELD_GROUPS = {
    "basic": ["type", "gov", "city", "hood", "sub"],
    "physical": ["area", "area_net", "land_area", "beds", "baths", "living", "kitchen", "kitchen_kind", "floor", "floor_label",
                 "floors_total", "age", "balconies", "garden", "garage", "elevator", "storage", "furnished"],
    "condition": ["occupancy", "finish", "construction", "heating", "cooling", "electricity", "solar", "water", "internet",
                  "view", "lighting", "orientation"],
    "legal": ["deed", "permit", "legal_notes"],
    "financial": ["price", "cur", "negotiable", "ppm2_quoted"],
    "contact": ["owner", "seller", "agency", "phones", "whatsapp", "telegram"],
}
IMPORTANT = ["type", "hood", "price", "area", "beds", "baths", "floor", "finish", "deed", "images", "phones"]
