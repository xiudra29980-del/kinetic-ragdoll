package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.BloodPoolClipper;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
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

	public void submitGeometry(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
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
			this.y - 0.55,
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
		int color = ARGB.colorFromFloat(finalAlpha, this.profile.r() * dark, this.profile.g() * dark, this.profile.b() * dark);

		List<PatchRenderItem> items = new ArrayList<>(this.scratchPatches.size());
		for (int i = 0; i < this.scratchPatches.size(); i++) {
			BloodPoolClipper.ClippedPatch p = this.scratchPatches.get(i);
			BlockPos lightPos = BlockPos.containing((p.minX() + p.maxX()) * 0.5, p.y() + 0.05, (p.minZ() + p.maxZ()) * 0.5);
			int light = LightTexture.pack(
				level.getBrightness(LightLayer.BLOCK, lightPos),
				level.getBrightness(LightLayer.SKY, lightPos)
			);
			items.add(new PatchRenderItem(
				(float) (p.minX() - cameraPos.x),
				(float) (p.y() - cameraPos.y),
				(float) (p.minZ() - cameraPos.z),
				(float) (p.maxX() - cameraPos.x),
				(float) (p.maxZ() - cameraPos.z),
				p.u0(),
				p.v0(),
				p.u1(),
				p.v1(),
				light
			));
		}

		Identifier texId = BloodTextureRegistry.getPoolTexture(this.textureVariant);
		submitNodeCollector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texId, false), (pose, vc) -> {
			for (int i = 0; i < items.size(); i++) {
				PatchRenderItem q = items.get(i);
				emitVertex(pose, vc, q.x0, q.y, q.z0, q.u0, q.v0, color, q.light);
				emitVertex(pose, vc, q.x0, q.y, q.z1, q.u0, q.v1, color, q.light);
				emitVertex(pose, vc, q.x1, q.y, q.z1, q.u1, q.v1, color, q.light);
				emitVertex(pose, vc, q.x1, q.y, q.z0, q.u1, q.v0, color, q.light);
			}
		});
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
		vc.addVertex(pose, x, y, z)
			.setColor(color)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, 0.0f, 1.0f, 0.0f);
	}

	private record PatchRenderItem(
		float x0, float y, float z0, float x1, float z1,
		float u0, float v0, float u1, float v1, int light
	) {
	}
}
