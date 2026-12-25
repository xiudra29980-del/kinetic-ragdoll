package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.BloodPoolClipper;
import com.kineticragdoll.physics.BloodWallDripClipper;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * Tracks an anchored ground blood puddle expanding gradually beneath a bleeding corpse
 * and darkening slightly as it coagulates.
 */
public final class BloodPool {
	public final double x;
	public final double y;
	public final double z;
	public final int textureVariant;
	public final BloodProfile profile;
	public final float maxRadius;
	public final float bleedDuration;

	private float ageSeconds;
	private boolean feeding = true;
	private float stoppedRadius;

	private final List<WorldCollider.ColliderBox> scratchColliders = new ArrayList<>(16);
	private final List<BloodPoolClipper.ClippedPatch> scratchPatches = new ArrayList<>(16);
	private final List<BloodWallDripClipper.WallDripPatch> scratchWallDrips = new ArrayList<>(12);
	private float overhangDripCooldown = 1.2f;

	public BloodPool(
		double x,
		double y,
		double z,
		int textureVariant,
		BloodProfile profile,
		float maxRadius,
		float bleedDuration
	) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.textureVariant = textureVariant;
		this.profile = profile;
		this.maxRadius = maxRadius;
		this.bleedDuration = Math.max(0.5f, bleedDuration);
	}

	public void step(float dt) {
		this.ageSeconds += dt;
		if (this.overhangDripCooldown > 0.0f) {
			this.overhangDripCooldown = Math.max(0.0f, this.overhangDripCooldown - dt);
		}
	}

	public void stopFeeding() {
		if (this.feeding) {
			this.stoppedRadius = computeCurrentRadius();
			this.feeding = false;
		}
	}

	public boolean isFeeding() {
		return this.feeding && this.ageSeconds < this.bleedDuration;
	}

	public float computeCurrentRadius() {
		if (!this.feeding) {
			return this.stoppedRadius;
		}
		float t = Mth.clamp(this.ageSeconds / this.bleedDuration, 0.0f, 1.0f);
		float eased = 1.0f - (float) Math.pow(1.0f - t, 2.35f);
		return Mth.lerp(eased, 0.07f, this.maxRadius);
	}

	public double distanceSqXZ(double px, double pz) {
		double dx = px - this.x;
		double dz = pz - this.z;
		return dx * dx + dz * dz;
	}

	public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		float corpseRemainingSeconds,
		RagdollConfig cfg
	) {
		if (!this.profile.hasBlood()) {
			return;
		}
		double dx = this.x - cameraPos.x;
		double dy = this.y - cameraPos.y;
		double dz = this.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 72.0 * 72.0) {
			return;
		}

		float radius = computeCurrentRadius();
		if (radius <= 0.03f) {
			return;
		}

		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		this.scratchColliders.clear();
		collider.collectBlockColliders(
			this.x - radius - 0.1,
			this.y - 1.55,
			this.z - radius - 0.1,
			this.x + radius + 0.1,
			this.y + 0.35,
			this.z + radius + 0.1,
			this.scratchColliders
		);

		BloodPoolClipper.clipPoolToColliders(this.x, this.y, this.z, radius, this.scratchColliders, this.scratchPatches);
		if (this.scratchPatches.isEmpty()) {
			return;
		}

		// Fade cleanly alongside corpse sink window
		float fadeWindow = Math.min(1.6f, cfg.corpseLifetimeSeconds * 0.2f);
		float alphaFade = corpseRemainingSeconds < fadeWindow
			? Mth.clamp(corpseRemainingSeconds / Math.max(fadeWindow, 0.01f), 0.0f, 1.0f)
			: 1.0f;
		float appear = Mth.clamp(this.ageSeconds / 0.22f, 0.25f, 1.0f);
		float finalAlpha = 0.88f * appear * alphaFade;
		if (finalAlpha <= 0.02f) {
			return;
		}

		// Subtle coagulation darkening over first 10 seconds
		float coag = Mth.clamp(this.ageSeconds / 10.0f, 0.0f, 1.0f);
		float dark = Mth.lerp(coag, 1.0f, 0.68f);
		int alphaInt = Mth.clamp(Math.round(finalAlpha * 255.0f), 0, 255);
		int redInt = Mth.clamp(Math.round(this.profile.r() * dark * 255.0f), 0, 255);
		int greenInt = Mth.clamp(Math.round(this.profile.g() * dark * 255.0f), 0, 255);
		int blueInt = Mth.clamp(Math.round(this.profile.b() * dark * 255.0f), 0, 255);
		int color = FastColor.ARGB32.color(alphaInt, redInt, greenInt, blueInt);

		ResourceLocation texId = BloodTextureRegistry.getPoolTexture(this.textureVariant);
		VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(texId, false));
		PoseStack.Pose pose = poseStack.last();
		for (int i = 0; i < this.scratchPatches.size(); i++) {
			BloodPoolClipper.ClippedPatch p = this.scratchPatches.get(i);
			BlockPos lightPos = BlockPos.containing((p.minX() + p.maxX()) * 0.5, p.y() + 0.05, (p.minZ() + p.maxZ()) * 0.5);
			int light = LightTexture.pack(
				level.getBrightness(LightLayer.BLOCK, lightPos),
				level.getBrightness(LightLayer.SKY, lightPos)
			);
			float x0 = (float) (p.minX() - cameraPos.x);
			float y = (float) (p.y() - cameraPos.y);
			float z0 = (float) (p.minZ() - cameraPos.z);
			float x1 = (float) (p.maxX() - cameraPos.x);
			float z1 = (float) (p.maxZ() - cameraPos.z);
			emitVertex(pose, vc, x0, y, z0, p.u0(), p.v0(), color, light);
			emitVertex(pose, vc, x0, y, z1, p.u0(), p.v1(), color, light);
			emitVertex(pose, vc, x1, y, z1, p.u1(), p.v1(), color, light);
			emitVertex(pose, vc, x1, y, z0, p.u1(), p.v0(), color, light);
		}

		// Slowly trickle blood down vertical block walls when the pool overflows an exposed cliff or stair rim
		BloodWallDripClipper.clipWallDrips(
			this.x, this.y, this.z, radius, this.maxRadius, this.ageSeconds, this.scratchColliders, this.scratchWallDrips
		);
		for (int i = 0; i < this.scratchWallDrips.size(); i++) {
			BloodWallDripClipper.WallDripPatch d = this.scratchWallDrips.get(i);
			ResourceLocation dripTex = BloodTextureRegistry.getWallDripTexture(this.textureVariant + d.variantSeed());
			VertexConsumer dvc = bufferSource.getBuffer(RenderType.entityTranslucent(dripTex, false));
			BlockPos wallLightPos = BlockPos.containing(
				(d.x0() + d.x1()) * 0.5 + d.nx() * 0.08,
				(d.yTop() + d.yBottom()) * 0.5,
				(d.z0() + d.z1()) * 0.5 + d.nz() * 0.08
			);
			int wallLight = LightTexture.pack(
				level.getBrightness(LightLayer.BLOCK, wallLightPos),
				level.getBrightness(LightLayer.SKY, wallLightPos)
			);
			float wx0 = (float) (d.x0() - cameraPos.x);
			float wx1 = (float) (d.x1() - cameraPos.x);
			float wyTop = (float) (d.yTop() - cameraPos.y);
			float wyBot = (float) (d.yBottom() - cameraPos.y);
			float wz0 = (float) (d.z0() - cameraPos.z);
			float wz1 = (float) (d.z1() - cameraPos.z);
			if (d.nx() > 0.5f) {
				emitVertex(pose, dvc, wx0, wyTop, wz1, d.u0(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz1, d.u0(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz0, d.u1(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyTop, wz0, d.u1(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
			} else if (d.nx() < -0.5f) {
				emitVertex(pose, dvc, wx0, wyTop, wz0, d.u0(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz0, d.u0(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz1, d.u1(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyTop, wz1, d.u1(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
			} else if (d.nz() > 0.5f) {
				emitVertex(pose, dvc, wx0, wyTop, wz0, d.u0(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz0, d.u0(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx1, wyBot, wz0, d.u1(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx1, wyTop, wz0, d.u1(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
			} else {
				emitVertex(pose, dvc, wx1, wyTop, wz0, d.u0(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx1, wyBot, wz0, d.u0(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyBot, wz0, d.u1(), d.vBottom(), color, wallLight, d.nx(), d.ny(), d.nz());
				emitVertex(pose, dvc, wx0, wyTop, wz0, d.u1(), d.vTop(), color, wallLight, d.nx(), d.ny(), d.nz());
			}

			if (d.reachedAirBottom() && this.overhangDripCooldown <= 0.0f
				&& this.ageSeconds < this.bleedDuration + 4.5f && cfg.bloodMistEnabled) {
				this.overhangDripCooldown = 1.4f + level.random.nextFloat() * 1.1f;
				BloodParticleEffects.spawnOverhangWallDrip(
					level,
					this.profile,
					(d.x0() + d.x1()) * 0.5 + d.nx() * 0.025,
					d.yBottom() - 0.02,
					(d.z0() + d.z1()) * 0.5 + d.nz() * 0.025
				);
			}
		}
	}

	private static void emitVertex(
		PoseStack.Pose pose,
		VertexConsumer vc,
		float x,
		float y,
		float z,
		float u,
		float v,
		int color,
		int light
	) {
		emitVertex(pose, vc, x, y, z, u, v, color, light, 0.0f, 1.0f, 0.0f);
	}

	private static void emitVertex(
		PoseStack.Pose pose,
		VertexConsumer vc,
		float x,
		float y,
		float z,
		float u,
		float v,
		int color,
		int light,
		float nx,
		float ny,
		float nz
	) {
		vc.vertex(pose.pose(), x, y, z)
			.color(color)
			.uv(u, v)
			.overlayCoords(OverlayTexture.NO_OVERLAY)
			.uv2(light)
			.normal(pose.normal(), nx, ny, nz)
			.endVertex();
	}
}
