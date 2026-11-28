"""Public Telegram channels, read through Telegram's own public web preview
(https://t.me/s/<channel>). Only public channels with the preview enabled are
read; private groups and channels are never accessed.

Albums: Telegram sometimes shows the photos of one ad as separate image-only
posts right after the text post. Those photos are attached to the text post
when they follow it within a few minutes.
"""
import re
from datetime import datetime

from bs4 import BeautifulSoup

from ..models import RawAd
from .base import Connector, log


def _post_text(node) -> str:
    if node is None:
        return ""
    for br in node.find_all("br"):
        br.replace_with("\n")
    for a in node.find_all("a"):
        href = a.get("href", "")
        if href.startswith("http") and href not in a.get_text() and "t.me/" not in href:
            a.append(f" {href}")
    return node.get_text()


def _ts(s):
    try:
        return datetime.fromisoformat(s.replace("Z", "+00:00")).timestamp()
    except Exception:
        return None


class Telegram(Connector):
    kind = "telegram"

    def _parse(self, html):
        soup = BeautifulSoup(html, "lxml")
        out = []
        for m in soup.select("div.tgme_widget_message[data-post]"):
            post = m.get("data-post", "")
            try:
                pid = int(post.split("/")[-1])
            except ValueError:
                continue
            text = _post_text(m.select_one(".tgme_widget_message_text"))
            tm = m.select_one(".tgme_widget_message_date time")
            imgs = []
            for ph in m.select(".tgme_widget_message_photo_wrap, .tgme_widget_message_video_thumb"):
                mm = re.search(r"url\(['\"]?(.*?)['\"]?\)", ph.get("style", ""))
                if mm:
                    imgs.append(mm.group(1))
            vids = [v.get("src") for v in m.select("video") if v.get("src")]
            if not vids and m.select(".tgme_widget_message_video_player"):
                vids = [f"https://t.me/{post}"]
            out.append({"pid": pid, "post": post, "text": text, "time": tm.get("datetime") if tm else None,
                        "imgs": imgs, "vids": vids})
        return out

    def fetch(self):
        ch = self.cfg["channel"].lstrip("@").split("/")[-1]
        last_seen = int(self.state.get("last_post", 0))
        pages = int(self.cfg.get("pages", 2)) if last_seen else int(self.cfg.get("initial_pages", 8))
        before = None
        newest = last_seen
        msgs = {}
        for _ in range(pages):
            url = f"https://t.me/s/{ch}" + (f"?before={before}" if before else "")
            got = self._parse(self.http.get(url, check_robots=False).text)
            if not got:
                if before is None:
                    raise RuntimeError(f"no public preview for @{ch} (private, renamed or preview disabled)")
                break
            for g in got:
                msgs[g["pid"]] = g
            ids = [g["pid"] for g in got]
            if min(ids) <= last_seen:
                break
            before = min(ids)
        ordered = [msgs[k] for k in sorted(msgs)]
        # attach image-only follow-up posts to the preceding text post
        merged, prev = [], None
        for g in ordered:
            if not g["text"].strip() and (g["imgs"] or g["vids"]) and prev is not None:
                t1, t2 = _ts(prev["time"] or ""), _ts(g["time"] or "")
                if t1 and t2 and 0 <= t2 - t1 <= 300 and g["pid"] - prev["pid"] <= 12:
                    prev["imgs"] += g["imgs"]
                    prev["vids"] += g["vids"]
                    continue
            if g["text"].strip():
                merged.append(g)
                prev = g
        for g in merged:
            if g["pid"] <= last_seen and self.cfg.get("incremental", True):
                continue
            newest = max(newest, g["pid"])
            yield RawAd(
                source_id=self.cfg["id"], native_id=str(g["pid"]), url=f"https://t.me/{g['post']}",
                text=g["text"], published=g["time"], image_urls=g["imgs"], video_urls=g["vids"],
                platform="telegram",
            )
        self.state["last_post"] = max(newest, max(msgs) if msgs else 0)
        log.info("telegram @%s: newest post %s", ch, self.state["last_post"])
