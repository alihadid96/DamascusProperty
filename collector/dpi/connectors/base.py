import logging
import re
import time
from urllib.parse import unquote, urlparse

import requests

log = logging.getLogger("dpi")

USER_AGENT = ("DamascusPropertyBot/1.0 (+https://github.com/alihadid96/DamascusProperty; "
              "property-ad aggregator for Damascus and Rural Damascus, respects robots.txt)")


class Http:
    """Polite HTTP client: one session, fixed user agent, per-host delay,
    robots.txt checks and no retry storms."""

    def __init__(self, delay: float = 1.5, timeout: int = 25):
        self.s = requests.Session()
        self.s.headers.update({"User-Agent": USER_AGENT, "Accept-Language": "ar,en;q=0.8"})
        self.delay = delay
        self.timeout = timeout
        self._last = {}
        self._robots = {}

    def allowed(self, url: str) -> bool:
        p = urlparse(url)
        base = f"{p.scheme}://{p.netloc}"
        rules = self._robots.get(base)
        if rules is None:
            try:
                r = self.s.get(base + "/robots.txt", timeout=self.timeout)
                rules = Robots(r.text if r.status_code == 200 else "")
            except requests.RequestException:
                rules = Robots("")
            self._robots[base] = rules
        path = p.path or "/"
        if p.query:
            path += "?" + p.query
        return rules.allowed(path)

    def get(self, url: str, check_robots: bool = True, ok_status=(), **kw) -> requests.Response:
        if check_robots and not self.allowed(url):
            raise PermissionError(f"robots.txt disallows {url}")
        host = urlparse(url).netloc
        wait = self.delay - (time.time() - self._last.get(host, 0))
        if wait > 0:
            time.sleep(wait)
        try:
            r = self.s.get(url, timeout=self.timeout, **kw)
        finally:
            self._last[host] = time.time()
        if r.status_code == 429:
            raise RuntimeError(f"rate limited by {host}; will try again next run")
        if r.status_code in ok_status:
            return r
        r.raise_for_status()
        return r

    def post(self, url: str, **kw) -> requests.Response:
        r = self.s.post(url, timeout=self.timeout, **kw)
        r.raise_for_status()
        return r


class Robots:
    """robots.txt with Google semantics: `*` and `$` wildcards, longest match
    wins, Allow beats Disallow on ties. Uses the `*` group (or ours)."""

    def __init__(self, text: str):
        groups, cur, agents, last_was_agent = [], None, [], False
        for raw in text.splitlines():
            line = raw.split("#", 1)[0].strip()
            if ":" not in line:
                continue
            k, v = [x.strip() for x in line.split(":", 1)]
            k = k.lower()
            if k == "user-agent":
                if not last_was_agent:
                    agents = []
                    cur = {"agents": agents, "rules": []}
                    groups.append(cur)
                agents.append(v.lower())
                last_was_agent = True
            elif k in ("allow", "disallow") and cur is not None:
                cur["rules"].append((k == "allow", v))
                last_was_agent = False
            else:
                last_was_agent = False
        mine = [g for g in groups if any(a and a != "*" and a in USER_AGENT.lower() for a in g["agents"])]
        star = [g for g in groups if "*" in g["agents"]]
        self.rules = [r for g in (mine or star) for r in g["rules"]]

    @staticmethod
    def _rx(pattern):
        out = ""
        for ch in pattern:
            out += ".*" if ch == "*" else ("$" if ch == "$" else re.escape(ch))
        return re.compile(out)

    def allowed(self, path: str) -> bool:
        best = None
        for allow, pat in self.rules:
            if not pat:
                continue
            for cand in {path, unquote(path)}:
                if self._rx(pat).match(cand):
                    key = (len(pat), allow)
                    if best is None or key > best:
                        best = key
        return True if best is None else best[1]


class Connector:
    """A connector yields RawAd objects for one configured source."""
    kind = "base"

    def __init__(self, cfg: dict, http: Http, state: dict):
        self.cfg = cfg
        self.http = http
        self.state = state      # per-source persistent dict

    def fetch(self):
        raise NotImplementedError

    def recheck(self, ads: list):
        """Optional: re-open known ads (oldest checked first). Yields RawAd
        objects; `gone=True` marks an ad the source no longer shows."""
        return iter(())
