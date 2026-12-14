# Changelog

All notable changes to **SkyDreams** will be documented in this file.

## [0.2.0-alpha.2] - 2026-12-14
### Added
- **Magic Find Checklist (`0.27.3` Rework):**
  - Updated the left sidebar to **Tracking**, **Magic Find**, and **Settings**.
  - Added expandable **Magic Find** sub-menus: **Fishing** (**Lava** & **Water**), **Combat**, and **Diana**.
  - Added a scrollable, filterable checklist (`All`, `Missing / Upgrade`, `Obtained`) with live search and top-bar **Refresh** button.
  - Populated accurate **SkyBlock `0.27.3`** Magic Find sources across all 18 Fortune Attribute Shards, Beacon V (`+3 ✯`), Looting I–VII (`+25 ✯`), real Magic Find accessory lines (Four-leaf Clover, Pulse, Anguish, Beastslayer's Codex, Odger's Tooth, Shark Tooth, PhD's Grimoire), gear/pets, and consumables (Cookie `+10 ✯`, God Potion `+10 ✯`, Century Cake, Divine Gift consumable, Elizabeth, Pet Score, Combat LX).
- **Zero-Lag Event-Driven Scanning:**
  - On-demand live scan (runs only when opening `/sd` or clicking **Refresh** — zero background polling timers) for inventory rods/weapons, equipped armor, and Tab List (columns + footer via read-only accessor).
  - Multi-page container scanning when viewing `/am` (Attribute Menu), `/ab` (Accessory Bag), Island Beacon, `/pets`, `/effects`, `/skills`, and Elizabeth Account Upgrades, saved locally in `config/skydreams_magic_find.json`.
  - Chat tracking for Century Cake (48h timer), Booster Cookie, and God Potion.
- **Data-Driven Remote Sync:**
  - Moved Magic Find definitions into `data/magic_find.json` with a bundled fallback and one-time async startup sync from GitHub.
- **Mod Menu Icon:** Added the official SkyDreams logo (`icon.png`).

## [0.1.0-alpha.1] - 2026-12-14
### Added
- Initial Minecraft **26.2** Fabric mod setup (Kotlin 2.5.0 + Java 25 Mixin support).
- Client-side `/skydreams` and `/sd` commands to open the SkyDreams UI.
- Initial dark-themed UI window with sidebar options and a live search bar.
- Local JSON config (`config/skydreams.json`) and Hypixel safety guidelines (`HYPIXEL_SAFETY.md`).
