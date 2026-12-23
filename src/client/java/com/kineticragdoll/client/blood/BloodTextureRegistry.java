package com.kineticragdoll.client.blood;

import com.kineticragdoll.KineticRagdollMod;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * Generates Minecraft pixel-art organic blood puddle textures (24x24 NEAREST filtered)
 * using multi-lobe metaballs so ground pools feel native to Minecraft's block aesthetic.
 */
public final class BloodTextureRegistry {
	private static final int VARIANT_COUNT = 4;
	private static final int TEX_SIZE = 24;
	private static final Identifier[] IDS = new Identifier[VARIANT_COUNT];
	private static boolean initialized;

	private BloodTextureRegistry() {
	}

	public static Identifier getPoolTexture(int variant) {
		ensureInitialized();
		return IDS[Math.floorMod(variant, VARIANT_COUNT)];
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
			DynamicTexture tex = new DynamicTexture(() -> label, img);
			mc.getTextureManager().register(id, tex);
		}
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
					img.setPixel(px, py, 0);
					continue;
				}

				// Deeper pooled center, slight wet meniscus near rim
				float rimFactor = Math.min(1.0f, (v - 0.96f) / 1.4f);
				float lum = 0.95f - 0.25f * rimFactor + (rng.nextFloat() - 0.5f) * 0.07f;
				int c = Math.max(110, Math.min(255, Math.round(lum * 255.0f)));
				float alpha = v > 1.25f ? 0.93f : 0.76f;
				int a = Math.round(alpha * 255.0f);
				img.setPixel(px, py, ARGB.color(a, c, c, c));
			}
		}

		return img;
	}
}
