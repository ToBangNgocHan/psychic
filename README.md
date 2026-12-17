<div align="center">

# 🔮 Psychic

**A streamlined Fabric utility client for Minecraft `26.2` (Java `25`)**  
*Built on a clean Meteor architecture focused on core Combat, Movement, Player, Render, World, Misc, HUD, and Command features.*

[![Minecraft](https://img.shields.io/badge/Minecraft-26.2-62B47A?style=for-the-badge&logo=minecraft&logoColor=white)](https://minecraft.net)
[![Java](https://img.shields.io/badge/Java-25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)](https://adoptium.net)
[![Loader](https://img.shields.io/badge/Loader-Fabric-DBD0B4?style=for-the-badge)](https://fabricmc.net)
[![License](https://img.shields.io/badge/License-GPL--3.0-875FFF?style=for-the-badge)](LICENSE)

</div>

---

## ✨ Core Features

### 🧠 Core Systems
| System | Description |
| :--- | :--- |
| **`Rotations` *(LiquidBounce-style)*** | Global **GCD mouse-sensitivity quantization**, **Linear/Sigmoid** smooth rotation curves, **Smooth Return** back to camera, subtle **Micro-Noise**, and **Strict/Silent Movement Correction** (defaults tuned for closet play). |
| **`ConfigManager` & Share Codes** | Unified single `config.json` storage (with standalone `friends.json`), compact **GZIP+Base64 Share Codes** (`PSYCHIC1:...` profiles & `PSYCHICM1:...` single modules), multi-source loading (profiles, local paths, URLs, clipboard), and **server-bound AutoConfig** (`*.domain.com`) on join. |
| **`PerformanceBudget` & `BlockClusterGeometry`** | Global per-tick nanosecond work budget (`TickWorkBudget`) + greedy-merged cluster faces & outer edges for `BlockESP`. |
| **`ScreenPostProcessor`** | Full-screen post-processing pipeline for `ColorGrading`, `MotionBlur`, and halo/sheen `GlowESP`. |
| **`WebhookService`** | Async, rate-limited Discord webhook embed alerts integrated with `StashFinder` and `Notifier`. |
| **`TickJitter`** | Shared triangular-distributed tick-delay jitter & human inventory timing helper for closet combat modules. |
| **`CombatTracker`** | Tracks active PvP targets, per-player totem pops, kills, deaths, K/D ratio, and killstreaks across modules and HUDs. |
| **`NotificationManager`** | Event-driven toast notification queue for module toggles, kills, AutoConfig loads, and low-totem alerts. |

### ⚔️ Combat (35 modules)
`Aim`, `Anchor`, `Anti Bot`, `Armor`, `Aura`, `Auto Web`, `Backtrack`, `Beds`, `Bow Aim`, `Burrow`, `City`, `Crits`, `Crystal`, `Crystal Opt`, `Fireball`, `Friend Guard`, `Hitbox`, `Hole Anchor`, `Hole Fill`, `Key Throw`, `Log`, `Mace`, `Offhand`, `Rod`, `Self Trap`, `Shield Break`, `Surround`, `Teams`, `Timer Range`, `Totem`, `Trap`, `Trigger`, `W Tap`, `Weapon`, `Xp`

### 🏃 Movement (28 modules)
`Air Stuck`, `Anti Void`, `Blink`, `Boat Fly`, `Click Tp`, `Climb`, `E Boost`, `Elytra`, `Fake Lag`, `Fly`, `Gui Move`, `Jesus`, `Mount`, `No Fall`, `No Jump Delay`, `No Slow`, `Parkour`, `Safe Walk`, `Scaffold`, `Sneak`, `Speed`, `Spider`, `Sprint`, `Step`, `Tick Shift`, `Trident Boost`, `Velocity`, `Walk`

### 🛠️ Player (26 modules)
`Air Place`, `Anti Afk`, `Anti Trap`, `Chest Swap`, `Chorus Ctrl`, `Clicker`, `Eat`, `Elytra Swap`, `Fake Player`, `Fast Use`, `Fish`, `Gap`, `Inv Clean`, `Mend`, `Mid Click`, `Multi Task`, `Nick`, `No Hunger`, `No Rotate`, `Portals`, `Reach`, `Refill`, `Respawn`, `Speed Mine`, `Tool`, `X Carry`

### 🎨 Render (39 modules)
`Block Esp`, `Borders`, `Boss Stack`, `Break Esp`, `Bright`, `Camera`, `Chams`, `Color Grading`, `Crosshair`, `Esp`, `Free Look`, `Freecam`, `Hand View`, `Hit Particles`, `Hitmarkers`, `Hole Esp`, `Jump Circles`, `Logouts`, `Low Health`, `Mob Owner`, `Motion Blur`, `Nametags`, `New Chunks`, `No Render`, `Pearl Trajectory`, `Range Circle`, `Selection`, `Storage`, `Tab`, `Target Esp`, `Time`, `Tooltips`, `Tracers`, `Trails`, `Trajectories`, `Waypoints`, `Weather`, `Xray`, `Zoom`

### 🌍 World (11 modules)
`Ambience`, `Collisions`, `Farm`, `Height`, `No Ghost`, `Nuker`, `Packet Mine`, `Sign`, `Stashes`, `Timer`, `Vein Mine`

### 🧩 Misc (16 modules)
`Anti Kick`, `Armor Alert`, `Auto Ez`, `Borderless`, `Chat`, `Coord Logger`, `Discord Rpc`, `Inv Tweaks`, `Lag Reducer`, `No Packet`, `Notifier`, `Reconnect`, `Spam`, `Spoof`, `Stealer`, `Tp Accept`

### 📊 HUD Elements (20 elements)
**`ActiveModulesHud` *(Wave Gradient, Slide Animation, Accent Bar)***, `ArmorHud`, `BindListHud`, `CombatHud`, `CompassHud`, `CooldownTrayHud`, `DubCounterHud`, `EntityListHud`, `HoleHud`, `InventoryHud`, `ItemHud`, `KeystrokesHud`, `LagNotifierHud`, `MeteorTextHud`, `NotificationsHud`, `NowPlayingHud`, `PotionTimersHud`, `RadarHud`, `TargetHud`, `WatermarkHud`

### ⌨️ Commands (22 commands)
`.bind`, `.binds`, `.center`, `.clear-chat`, `.commands`, `.config` (`.cfg`), `.disconnect`, `.drop`, `.fake-player`, `.friends`, `.hclip`, `.help`, `.modules`, `.panic`, `.peek`, `.reload`, `.reset`, `.say`, `.server`, `.settings`, `.toggle`, `.vclip`

---

## ⚙️ Config Storage

All client settings (`config`, `modules`, `hud`, `gui`) are stored in a **single JSON file**, while friends remain separate so loading external configs never overwrites your friend list:

- `psychic/config.json` — Unified client config (settings, modules, HUD, GUI theme/layout)
- `psychic/configs/<name>.json` — Saved config profiles
- `psychic/friends.json` — Standalone friends list

Load or save configs from any source using `.config` (or the **Config** tab in GUI):
- `.config save [name]` — Save to `config.json` or `configs/<name>.json`
- `.config load <profile | file-path | https://url | clipboard>` — Load config from profile, local file, remote URL, or clipboard
- `.config legit` — Apply one-click **Legit / Closet** preset across all core modules (also available as **Legit Preset** in the Config tab)
- `.config copy` / `.config paste` — Copy or paste unified config JSON or compact share codes via clipboard
- `.config share` / `.config import <code>` — Generate or import compact `PSYCHIC1:...` / `PSYCHICM1:...` share codes
- `.config module-copy <module>` / `.config module-paste [module]` — Share individual module settings via compact codes
- `.config bind [server] <profile | url>` / `.config unbind [server]` / `.config bindings` — Auto-load bound configs when joining matching servers (supports wildcards like `*.hypixel.net`)
- `.config list` / `.config delete <name>` / `.config path`

---

## 🧩 Mod Compatibility

Built-in compatibility mixins are preserved for **Sodium**, **Lithium**, **Indigo**, **Iris**, and **ModMenu**.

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

The compiled Fabric mod JAR will be output to `build/libs/`. Drop the built `.jar` file into your Minecraft `26.2` `mods/` folder alongside **Fabric Loader**.

---

## 📄 Credits & License

- Base architecture: [Meteor Client](https://github.com/MeteorDevelopment/meteor-client)
- Inspired by: [LiquidBounce](https://github.com/CCBlueX/LiquidBounce) (GCD rotations, Silent Movement Correction, Backtrack, FakeLag, TimerRange, AntiFireball, AutoRod, InventoryCleaner, KillAura Raycast/HitSelect/FailSwing, AimAssist GCD/Curves, Criticals Grim/NoGround, Velocity AttackReduce/Delay, NoFall Blink/NoGround, Scaffold Eagle/SameY/Telly, Speed GrimCollide/LegitHop, smart ChestStealer, humanized CPS clicker, Wave ArrayList HUD, server AutoConfig)
- Adapted & inspired by: [Anubis Client](https://github.com/4ldenz/Anubis-client) (GPL-3.0-only — `TickJitter`, `TickWorkBudget`/`PerformanceBudget`, `BlockClusterGeometry`, compact profile/module share codes, `AutoTotem` DoubleHand/HoverTotem, `CrystalAura` LootGuard, `FriendGuard`, `KeyThrow`, `MaceSmash`, `ShieldBreaker`, `WTap`, `CrystalOptimizer`, `NoJumpDelay`, `TridentBoost`, `AirStuck`, `BoatFly` VehicleAntiKick/Noclip, `AntiTrap`, `ElytraSwap`, `AutoTool` LegitAutoTool humanization, `HitParticles`, `PearlTrajectory`, `TargetESP`, `ColorGrading` & `MotionBlur` shaders, animated halo/sheen ESP, `DiscordPresence`, `NowPlayingHud`, `CooldownTrayHud`, `RadarHud`, `BorderlessFullscreen`, `WebhookService`)
- Inspired by: RusherHack (`HoleAnchor`, `AutoWeb`, `TickShift`, `Parkour`, `ChorusControl`, `MultiTask`, `XCarry`, `BossStack`, `MobOwner`, `Chams` Normal/Fill/Glint/Wireframe/Rainbow & category filters, `ESP` CSGO/Shader Fill Patterns/RainbowGradient/Outline Fade/ItemNames/Light/Tunnels, `AntiHunger` Packet/SprintOnly & combat/interact/liquid guards, `ElytraFly` Control/Firework/Takeoff Descending+Timer/AutoRedeploy/PauseInLiquids, `AutoLog` Elytra/Firework/Totem/Armor/Void/Destination triggers, `AutoEat` finish-eating/smart-swap/emergency-gapple, `AutoFish` sound backup/rod refill/timeout/anti-AFK, `AutoReplenish` durability & mid-flight Elytra swap, `AutoFarm` tall crops/melons/cocoa/berries/bonemeal/auto-till, `AutoWalk` highway yaw lock/hazard avoidance/auto-jump, `HoleESP` CityESP/VoidESP, `BreakIndicators` Grow/Shrink/Percent, `LogoutSpots` timers/tracers, `Waypoints` DeathWaypoints/Box/Tracer, `Hitmarkers`, `RangeCircle`, `NewChunks`, `ChunkBorders`, `ArmorAlert`, `CoordLogger`, `LagReducer`, `KeystrokesHud`, `BindListHud`, `EntityListHud`, `DubCounterHud`)
- Adapted & inspired by: [Lambda Client](https://github.com/lambda-client/lambda) (GPL-3.0 — `ElytraFly` `GrimControl` mode, `GrimFireworkBox` rocket boost, `Bounce` smart pitch, and High-Speed Chunked GPU `BlockESP` with persistent per-chunk GPU buffers, palette section skipping, cross-chunk greedy meshing, single-pass batched rendering, and natural block coloring)
- Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
