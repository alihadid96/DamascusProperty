# Damascus Property Intelligence · دليل عقارات دمشق الذكي

An Android app that brings publicly published **for-sale** property ads in **Damascus (دمشق)** and **Rural Damascus (ريف دمشق)** into one database, recognises the same property advertised on several platforms, compares asking prices and analyses every city and neighborhood. Arabic (default) and English, light and dark mode.

> Prices are **advertised asking prices**, not completed sales. Details are **as stated by the advertiser** unless an administrator marked them verified. A removed ad is never treated as sold.

## Install
Download **DamascusProperty.apk** from the latest [release](../../releases/latest) and open it on your phone (allow "install unknown apps" once).

## How it works

```
 GitHub Actions (free)                                         Android app
 ┌─────────────────────────────────────────────┐               ┌──────────────────────────────┐
 │ Collect properties — every 20 min            │   data branch │ Room cache, offline search   │
 │  Telegram public channels  ┐                 │──────────────▶│ filters, sort, map (OSM)     │
 │  Syrian property websites  ├─ extract (AR/EN,│  properties   │ property details, gallery    │
 │  Facebook (Graph API)      │   Syrian dialect)│  p/<id>.json  │ duplicate comparison         │
 │  Manual imports (admin)    ┘  → locate        │  market.json  │ city/neighborhood compare    │
 │                               → duplicates   │  review.json  │ market reports & charts      │
 │                               → price history│  stats.json   │ favorites, saved searches,   │
 │                               → market stats │  geo.json     │ alerts (on the phone)        │
 └─────────────────────────────────────────────┘               │ admin (GitHub token)         │
                       ▲  admin/*.json (commits = audit log) ◀──┤ Excel / PDF export           │
                       └────────────────────────────────────────└──────────────────────────────┘
```

* **Advertisement records vs property records.** Every published ad is kept with its own price and history; ads describing the same real flat are linked into one property record (photos, description, location, area, rooms, floor, building details, contact numbers, dates → a confidence %). Uncertain matches are never merged — they wait in the admin review queue.
* **Strict geography.** `shared/geo.json` holds the hierarchy governorate → town → neighborhood → area with Arabic, English and alternative spellings; positions are checked against OpenStreetMap by the *Geo check* workflow. Ads from other governorates are dropped.
* **Only authorized access.** Public Telegram channel previews, websites as their `robots.txt` allows, official APIs and manual imports. No logins, no private groups. Facebook groups cannot be read by any authorized API, so Facebook posts come in through **Manual import** (or the Graph API for pages, with a token).

## Repository

| Path | What |
|---|---|
| `app/` | Android app — Kotlin, Jetpack Compose, Material 3, Room, WorkManager, osmdroid, Coil |
| `collector/dpi/` | Collection engine — connectors, extraction, geography, duplicates, market statistics |
| `collector/sources.yml` | Source directory (Telegram channels, websites, Facebook, manual) |
| `shared/geo.json` | Damascus & Rural Damascus localities (editable; add more from the app) |
| `shared/lexicon.json` | Property types, deed types, finishing levels, search synonyms |
| `admin/` | Administrator decisions written by the app (see `admin/README.md`) |

## Administration
In the app: **More → Administration**, sign in with a fine-grained GitHub token for this repository (Contents: read & write; Actions: read & write to start collection runs). From there: review duplicates, set locations of unlocated ads, correct and verify property details, hide unauthorized content, add Telegram channels / websites / Facebook pages, add localities, import ads manually, set the SYP→USD rate, export to Excel/PDF, and read the audit log and user reports.

## Optional secrets (Settings → Secrets and variables → Actions)
* `ANTHROPIC_API_KEY` — AI extraction for messy ads, summaries and translations. Every AI value is checked against the ad text; nothing is invented, and AI output is labelled in the app.
* `FB_PAGE_TOKEN` — Facebook Graph API token for pages (set `page_id` in `sources.yml` or add the page in the app).
