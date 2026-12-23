# Kinetic Ragdoll

**Client-side articulated ragdoll physics mod for Minecraft Java Edition `1.21.11` (`main` branch) & `1.21.1` ([`mc/1.21.1` branch](https://github.com/xiudra29980-del/kinetic-ragdoll/tree/mc/1.21.1)) — Fabric.**

Kinetic Ragdoll replaces rigid vanilla mob death animations with weighted, physically simulated corpses inspired by classic Source-Engine and Euphoria ragdoll systems—complete with initial dying muscle tone, anatomical joint limits, surface-aware friction and water buoyancy, layered impact audio, toggleable blood mist & ground pools, live and corpse arrow sticking, held-weapon disarming, and species-accurate Half-Life style gibbing.

> **Copyright (C) 2026 Xiudra**  
> Licensed under the **GNU General Public License v3.0 (`GPL-3.0-only`)**. See [LICENSE](LICENSE) for the full license text.

---

## Core Features

* **Articulated Rigid-Body Ragdolls (No "Noodle" Physics)**
  * Multi-part OBB rigid bodies connected via swing-twist joint limits (`HEAD`, `CORE`, `ARM`, `LEG`) extracted directly from each entity's live `EntityModel` pose at death.
  * Preserves momentum, headshots/locational knockback torque, and explosion blast impulse while retaining decaying initial muscle tension before settling naturally.
* **True World Collisions, Water Floating & Buoyancy**
  * Collides cleanly against full blocks, stairs, slabs, fences, ledges, and water; removing blocks beneath a sleeping corpse wakes it up.
  * Surface-dependent friction (ice slides much farther than stone or dirt).
  * **Water Physics**: Falling into water triggers splashes, bubbles, and impact sounds; normal corpses float semi-submerged right at the waterline with gentle wave bobbing and drift downstream along currents and bubble columns, while dense Iron Golems sink heavily to the riverbed.
* **In-Game Visual Settings Menu (No Commands Required)**
  * Press **`K`** (rebindable in Controls), type **`/ragdoll`** / **`/ragdoll menu`**, or click the Config button inside **Mod Menu** (optional) to adjust every physics parameter, preset, blood intensity, gib rule, and interaction live with sliders and toggles.
* **Weighted Impact & Rolling Audio**
  * Layered heavy torso slams and positional secondary limb slaps upon landing or rolling down stairs, plus distinct audio for metallic mobs (`IronGolem`), skeletons, slimes, and armored corpses.
* **Corpse Interaction & Disarming**
  * Push lighter corpses aside when walking past, melee-strike individual limbs on the ground, or toss resting corpses with explosions.
  * Armed mobs have an `80%` default chance to drop their held weapons as tumbling rigid props (automatically deduplicated against real server item drops).
* **Live & Corpse Arrow Sticking**
  * Arrows (regular, tipped, and spectral arrows—*excluding tridents*) stick into live mob limbs at the hit vector and seamlessly transfer onto the ragdoll corpse and severed limbs after death.
* **Toggleable Blood Effects & Species-Accurate Gibbing**
  * **GTA IV-inspired mist & spreading blood pools**: combat spray, fatal burst, and ground pools that clip cleanly to block edges and stairs. Realistic per-mob colors by default (bloodless skeletons/golems, custom hues for arthropods/slimes/ender/warden).
  * **Explosion & melee-bash gibbing (`gibEnabled`)**: close-range blasts trigger billowing war-movie crimson fog + droplets (for fleshy mobs) and burst corpses into species-accurate pieces:
    * **Creepers**: Creeper head, `TNT`, `Redstone`, `Gunpowder` + green severed limbs (no meat/blood)
    * **Slimes / Magma Cubes**: `Slime Block` / `Slime Ball` or `Magma Block` / `Magma Cream` / `Blaze Powder`
    * **Zombies & Undead**: `Rotten Flesh` + `Bone` only
    * **Animals & Villagers**: matching cuts (`Beef`, `Porkchop`, `Mutton`, `Chicken` + `Feather`, `Bone`)
    * **Skeletons / Wither Skeletons**: skulls, scattered bones & bone-meal dust
    * **Iron Golems / Warden / Spiders / Ender**: `Iron Ingot` + `Carved Pumpkin`, `Sculk` + `Echo Shard`, `Spider Eye` + `String`, `Ender Pearl`

---

## Requirements

* **Minecraft**: `1.21.11` (`main` branch) or `1.21.1` (`mc/1.21.1` branch)
* **Mod Loader**: Fabric Loader `>=0.18.0` (`1.21.11`) / `>=0.16.0` (`1.21.1`)
* **Dependencies**: Fabric API (`>=0.141.1` for `1.21.11` / `>=0.102.0` for `1.21.1`)
* **Java**: Java `21+`
* **Environment**: Client-side only (works in Singleplayer and any Vanilla / Fabric Multiplayer server).

---

## In-Game Commands (`/ragdoll`)

All settings persist to `.minecraft/config/kinetic_ragdoll.json`.

* **In-Game Config GUI**: Press **`K`**, run `/ragdoll` (no args), or use **Mod Menu**'s Config button (Mod Menu is optional).

| Command | Description |
| :--- | :--- |
| `/ragdoll` / `/ragdoll menu` | Open the graphical settings screen |
| `/ragdoll toggle` | Enable / disable ragdoll physics |
| `/ragdoll preset <gta4_source\|gta4_euphoria\|source_heavy\|cinematic>` | Switch physics presets |
| `/ragdoll lifetime <2..300>` | Corpse despawn lifetime in seconds (`25` default) |
| `/ragdoll impulse <0.2..4.0>` | Knockback / bash impulse multiplier (`1.15` default) |
| `/ragdoll blood on \| off` | Toggle blood mist droplets and ground pools |
| `/ragdoll blood combat on \| off` | Toggle live combat hit spray |
| `/ragdoll blood intensity <0.1..3.0>` | Particle intensity multiplier (`1.0` default) |
| `/ragdoll blood colors <realistic\|red>` | Per-species fluid colors or classic crimson |
| `/ragdoll gib on \| off` | Toggle Half-Life style gibbing & severed limbs |
| `/ragdoll disarm on \| off` | Toggle held-weapon disarm physics on death |
| `/ragdoll arrows on \| off` | Toggle live & corpse stuck arrows |
| `/ragdoll clear` | Immediately clear all active corpses, props, and pools |
| `/ragdoll reload` | Hot-reload `.minecraft/config/kinetic_ragdoll.json` |

---

## Building from Source

```bash
./gradlew build
```

Built JARs appear under `build/libs/`, and JUnit physics tests run automatically via `./gradlew test`.

---

## Documentation

* 中文详尽使用手册：请查看 [USER_GUIDE.md](USER_GUIDE.md)
* 发布与版权待办清单：请查看 [PUBLISH_COPY.md](PUBLISH_COPY.md)
* 版本更新日志：请查看 [CHANGELOG.md](CHANGELOG.md)

## License

This project is licensed under **GPL-3.0-only** ([LICENSE](LICENSE)). Any modified versions or forks distributed publicly must also remain open-source under GPLv3 and retain original attribution to **Xiudra**.
