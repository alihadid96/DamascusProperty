"""Perceptual image fingerprints (difference hash, 64 bit) used to recognise the
same photographs posted on different platforms, even after resizing,
recompression or a light watermark."""
import io

from PIL import Image, ImageOps

from .connectors.base import log


def dhash(data: bytes, size: int = 8):
    im = Image.open(io.BytesIO(data))
    im = ImageOps.exif_transpose(im).convert("L")
    # crop 6% borders: frames and agency stripes differ between platforms
    w, h = im.size
    cx, cy = int(w * 0.06), int(h * 0.06)
    if w > 40 and h > 40:
        im = im.crop((cx, cy, w - cx, h - cy))
    im = im.resize((size + 1, size), Image.LANCZOS)
    px = list(im.getdata())
    bits = 0
    for row in range(size):
        for col in range(size):
            left = px[row * (size + 1) + col]
            right = px[row * (size + 1) + col + 1]
            bits = (bits << 1) | (1 if left > right else 0)
    return bits


def is_flat(h: int) -> bool:
    """Near-uniform images (blank, logo cards) are useless for matching."""
    ones = bin(h).count("1")
    return ones < 6 or ones > 58


def distance(a: int, b: int) -> int:
    return bin(a ^ b).count("1")


def min_distance(ha, hb):
    best = 65
    for a in ha:
        for b in hb:
            d = distance(a, b)
            if d < best:
                best = d
    return best


class Hasher:
    """Hashes image URLs once and remembers them in the collector state."""

    def __init__(self, http, cache: dict, budget: int = 400):
        self.http = http
        self.cache = cache          # url → int | -1 (failed)
        self.budget = budget

    def hashes(self, urls, limit=4):
        out = []
        for u in urls[:limit]:
            h = self.cache.get(u)
            if h is None and self.budget > 0:
                self.budget -= 1
                try:
                    r = self.http.get(u, check_robots=False)
                    if len(r.content) > 8_000_000:
                        raise ValueError("image too large")
                    h = dhash(r.content)
                    if is_flat(h):
                        h = -1
                except Exception as e:
                    log.debug("image hash failed %s: %s", u, e)
                    h = -1
                self.cache[u] = h
            if isinstance(h, int) and h >= 0:
                out.append(h)
        return out
