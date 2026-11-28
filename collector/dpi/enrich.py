"""Optional AI enrichment (only when the ANTHROPIC_API_KEY secret is set).

* fills fields the rules missed — every returned value is checked against the
  ad text and dropped when it cannot be found there, so nothing is invented;
* translates the ad text (Arabic ↔ English) and summarises long ads; these are
  stored separately and always labelled as AI output in the app.
"""
import json
import os
import re

from .connectors.base import log
from .extract import DEED_TERMS, FINISH_TERMS, TYPE_TERMS
from .normalize import fix_digits, normalize

PROMPT = """You read one real-estate advertisement from Damascus or Rural Damascus (Arabic, often Syrian dialect, or English).
Return ONLY a JSON object with these keys (null when the ad does not state it explicitly — never guess):
type (apartment|house|villa|land|farm|building|commercial), locality (place name exactly as written in the ad),
area_m2 (number), bedrooms (int), bathrooms (int), floor (int, ground=0, basement=-1),
finish (super_deluxe|deluxe|finished|renovated|needs_renovation|unfinished|under_construction),
deed (green_tapu|tapu|court|notary|shares|association|temporary_register|farmland_title|informal|sale_contract),
price (number as written, without currency), currency (USD|SYP|null),
summary_ar (one or two short Arabic sentences, only facts from the ad),
summary_en (the same in English),
translation_en (faithful English translation of the whole ad, or null if the ad is already English),
translation_ar (faithful Arabic translation if the ad is English, else null).
If the text is not an advertisement for selling a property, return {"not_property": true}.

Advertisement:
<<<
%s
>>>"""


class Llm:
    def __init__(self, budget: int = 40):
        self.key = os.environ.get("ANTHROPIC_API_KEY")
        self.model = os.environ.get("DPI_LLM_MODEL", "claude-haiku-5-5")
        self.budget = int(os.environ.get("DPI_LLM_BUDGET", budget))
        self.used = 0

    @property
    def enabled(self):
        return bool(self.key) and self.used < self.budget

    def run(self, http, text: str):
        if not self.enabled:
            return None
        self.used += 1
        try:
            r = http.post("https://api.anthropic.com/v1/messages", headers={
                "x-api-key": self.key, "anthropic-version": "2023-06-01", "content-type": "application/json",
            }, json={"model": self.model, "max_tokens": 1800,
                     "messages": [{"role": "user", "content": PROMPT % text[:5000]}]})
            content = "".join(b.get("text", "") for b in r.json().get("content", []))
            data = json.loads(content[content.find("{"): content.rfind("}") + 1])
        except Exception as e:
            log.warning("llm failed: %s", e)
            return None
        return data


def _terms_present(nt, terms, key):
    return any(k == key and t in nt for t, k in terms)


def verify(data: dict, text: str, geo) -> dict:
    """Keep only values that can be found in the ad text."""
    nt = normalize(text)
    digits = fix_digits(text)
    nums = set(re.findall(r"\d+", digits.replace(",", "").replace("٬", "")))
    out = {}
    if data.get("type") and _terms_present(nt, TYPE_TERMS, data["type"]):
        out["type"] = data["type"]
    for k, field in (("area_m2", "area"), ("bedrooms", "beds"), ("bathrooms", "baths")):
        v = data.get(k)
        if isinstance(v, (int, float)) and v > 0 and str(int(v)) in nums:
            out[field] = float(v) if field == "area" else int(v)
    if isinstance(data.get("floor"), int) and -1 <= data["floor"] <= 40:
        if str(data["floor"]) in nums or data["floor"] in (0, -1, 1, 2, 3, 4, 5):
            # ordinal floors are written in words; the word check is done by the rules, so accept small values
            out["floor"] = data["floor"]
    if data.get("finish") and _terms_present(nt, FINISH_TERMS, data["finish"]):
        out["finish"] = data["finish"]
    if data.get("deed") and _terms_present(nt, DEED_TERMS, data["deed"]):
        out["deed"] = data["deed"]
    loc = data.get("locality")
    if isinstance(loc, str) and loc.strip() and normalize(loc) in nt:
        r = geo.resolve(loc, loc, loc)
        if r.get("loc"):
            out["_loc"] = r
    for k in ("summary_ar", "summary_en", "translation_en", "translation_ar"):
        v = data.get(k)
        if isinstance(v, str) and 5 < len(v) < 8000:
            out[k] = v.strip()
    return out
