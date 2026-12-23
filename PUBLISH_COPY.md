# Kinetic Ragdoll 发布操作与主页文案指南（Modrinth & CurseForge）

本文档为你整理好公开上架 **Modrinth**、**CurseForge** 与 **GitHub** 时所需的所有可直接复制的英文主页文案、标签建议、合规勾选指南与个人操作清单。

---

## 一、上传前你的最后 4 件手动准备

1. **真实游戏内截图 & 非 AI 项目图标（`icon.png`）**
   * 进入 Minecraft `1.21.11`（Fabric）实际测试截取 3~5 张清晰截图，建议覆盖：
     1. 僵尸 / 灾厄村民沿楼梯或悬崖边滚落的布娃娃姿态；
     2. 爆炸箭/苦力怕炸碎生物时的战争电影血雾 + 苦力怕炸出 TNT/苦力怕头颅；
     3. 弓箭实时插在活着怪物与倒地尸体上的效果 + 地上慢慢扩开且不悬空的血泊；
     4. 武器脱手翻滚落地的画面。
   * **制作 `icon.png`（必须非 AI！）**：用上面截到的一张帅气截图裁成 `512×512` 方形（可用 Photoshop / Figma / macOS 预览+Pixelmator 等加上 **Kinetic Ragdoll** 标题字），然后直接覆盖替换工程里的：
     `src/main/resources/assets/kinetic_ragdoll/icon.png`
     再重新执行 `./gradlew build` 打进新的 `.jar`。
   * > **为什么不能用 AI 图标？** Modrinth 明文规定禁止任何生成式 AI 制作的图标、Banner 与画廊展示图，违规会被审核拒审或下架。

2. **GitHub 源代码托管（建议先做，履行 GPLv3 并补全源码链接）**
   * 本项目已经为你初始化好本地 Git 仓库，且按你选的 **`GPL-3.0-only`** 清理好了全部模板文件。
   * 你只需要在 GitHub 网页新建一个名为 `kinetic-ragdoll` 的仓库，把本地仓库推送上去（建议公开，方便玩家查看源码证明安全，同时享受 GPLv3 强传染保护，也能做作者版权时间线存证）。
   * 获得 GitHub 地址（例如 `https://github.com/<你的GitHub用户名>/kinetic-ragdoll`）后，可以填进 [fabric.mod.json](src/main/resources/fabric.mod.json) 的 `"contact"`（`"homepage"`, `"sources"`, `"issues"`）里。

3. **Modrinth 后台创建项目建议设置**
   * **Name**：`Kinetic Ragdoll`
   * **URL Slug**：`kinetic-ragdoll`
   * **Summary（一句话简介，需精炼吸引人）**：  
     `Heavy articulated ragdoll physics for NPCs, with toggleable blood mist, spreading pools, live arrow sticking, weapon disarming, and species-accurate gibbing.`
   * **License**：`GPL-3.0-only`（GNU General Public License v3.0 only）
   * **Categories**：`Game Mechanics`、`Decoration` / `Cosmetic`（或 `Mobs`）
   * **Environments**：
     * Client-side：`Required`
     * Server-side：`Unsupported`（纯粹在客户端运行，玩家进原版/第三方多人服务器也能直接生效）
   * **Dependencies**：加入 Modrinth 官方 `Fabric API`（设为 `Required`）
   * **Content Disclosures（内容披露勾选建议）**：
     * Contains ads / referral links：不勾（纯正清净）
     * **AI disclosure（如实披露）**：根据 Modrinth 2026 规则，如果核心代码或文案是在 AI 辅助下编写，建议**如实勾选 AI-assisted code / writing disclosure**，但在实际发布前务必亲自进行全面真机测试并确认每张图片都是**非 AI 实机截图**。

4. **CurseForge 后台创建项目建议设置**
   * **Name**：`Kinetic Ragdoll`（注意标题中不要写 `Minecraft`、`Mod`、`GTA4`、`Half-Life`）
   * **License**：`GNU General Public License version 3 (GPLv3)`
   * **Categories**：`Cosmetic`、`Mobs`、`Armor, Tools, and Weapons`（可选 `Addons` 否，保持核心类别准确）
   * **Game Version / Mod Loader**：`1.21.11` / `Fabric`
   * **Relations**：`Fabric API` -> `Required Dependency`
   * **注意事项**：必须免费发布（CurseForge 严禁付费墙），且必须在 Gallery 中上传至少 1 张真实游戏截图；不要对 `.jar` 进行任何代码混淆。

---

## 二、Modrinth / CurseForge 英文主页正文模板（可直接复制粘贴）

```markdown
# Kinetic Ragdoll

**Kinetic Ragdoll** replaces rigid vanilla mob death animations with a custom, weight-driven articulated physics engine—bringing crunchy impacts, realistic ragdoll collapses, and interactive corpses to Minecraft Java `1.21.11` (Fabric) on the **client side**.

---

## ✨ Key Features

### 🎯 Weighted Articulated Physics (No Floppy Noodles)
* Multi-part rigid body simulation (`HEAD`, `CORE`, `ARM`, `LEG`) connected with anatomical swing-twist joint limits built dynamically from each mob's live render pose.
* **Initial Dying Muscle Tone**: Inspired by classic *Euphoria* and *Source Engine* ragdolls, corpses retain brief decaying muscular resistance (`0.65s` default) before collapsing naturally.
* **Locational Torque & Blast Impulse**: Headshots snap the head and upper torso back; sprints, falls, and explosions carry genuine momentum into tumbling collisions.
* **Real Terrain Response & Water Floating**: Corpses fold cleanly over stairs, slabs, fences, and ledges, slide farther on ice than stone, and react dynamically to water—splashing on entry, floating semi-submerged with gentle wave bobbing and river currents (while dense Iron Golems sink heavily to the bottom).

### 🎛️ In-Game Visual Settings Menu (No Commands Needed)
* Press **`K`** (rebindable in Key Binds), run **`/ragdoll`**, or click Config via optional **[Mod Menu](https://modrinth.com/mod/modmenu)** to tune presets, gravity, muscle tone, blood intensity, gibs, disarm chance, and more with live sliders.

### 🔊 Layered Impact & Rolling Audio
* Heavy torso core slams (`PACKED_MUD_FALL` + `PLAYER_BIG_FALL` + armor clinks for armored mobs) paired with distinct secondary limb-slap hits as bodies tumble down terrain.
* Custom surface audio for **Iron Golems**, **Skeletons**, and **Slimes**.

### ⚔️ Corpse Interactions, Disarming & Live Arrow Sticking
* **Weapon Disarming**: Armed mobs have an `80%` chance (configurable) to drop their held weapon as a physical tumbling prop upon death (automatically deduplicated against real server item drops).
* **Live & Corpse Arrow Sticking**: Arrows hit living mobs at their real trajectory, sway naturally with animations, and stay embedded on the exact limb of the corpse (and severed limbs!) after death. *(Tridents cleanly excluded.)*
* **Push, Melee & Re-Blast**: Walk through lighter corpses to nudge them aside, strike individual limbs with left-click, or launch resting corpses with TNT/Creeper blasts.

### 🩸 Toggleable Blood Effects & Species-Accurate Gibbing
> *Every blood, mist, and gib feature uses vanilla pixelated particles/items and can be configured or turned completely off anytime with `/ragdoll`.*

* **Combat & Death Blood Mist**: Subtle directional spray during live melee/arrow/blast hits, heavy burst on fatal hits/impacts, plus ground pools that bleed outward and clip cleanly to stairs and cliff edges. Realistic per-mob colors by default (skeletons/iron golems stay bloodless; spiders, slimes, endermen, and wardens bleed their native colors).
* **Explosion & Melee-Bash Gibbing**:
  * **War-Movie Explosion Mist**: Close-range explosive gibs on fleshy mobs release two billowing crimson haze layers synchronized with TNT/Creeper smoke.
  * **Species-Accurate Chunks**:
    * **Creepers**: Creeper head, TNT, Redstone, Gunpowder & green severed limbs (no meat/blood)
    * **Slimes & Magma Cubes**: Slime blocks/balls or magma blocks/cream/blaze powder (no red blood)
    * **Zombies & Undead**: Rotten flesh & bones only
    * **Animals & Villagers**: Matching vanilla cuts (Beef, Porkchop, Mutton, Chicken & Feathers, Bones)
    * **Skeletons / Iron Golems / Warden / Spiders / Ender**: Skulls & bone dust, iron ingots & carved pumpkins, sculk & echo shards, spider eyes & string, ender pearls

---

## 💬 Commands & Presets (`/ragdoll`)

All changes save immediately to `.minecraft/config/kinetic_ragdoll.json`:

* `/ragdoll toggle` — Toggle mod on/off
* `/ragdoll preset <gta4_source|gta4_euphoria|source_heavy|cinematic>` — Switch physics feel
* `/ragdoll blood <on|off|combat on|combat off|intensity <0.1..3.0>|colors <realistic|red>>` — Customize blood & pools
* `/ragdoll gib on|off` — Toggle Half-Life style gibbing & severed limbs
* `/ragdoll disarm on|off` — Toggle weapon disarm drops on death
* `/ragdoll arrows on|off` — Toggle live & corpse stuck arrows
* `/ragdoll lifetime <2..300>` — Adjust corpse despawn timer
* `/ragdoll impulse <0.2..4.0>` — Adjust knockback scale
* `/ragdoll clear` / `/ragdoll reload`

---

## 📦 Installation

1. Install **Fabric Loader** (`>=0.18.0`) for **Minecraft `1.21.11`**.
2. Install **Fabric API** (`>=0.141.1`).
3. Drop `kinetic-ragdoll-*.jar` into your `.minecraft/mods` folder.
4. Client-side only—works in Singleplayer and any Vanilla/Fabric multiplayer server!

---

## 📜 License & Credits

* **Author**: Xiudra
* **License**: [GNU General Public License v3.0 (`GPL-3.0-only`)](https://www.gnu.org/licenses/gpl-3.0.html) — Open-source under GPLv3; forks or modified distributions must preserve attribution to Xiudra and remain licensed under GPLv3.
* **EULA Notice**: 100% free in accordance with the Minecraft Usage Guidelines. Visual and audio effects use built-in Minecraft assets.
```
