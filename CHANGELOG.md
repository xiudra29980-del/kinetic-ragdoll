# Changelog

All notable changes to **Kinetic Ragdoll** are documented in this file.

## [1.5.0+1.20.1] - 2026-12-25
### Added
- **Vanilla-Style Combat Fluid Blood & Ground Spatters**: Upgraded kinetic combat hits to spray restrained, vanilla-styled ballistic fluid droplets (`FALLING_WATER` grayscale sprite tinted per species) that leave small surface-clipped pixel blood spatters on landing blocks (`BloodSpatter`, fading after ~22–28s, capped at 96, controlled via the existing `K` blood settings).
- **Exact Arrow-Hit Blood Mist**: Raycasts projectile hits against the target's bounding box to emit crisp, localized blood mist and droplets right at the entry/exit point—even on lethal one-shot arrows and rapid fire.
- **Airborne Gib Blood Trails**: High-velocity severed limbs and organic/slime gib chunks now shed restrained fluid blood droplet trails along their flight trajectory.
- **Block-Edge Vertical Wall-Drip Blood Trickles (`BloodWallDripClipper`)**: Ground blood pools overflowing exposed ledges or stair rims now slowly creep down vertical block faces with pixel-art rivulet textures, stopping cleanly at lower steps and occasionally dripping from overhanging bottoms.
- **Local Player Melee Attack Fallback**: Records local swing intent in `MinecraftClientMixin` so rapid follow-up kills during Minecraft's `invulnerableTime` window (when the server skips damage/knockback packets) still carry accurate knockback direction and impulse.

### Fixed
- **Instant Partial-Floor Wakeup**: Sleeping corpses now snapshot every supporting floor collider box per limb and wake on the very next frame if *any* supporting block is removed (propagating strictly upward through resting stacks).
- **Eliminated Post-Death Zombie Twitching & Split Conflicts**: Automatically ignores self-collision between coupled biped legs using `LimbSpreadConstraint`, re-balances joint limit and spread compliance against floor contacts, and flips single-corpse solver order so resting corpses stay calm without losing anti-split protection.
- **Grounded Melee Weight & Ballistic Arrow Split**: Eliminated double-stacked melee launch impulses and airborne backflips (especially on tall Pillagers) with per-impulse angular velocity caps and residual momentum math, while giving arrows/projectiles a crisp separate knockback curve strong enough to blast targets down stairs.
- **Biped Rear Hip Hyperextension**: Tightened backward hip extension (`maxSwingX = +0.16 rad`) while preserving natural forward flexion (`-1.42 rad`) so prone zombies never poke their upper leg edges through the torso back.

## [1.4.3+1.20.1] - 2026-12-24
### Added
- **Minecraft 1.20.1 (Fabric) Port**: Full feature parity with v1.4.3 including 6-DOF articulated physics, pelvic anti-split constraints, OBB multi-corpse stacking, water buoyancy & sinking, live stuck arrows, weapon disarming, GTA IV blood mist & clipped pools, Half-Life 1 species-accurate gibbing, layered impact/plate-armor audio, and the in-game `K` / Mod Menu settings UI (adapted for Java 17 & `1.20.1` rendering/entity APIs).

### Fixed
- **1.20.1 Knockback Motion Packet Scaling & Bounds Guard**: Fixed `ClientboundSetEntityMotionPacket` `1/8000` velocity unit decoding on `1.20.1` and added finite/bounds guards in `RagdollSimulation` and `MinecraftWorldCollider` to prevent extreme-impulse render thread stalls.

## [1.4.0] - 2026-12-23
### Added
- **In-Game Settings Screen (`RagdollConfigScreen`)**: Added a full vanilla-styled scrollable configuration screen with section headers, presets, live sliders, toggles, Reset Defaults, and Clear All Corpses—accessible anytime via **`K`** hotkey (configurable in Controls), **`/ragdoll`** / **`/ragdoll menu`**, or **Mod Menu**'s Config button (Mod Menu remains optional).
- **Upgraded Water Floating, Splashes & Density Physics**:
  - Added multi-block water column & bubble-column fluid probing (`MinecraftWorldCollider.sampleFluid`) and Archimedian surface equilibrium (`waterBuoyancyScale`) so normal corpses, severed limbs, and wooden/meat props float semi-submerged right at the waterline with gentle wave bobbing and drift with river currents, while dense **Iron Golems** and metal props sink naturally to the riverbed.
  - Added water-entry splash sounds (`GENERIC_SPLASH` / `PLAYER_SPLASH_HIGH_SPEED`), surface splash/bubble particles, floating wake ripples, and subtle dissolving underwater blood dispersion.

## [1.3.0] - 2026-12-23
### Added
- **Species-Accurate Gibbing (`GibProfile`)**: Replaced generic meat drops with species-specific chunks—Creepers shatter into Creeper heads, TNT, redstone, and gunpowder (no meat/blood); Slimes/Magma Cubes burst into slime blocks/balls or magma blocks/cream/blaze powder; Zombies & Undead drop only rotten flesh and bones; Villagers and farm animals drop matching meat cuts; plus custom fragments for Warden, Spiders, and Ender mobs.
- **Cinematic Explosion Blood Mist**: Close-range explosion gibbing on fleshy mobs spawns two billowing crimson vapor layers alongside dense liquid droplet sprays synced with blast smoke expansion and fadeout.
- **Layered Source-Engine Impact & Rolling Audio**: Separated torso core impacts (`PACKED_MUD_FALL` + `PLAYER_BIG_FALL` + armor rattle) from positional secondary limb slaps (`PLAYER_SMALL_FALL` + `PACKED_MUD_HIT`), plus metallic, skeletal, and slime surface impact variants.
- **Full Localization & Licensing**: Added `en_us.json` and `zh_cn.json` translations for `/ragdoll` command feedback and Mod Menu metadata; unified project license under `GPL-3.0-only` attributed to **Xiudra**.

### Fixed
- **Slime & Magma Cube Corpse Black-Box Jitter**: Unified facial cubes (`right_eye`, `left_eye`, `mouth`) and cube slices into the single core jelly rigid body with outer shell bounds compensation so cubes no longer detach and jitter on death.
- **Trident False Arrow Sticking**: Excluded `ThrownTrident` (`extends AbstractArrow`) from live & corpse stuck-arrow tracking.

## [1.2.1] - 2026-12-22
- Live arrow sticking onto living mob limbs with exact bone-pose transfer onto ragdoll corpses and severed limbs.
- Suppressed vanilla dying red-tilt frame and entity shadow on close-range instant explosion gibbing.

## [1.2.0] - 2026-12-22
- Combat hit blood mist & droplets on living mobs; 80% chance held-weapon disarming with drop deduplication.
- Toggleable Half-Life style gibbing (explosion proximity + melee bashing), spider leg cluster anti-jitter sleep/mass tuning, and corpse/severed-limb arrow attachment.

## [1.1.0] - 2026-12-22
- GTA IV-inspired blood mist & droplet particles and surface-clipped spreading ground blood pools with realistic per-species fluid colors.

## [1.0.0] - 2026-12-22
- Initial release: custom OBB-AABB + swing-twist articulated physics engine, Euphoria initial muscle tone, stair/slab/water response, presets, and `/ragdoll` command suite.
