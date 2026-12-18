# Changelog

All notable changes to **SkyDreams** will be documented in this file.

## [0.3.0-beta.2] - 2026-12-18
### Added
- **Full Tracking Stat Tab (SkyBlock `0.27.3`):**
  - Added an expandable **Tracking** sidebar section with dedicated **Diana**, **Fishing**, **Combat**, **Mining**, and **Foraging** sub-menus using Hypixel's official purple Tracking symbol.
  - Added all 28 official Tracking sources across **14 Attribute Shards** (`Dodo`, `Doomspiral`, `Tiamat`, `Sphinx`, `Nozzlenose`, `Lotum`, `Shuddersquid`, `Sneaky Tiki`, `Water Snake`, `Badger`, `Gazer`, `Ant`, `Rockmite`, `Fluffling`), **Mythic Baby Yeti & Mythic Griffin Pets** (with smart Mythic Griffin Upgrade Stone suggestion when Legendary is already owned), **Future Calories Talisman** & **Beastslayer's Codex** (rarity-aware), **Golden Fleece**, **Bobbin' Time**, **Island Beacon (Tracking)**, **Enderman Slayer IX**, **Brain Food (0–5)**, **Diana's Bookshelf**, **Celestial Mason Jar**, **Hephaestus' Century Cake** (48h timer + chat listener), **Elusive Hunter**, **Center of the Forest Tier 4**, **Scatha-in-a-Bottle**, and **Blizzard in a Bottle Mixin**.
  - Added bundled `data/tracking.json` with pre-loaded official shard & item skull textures plus one-time async GitHub sync.
  - Added zero-lag scanning for `/stats ➜ Tracking ➜ Flat Bonuses`, Tracking Attribute Shards in `/am`, live Tab List Tracking stat badge, pet rarities in `/pets`, Beastslayer's Codex rarity in `/ab`, Beacon Tracking selection, Slayer menu, and Heart of the Forest.
- **Upgrades Tab — Magic Find & Tracking Switcher:**
  - Added a **`✯ Magic Find` | `Tracking`** switcher at the top of **Upgrades** so you can view cheapest BZ/AH upgrades (`Best Coins / stat` & `Cheapest Total`) and **Ironman Roadmaps** for both stats.
- **New `Modern (Glass)` Translucent HUD & `Settings ➜ GUI` Tab:**
  - Added a sleek, borderless translucent HUD style with live percentage readouts and smooth crimson → amber → neon-green progress bars (while preserving the `0.3.0-beta.1` solid card layout under **Classic**).
  - Added a dedicated **Settings ➜ `GUI`** tab with live customization: **GUI Style** (`Modern (Glass)` / `Classic`), draggable **Background Opacity** slider (`20%–100%`), 6 **Background Color** tint swatches, 7 **Accent Color** swatches, **Modern Columns (`2`/`3`)**, **Percentages**, **Item Icons**, **Dim World**, and **Reset GUI Defaults**.
- **New `About` Main Page & GitHub Update Checker:**
  - Added an **About** landing page at the top of the sidebar displaying the installed version in green when up to date, or a red `old ➜ new` version indicator with a direct **`Download Update`** button when outdated.
  - Added a configurable **Update Stream** (`Beta` / `Full` / `None`), quick links (**GitHub**, **Releases**, **Check Updates**, **Setup Guide**), and a **Used Software & Data** section.
- **Sidebar Polish:** Added crisp icons across the left sidebar (**`✦ About`**, **`Tracking`**, **`✯ Magic Find`**, **`▲ Upgrades`**, and **`⚙ Settings`**).

### Fixed
- Stripped UTF-8 BOM headers from bundled `data/tracking.json` & `data/magic_find.json` and added defensive BOM stripping in both repositories so all 32 Attribute Shards always load reliably.

## [0.3.0-beta.1] - 2026-12-18
### Added
- **Modern & Classic UI Themes:**
  - Added a **Modern** 2-column card grid (with real item icons, progress bars, section progress bar, hover tooltips, and `+ Global / Only <Tab>` toggle) alongside the **Classic** list view, switchable in **Settings**.
  - Styled the header with a gradient **`✦ SkyDreams`** title, themed sidebar colors (**Tracking** Purple, **Magic Find** Blue, **Fishing** Cyan, **Lava** Red, **Water** Blue, **Combat** Red, **Diana** Green, **Upgrades** Gold), color-coded filter pills, and colored summary counters (`✓`, `▲`, `✕`).
  - Added frame-rate-independent smooth scrolling and a draggable scrollbar.
- **Upgrades Tab (Normal & Ironman Modes):**
  - Added a top-level **Upgrades** tab listing missing/upgradeable Magic Find sources sorted cheapest to highest (**Best Coins / ✯** or **Cheapest Total**), with live on-demand Hypixel Bazaar + Lowest BIN prices (fetched only when opening the tab, cached 10 minutes — zero background polling).
  - Added **Ironman Mode** in **Settings ➜ Upgrades Mode**, hiding BZ/AH coin prices and showing an Ironman Upgrade Roadmap sorted by highest `+✯` gain with grind/craft/NPC/Bits sources.
- **Safe 1-Click Bazaar & Auction House Search:**
  - Left-clicking missing/upgradeable items runs one vanilla `/bz` or `/ahs` search command (copying exact remaining shard counts to clipboard for Attribute Shards) — strictly 1 human click = 1 vanilla command.
- **First-Time Interactive Setup Guide:**
  - Added an automatic onboarding checklist when first opening `/sd` that live-checks off `/stats ➜ Magic Find ➜ Flat Bonuses`, `/am`, `/ab`, `/pets`, and optional Island Beacon scans, reopenable anytime from **Settings ➜ Setup Guide**.
- **Real SkyBlock Item & Skull Icons:**
  - Pre-loaded 31 official Hypixel SkyBlock base64 player-head textures in `data/magic_find.json` (`schemaVersion: 2`) and added safe client-verified `hypixel_skyblock:item/...` model support for Shriveled Bracelet, Golden Fleece, Four-leaf Clover, Beastslayer's Codex, Divine Gift, Extremely Real Shuriken, rods, and weapons.

### Improved & Fixed
- Fixed `/pets` multi-page scanning (`(1/4) Pets` titles), **Shark Tooth Necklace** detection, and **Island Beacon** detection via both `/stats ➜ Magic Find ➜ Flat Bonuses` and live `Power Remaining` fuel timer.
- Fixed false positive on **Four-leaf Clover** by tightening Accessory Bag title matching and rejecting preview tooltips.
- Fixed **Crown of Avarice** `Collected Coins` scaling (`+1 ✯` per coin digit up to 1B = `+10 ✯`) and hid **Sword of Revelations** when **Daedalus Blade** is already owned.
- Removed Sorrow Armor from the checklist for now and fixed **Habanero Tactics** icon (Enchanted Book) and **Reset Cached Scans** button click handling.
- Added `schemaVersion` + `dataVersion` guards so remote GitHub `magic_find.json` sync never downgrades newer local builds.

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
