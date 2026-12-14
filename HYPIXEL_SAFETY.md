# Hypixel SkyBlock Safety Guidelines for SkyDreams

All third-party Minecraft mods are officially **Use at Your Own Risk** on Hypixel.
To keep SkyDreams safe for players and compliant with Hypixel's modification rules, every feature in this repository must adhere to the following rules:

## Strictly Prohibited
1. **No Automation or Macros:** Never auto-click, auto-farm, auto-fish, auto-move, auto-swap items, or automatically send chat messages / server commands. Every server action must correspond to a direct human input (1 press = 1 vanilla action).
2. **No Inventory / GUI Automation:** Never click, move, craft, sell, or solve GUI slots automatically. Puzzle/terminal solvers may only *display* visual hints — the player must perform all clicks manually.
3. **No Packet Manipulation or Click Cancelling:** Never spoof or alter outgoing packets, cancel vanilla block/entity interaction clicks, or modify movement, reach, or hitboxes.
4. **No Revealing Hidden Information:** Never render invisible entities/mobs or expose server-hidden blocks/chests/entities through walls.

## Permitted Scope
- Client-side HUD overlays, timers, counters, and trackers derived from visible game state, chat, scoreboards, or public APIs.
- Visual-only highlights, waypoints, and solver overlays (no input injection).
- Client-side tooltip formatting, chat formatting, alerts, and sound notifications.
- Official **Hypixel Mod API** event packets (e.g., `ClientboundLocationPacket`).
- Client-only commands (`/skydreams`, `/sd`) that never transmit packets to the server.
