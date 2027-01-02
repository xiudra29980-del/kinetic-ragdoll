# Kinetic Ragdoll

**Client-side articulated ragdoll physics mod for Minecraft Java Edition `1.20.1`, `1.21.1`, and `1.21.11` across Fabric, Forge, and NeoForge.**

Kinetic Ragdoll replaces rigid vanilla mob death animations with weighted, physically simulated corpses inspired by classic Source-Engine and GTA IV Euphoria ragdoll systems—complete with dying muscle tone and active dying stagger, anatomical swing-twist joint limits, surface-aware friction, water floating and molten lava sinking, heavy corpse grab & drag, anatomical skeleton collapse, live-to-corpse stuck arrows and HL2 wall-pinning, surface-projected wound decals, held-weapon disarming, layered armor/bone impact acoustics, and toggleable Half-Life style gibbing.

> **Copyright (C) 2026–2027 Xiudra**  
> Licensed under the **GNU General Public License v3.0 (`GPL-3.0-only`)**. See [LICENSE](LICENSE) for the full license text.

---

## Supported Platforms (Single Unified Codebase)

All 6 targets are built from a single unified [Stonecutter](https://stonecutter.kikugie.dev/) source tree (`main` branch):

| Minecraft Version | Mod Loader | Dependencies | Java |
| :--- | :--- | :--- | :--- |
| **`1.20.1`** | **Fabric** | Fabric API (required), Mod Menu (optional) | Java `17+` |
| **`1.20.1`** | **Forge** (`47.4+`) | None (built-in Config Screen button) | Java `17+` |
| **`1.21.1`** | **Fabric** | Fabric API (required), Mod Menu (optional) | Java `21+` |
| **`1.21.1`** | **NeoForge** (`21.1+`) | None (built-in Config Screen button) | Java `21+` |
| **`1.21.11`** | **Fabric** | Fabric API (required), Mod Menu (optional) | Java `21+` |
| **`1.21.11`** | **NeoForge** (`21.11+`) | None (built-in Config Screen button) | Java `21+` |

* **Environment**: Pure **Client-Side** (works in Singleplayer and on any Vanilla / modded Multiplayer server without needing to be installed on the server).

---

## Core Features

* **Weighted 6-DOF Articulated Physics & Active Dying Stagger (No "Noodle" Ragdolls)**
  * Multi-part OBB rigid bodies connected via asymmetric swing-twist joint limits (`HEAD`, `CORE`, `ARM`, `LEG`, etc.) extracted directly from each entity's live `EntityModel` pose at the moment of death.
  * Decaying initial muscle tension + optional **GTA IV-style Active Dying Stagger** (wounded humanoids briefly stumble backward trying to keep balance while clutching the struck wound before collapsing).
  * **Species-Specific Anatomy**: Dead spiders flip belly-up and curl all 8 legs into an organic fanned cradle; pigs topple cleanly onto their flank instead of freezing upright on 4 stubby legs; slimes keep unified gel-body integrity.
* **Heavy Corpse Grab & Drag (`G` Key, Rebindable)**
  * Hold **`G`** while aiming at any limb or fallen bone to grab and drag with mass-scaled force, and **Left-Click** while dragging to heave/throw forward.
  * Light detached bones lift cleanly; humanoids and armored knights drag heavily across terrain with friction sounds and smeared blood trails; ~700 kg Iron Golems resist lifting; wall-pinned corpses can be pulled free.
  * Corpse despawn timers pause completely while dragging and reset fresh upon release.
* **True Anatomical Skeleton Collapse**
  * Severs a skeleton's real articulated joints so its own model skull, ribcage, arms, and legs (preserving worn armor, Stray robes, Bogged moss, and stuck arrows) scatter apart alongside 7–9 extra rattling bone shards, bone dust, and multi-pitched cascading bone clatter audio.
  * Striking a single fallen bone imparts impulse strictly to that bone alone.
* **Terrain Collisions, Multi-Corpse Pile Stacking, Water & Lava**
  * Collides accurately against blocks, stairs, slabs, fences, and ledges; breaking *any* supporting block beneath a sleeping corpse wakes it immediately.
  * **Multi-Corpse OBB-OBB Stacking**: Fallen mobs pile up physically on top of each other instead of clipping flat.
  * **Water & Molten Lava Physics**: Normal corpses splash and float semi-submerged with river currents while dense Iron Golems sink; dropping into **lava** bursts with lava sparks, ignites the corpse, and sinks it slowly through viscous molten rock (extinguishing with steam if moved into water).
* **Locational Momentum, Weighted Heavy Strikes, Live Arrows, HL2 Wall-Pinning & Wound Decals**
  * **Weighted Heavy Weapon Launch**: Reads `Sweeping Edge`, `Knockback`, sprint/crit strikes, axes, and `1.21+` `Mace` smashes to apply low-arc, mass-resisted ballistic launches with capped spin.
  * **Live & Corpse Stuck Arrows + HL2 Wall-Pinning**: Arrows stick into living mob limbs, persist seamlessly onto the ragdoll upon death, and pin corpses to nearby vertical walls like Half-Life 2's crossbow.
  * **Live & Corpse Surface Wound Decals**: Melee slashes and arrow hits project pixel-art wound decals flush onto the struck limb face (clamped strictly inside thin arms/legs with zero overhang), transferring seamlessly from live mobs onto corpses—featuring species-tinted blood slashes/punctures, pale **bone cracks** on skeletons, and dark **metallic gouges** on Iron Golems.
  * **Weapon Disarming**: Armed mobs drop held weapons as tumbling 6-DOF rigid props (`80%` default chance, deduplicated against server item drops).
* **Toggleable Blood Pools, Wall Drips & Species-Accurate Half-Life Gibbing**
  * Restraint-focused vanilla pixel-art combat fluid droplets, cliff-clipped ground blood pools, and vertical ledge wall-drip trickles with per-species fluid palettes.
  * Close-range explosions and repeated melee corpse-bashing shatter bodies into species-accurate pieces (Creeper heads/TNT/redstone, skeleton bones, zombie rotten flesh, farm cuts, slime gel, etc.).
* **Layered Weight & Armor Acoustics + Live In-Game GUI (`K` Key)**
  * Distinct torso slams, secondary limb slaps, cascading bone clatter, and heavy riveted plate-armor crashes.
  * Press **`K`** (rebindable), run **`/ragdoll`**, or use the Mod Menu / Forge / NeoForge **Config** button to tune every feature live in-game.

---

## Controls & Commands

* **`K`** (default): Open Kinetic Ragdoll graphical settings menu
* **Hold `G`** (default): Grab & drag corpse limb / bone (**Left-Click** while holding to heave)
* **`/ragdoll`**: Open settings menu or run subcommands (`toggle`, `preset`, `lifetime`, `impulse`, `blood`, `gib`, `disarm`, `arrows`, `clear`, `reload`), persisted to `.minecraft/config/kinetic_ragdoll.json`.

---

## Building & Testing All 6 Targets from Source

```bash
# Compile, remap/reobf, and run all 32 JUnit physics & geometry tests across all 6 targets
./gradlew buildAll --no-daemon
```

All 6 playable JARs are collected into `build/libs/`:
* `kinetic-ragdoll-<version>+1.20.1.jar` (Fabric 1.20.1)
* `kinetic-ragdoll-<version>+1.20.1-forge.jar` (Forge 1.20.1)
* `kinetic-ragdoll-<version>+1.21.1.jar` (Fabric 1.21.1)
* `kinetic-ragdoll-<version>+1.21.1-neoforge.jar` (NeoForge 1.21.1)
* `kinetic-ragdoll-<version>+1.21.11.jar` (Fabric 1.21.11)
* `kinetic-ragdoll-<version>+1.21.11-neoforge.jar` (NeoForge 1.21.11)

---

## Documentation & License

* 中文详尽使用手册：[USER_GUIDE.md](USER_GUIDE.md)
* 版本更新日志：[CHANGELOG.md](CHANGELOG.md)
* Licensed under **GPL-3.0-only** ([LICENSE](LICENSE)). Modified versions or forks distributed publicly must remain open-source under GPLv3 and retain attribution to **Xiudra**.
