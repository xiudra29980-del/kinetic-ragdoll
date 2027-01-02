package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.mixin.ParticleEngineAccessor;
import com.kineticragdoll.client.mixin.SingleQuadParticleAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
//? if >=1.21.11 {
import net.minecraft.client.particle.SingleQuadParticle;
//?} else {
/*import net.minecraft.client.particle.TextureSheetParticle;
*///?}
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

/**
 * Spawns GTA IV-inspired directional crimson blood mist and Minecraft-native liquid droplet
 * particle bursts without registering any server-synced particle types.
 */
public final class BloodParticleEffects {
	private BloodParticleEffects() {
	}

	public static void spawnCombatSpray(
		ClientLevel level,
		BloodProfile profile,
		Vector3f hitPoint,
		Vector3f impactDir,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite dropSprite = borrowFluidDropSprite(mc);
		RandomSource rng = level.random;
		Vector3f dir = impactDir.lengthSquared() > 1e-4f
			? new Vector3f(impactDir).normalize()
			: new Vector3f(0.0f, 0.25f, 0.0f);

		if (dropSprite != null) {
			int dropCount = Math.max(4, Math.min(10, Math.round(6 * intensity)));
			for (int i = 0; i < dropCount; i++) {
				double speed = 0.09 + rng.nextDouble() * 0.14;
				boolean leavesSpatter = rng.nextFloat() < 0.55f;
				mc.particleEngine.add(new BloodDropletParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.10,
					hitPoint.y + (rng.nextDouble() - 0.5) * 0.10,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.10,
					dir.x * speed + (rng.nextDouble() - 0.5) * 0.09,
					dir.y * speed + 0.05 + rng.nextDouble() * 0.08,
					dir.z * speed + (rng.nextDouble() - 0.5) * 0.09,
					dropSprite,
					profile.r() * 1.12f, profile.g(), profile.b(),
					0.048f + rng.nextFloat() * 0.024f,
					14 + rng.nextInt(11),
					profile,
					leavesSpatter,
					0.85f + rng.nextFloat() * 0.30f
				));
			}
		}

		if (intensity >= 0.85f) {
			TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
			if (mistSprite != null) {
				int mistCount = Math.min(2, Math.round(intensity));
				for (int i = 0; i < mistCount; i++) {
					double speed = 0.05 + rng.nextDouble() * 0.06;
					mc.particleEngine.add(new BloodMistParticle(
						level,
						hitPoint.x + (rng.nextDouble() - 0.5) * 0.08,
						hitPoint.y + (rng.nextDouble() - 0.5) * 0.08,
						hitPoint.z + (rng.nextDouble() - 0.5) * 0.08,
						dir.x * speed + (rng.nextDouble() - 0.5) * 0.04,
						dir.y * speed + 0.01 + rng.nextDouble() * 0.04,
						dir.z * speed + (rng.nextDouble() - 0.5) * 0.04,
						mistSprite,
						profile.r(), profile.g(), profile.b(),
						0.09f + rng.nextFloat() * 0.05f,
						0.34f,
						5 + rng.nextInt(3)
					));
				}
			}
		}
	}

	public static void spawnArrowHitBlood(
		ClientLevel level,
		BloodProfile profile,
		Vector3f hitPoint,
		Vector3f arrowDir,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		if (mistSprite == null) {
			mistSprite = borrowSprite(mc, ParticleTypes.POOF);
		}
		TextureAtlasSprite dropSprite = borrowFluidDropSprite(mc);
		RandomSource rng = level.random;
		Vector3f dir = arrowDir.lengthSquared() > 1e-4f
			? new Vector3f(arrowDir).normalize()
			: new Vector3f(0.0f, 0.1f, 1.0f);

		if (mistSprite != null) {
			int mistCount = Math.max(4, Math.min(9, Math.round(6 * intensity)));
			for (int i = 0; i < mistCount; i++) {
				double speed = 0.045 + rng.nextDouble() * 0.09;
				double side = 0.045;
				mc.particleEngine.add(new BloodMistParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.06,
					hitPoint.y + (rng.nextDouble() - 0.5) * 0.06,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.06,
					dir.x * speed + (rng.nextDouble() - 0.5) * side,
					dir.y * speed + 0.015 + (rng.nextDouble() - 0.5) * side,
					dir.z * speed + (rng.nextDouble() - 0.5) * side,
					mistSprite,
					profile.r() * 1.06f, profile.g(), profile.b(),
					0.09f + rng.nextFloat() * 0.06f,
					0.50f + rng.nextFloat() * 0.14f,
					6 + rng.nextInt(4),
					1.040f,
					0.002f,
					0.78f,
					1.30f
				));
			}
		}

		if (dropSprite != null) {
			int dropCount = Math.max(3, Math.min(7, Math.round(5 * intensity)));
			for (int i = 0; i < dropCount; i++) {
				double speed = 0.10 + rng.nextDouble() * 0.15;
				boolean leavesSpatter = rng.nextFloat() < 0.50f;
				mc.particleEngine.add(new BloodDropletParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.06,
					hitPoint.y + (rng.nextDouble() - 0.5) * 0.06,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.06,
					dir.x * speed + (rng.nextDouble() - 0.5) * 0.08,
					dir.y * speed + 0.03 + rng.nextDouble() * 0.07,
					dir.z * speed + (rng.nextDouble() - 0.5) * 0.08,
					dropSprite,
					profile.r() * 1.14f, profile.g(), profile.b(),
					0.046f + rng.nextFloat() * 0.022f,
					14 + rng.nextInt(10),
					profile,
					leavesSpatter,
					0.82f + rng.nextFloat() * 0.28f
				));
			}
		}
	}

	public static void spawnGibTrailDrop(
		ClientLevel level,
		BloodProfile profile,
		Vector3f chunkPos,
		Vector3f chunkVelMetersPerSec,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite dropSprite = borrowFluidDropSprite(mc);
		if (dropSprite == null) {
			return;
		}
		RandomSource rng = level.random;
		double invTick = 0.32 / 20.0;
		double vx = chunkVelMetersPerSec.x * invTick + (rng.nextDouble() - 0.5) * 0.025;
		double vy = chunkVelMetersPerSec.y * invTick - 0.015 + (rng.nextDouble() - 0.5) * 0.020;
		double vz = chunkVelMetersPerSec.z * invTick + (rng.nextDouble() - 0.5) * 0.025;
		mc.particleEngine.add(new BloodDropletParticle(
			level,
			chunkPos.x + (rng.nextDouble() - 0.5) * 0.10,
			chunkPos.y + (rng.nextDouble() - 0.5) * 0.10,
			chunkPos.z + (rng.nextDouble() - 0.5) * 0.10,
			vx, vy, vz,
			dropSprite,
			profile.r() * 1.10f, profile.g(), profile.b(),
			0.044f + rng.nextFloat() * 0.022f,
			14 + rng.nextInt(9),
			profile,
			rng.nextFloat() < 0.38f,
			0.78f
		));
	}

	public static void spawnOverhangWallDrip(
		ClientLevel level,
		BloodProfile profile,
		double x,
		double y,
		double z
	) {
		if (level == null || !profile.hasBlood()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite dropSprite = borrowFluidDropSprite(mc);
		if (dropSprite == null) {
			return;
		}
		RandomSource rng = level.random;
		mc.particleEngine.add(new BloodDropletParticle(
			level,
			x + (rng.nextDouble() - 0.5) * 0.06,
			y,
			z + (rng.nextDouble() - 0.5) * 0.06,
			(rng.nextDouble() - 0.5) * 0.008,
			-0.015,
			(rng.nextDouble() - 0.5) * 0.008,
			dropSprite,
			profile.r() * 0.96f, profile.g(), profile.b(),
			0.050f + rng.nextFloat() * 0.016f,
			28,
			profile,
			true,
			0.80f
		));
	}

	public static void spawnGibExplosion(
		ClientLevel level,
		BloodProfile profile,
		Vector3f center,
		float intensity,
		boolean isExplosionGib
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		if (mistSprite == null) {
			mistSprite = borrowSprite(mc, ParticleTypes.POOF);
		}
		TextureAtlasSprite splashSprite = borrowSprite(mc, ParticleTypes.SPLASH);
		TextureAtlasSprite rainSprite = borrowSprite(mc, ParticleTypes.RAIN);
		RandomSource rng = level.random;

		if (isExplosionGib) {
			// Cinematic war-movie explosion blood fog: thick inner crimson vapor + billowing outer red haze synced with blast smoke
			TextureAtlasSprite coreSprite = splashSprite != null ? splashSprite : mistSprite;
			if (coreSprite != null && mistSprite != null) {
				int coreClouds = Math.max(16, Math.round(32 * intensity));
				for (int i = 0; i < coreClouds; i++) {
					double theta = rng.nextDouble() * Math.PI * 2.0;
					double up = 0.02 + rng.nextDouble() * 0.24;
					double spd = 0.12 + rng.nextDouble() * 0.24;
					mc.particleEngine.add(new BloodMistParticle(
						level,
						center.x + (rng.nextDouble() - 0.5) * 0.45,
						center.y + 0.15 + rng.nextDouble() * 0.45,
						center.z + (rng.nextDouble() - 0.5) * 0.45,
						Math.cos(theta) * spd,
						up,
						Math.sin(theta) * spd,
						mistSprite,
						profile.r() * 1.05f, profile.g(), profile.b(),
						(0.42f + rng.nextFloat() * 0.30f) * Math.min(1.5f, 0.85f + 0.25f * intensity),
						0.84f + rng.nextFloat() * 0.11f,
						18 + rng.nextInt(12),
						1.050f,
						0.0018f,
						0.89f,
						1.15f
					));
				}

				int outerFog = Math.max(16, Math.round(30 * intensity));
				for (int i = 0; i < outerFog; i++) {
					double theta = rng.nextDouble() * Math.PI * 2.0;
					double spd = 0.06 + rng.nextDouble() * 0.16;
					mc.particleEngine.add(new BloodMistParticle(
						level,
						center.x + (rng.nextDouble() - 0.5) * 0.65,
						center.y + 0.25 + rng.nextDouble() * 0.55,
						center.z + (rng.nextDouble() - 0.5) * 0.65,
						Math.cos(theta) * spd,
						0.03 + rng.nextDouble() * 0.14,
						Math.sin(theta) * spd,
						mistSprite,
						profile.r() * 0.92f, profile.g(), profile.b(),
						(0.70f + rng.nextFloat() * 0.44f) * Math.min(1.6f, 0.85f + 0.25f * intensity),
						0.50f + rng.nextFloat() * 0.16f,
						24 + rng.nextInt(14),
						1.044f,
						0.0010f,
						0.91f,
						1.05f
					));
				}
			}

			int denseDroplets = Math.max(36, Math.round(92 * intensity));
			for (int i = 0; i < denseDroplets; i++) {
				TextureAtlasSprite dropSprite = (i % 3 == 0 && rainSprite != null) ? rainSprite : splashSprite;
				if (dropSprite == null) {
					continue;
				}
				double ang = rng.nextDouble() * Math.PI * 2.0;
				double horiz = 0.16 + rng.nextDouble() * 0.40;
				mc.particleEngine.add(new BloodDropletParticle(
					level,
					center.x + (rng.nextDouble() - 0.5) * 0.45,
					center.y + 0.12 + rng.nextDouble() * 0.40,
					center.z + (rng.nextDouble() - 0.5) * 0.45,
					Math.cos(ang) * horiz,
					0.12 + rng.nextDouble() * 0.36,
					Math.sin(ang) * horiz,
					dropSprite,
					profile.r() * 1.18f, profile.g(), profile.b(),
					0.085f + rng.nextFloat() * 0.095f,
					18 + rng.nextInt(16)
				));
			}
			return;
		}

		// Heavy melee-bash gib spray
		if (mistSprite != null) {
			int mistCount = Math.max(12, Math.round(24 * intensity));
			for (int i = 0; i < mistCount; i++) {
				double ang = rng.nextDouble() * Math.PI * 2.0;
				double spd = 0.06 + rng.nextDouble() * 0.16;
				mc.particleEngine.add(new BloodMistParticle(
					level,
					center.x + (rng.nextDouble() - 0.5) * 0.35,
					center.y + 0.1 + (rng.nextDouble() - 0.5) * 0.35,
					center.z + (rng.nextDouble() - 0.5) * 0.35,
					Math.cos(ang) * spd,
					0.04 + rng.nextDouble() * 0.14,
					Math.sin(ang) * spd,
					mistSprite,
					profile.r(), profile.g(), profile.b(),
					0.24f + rng.nextFloat() * 0.22f,
					0.68f + rng.nextFloat() * 0.16f,
					11 + rng.nextInt(9)
				));
			}
		}

		int dropCount = Math.max(18, Math.round(46 * intensity));
		for (int i = 0; i < dropCount; i++) {
			TextureAtlasSprite dropSprite = (i % 3 == 0 && rainSprite != null) ? rainSprite : splashSprite;
			if (dropSprite == null) {
				continue;
			}
			double ang = rng.nextDouble() * Math.PI * 2.0;
			double horiz = 0.10 + rng.nextDouble() * 0.28;
			mc.particleEngine.add(new BloodDropletParticle(
				level,
				center.x + (rng.nextDouble() - 0.5) * 0.30,
				center.y + 0.12 + rng.nextDouble() * 0.25,
				center.z + (rng.nextDouble() - 0.5) * 0.30,
				Math.cos(ang) * horiz,
				0.10 + rng.nextDouble() * 0.28,
				Math.sin(ang) * horiz,
				dropSprite,
				profile.r() * 1.15f, profile.g(), profile.b(),
				0.075f + rng.nextFloat() * 0.085f,
				16 + rng.nextInt(14)
			));
		}
	}

	public static void spawnBoneShatterDust(ClientLevel level, Vector3f center, boolean isWither) {
		if (level == null) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite puffSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		if (puffSprite == null) {
			puffSprite = borrowSprite(mc, ParticleTypes.POOF);
		}
		if (puffSprite == null) {
			return;
		}
		RandomSource rng = level.random;
		float r = isWither ? 0.18f : 0.85f;
		float g = isWither ? 0.16f : 0.82f;
		float b = isWither ? 0.18f : 0.74f;
		for (int i = 0; i < 14; i++) {
			double ang = rng.nextDouble() * Math.PI * 2.0;
			double spd = 0.04 + rng.nextDouble() * 0.10;
			mc.particleEngine.add(new BloodMistParticle(
				level,
				center.x + (rng.nextDouble() - 0.5) * 0.28,
				center.y + 0.15 + rng.nextDouble() * 0.25,
				center.z + (rng.nextDouble() - 0.5) * 0.28,
				Math.cos(ang) * spd,
				0.03 + rng.nextDouble() * 0.10,
				Math.sin(ang) * spd,
				puffSprite,
				r, g, b,
				0.16f + rng.nextFloat() * 0.14f,
				0.50f,
				8 + rng.nextInt(6)
			));
		}
	}

	public static void spawnDeathSpray(
		ClientLevel level,
		BloodProfile profile,
		Vector3f hitPoint,
		Vector3f impactDir,
		boolean isExplosion,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		if (mistSprite == null) {
			mistSprite = borrowSprite(mc, ParticleTypes.POOF);
		}
		TextureAtlasSprite splashSprite = borrowSprite(mc, ParticleTypes.SPLASH);
		TextureAtlasSprite rainSprite = borrowSprite(mc, ParticleTypes.RAIN);

		RandomSource rng = level.random;
		Vector3f dir = impactDir.lengthSquared() > 1e-4f
			? new Vector3f(impactDir).normalize()
			: new Vector3f(0.0f, 0.25f, 0.0f);

		// 1. GTA IV fine blood mist cloud + directional exit puff
		if (mistSprite != null) {
			int mistCount = Math.max(4, Math.round((isExplosion ? 16 : 10) * intensity));
			for (int i = 0; i < mistCount; i++) {
				boolean directional = i < (mistCount * 2) / 3;
				double spread = directional ? 0.08 : 0.12;
				double speed = directional ? (0.09 + rng.nextDouble() * 0.14) : (0.02 + rng.nextDouble() * 0.05);
				double vx = (directional ? dir.x * speed : 0.0) + (rng.nextDouble() - 0.5) * spread;
				double vy = (directional ? dir.y * speed : 0.02) + (rng.nextDouble() - 0.35) * spread;
				double vz = (directional ? dir.z * speed : 0.0) + (rng.nextDouble() - 0.5) * spread;

				float size = (0.14f + rng.nextFloat() * 0.15f) * Math.min(1.5f, 0.7f + 0.3f * intensity);
				float alpha = 0.52f + rng.nextFloat() * 0.18f;
				int life = 7 + rng.nextInt(7);

				mc.particleEngine.add(new BloodMistParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.18,
					hitPoint.y + (rng.nextDouble() - 0.5) * 0.18,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.18,
					vx, vy, vz,
					mistSprite,
					profile.r(), profile.g(), profile.b(),
					size, alpha, life
				));
			}
		}

		// 2. Ballistic Minecraft liquid droplets spraying out along impact cone
		int dropletCount = Math.max(6, Math.round((isExplosion ? 30 : 20) * intensity));
		for (int i = 0; i < dropletCount; i++) {
			TextureAtlasSprite dropSprite = (i % 3 == 0 && rainSprite != null) ? rainSprite : splashSprite;
			if (dropSprite == null) {
				continue;
			}
			boolean exitJet = !isExplosion && i < (dropletCount * 3) / 4;
			double vx, vy, vz;
			if (exitJet) {
				double coneSpeed = 0.14 + rng.nextDouble() * 0.22;
				vx = dir.x * coneSpeed + (rng.nextDouble() - 0.5) * 0.14;
				vy = dir.y * coneSpeed + 0.05 + rng.nextDouble() * 0.12;
				vz = dir.z * coneSpeed + (rng.nextDouble() - 0.5) * 0.14;
			} else {
				double radial = isExplosion ? 0.30 : 0.16;
				vx = (rng.nextDouble() - 0.5) * radial * 2.0;
				vy = 0.08 + rng.nextDouble() * (isExplosion ? 0.28 : 0.16);
				vz = (rng.nextDouble() - 0.5) * radial * 2.0;
			}

			float size = 0.065f + rng.nextFloat() * 0.075f;
			int life = 14 + rng.nextInt(14);
			mc.particleEngine.add(new BloodDropletParticle(
				level,
				hitPoint.x + (rng.nextDouble() - 0.5) * 0.14,
				hitPoint.y + (rng.nextDouble() - 0.5) * 0.14,
				hitPoint.z + (rng.nextDouble() - 0.5) * 0.14,
				vx, vy, vz,
				dropSprite,
				profile.r() * 1.12f, profile.g(), profile.b(),
				size, life
			));
		}
	}

	public static void spawnMeleeHitSpray(
		ClientLevel level,
		BloodProfile profile,
		Vector3f hitPoint,
		Vector3f hitDir,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || intensity <= 0.05f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		TextureAtlasSprite splashSprite = borrowSprite(mc, ParticleTypes.SPLASH);
		RandomSource rng = level.random;

		if (mistSprite != null) {
			int mistCount = Math.max(3, Math.round(6 * intensity));
			for (int i = 0; i < mistCount; i++) {
				mc.particleEngine.add(new BloodMistParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.12,
					hitPoint.y + 0.05 + rng.nextDouble() * 0.10,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.12,
					hitDir.x * 0.06 + (rng.nextDouble() - 0.5) * 0.08,
					0.04 + rng.nextDouble() * 0.06,
					hitDir.z * 0.06 + (rng.nextDouble() - 0.5) * 0.08,
					mistSprite,
					profile.r(), profile.g(), profile.b(),
					0.12f + rng.nextFloat() * 0.11f,
					0.48f,
					6 + rng.nextInt(5)
				));
			}
		}

		if (splashSprite != null) {
			int dropCount = Math.max(5, Math.round(12 * intensity));
			for (int i = 0; i < dropCount; i++) {
				mc.particleEngine.add(new BloodDropletParticle(
					level,
					hitPoint.x + (rng.nextDouble() - 0.5) * 0.10,
					hitPoint.y + 0.04,
					hitPoint.z + (rng.nextDouble() - 0.5) * 0.10,
					hitDir.x * 0.10 + (rng.nextDouble() - 0.5) * 0.16,
					0.08 + rng.nextDouble() * 0.16,
					hitDir.z * 0.10 + (rng.nextDouble() - 0.5) * 0.16,
					splashSprite,
					profile.r() * 1.15f, profile.g(), profile.b(),
					0.06f + rng.nextFloat() * 0.06f,
					12 + rng.nextInt(10)
				));
			}
		}
	}

	public static void spawnGroundImpactSpatter(
		ClientLevel level,
		BloodProfile profile,
		Vector3f pos,
		float impactSpeed,
		float intensity
	) {
		if (level == null || !profile.hasBlood() || impactSpeed < 3.0f) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite splashSprite = borrowSprite(mc, ParticleTypes.SPLASH);
		if (splashSprite == null) {
			return;
		}
		RandomSource rng = level.random;
		int count = Math.min(12, Math.max(3, Math.round((impactSpeed - 2.0f) * 1.8f * intensity)));
		for (int i = 0; i < count; i++) {
			mc.particleEngine.add(new BloodDropletParticle(
				level,
				pos.x + (rng.nextDouble() - 0.5) * 0.25,
				pos.y + 0.05,
				pos.z + (rng.nextDouble() - 0.5) * 0.25,
				(rng.nextDouble() - 0.5) * 0.16,
				0.05 + rng.nextDouble() * 0.11,
				(rng.nextDouble() - 0.5) * 0.16,
				splashSprite,
				profile.r() * 1.10f, profile.g(), profile.b(),
				0.055f + rng.nextFloat() * 0.05f,
				10 + rng.nextInt(8)
			));
		}
	}

	public static void spawnBleedDrip(ClientLevel level, BloodProfile profile, Vector3f woundPos) {
		if (level == null || !profile.hasBlood()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite sprite = borrowSprite(mc, ParticleTypes.RAIN);
		if (sprite == null) {
			sprite = borrowSprite(mc, ParticleTypes.SPLASH);
		}
		if (sprite == null) {
			return;
		}
		RandomSource rng = level.random;
		mc.particleEngine.add(new BloodDropletParticle(
			level,
			woundPos.x + (rng.nextDouble() - 0.5) * 0.18,
			woundPos.y,
			woundPos.z + (rng.nextDouble() - 0.5) * 0.18,
			(rng.nextDouble() - 0.5) * 0.015,
			-0.02,
			(rng.nextDouble() - 0.5) * 0.015,
			sprite,
			profile.r(), profile.g(), profile.b(),
			0.055f + rng.nextFloat() * 0.03f,
			14
		));
	}

	public static void spawnWaterSplash(ClientLevel level, Vector3f pos, float speed) {
		if (level == null) {
			return;
		}
		RandomSource rng = level.random;
		int splashCount = Math.min(36, 10 + Math.round(speed * 2.5f));
		for (int i = 0; i < splashCount; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.65;
			double oz = (rng.nextDouble() - 0.5) * 0.65;
			double vx = ox * (0.45 + rng.nextDouble() * 0.55);
			double vy = 0.14 + rng.nextDouble() * Math.min(0.45, 0.12 + speed * 0.04);
			double vz = oz * (0.45 + rng.nextDouble() * 0.55);
			level.addParticle(ParticleTypes.SPLASH, pos.x + ox, pos.y + 0.14, pos.z + oz, vx, vy, vz);
		}
		int bubbleCount = Math.min(20, 6 + Math.round(speed * 1.4f));
		for (int i = 0; i < bubbleCount; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.55;
			double oz = (rng.nextDouble() - 0.5) * 0.55;
			level.addParticle(ParticleTypes.BUBBLE, pos.x + ox, pos.y - 0.08, pos.z + oz, ox * 0.12, 0.08 + rng.nextDouble() * 0.14, oz * 0.12);
		}
	}

	public static void spawnWaterFloatRipples(ClientLevel level, Vector3f pos) {
		if (level == null) {
			return;
		}
		RandomSource rng = level.random;
		double ox = (rng.nextDouble() - 0.5) * 0.55;
		double oz = (rng.nextDouble() - 0.5) * 0.55;
		level.addParticle(ParticleTypes.BUBBLE, pos.x + ox, pos.y - 0.06, pos.z + oz, (rng.nextDouble() - 0.5) * 0.03, 0.04, (rng.nextDouble() - 0.5) * 0.03);
		if (rng.nextFloat() < 0.45f) {
			level.addParticle(ParticleTypes.SPLASH, pos.x + ox, pos.y + 0.05, pos.z + oz, 0.0, 0.05, 0.0);
		}
	}

	public static void spawnLavaSplash(ClientLevel level, Vector3f pos, float speed) {
		if (level == null) {
			return;
		}
		RandomSource rng = level.random;
		int sparkCount = Math.min(24, 9 + Math.round(speed * 1.8f));
		for (int i = 0; i < sparkCount; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.65;
			double oz = (rng.nextDouble() - 0.5) * 0.65;
			level.addParticle(ParticleTypes.LAVA, pos.x + ox, pos.y + 0.14, pos.z + oz, ox * 0.35, 0.12 + rng.nextDouble() * 0.25, oz * 0.35);
		}
		int flameCount = Math.min(18, 7 + Math.round(speed * 1.4f));
		for (int i = 0; i < flameCount; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.60;
			double oz = (rng.nextDouble() - 0.5) * 0.60;
			double vx = ox * (0.16 + rng.nextDouble() * 0.22);
			double vy = 0.06 + rng.nextDouble() * 0.14;
			double vz = oz * (0.16 + rng.nextDouble() * 0.22);
			level.addParticle(ParticleTypes.FLAME, pos.x + ox, pos.y + 0.16, pos.z + oz, vx, vy, vz);
		}
		int smokeCount = Math.min(12, 4 + Math.round(speed * 0.9f));
		for (int i = 0; i < smokeCount; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.55;
			double oz = (rng.nextDouble() - 0.5) * 0.55;
			level.addParticle(ParticleTypes.LARGE_SMOKE, pos.x + ox, pos.y + 0.20, pos.z + oz, (rng.nextDouble() - 0.5) * 0.04, 0.06 + rng.nextDouble() * 0.06, (rng.nextDouble() - 0.5) * 0.04);
		}
	}

	public static void spawnBurningCorpseFlames(ClientLevel level, Vector3f partPos, boolean inLava) {
		if (level == null) {
			return;
		}
		RandomSource rng = level.random;
		int flames = inLava ? 2 : 1;
		for (int i = 0; i < flames; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.38;
			double oy = rng.nextDouble() * 0.22;
			double oz = (rng.nextDouble() - 0.5) * 0.38;
			level.addParticle(
				rng.nextFloat() < 0.65f ? ParticleTypes.FLAME : ParticleTypes.SMALL_FLAME,
				partPos.x + ox, partPos.y + oy, partPos.z + oz,
				(rng.nextDouble() - 0.5) * 0.025,
				0.035 + rng.nextDouble() * 0.045,
				(rng.nextDouble() - 0.5) * 0.025
			);
		}
		if (rng.nextFloat() < (inLava ? 0.65f : 0.42f)) {
			level.addParticle(
				inLava ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
				partPos.x + (rng.nextDouble() - 0.5) * 0.36,
				partPos.y + 0.14 + rng.nextDouble() * 0.18,
				partPos.z + (rng.nextDouble() - 0.5) * 0.36,
				(rng.nextDouble() - 0.5) * 0.02,
				0.045 + rng.nextDouble() * 0.04,
				(rng.nextDouble() - 0.5) * 0.02
			);
		}
		if (inLava && rng.nextFloat() < 0.28f) {
			level.addParticle(
				ParticleTypes.LAVA,
				partPos.x + (rng.nextDouble() - 0.5) * 0.42,
				partPos.y + 0.12,
				partPos.z + (rng.nextDouble() - 0.5) * 0.42,
				0.0, 0.08, 0.0
			);
		}
	}

	public static void spawnExtinguishSteam(ClientLevel level, Vector3f pos) {
		if (level == null) {
			return;
		}
		RandomSource rng = level.random;
		for (int i = 0; i < 12; i++) {
			double ox = (rng.nextDouble() - 0.5) * 0.55;
			double oz = (rng.nextDouble() - 0.5) * 0.55;
			level.addParticle(ParticleTypes.CLOUD, pos.x + ox, pos.y + 0.18 + rng.nextDouble() * 0.25, pos.z + oz, (rng.nextDouble() - 0.5) * 0.04, 0.06 + rng.nextDouble() * 0.06, (rng.nextDouble() - 0.5) * 0.04);
		}
	}

	public static void spawnUnderwaterBloodCloud(ClientLevel level, BloodProfile profile, Vector3f pos) {
		if (level == null || !profile.hasBlood()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		TextureAtlasSprite mistSprite = borrowSprite(mc, ParticleTypes.CAMPFIRE_COSY_SMOKE);
		if (mistSprite == null) {
			mistSprite = borrowSprite(mc, ParticleTypes.POOF);
		}
		if (mistSprite == null) {
			return;
		}
		RandomSource rng = level.random;
		mc.particleEngine.add(new BloodMistParticle(
			level,
			pos.x + (rng.nextDouble() - 0.5) * 0.35,
			pos.y + (rng.nextDouble() - 0.5) * 0.18,
			pos.z + (rng.nextDouble() - 0.5) * 0.35,
			(rng.nextDouble() - 0.5) * 0.025,
			0.008 + rng.nextDouble() * 0.015,
			(rng.nextDouble() - 0.5) * 0.025,
			mistSprite,
			profile.r() * 0.9f, profile.g(), profile.b(),
			0.36f + rng.nextFloat() * 0.20f,
			0.42f + rng.nextFloat() * 0.14f,
			22 + rng.nextInt(12),
			1.032f,
			-0.0005f,
			0.92f,
			1.10f
		));
	}

	private static TextureAtlasSprite borrowFluidDropSprite(Minecraft mc) {
		TextureAtlasSprite sprite = borrowSprite(mc, ParticleTypes.FALLING_WATER);
		if (sprite == null) {
			sprite = borrowSprite(mc, ParticleTypes.DRIPPING_WATER);
		}
		if (sprite == null) {
			sprite = borrowSprite(mc, ParticleTypes.RAIN);
		}
		if (sprite == null) {
			sprite = borrowSprite(mc, ParticleTypes.SPLASH);
		}
		return sprite;
	}

	private static TextureAtlasSprite borrowSprite(Minecraft mc, ParticleOptions option) {
		Particle particle = ((ParticleEngineAccessor) mc.particleEngine)
			.kineticRagdoll$invokeMakeParticle(option, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
		//? if >=1.21.11 {
		if (particle instanceof SingleQuadParticle sqp) {
			return ((SingleQuadParticleAccessor) sqp).kineticRagdoll$getSprite();
		}
		//?} else {
		/*if (particle instanceof TextureSheetParticle tsp) {
			return ((SingleQuadParticleAccessor) tsp).kineticRagdoll$getSprite();
		}
		*///?}
		return null;
	}
}
