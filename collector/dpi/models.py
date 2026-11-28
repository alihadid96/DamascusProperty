from dataclasses import dataclass, field
from typing import Optional


@dataclass
class RawAd:
    """One advertisement as a connector found it, before extraction."""
    source_id: str
    native_id: str                  # stable id inside the source (post number, ad id, URL)
    url: str                        # link to the original advertisement
    text: str = ""                  # full plain text of the post / page
    title: Optional[str] = None     # structured fields when the source provides them
    published: Optional[str] = None  # ISO 8601
    image_urls: list = field(default_factory=list)
    video_urls: list = field(default_factory=list)
    location: Optional[str] = None  # location string given by the source (breadcrumb, address)
    price_text: Optional[str] = None
    price: Optional[float] = None   # structured price (JSON-LD / API)
    currency: Optional[str] = None
    lat: Optional[float] = None     # only when the advertiser published coordinates
    lon: Optional[float] = None
    seller: Optional[str] = None
    phones: list = field(default_factory=list)
    agency: Optional[str] = None
    platform: Optional[str] = None  # telegram | website | facebook | manual
    structured: dict = field(default_factory=dict)  # extra key/values from the page (area, rooms...)
    gone: bool = False              # True when a re-check found the ad removed
