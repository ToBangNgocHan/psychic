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
| **`Rotations` *(LiquidBounce-style)*** | Global **GCD mouse-sensitivity quantization**, **Linear/Sigmoid** smooth rotation turn-speed curves, and **Strict/Silent Movement Correction** (rotates WASD inputs to match server yaw while keeping camera-relative movement). |
| **`ConfigManager` & AutoConfig** | Unified single `config.json` storage (with standalone `friends.json`), multi-source loading (profiles, local paths, URLs, clipboard), and **server-bound AutoConfig** (`*.domain.com`) on join. |
| **`CombatTracker`** | Tracks active PvP targets, per-player totem pops, kills, deaths, K/D ratio, and killstreaks across modules and HUDs. |
| **`NotificationManager`** | Event-driven toast notification queue for module toggles, kills, AutoConfig loads, and low-totem alerts. |

### ⚔️ Combat (27 modules)
**`AimAssist` *(GCD, EaseOut/Sigmoid, SmartAim)***, `AnchorAura`, `AntiBot`, **`AntiFireball`**, `AutoArmor`, `AutoCity`, `AutoEXP`, `AutoLog`, **`AutoRod`**, `AutoTotem`, `AutoTrap`, `AutoWeapon`, **`Backtrack`**, `BedAura`, `BowAimbot`, `Burrow`, **`Criticals` *(Grim, NoGround, Packet, Jump)***, `CrystalAura`, `Hitboxes`, `HoleFiller`, **`KillAura` *(Raycast, HitSelect, FailSwing, AimJitter)***, `Offhand`, `SelfTrap`, `Surround`, `Teams`, **`TimerRange`**, `TriggerBot`

### 🏃 Movement (23 modules)
`AntiVoid`, `AutoWalk`, `Blink`, `BoatFly`, `ClickTP`, `ElytraBoost`, `ElytraFly`, `EntitySpeed`, **`FakeLag`**, `FastClimb`, `Flight`, `GUIMove`, `Jesus`, **`NoFall` *(Blink, NoGround, Packet, Place)***, `NoSlow`, `SafeWalk`, **`Scaffold` *(Eagle, SameY, Telly, SprintMode)***, `Sneak`, **`Speed` *(GrimCollide, LegitHop, Strafe, Vanilla)***, `Spider`, `Sprint`, `Step`, **`Velocity` *(AttackReduce, Delay, Chance)***

### 🛠️ Player (21 modules)
`AirPlace`, `AntiAFK`, `AntiHunger`, **`AutoClicker` *(Gaussian/Butterfly CPS)***, `AutoEat`, `AutoFish`, `AutoGap`, `AutoMend`, `AutoReplenish`, `AutoRespawn`, `AutoTool`, `ChestSwap`, `FakePlayer`, `FastUse`, **`InventoryCleaner`**, `MiddleClickExtra`, `NameProtect`, `NoRotate`, `Portals`, `Reach`, `SpeedMine`

### 🎨 Render (24 modules)
`BetterTab`, `BetterTooltips`, `BlockESP`, `BlockSelection`, `Breadcrumbs`, `BreakIndicators`, `CameraTweaks`, `Chams`, `ESP`, `Freecam`, `FreeLook`, `Fullbright`, `HandView`, `HoleESP`, `LogoutSpots`, `Nametags`, `NoRender`, `StorageESP`, `TimeChanger`, `Tracers`, `Trajectories`, `WeatherChanger`, `Xray`, `Zoom`

### 🌍 World (11 modules)
`Ambience`, `AutoFarm`, `AutoSign`, `BuildHeight`, `Collisions`, `NoGhostBlocks`, `Nuker`, `PacketMine`, `StashFinder`, `Timer`, `VeinMiner`

### 🧩 Misc (11 modules)
`AntiPacketKick`, `AutoEZ`, `AutoReconnect`, `AutoTpAccept`, `BetterChat`, **`ChestStealer` *(TitleCheck, Nearest/Random, SkipTrash)***, `InventoryTweaks`, `Notifier`, `PacketCanceller`, `ServerSpoof`, `Spam`

### 📊 HUD Elements (13 elements)
**`ActiveModulesHud` *(Wave Gradient, Slide Animation, Accent Bar)***, `ArmorHud`, `CombatHud`, `CompassHud`, `HoleHud`, `InventoryHud`, `ItemHud`, `LagNotifierHud`, `MeteorTextHud`, `NotificationsHud`, `PotionTimersHud`, `TargetHud`, `WatermarkHud`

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
- `.config copy` / `.config paste` — Copy or paste unified config JSON via clipboard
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
- Licensed under the **GNU General Public License v3.0** — see [LICENSE](LICENSE) for details.
