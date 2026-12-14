<div align="center">

# 🔮 Psychic

**A modern Fabric utility client for Minecraft `26.2` (Java `25`)**  
*Built on a clean Meteor architecture, supercharged with combat, movement, visual, HUD, and mixin upgrades inspired by [ThunderHack-Recode](https://github.com/Pan4ur/ThunderHack-Recode).*

[![Minecraft](https://img.shields.io/badge/Minecraft-26.2-62B47A?style=for-the-badge&logo=minecraft&logoColor=white)](https://minecraft.net)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net)
[![Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=for-the-badge)](https://fabricmc.net)
[![License](https://img.shields.io/badge/License-GPL--3.0-875FFF?style=for-the-badge)](LICENSE)

</div>

---

## ✨ Highlights & Upgrades

Psychic combines the stability and modularity of the Meteor framework with high-impact PvP, utility, rendering, and UX features adapted natively for Minecraft 26.2.

### 🧠 Core Systems
| System | Description |
| :--- | :--- |
| **`CombatTracker`** | Centrally tracks active PvP targets, per-player totem pops, Kills, Deaths, K/D ratio, and Killstreaks across modules and HUDs. |
| **`NotificationManager`** | Event-driven toast notification queue for module toggles, kills, and low-totem alerts. |
| **`HoleUtils`** | Fast reusable scanner supporting single/double holes and bedrock vs. indestructible checks. |

---

### ⚔️ Combat Modules
- **`KillAura` *(Upgraded)*** — Smart hitbox closest-point aiming, Smart Crit timing, packet Sprint Reset, `AntiBot` filtering, and animated dual-ring 3D Target ESP.
- **`AutoTotem` *(Upgraded)*** — Zero-tick packet `instant-refill`, `right-click-gapple` while holding weapons at safe HP, and low-totem toast alerts.
- **`TargetStrafe`** — Automated orbital strafing around combat targets with hazard/void reversal, auto-jump, and 3D orbit ring.
- **`TriggerBot`** — Legit-style crosshair auto-attack with Smart Crit, cooldown sync, and randomized tick delay.
- **`MoreKnockback`** — Packet W-Tap / sprint-reset on hit for increased knockback (automatically skips crits).
- **`AntiBot`** — Detects server anti-cheat bots (`TabList`, `ZeroPing`, `OfflineUUID`, `Combined`), integrated across `TargetUtils`, `KillAura`, `Nametags`, and `LocalPlayerMixin`.
- **`AutoBuff`** — Automatically rotates downward and throws hotbar splash potions (`Strength`, `Speed`, `Fire Resistance`, `Regeneration`, `Instant Health`).
- **`BowPop`** — Projectile velocity packet boost (`Fast`, `Strong`, `Minimal`) for bows, ender pearls, eggs, and snowballs.

---

### 🏃 Movement Modules
- **`Velocity` *(Upgraded)*** — Added `Standard`, `Cancel`, `JumpReset` (legit frame-timed jump), and `Redirect` modes plus `pause-on-flag`, `pause-in-liquids`, and `pause-on-fire`.
- **`NoSlow` *(Upgraded)*** — Added `StrictNCP` & `Grim` item-use bypass modes and `crawling` no-slowdown hook.
- **`Sprint` *(Upgraded)*** — Added `pause-while-using` and `pause-on-blindness` safety checks.
- **`HoleSnap`** — Smoothly pulls the player into the nearest safe hole with optional Timer boost, auto-jump, and 3D target highlight.
- **`TickShift`** — Charges idle ticks while stationary and bursts timer speed when moving, with automatic rubberband reset.
- **`AntiWeb`** — Counteracts cobwebs via `Solid`, `Timer`, or `Fly` modes.
- **`BoatFly` & `EntitySpeed`** — Full flight control for boats/vehicles and smooth horizontal speed control for ridable mounts.

---

### 🎨 Render, Visuals & Mixins
- **`GameRendererMixin` & `NoRender` *(Upgraded)*** — Added `hurt-cam` (`bobHurt` cancel) and `view-bobbing` (`bobView` cancel).
- **`ItemInHandRendererMixin` & `HandView` *(Upgraded)*** — Added custom swing styles (`Thunder`, `BlockHit`, `Spin`) and `low-offhand` height control.
- **`CameraTweaks` *(Upgraded)*** — Added custom FOV override hooked via `CameraMixin`.
- **`Nametags` *(Upgraded)*** — Live totem pop counter (`-N`) powered by `CombatTracker` and `AntiBot` filtering.
- **`HitParticles`** — Floating 3D damage/heal numbers (`-4.5`, `+2.0`) and physics-driven hit spark cubes.
- **`JumpCircle`** — Expanding animated concentric 3D rings when players jump.
- **`KillEffect`** — Client-side `Lightning`, `FlameBurst`, or `TotemPop` effects on entity deaths.
- **`DamageTint`** — Smooth low-health red vignette around screen edges.
- **`SoundESP`** — 3D boxes and fading 2D labels at nearby sound event origins.

---

### 🛠️ Player & Utility Modules
- **`NoJumpDelay`** — Removes vanilla jump cooldown for instant consecutive jumps.
- **`ToolSaver`** — Protects low-durability tools/weapons by auto-swapping and cancelling break/attack actions.
- **`DurabilityAlert`** — Audio/chat low-armor warnings for yourself and nearby friends.
- **`PearlBlockThrow`** — Throws ender pearls cleanly even when aiming at interactable blocks.
- **`ChestStealer`** — Automated container looting with randomized delay, item whitelist/blacklist, and auto-close.
- **`AutoTpAccept`** — Automatically accepts `/tpa` requests with friends-only filtering and customizable keywords.
- **`AutoEZ`** — Customizable post-kill messages with `{player}` and `{streak}` placeholders.

---

### 📊 HUD Elements
- **`TargetHud`** — Compact combat card with animated gradient HP bar, absorption bar, distance, totem pops, and `WIN / LOSE / DRAW` status.
- **`NotificationsHud`** — Animated slide-in toast notifications with color-coded accents and countdown progress bar.
- **`WatermarkHud`** — Sleek top bar displaying `Psychic <version> | <user> | <FPS> | <Ping> | <TPS>`.
- **`CooldownsHud`** — Smooth bars for Attack cooldown, Hurt immunity, and active item cooldowns (`Pearl`, `Chorus`, `Shield`, `Gapple`, `Wind Charge`).
- **`PvpResourcesHud`** — Compact grid counting Totems, End Crystals, Gapples, XP Bottles, Obsidian, and Ender Pearls.
- **`CrosshairArrowsHud`** — 2D directional radar triangles around the crosshair color-coded for friends vs. enemies.
- **`KeybindsHud`** — Live panel of bound modules and their `[KEY]` states.
- **`KillStatsHud`** — Session Kills, Deaths, K/D ratio, and Killstreak tracker.

---

## 🚀 Building from Source

### Prerequisites
- **JDK 25**
- **Git**

### Compile & Package
```bash
git clone https://github.com/ToBangNgocHan/psychic.git
cd psychic
./gradlew build
```

The compiled Fabric mod JAR will be output to:
```text
build/libs/
```

Drop the built `.jar` file into your Minecraft `26.2` `mods/` folder alongside **Fabric Loader**.

---

## 📄 Credits & License

- Base architecture: [Meteor Client](https://github.com/MeteorDevelopment/meteor-client)
- Feature inspiration: [ThunderHack-Recode](https://github.com/Pan4ur/ThunderHack-Recode)
- Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
