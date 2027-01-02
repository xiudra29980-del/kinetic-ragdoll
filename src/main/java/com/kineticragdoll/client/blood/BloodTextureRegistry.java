package com.kineticragdoll.client.blood;

import com.kineticragdoll.KineticRagdollMod;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
//? if >=1.21.11 {
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
//?} else {
/*import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
*///?}

/**
 * Generates Minecraft pixel-art organic blood puddle textures (24x24 NEAREST filtered)
 * using multi-lobe metaballs so ground pools feel native to Minecraft's block aesthetic.
 */
public final class BloodTextureRegistry {
	private static final int VARIANT_COUNT = 4;
	private static final int SPATTER_VARIANT_COUNT = 4;
	private static final int WALL_DRIP_VARIANT_COUNT = 3;
	private static final int WOUND_SLASH_VARIANTS = 3;
	private static final int WOUND_PUNCTURE_VARIANTS = 2;
	private static final int WOUND_BONE_VARIANTS = 3;
	private static final int WOUND_METAL_VARIANTS = 3;
	private static final int TEX_SIZE = 24;
	private static final int SPATTER_TEX_SIZE = 12;
	private static final int WALL_DRIP_W = 16;
	private static final int WALL_DRIP_H = 32;
	private static final int WOUND_TEX_SIZE = 16;
	private static final int PUNCTURE_TEX_SIZE = 12;
	//? if >=1.21.11 {
	private static final Identifier[] IDS = new Identifier[VARIANT_COUNT];
	private static final Identifier[] SPATTER_IDS = new Identifier[SPATTER_VARIANT_COUNT];
	private static final Identifier[] WALL_DRIP_IDS = new Identifier[WALL_DRIP_VARIANT_COUNT];
	private static final Identifier[] WOUND_SLASH_IDS = new Identifier[WOUND_SLASH_VARIANTS];
	private static final Identifier[] WOUND_PUNCTURE_IDS = new Identifier[WOUND_PUNCTURE_VARIANTS];
	private static final Identifier[] WOUND_BONE_IDS = new Identifier[WOUND_BONE_VARIANTS];
	private static final Identifier[] WOUND_METAL_IDS = new Identifier[WOUND_METAL_VARIANTS];
	private static boolean initialized;

	private BloodTextureRegistry() {
	}

	public static Identifier getPoolTexture(int variant) {
		ensureInitialized();
		return IDS[Math.floorMod(variant, VARIANT_COUNT)];
	}

	public static Identifier getSpatterTexture(int variant) {
		ensureInitialized();
		return SPATTER_IDS[Math.floorMod(variant, SPATTER_VARIANT_COUNT)];
	}

	public static Identifier getWallDripTexture(int variant) {
		ensureInitialized();
		return WALL_DRIP_IDS[Math.floorMod(variant, WALL_DRIP_VARIANT_COUNT)];
	}

	public static Identifier getWoundSlashTexture(int variant) {
		ensureInitialized();
		return WOUND_SLASH_IDS[Math.floorMod(variant, WOUND_SLASH_VARIANTS)];
	}

	public static Identifier getWoundPunctureTexture(int variant) {
		ensureInitialized();
		return WOUND_PUNCTURE_IDS[Math.floorMod(variant, WOUND_PUNCTURE_VARIANTS)];
	}

	public static Identifier getBoneCrackTexture(int variant) {
		ensureInitialized();
		return WOUND_BONE_IDS[Math.floorMod(variant, WOUND_BONE_VARIANTS)];
	}

	public static Identifier getMetalScratchTexture(int variant) {
		ensureInitialized();
		return WOUND_METAL_IDS[Math.floorMod(variant, WOUND_METAL_VARIANTS)];
	}

	private static void ensureInitialized() {
		if (initialized) {
			return;
		}
		initialized = true;
		Minecraft mc = Minecraft.getInstance();
		for (int v = 0; v < VARIANT_COUNT; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/blood_pool_" + v);
			IDS[v] = id;
			NativeImage img = generatePuddleImage(10_000L + v * 7919L);
			String label = "kinetic_ragdoll_blood_pool_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < SPATTER_VARIANT_COUNT; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/blood_spatter_" + v);
			SPATTER_IDS[v] = id;
			NativeImage img = generateSpatterImage(40_000L + v * 6151L);
			String label = "kinetic_ragdoll_blood_spatter_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < WALL_DRIP_VARIANT_COUNT; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/blood_wall_drip_" + v);
			WALL_DRIP_IDS[v] = id;
			NativeImage img = generateWallDripImage(80_000L + v * 9377L);
			String label = "kinetic_ragdoll_blood_wall_drip_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < WOUND_SLASH_VARIANTS; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/wound_slash_" + v);
			WOUND_SLASH_IDS[v] = id;
			NativeImage img = generateWoundSlashImage(120_000L + v * 4999L, v);
			String label = "kinetic_ragdoll_wound_slash_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < WOUND_PUNCTURE_VARIANTS; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/wound_puncture_" + v);
			WOUND_PUNCTURE_IDS[v] = id;
			NativeImage img = generateWoundPunctureImage(150_000L + v * 5233L);
			String label = "kinetic_ragdoll_wound_puncture_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < WOUND_BONE_VARIANTS; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/wound_bone_crack_" + v);
			WOUND_BONE_IDS[v] = id;
			NativeImage img = generateBoneCrackImage(180_000L + v * 6827L, v);
			String label = "kinetic_ragdoll_wound_bone_crack_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
		for (int v = 0; v < WOUND_METAL_VARIANTS; v++) {
			Identifier id = KineticRagdollMod.id("dynamic/wound_metal_scratch_" + v);
			WOUND_METAL_IDS[v] = id;
			NativeImage img = generateMetalScratchImage(210_000L + v * 7351L, v);
			String label = "kinetic_ragdoll_wound_metal_scratch_" + v;
			mc.getTextureManager().register(id, new DynamicTexture(() -> label, img));
		}
	}
	//?} else {
	/*private static final ResourceLocation[] IDS = new ResourceLocation[VARIANT_COUNT];
	private static final ResourceLocation[] SPATTER_IDS = new ResourceLocation[SPATTER_VARIANT_COUNT];
	private static final ResourceLocation[] WALL_DRIP_IDS = new ResourceLocation[WALL_DRIP_VARIANT_COUNT];
	private static final ResourceLocation[] WOUND_SLASH_IDS = new ResourceLocation[WOUND_SLASH_VARIANTS];
	private static final ResourceLocation[] WOUND_PUNCTURE_IDS = new ResourceLocation[WOUND_PUNCTURE_VARIANTS];
	private static final ResourceLocation[] WOUND_BONE_IDS = new ResourceLocation[WOUND_BONE_VARIANTS];
	private static final ResourceLocation[] WOUND_METAL_IDS = new ResourceLocation[WOUND_METAL_VARIANTS];
	private static boolean initialized;

	private BloodTextureRegistry() {
	}

	public static ResourceLocation getPoolTexture(int variant) {
		ensureInitialized();
		return IDS[Math.floorMod(variant, VARIANT_COUNT)];
	}

	public static ResourceLocation getSpatterTexture(int variant) {
		ensureInitialized();
		return SPATTER_IDS[Math.floorMod(variant, SPATTER_VARIANT_COUNT)];
	}

	public static ResourceLocation getWallDripTexture(int variant) {
		ensureInitialized();
		return WALL_DRIP_IDS[Math.floorMod(variant, WALL_DRIP_VARIANT_COUNT)];
	}

	public static ResourceLocation getWoundSlashTexture(int variant) {
		ensureInitialized();
		return WOUND_SLASH_IDS[Math.floorMod(variant, WOUND_SLASH_VARIANTS)];
	}

	public static ResourceLocation getWoundPunctureTexture(int variant) {
		ensureInitialized();
		return WOUND_PUNCTURE_IDS[Math.floorMod(variant, WOUND_PUNCTURE_VARIANTS)];
	}

	public static ResourceLocation getBoneCrackTexture(int variant) {
		ensureInitialized();
		return WOUND_BONE_IDS[Math.floorMod(variant, WOUND_BONE_VARIANTS)];
	}

	public static ResourceLocation getMetalScratchTexture(int variant) {
		ensureInitialized();
		return WOUND_METAL_IDS[Math.floorMod(variant, WOUND_METAL_VARIANTS)];
	}

	private static void ensureInitialized() {
		if (initialized) {
			return;
		}
		initialized = true;
		Minecraft mc = Minecraft.getInstance();
		for (int v = 0; v < VARIANT_COUNT; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/blood_pool_" + v);
			IDS[v] = id;
			NativeImage img = generatePuddleImage(10_000L + v * 7919L);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < SPATTER_VARIANT_COUNT; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/blood_spatter_" + v);
			SPATTER_IDS[v] = id;
			NativeImage img = generateSpatterImage(40_000L + v * 6151L);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < WALL_DRIP_VARIANT_COUNT; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/blood_wall_drip_" + v);
			WALL_DRIP_IDS[v] = id;
			NativeImage img = generateWallDripImage(80_000L + v * 9377L);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < WOUND_SLASH_VARIANTS; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/wound_slash_" + v);
			WOUND_SLASH_IDS[v] = id;
			NativeImage img = generateWoundSlashImage(120_000L + v * 4999L, v);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < WOUND_PUNCTURE_VARIANTS; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/wound_puncture_" + v);
			WOUND_PUNCTURE_IDS[v] = id;
			NativeImage img = generateWoundPunctureImage(150_000L + v * 5233L);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < WOUND_BONE_VARIANTS; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/wound_bone_crack_" + v);
			WOUND_BONE_IDS[v] = id;
			NativeImage img = generateBoneCrackImage(180_000L + v * 6827L, v);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
		for (int v = 0; v < WOUND_METAL_VARIANTS; v++) {
			ResourceLocation id = KineticRagdollMod.id("dynamic/wound_metal_scratch_" + v);
			WOUND_METAL_IDS[v] = id;
			NativeImage img = generateMetalScratchImage(210_000L + v * 7351L, v);
			mc.getTextureManager().register(id, new DynamicTexture(img));
		}
	}
	*///?}

	private static void setClearPixel(NativeImage img, int x, int y) {
		//? if >=1.21.11 {
		img.setPixel(x, y, 0);
		//?} else {
		/*img.setPixelRGBA(x, y, 0);
		*///?}
	}

	private static void setGrayPixel(NativeImage img, int x, int y, int a, int c) {
		//? if >=1.21.11 {
		img.setPixel(x, y, ARGB.color(a, c, c, c));
		//?} else {
		/*img.setPixelRGBA(x, y, FastColor.ABGR32.color(a, c, c, c));
		*///?}
	}

	private static void setRgbaPixel(NativeImage img, int x, int y, int a, int r, int g, int b) {
		//? if >=1.21.11 {
		img.setPixel(x, y, ARGB.color(a, r, g, b));
		//?} else {
		/*img.setPixelRGBA(x, y, FastColor.ABGR32.color(a, b, g, r));
		*///?}
	}

	private static NativeImage generatePuddleImage(long seed) {
		NativeImage img = new NativeImage(TEX_SIZE, TEX_SIZE, true);
		Random rng = new Random(seed);

		// Build 5 overlapping organic lobes in normalized [-1, 1] space
		int lobeCount = 5;
		float[] lx = new float[lobeCount];
		float[] lz = new float[lobeCount];
		float[] lr = new float[lobeCount];
		lx[0] = 0.0f;
		lz[0] = 0.0f;
		lr[0] = 0.54f;
		for (int i = 1; i < lobeCount; i++) {
			double ang = (Math.PI * 2.0 * (i - 1)) / (lobeCount - 1) + (rng.nextDouble() - 0.5) * 0.7;
			float dist = 0.24f + rng.nextFloat() * 0.22f;
			lx[i] = (float) Math.cos(ang) * dist;
			lz[i] = (float) Math.sin(ang) * dist;
			lr[i] = 0.30f + rng.nextFloat() * 0.16f;
		}

		// Tiny satellite droplets around main pool
		int dropCount = 3;
		float[] dx = new float[dropCount];
		float[] dz = new float[dropCount];
		for (int i = 0; i < dropCount; i++) {
			double ang = rng.nextDouble() * Math.PI * 2.0;
			float dist = 0.72f + rng.nextFloat() * 0.14f;
			dx[i] = (float) Math.cos(ang) * dist;
			dz[i] = (float) Math.sin(ang) * dist;
		}

		for (int py = 0; py < TEX_SIZE; py++) {
			for (int px = 0; px < TEX_SIZE; px++) {
				float nx = ((px + 0.5f) / TEX_SIZE) * 2.0f - 1.0f;
				float nz = ((py + 0.5f) / TEX_SIZE) * 2.0f - 1.0f;

				float field = 0.0f;
				for (int i = 0; i < lobeCount; i++) {
					float ddx = nx - lx[i];
					float ddz = nz - lz[i];
					float dSq = ddx * ddx + ddz * ddz + 0.008f;
					field += (lr[i] * lr[i]) / dSq;
				}
				for (int i = 0; i < dropCount; i++) {
					float ddx = nx - dx[i];
					float ddz = nz - dz[i];
					float dSq = ddx * ddx + ddz * ddz + 0.005f;
					field += (0.095f * 0.095f) / dSq;
				}

				// Pixel-art dithered edge noise
				float jitter = (rng.nextFloat() - 0.5f) * 0.14f;
				float v = field + jitter;
				if (v < 0.96f) {
					setClearPixel(img, px, py);
					continue;
				}

				// Deeper pooled center, slight wet meniscus near rim
				float rimFactor = Math.min(1.0f, (v - 0.96f) / 1.4f);
				float lum = 0.95f - 0.25f * rimFactor + (rng.nextFloat() - 0.5f) * 0.07f;
				int c = Math.max(110, Math.min(255, Math.round(lum * 255.0f)));
				float alpha = v > 1.25f ? 0.93f : 0.76f;
				int a = Math.round(alpha * 255.0f);
				setGrayPixel(img, px, py, a, c);
			}
		}

		return img;
	}

	private static NativeImage generateSpatterImage(long seed) {
		NativeImage img = new NativeImage(SPATTER_TEX_SIZE, SPATTER_TEX_SIZE, true);
		Random rng = new Random(seed);

		float cx = 5.5f + (rng.nextFloat() - 0.5f) * 1.2f;
		float cy = 5.5f + (rng.nextFloat() - 0.5f) * 1.2f;
		float mainR = 2.6f + rng.nextFloat() * 0.9f;

		int satCount = 1 + rng.nextInt(2);
		float[] sx = new float[satCount];
		float[] sy = new float[satCount];
		for (int i = 0; i < satCount; i++) {
			double ang = rng.nextDouble() * Math.PI * 2.0;
			float dist = 4.0f + rng.nextFloat() * 1.1f;
			sx[i] = Math.max(1.0f, Math.min(SPATTER_TEX_SIZE - 2.0f, cx + (float) Math.cos(ang) * dist));
			sy[i] = Math.max(1.0f, Math.min(SPATTER_TEX_SIZE - 2.0f, cy + (float) Math.sin(ang) * dist));
		}

		for (int py = 0; py < SPATTER_TEX_SIZE; py++) {
			for (int px = 0; px < SPATTER_TEX_SIZE; px++) {
				float dx = px + 0.5f - cx;
				float dy = py + 0.5f - cy;
				float dSq = dx * dx + dy * dy;
				float thresh = mainR * mainR * (0.85f + rng.nextFloat() * 0.30f);
				boolean hitMain = dSq <= thresh;
				boolean hitSat = false;
				if (!hitMain) {
					for (int i = 0; i < satCount; i++) {
						float sdx = px + 0.5f - sx[i];
						float sdy = py + 0.5f - sy[i];
						if (sdx * sdx + sdy * sdy <= 0.72f) {
							hitSat = true;
							break;
						}
					}
				}
				if (!hitMain && !hitSat) {
					setClearPixel(img, px, py);
					continue;
				}
				float centerFactor = hitMain ? Math.max(0.0f, 1.0f - (float) Math.sqrt(dSq) / mainR) : 0.3f;
				float lum = 0.92f - 0.24f * centerFactor + (rng.nextFloat() - 0.5f) * 0.08f;
				int c = Math.max(118, Math.min(255, Math.round(lum * 255.0f)));
				int a = Math.round((hitMain ? 0.92f : 0.80f) * 255.0f);
				setGrayPixel(img, px, py, a, c);
			}
		}
		return img;
	}

	private static NativeImage generateWallDripImage(long seed) {
		NativeImage img = new NativeImage(WALL_DRIP_W, WALL_DRIP_H, true);
		Random rng = new Random(seed);

		for (int py = 0; py < WALL_DRIP_H; py++) {
			for (int px = 0; px < WALL_DRIP_W; px++) {
				setClearPixel(img, px, py);
			}
		}

		for (int px = 1; px < WALL_DRIP_W - 1; px++) {
			int depth = 1 + (rng.nextFloat() < 0.7f ? 1 : 0) + (rng.nextFloat() < 0.28f ? 1 : 0);
			for (int py = 0; py < depth; py++) {
				float lum = 0.86f - py * 0.06f + (rng.nextFloat() - 0.5f) * 0.08f;
				int c = Math.max(120, Math.min(255, Math.round(lum * 255.0f)));
				setGrayPixel(img, px, py, 235, c);
			}
		}

		int streakCount = 3 + (rng.nextBoolean() ? 1 : 0);
		for (int s = 0; s < streakCount; s++) {
			int baseSlot = Math.round(((s + 0.5f) * WALL_DRIP_W) / streakCount);
			int cx = Math.max(1, Math.min(WALL_DRIP_W - 2, baseSlot + rng.nextInt(3) - 1));
			int len = (s == 1 || (streakCount == 4 && s == 2))
				? (24 + rng.nextInt(7))
				: (11 + rng.nextInt(12));
			len = Math.min(WALL_DRIP_H - 2, len);
			int halfW = (len > 20 && rng.nextFloat() < 0.6f) ? 1 : 0;

			for (int py = 1; py <= len; py++) {
				boolean isBulb = py >= len - 2;
				int w = isBulb ? 1 : (py < 4 ? Math.max(halfW, 1) : halfW);
				for (int ox = -w; ox <= w; ox++) {
					int px = cx + ox;
					if (px < 0 || px >= WALL_DRIP_W) {
						continue;
					}
					if (isBulb && py == len && ox != 0) {
						continue;
					}
					float centerShade = ox == 0 ? 0.78f : 0.94f;
					float lum = (isBulb ? centerShade - 0.06f : centerShade) + (rng.nextFloat() - 0.5f) * 0.07f;
					int c = Math.max(110, Math.min(255, Math.round(lum * 255.0f)));
					int a = (ox != 0 && !isBulb && rng.nextFloat() < 0.25f) ? 185 : 232;
					setGrayPixel(img, px, py, a, c);
				}
			}
		}

		return img;
	}

	/**
	 * Pixel-art diagonal blade slash gash (tinted at render time by BloodProfile):
	 * deep dark central cut flanked by softer crimson/ichor seepage pixels.
	 */
	private static NativeImage generateWoundSlashImage(long seed, int variant) {
		NativeImage img = new NativeImage(WOUND_TEX_SIZE, WOUND_TEX_SIZE, true);
		Random rng = new Random(seed);
		for (int y = 0; y < WOUND_TEX_SIZE; y++) {
			for (int x = 0; x < WOUND_TEX_SIZE; x++) {
				setClearPixel(img, x, y);
			}
		}

		float slope = switch (variant % 3) {
			case 0 -> 0.85f;
			case 1 -> 0.58f;
			default -> 1.15f;
		};
		float curve = (variant == 1 ? 0.10f : -0.08f);
		float halfLen = 6.2f;

		for (int py = 1; py < WOUND_TEX_SIZE - 1; py++) {
			for (int px = 1; px < WOUND_TEX_SIZE - 1; px++) {
				float nx = px + 0.5f - 8.0f;
				float ny = py + 0.5f - 8.0f;
				float along = (nx + ny * slope) / (float) Math.sqrt(1.0f + slope * slope);
				float perp = (ny - nx * slope) / (float) Math.sqrt(1.0f + slope * slope) - curve * along * along * 0.25f;
				float absAlong = Math.abs(along);
				if (absAlong > halfLen) {
					continue;
				}
				float taper = 1.0f - (absAlong / halfLen) * (absAlong / halfLen);
				float coreWidth = 0.55f + 0.72f * taper;
				float haloWidth = 1.25f + 1.35f * taper;
				float absPerp = Math.abs(perp);

				if (absPerp <= coreWidth) {
					int c = 72 + rng.nextInt(38);
					setGrayPixel(img, px, py, 244, c);
				} else if (absPerp <= haloWidth && rng.nextFloat() < (0.85f - 0.35f * (absPerp / haloWidth))) {
					int c = 175 + rng.nextInt(65);
					int a = 155 + rng.nextInt(68);
					setGrayPixel(img, px, py, a, c);
				}
			}
		}
		// 2 tiny 1px seepage flecks alongside the slash
		for (int i = 0; i < 2; i++) {
			int fx = 4 + rng.nextInt(8);
			int fy = 4 + rng.nextInt(8);
			if (rng.nextFloat() < 0.75f) {
				setGrayPixel(img, fx, fy, 170, 195 + rng.nextInt(45));
			}
		}
		return img;
	}

	/**
	 * Tight pixel-art arrow entry puncture hole + blood halo around the shaft.
	 */
	private static NativeImage generateWoundPunctureImage(long seed) {
		NativeImage img = new NativeImage(PUNCTURE_TEX_SIZE, PUNCTURE_TEX_SIZE, true);
		Random rng = new Random(seed);
		for (int py = 0; py < PUNCTURE_TEX_SIZE; py++) {
			for (int px = 0; px < PUNCTURE_TEX_SIZE; px++) {
				float dx = px + 0.5f - 6.0f;
				float dy = py + 0.5f - 6.0f;
				float dist = (float) Math.sqrt(dx * dx + dy * dy);
				if (dist <= 1.35f) {
					setGrayPixel(img, px, py, 248, 56 + rng.nextInt(26));
				} else if (dist <= 3.15f + (rng.nextFloat() - 0.5f) * 1.15f) {
					float t = (dist - 1.2f) / 2.2f;
					int c = Math.max(120, Math.min(238, Math.round(145 + t * 82 + (rng.nextFloat() - 0.5f) * 28)));
					int a = Math.max(120, Math.min(230, Math.round((1.0f - t * 0.45f) * 225)));
					setGrayPixel(img, px, py, a, c);
				} else {
					setClearPixel(img, px, py);
				}
			}
		}
		return img;
	}

	/**
	 * Pale bone fracture crack for Skeletons: crisp light chipped-bone edge highlighting
	 * a jagged dark hairline fissure so cracks read cleanly on both white & wither bones.
	 */
	private static NativeImage generateBoneCrackImage(long seed, int variant) {
		NativeImage img = new NativeImage(WOUND_TEX_SIZE, WOUND_TEX_SIZE, true);
		Random rng = new Random(seed);
		for (int y = 0; y < WOUND_TEX_SIZE; y++) {
			for (int x = 0; x < WOUND_TEX_SIZE; x++) {
				setClearPixel(img, x, y);
			}
		}

		// Main jagged fracture spine across the 16x16 patch
		int x = 3;
		int y = variant == 1 ? 5 : 3;
		int steps = 10;
		int[] pathX = new int[steps];
		int[] pathY = new int[steps];
		for (int i = 0; i < steps; i++) {
			pathX[i] = Math.max(2, Math.min(13, x));
			pathY[i] = Math.max(2, Math.min(13, y));
			x += 1;
			if (i % 2 == 0 || rng.nextFloat() < 0.62f) {
				y += (variant == 2 && i > 5) ? -1 : 1;
			}
		}

		// Draw light pale chipped-bone border first, then dark hairline fracture on top
		for (int i = 0; i < steps; i++) {
			int cx = pathX[i];
			int cy = pathY[i];
			for (int oy = -1; oy <= 1; oy++) {
				for (int ox = -1; ox <= 1; ox++) {
					if (ox == 0 && oy == 0) {
						continue;
					}
					int nx = cx + ox;
					int ny = cy + oy;
					if (nx >= 1 && nx < 15 && ny >= 1 && ny < 15 && (Math.abs(ox) + Math.abs(oy) == 1) && rng.nextFloat() < 0.72f) {
						int shade = 228 + rng.nextInt(24);
						setRgbaPixel(img, nx, ny, 210, shade, shade - 4, shade - 14);
					}
				}
			}
		}
		// Side fork crack for authentic bone fracture look
		int forkX = pathX[4];
		int forkY = pathY[4];
		for (int f = 1; f <= 3; f++) {
			int fx = Math.max(2, Math.min(13, forkX + (variant == 0 ? 0 : f)));
			int fy = Math.max(2, Math.min(13, forkY - f));
			setRgbaPixel(img, Math.min(14, fx + 1), fy, 195, 236, 232, 220);
			setRgbaPixel(img, fx, fy, 225, 68, 66, 60);
		}
		for (int i = 0; i < steps; i++) {
			int dark = 48 + rng.nextInt(24);
			setRgbaPixel(img, pathX[i], pathY[i], 238, dark, dark - 2, dark - 5);
		}
		return img;
	}

	/**
	 * Dark metallic steel gouge / blade scratch for Iron Golems:
	 * deep dark gunmetal groove with a crisp bright scraped-iron bevel rim.
	 */
	private static NativeImage generateMetalScratchImage(long seed, int variant) {
		NativeImage img = new NativeImage(WOUND_TEX_SIZE, WOUND_TEX_SIZE, true);
		Random rng = new Random(seed);
		for (int y = 0; y < WOUND_TEX_SIZE; y++) {
			for (int x = 0; x < WOUND_TEX_SIZE; x++) {
				setClearPixel(img, x, y);
			}
		}

		float slope = switch (variant % 3) {
			case 0 -> 0.75f;
			case 1 -> 0.35f;
			default -> 1.10f;
		};
		float halfLen = 6.4f;
		for (int py = 1; py < WOUND_TEX_SIZE - 1; py++) {
			for (int px = 1; px < WOUND_TEX_SIZE - 1; px++) {
				float nx = px + 0.5f - 8.0f;
				float ny = py + 0.5f - 8.0f;
				float along = (nx + ny * slope) / (float) Math.sqrt(1.0f + slope * slope);
				float perp = (ny - nx * slope) / (float) Math.sqrt(1.0f + slope * slope);
				float absAlong = Math.abs(along);
				if (absAlong > halfLen) {
					continue;
				}
				float taper = 1.0f - (absAlong / halfLen) * (absAlong / halfLen);
				float grooveHalf = 0.45f + 0.55f * taper;
				if (Math.abs(perp) <= grooveHalf) {
					// Deep dark gunmetal gouge
					int g = 34 + rng.nextInt(24);
					setRgbaPixel(img, px, py, 244, g, g + 3, g + 8);
				} else if (perp > grooveHalf && perp <= grooveHalf + 1.05f && rng.nextFloat() < 0.78f) {
					// Bright scraped-iron bevel highlight along one rim
					int s = 172 + rng.nextInt(38);
					setRgbaPixel(img, px, py, 190, s, s + 4, s + 8);
				} else if (perp < -grooveHalf && perp >= -(grooveHalf + 0.90f) && rng.nextFloat() < 0.55f) {
					// Subtle dark oxidized dent shadow on opposite rim
					int d = 66 + rng.nextInt(22);
					setRgbaPixel(img, px, py, 175, d, d + 2, d + 5);
				}
			}
		}
		return img;
	}
}
