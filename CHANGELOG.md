# Changelog

All notable changes to **Skydreams** will be documented in this file.

## [0.1.0-alpha.1] - 2026-12-14
First alpha test build for **Minecraft 26.2 (Fabric)**.

### Added
- **Client-side Commands:** Added `/skydreams` and `/sd` to open the Skydreams UI menu (handled purely on the client — never sent to Hypixel).
- **Initial UI Menu:** Added a dark-themed Skydreams screen with **Option 1**, **Option 2**, and **Option 3** on the left sidebar and a working **Search...** bar on the top right that filters options live.
- **Core Foundation:** Set up Minecraft 26.2 Fabric project using Kotlin 2.5.0 + Java 25 (Mixin-ready), local JSON config (`config/skydreams.json`), and strict read-only Hypixel safety guidelines (`HYPIXEL_SAFETY.md`).

### Notes
- This alpha build is a **UI test only** — no gameplay hooks, no active Mixins, and no packets are sent or modified.
- Requires **Fabric Loader 0.20.1+**, **Fabric API (26.2)**, and **Fabric Language Kotlin (1.14.4+kotlin.2.5.0+)**.
