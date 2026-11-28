from .other import FacebookGraph, Manual, NotConfigured
from .telegram import Telegram
from .web import Web

REGISTRY = {
    "telegram": Telegram,
    "web": Web,
    "manual": Manual,
    "facebook": FacebookGraph,
}
