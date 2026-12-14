<div align="center">

# 🔮 Psychic

**A modern Fabric utility client for Minecraft `26.2` (Java `25`)**  
*Built on a clean Meteor architecture, supercharged with combat, CPVP, exploration, movement, visual, HUD, command, and mixin upgrades inspired by [ThunderHack-Recode](https://github.com/Pan4ur/ThunderHack-Recode), [Trouser-Streak](https://github.com/etianl/Trouser-Streak), [meteor-rejects](https://github.com/AntiCope/meteor-rejects), [MeteorPlus](https://github.com/MeteorClientPlus/MeteorPlus), and [LeavesHack](https://github.com/MrBZBZ/LeavesHack).*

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
| **`BreakManager`** | Tracks real-time primary and double-mine block destruction progress for all nearby players via packets. |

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
- **`AimAssist`** — Smooth FOV-gated camera aim assist with horizontal/vertical speed, weapon-only check, and `AntiBot` / `Teams` filtering.
- **`ShieldBypass`** — Automatically swaps to an axe when hitting a player blocking with a shield.
- **`Teams`** — Detects teammates by scoreboard team, display name color, or dyed leather armor, integrated into `TargetUtils` and `CrystalAura`.
- **`AutoMine`** — Smart CPVP packet-miner prioritizing enemy burrow and surround blocks ranked by resulting crystal damage, with silent tool swap and instant re-mine.
- **`PushCrystal`** — CPVP Piston-Crystal module that automatically sets up obsidian base, aligned piston, crystal, and redstone to push crystals into enemy holes.
- **`AutoAnchor`** — Fast Overworld/End Respawn Anchor aura that places, charges with glowstone, and detonates with `min-damage`, `max-self-damage`, and `anti-suicide` checks.

---

### 🏃 Movement Modules
- **`Velocity` *(Upgraded)*** — Added `Standard`, `Cancel`, `JumpReset` (legit frame-timed jump), and `Redirect` modes plus `pause-on-flag`, `pause-in-liquids`, and `pause-on-fire`.
- **`NoSlow` *(Upgraded)*** — Added `StrictNCP` & `Grim` item-use bypass modes and `crawling` no-slowdown hook.
- **`Sprint` *(Upgraded)*** — Added `pause-while-using` and `pause-on-blindness` safety checks.
- **`HoleSnap`** — Smoothly pulls the player into the nearest safe hole with optional Timer boost, auto-jump, and 3D target highlight.
- **`TickShift`** — Charges idle ticks while stationary and bursts timer speed when moving, with automatic rubberband reset.
- **`AntiWeb`** — Counteracts cobwebs via `Solid`, `Timer`, or `Fly` modes.
- **`BoatFly` & `EntitySpeed`** — Full flight control for boats/vehicles and smooth horizontal speed control for ridable mounts.
- **`Freeze`** — Freezes player position and velocity in place with optional packet cancellation and auto-disable on damage.
- **`FlightAntikick`** — Subtle periodic downward anti-kick pulses while airborne.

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
- **`EyeFinder`** — Draws 3D sightlines from nearby players' eyes and highlights the exact block face they are looking at.
- **`SkeletonESP`** — Renders 3D articulated player skeletons with limb animation and friend/enemy coloring.
- **`MobGearESP`** — Highlights mobs wearing armor or holding enchanted/notable gear with 3D boxes, tracers, and toast alerts.
- **`CaveDisturbanceDetector`** — Highlights underground torches and player-placed blocks in caves.
- **`BreakESP`** — Powered by `BreakManager`: animated 3D progress boxes, miner names, percentages, and secondary double-mine highlights.
- **`PlaceRender`** — Smooth shrinking/fading 3D placement animations with configurable easing curve and color gradients.

---

### 🌍 World & Exploration Modules
- **`NewerNewChunks`** — Classifies newly generated vs older chunks via liquid flow and block heuristics, rendering color-coded chunk planes.
- **`BaseFinder`** — Scans loaded chunks for clusters of player-placed signature blocks (chests, shulkers, beacons, portals, etc.) with 3D highlights and toast alerts.
- **`ActivatedSpawnerDetector`** — Detects player-activated monster and trial spawners with 3D ESP, tracers, and coordinate alerts.
- **`AutoFarm`** — Automatically harvests mature crops (wheat, carrots, potatoes, beetroot, nether wart) and replants seeds.
- **`SafeMine`** — Prevents accidentally breaking the block directly beneath your feet or exposing adjacent lava.
- **`GhostBlockFixer`** — Requests server block-state resyncs around your player to immediately clear client-side ghost blocks.

---

### 🛠️ Player & Utility Modules
- **`NoJumpDelay`** — Removes vanilla jump cooldown for instant consecutive jumps.
- **`ToolSaver`** — Protects low-durability tools/weapons by auto-swapping and cancelling break/attack actions.
- **`DurabilityAlert`** — Audio/chat low-armor warnings for yourself and nearby friends.
- **`PearlBlockThrow`** — Throws ender pearls cleanly even when aiming at interactable blocks.
- **`ChestStealer`** — Automated container looting with randomized delay, item whitelist/blacklist, and auto-close.
- **`AutoTpAccept`** — Automatically accepts `/tpa` requests with friends-only filtering and customizable keywords.
- **`AutoEZ`** — Customizable post-kill messages with `{player}` and `{streak}` placeholders.
- **`AutoExtinguish`** — Automatically places a water bucket under your feet when on fire (outside the Nether) and scoops it back up.
- **`CoordinateProtector`** — Automatically blocks or redacts coordinate patterns in outgoing chat messages.
- **`PlayerAlarms`** — Plays an alert chime and posts a toast notification when non-friend players enter visual range.
- **`GamemodeNotifier`** — Alerts in chat and toast whenever any player on the server switches gamemode.
- **`AutoLeave`** — Automatically runs a safe command (`/hub`, `/spawn`) or disconnects when health drops low or an unknown player enters range.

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
- **`RadarHud`** — Yaw-rotated 2D minimap radar with crosshairs, border, friend/enemy coloring, and entity icons.
- **`ElytraCountHud`** — Displays total usable Elytras in inventory plus equipped Elytra durability percentage.
- **`HorseInfoHud`** — Live Speed (b/s), Jump Height (blocks), and HP display for the mount you ride or look at.

---

### ⌨️ Utility Commands
- **`.center`** — Centers your position cleanly at `x.5, z.5` on the current block.
- **`.panic`** — Instantly disables all active modules.
- **`.clear-chat` (`.cc`)** — Clears in-game chat HUD history.
- **`.auto-vclip <up|down>` (`.avclip`)** — Finds the nearest safe 2-block air pocket vertically and clips to it.
- **`.gc` (`.clean-ram`)** — Triggers JVM garbage collection and reports freed memory.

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
- Feature inspiration: [ThunderHack-Recode](https://github.com/Pan4ur/ThunderHack-Recode), [Trouser-Streak](https://github.com/etianl/Trouser-Streak), [meteor-rejects](https://github.com/AntiCope/meteor-rejects), [MeteorPlus](https://github.com/MeteorClientPlus/MeteorPlus), and [LeavesHack](https://github.com/MrBZBZ/LeavesHack)
- Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
