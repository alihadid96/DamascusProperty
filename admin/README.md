# Administration data

These files are edited by the app's **Administration** screen (through the GitHub API with your token) or by hand on GitHub. The collector reads them on every run; every change is a commit, so the repository history is the audit log.

| File | What it holds |
|---|---|
| `overrides.json` | `same` / `different` ad pairs (confirm or reject duplicates), `ads` patches (fix location, price, hide), `properties` patches (`fields`, `verified`, `hide`), `sources` (enable/disable), `fx.syp_new_per_usd` |
| `geo_additions.json` | localities added by admins, `edits` (rename/move), `hidden`, `verified_coords` |
| `manual_ads.json` | advertisements pasted manually (e.g. Facebook posts) |
| `sources_added.json` | Telegram channels / websites added from the app |
