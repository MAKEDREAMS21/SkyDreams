# Security & Transparency Policy

**SkyDreams** is 100% open-source, read-only where possible, and designed to be verifiable by anyone.

## What SkyDreams NEVER Does
- **Zero Account / Token Access:** Never reads Minecraft/Mojang session tokens, launcher files, Discord tokens, browser cookies, or environment secrets.
- **Zero Auto-Download / Code Execution:** Never downloads `.jar`, `.class`, or executable files. Never uses `Runtime.exec`, `ProcessBuilder`, dynamic `ClassLoader`, `ObjectInputStream`, or `ScriptEngine`.
- **Zero Remote Control / Chat Execution:** Incoming Hypixel chat is parsed strictly as plain text with regex. Incoming chat can never execute commands or open URLs.
- **Zero File Access Outside Config:** Only reads/writes its own JSON/WAV files inside Minecraft's `config/` directory (`skydreams*.json` and `config/skydreams_sounds/*.wav`, with path-traversal and 5 MB size checks).
- **Strict URL Allowlist:** Clicking **Download Update**, **GitHub**, or **Releases** only opens verified `https://github.com/MAKEDREAMS21/SkyDreams` URLs.

## Every Network Endpoint Used (All HTTPS, Read-Only JSON)
1. `https://raw.githubusercontent.com/MAKEDREAMS21/SkyDreams/main/data/magic_find.json` — Magic Find item definitions (once async on startup).
2. `https://raw.githubusercontent.com/MAKEDREAMS21/SkyDreams/main/data/tracking.json` — Tracking item definitions (once async on startup).
3. `https://api.github.com/repos/MAKEDREAMS21/SkyDreams/releases?per_page=10` — Version update check (once async on startup; disableable via Update Stream: `None`).
4. `https://api.hypixel.net/v2/skyblock/bazaar` — Public Bazaar prices (only when opening the **Upgrades** tab in Normal mode, cached 10 minutes).
5. `https://lb.tricked.pro/lowestbins.json` (fallback: `https://hysky.de/api/auctions/lowestbins`) — Public Lowest BIN prices (only when opening **Upgrades**, cached 10 minutes).

## Reproducible Builds
Every push to `main` is automatically compiled from the public Kotlin source code on GitHub's own runners via `.github/workflows/build.yml` with public SHA-256 checksums.

## Reporting a Vulnerability
If you ever spot a bug or security concern, please open a GitHub Security Advisory or Issue at https://github.com/MAKEDREAMS21/SkyDreams/issues.
