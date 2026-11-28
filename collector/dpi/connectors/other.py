"""Manual imports, Facebook (official Graph API only) and disabled placeholders."""
import json
import os

from ..models import RawAd
from .base import Connector, log

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))))
MANUAL_PATH = os.path.join(ROOT, "admin", "manual_ads.json")


class Manual(Connector):
    """Advertisements pasted by an administrator in the app (stored in
    admin/manual_ads.json). Used for Facebook posts and any source that has
    no authorized automatic access."""
    kind = "manual"

    def fetch(self):
        path = self.cfg.get("path") or MANUAL_PATH
        if not os.path.exists(path):
            return
        with open(path, encoding="utf-8") as f:
            data = json.load(f) or {}
        for a in data.get("ads", []):
            if not a.get("text"):
                continue
            yield RawAd(
                source_id=self.cfg["id"], native_id=a.get("id") or a.get("url") or a["text"][:60],
                url=a.get("url") or "", text=a["text"], published=a.get("published"),
                image_urls=a.get("images") or [], platform=a.get("platform") or "manual",
            )


class FacebookGraph(Connector):
    """Facebook Pages through the official Graph API. Needs a Page access token
    (secret FB_PAGE_TOKEN, or the name given in `token_env`) for pages you
    manage, or an app approved for Page Public Content Access. Groups are not
    supported: Meta removed the Groups API for third-party apps in 2024.
    Without a token the source stays 'requires configuration'."""
    kind = "facebook"
    needs_config = True

    def fetch(self):
        token = os.environ.get(self.cfg.get("token_env", "FB_PAGE_TOKEN"))
        page = self.cfg.get("page_id")
        if not token or not page:
            raise NotConfigured("Facebook source requires an approved Graph API token and page_id")
        url = (f"https://graph.facebook.com/v21.0/{page}/posts?fields=message,created_time,permalink_url,"
               f"full_picture,attachments{{media,subattachments}}&limit={int(self.cfg.get('limit', 50))}&access_token={token}")
        r = self.http.get(url, check_robots=False).json()
        for p in r.get("data", []):
            imgs = [p["full_picture"]] if p.get("full_picture") else []
            for at in (p.get("attachments") or {}).get("data", []):
                for sub in (at.get("subattachments") or {}).get("data", []):
                    src = ((sub.get("media") or {}).get("image") or {}).get("src")
                    if src:
                        imgs.append(src)
            if p.get("message"):
                yield RawAd(source_id=self.cfg["id"], native_id=p["id"], url=p.get("permalink_url") or "",
                            text=p["message"], published=p.get("created_time"), image_urls=imgs, platform="facebook")


class NotConfigured(Exception):
    pass
