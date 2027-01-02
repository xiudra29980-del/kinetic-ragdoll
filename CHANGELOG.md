# Changelog

All notable changes to **Kinetic Ragdoll** are documented in this file.

## [1.7.0] - 2027-01-02 (Unified 6-Target Release: Fabric / Forge / NeoForge × 1.20.1 / 1.21.1 / 1.21.11)
### Added
- **Heavy Corpse Grab & Drag (`G` Key)**: Hold `G` to grab and drag any corpse limb or detached bone with mass-scaled physics (light bones lift & toss with Left-Click; humanoids and armored corpses scrape heavily across terrain with friction sounds and blood trails; Iron Golems resist lifting; wall-pinned corpses can be pulled free). Corpse despawn timers pause while dragging and reset cleanly upon release.
- **True Anatomical Skeleton Collapse**: Severs a skeleton's real articulated joints so its own model skull, ribcage, arms, and legs (preserving armor, Stray robes, Bogged moss, and stuck arrows) scatter apart with 7–9 extra rattling bone shards, bone dust, and cascading multi-pitch bone clatter audio. Hitting an individual fallen bone imparts impulse strictly to that single bone.
- **Live & Corpse Surface Wound Decals**: Melee slashes and arrow impacts project pixel-art wound marks flush onto struck limb faces (strictly clamped within thin arms/legs with zero overhang), transferring seamlessly from living mobs onto ragdolls on death—including blood-tinted slashes & punctures on fleshy mobs, pale chipped bone cracks on skeletons, and dark metallic gouges on Iron Golems.
- **Lava Sparks, Fire & Viscous Sinking**: Corpses entering lava burst with lava sparks, flames, and smoke, ignite (also inheriting burning state from mobs killed on fire), and sink slowly through thick molten lava; entering water extinguishes burning corpses immediately with steam.
- **Weighted Sweeping Edge / Knockback / Crit / Axe / Mace Launch**: Mass-resisted, low-arc Source-style heavy strike launches with capped angular velocity.
- **Spider Belly-Up Death Curl**: Dead spiders flip cleanly onto their back and curl all 8 legs into an organic fanned posture.
- **Unified Stonecutter Single-Source Architecture**: Consolidated all 6 targets (`1.20.1-fabric`, `1.20.1-forge`, `1.21.1-fabric`, `1.21.1-neoforge`, `1.21.11-fabric`, `1.21.11-neoforge`) into a single codebase verified by 32 JUnit physics & geometry tests per target.

### Fixed
- **Pig Table-Stand Fix**: Added dedicated `RigArchetype.PIG` detection (fixing rotated `QuadrupedModel` torso classification) and stubby-leg lateral collapse so dead pigs reliably flop onto their flank instead of freezing upright on 4 legs.

## [1.6.0] - 2026-12-30 (Fabric / Forge / NeoForge × 1.20.1 / 1.21.1 / 1.21.11)
### Added
- **Forge 1.20.1 & NeoForge 1.21.1 / 1.21.11 Ports**: Full multi-loader support alongside Fabric `1.20.1`, `1.21.1`, and `1.21.11` with 100% physics parity.
- **GTA IV-Style Active Dying Stagger**: Configurable chance for mortally wounded humanoids to stumble backward while clutching their wound before collapsing limp.
- **Half-Life 2 Arrow Wall-Pinning**: Lethal or post-mortem arrow shots near vertical walls pin the struck limb/head/torso onto the wall face until bashed free or the wall block is broken.

### Fixed
- **Unified Zero-Bounce XPBD Contact & Joint Seam Resolver**: Eliminated mid-collapse floor seam pops and sealed bent hip cracks across all versions without mutating physical joint trajectories.

## [1.5.2+1.21.11] - 2026-12-25
### Fixed
- **Restored `1.5.0` Soft Physics Globally + Pillager-Only Arm Clipping Fix**: Reverted `RagdollJoint` and `ModelRigExtractor` back to `v1.5.0+1.21.11`'s soft live-pose joint behavior for all mobs, scoping the neutral-pose shoulder reference + `0.18 rad` inward arm limit strictly to `Pillager` `ARM` joints (`entity instanceof Pillager`) so every other mob keeps its full organic softness while Pillager crossbow-aim arms never clip into the torso.

## [1.5.1+1.21.11] - 2026-12-25
### Fixed
- **Pillager Crossbow-Aim Arm Torso Clipping**: Ported the anatomical neutral-pose joint reference frame to `1.21.11` (`RagdollJoint` & `ModelRigExtractor.collectNeutralModelMats`) so hard angular limits are always measured against neutral standing pose rather than inward crossbow-aiming/bow/attack death poses, and tightened inward shoulder adduction (`0.18 rad`) so arms never clip straight through the torso back while keeping `1.21.11`'s soft physics and knockback feel intact.

## [1.5.0+1.21.11] - 2026-12-25
### Added
- **Vanilla-Style Combat Fluid Blood & Ground Spatters**: Upgraded kinetic combat hits to spray restrained, vanilla-styled ballistic fluid droplets (`FALLING_WATER` grayscale sprite tinted per species) that leave small surface-clipped pixel blood spatters on landing blocks (`BloodSpatter`, fading after ~22–28s, capped at 96, controlled via the existing `K` blood settings).
- **Exact Arrow-Hit Blood Mist**: Raycasts projectile hits against the target's bounding box to emit crisp, localized blood mist and droplets right at the entry/exit point—even on lethal one-shot arrows and rapid fire.
- **Airborne Gib Blood Trails**: High-velocity severed limbs and organic/slime gib chunks now shed restrained fluid blood droplet trails along their flight trajectory.
- **Block-Edge Vertical Wall-Drip Blood Trickles (`BloodWallDripClipper`)**: Ground blood pools overflowing exposed ledges or stair rims now slowly creep down vertical block faces with pixel-art rivulet textures, stopping cleanly at lower steps and occasionally dripping from overhanging bottoms.

### Fixed
- **Instant Partial-Floor Wakeup**: Sleeping corpses now snapshot every supporting floor collider box per limb and wake on the very next frame if *any* supporting block is removed (propagating strictly upward through resting stacks).

## [1.4.2] - 2026-12-23
### Added
- **Multi-Corpse OBB Stacking (`CorpsePileSolver`)**: Added lockstep XPBD OBB-vs-OBB collision resolution and inter-corpse friction across all active ragdolls, enabling fallen corpses to stack and drape naturally over each other instead of merging flat on the ground, while cleanly waking upper corpses if lower bodies are knocked away or despawn.

## [1.4.1] - 2026-12-23
### Fixed & Improved
- **Balanced Humanoid Hip Constraints (Anti-Split Fix)**: Tuned biped outward leg abduction (`±0.32 rad` ~18° per leg), inward adduction (`0.10 rad`), axial twist (`±0.24 rad`), and hard angular stop compliance (`1.2e-5f`) with relaxed natural ligament stiffness (`0.75f`), plus ordered capsule self-collision before joint projection so legs relax and splay naturally without doing wide splits.
- **Heavy Plate Armor Impact Acoustics**: Classified equipped armor across all four slots (`PLATE`, `CHAIN`, `LEATHER`) and layered resonant heavy breastplate thuds, steel clanks, and cascading secondary greave/gauntlet rattles when armored corpses hit the ground or tumble down stairs.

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
