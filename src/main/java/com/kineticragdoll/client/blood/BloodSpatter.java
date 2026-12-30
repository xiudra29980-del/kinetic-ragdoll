package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.BloodPoolClipper;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;*/
//?}
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

/**
 * Small fading ground blood droplet decal left where ballistic combat or gib droplets land.
 * Clipped strictly against supporting top surfaces via BloodPoolClipper so it never overhangs ledges.
 */
public final class BloodSpatter {
	public final double x;
	public final double y;
	public final double z;
	public final int variant;
	public final BloodProfile profile;
	public final float radius;
	public final float maxLifetimeSeconds;

	private float ageSeconds;
	private final List<WorldCollider.ColliderBox> scratchColliders = new ArrayList<>(6);
	private final List<BloodPoolClipper.ClippedPatch> scratchPatches = new ArrayList<>(4);

	public BloodSpatter(
		double x,
		double y,
		double z,
		int variant,
		BloodProfile profile,
		float radius,
		float maxLifetimeSeconds
	) {
		this.x = x;
		this.y = y;
		this.z = z;
		this.variant = variant;
		this.profile = profile;
		this.radius = radius;
		this.maxLifetimeSeconds = Math.max(4.0f, maxLifetimeSeconds);
	}

	public void step(float dt) {
		this.ageSeconds += dt;
	}

	public boolean isExpired() {
		return this.ageSeconds >= this.maxLifetimeSeconds;
	}

	public double distanceSqXZ(double px, double pz) {
		double dx = px - this.x;
		double dz = pz - this.z;
		return dx * dx + dz * dz;
	}

	//? if modern_render {
	public void submitGeometry(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos
	) {
	//?} else {
	/*public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos
	) {*/
	//?}
		if (!this.profile.hasBlood()) {
			return;
		}
		double dx = this.x - cameraPos.x;
		double dy = this.y - cameraPos.y;
		double dz = this.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) {
			return;
		}

		float remaining = this.maxLifetimeSeconds - this.ageSeconds;
		float fadeWindow = Math.min(3.0f, this.maxLifetimeSeconds * 0.25f);
		float alphaFade = remaining < fadeWindow ? Mth.clamp(remaining / Math.max(fadeWindow, 0.01f), 0.0f, 1.0f) : 1.0f;
		float finalAlpha = 0.86f * alphaFade;
		if (finalAlpha <= 0.02f) {
			return;
		}

		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		this.scratchColliders.clear();
		collider.collectBlockColliders(
			this.x - this.radius - 0.05,
			this.y - 0.35,
			this.z - this.radius - 0.05,
			this.x + this.radius + 0.05,
			this.y + 0.25,
			this.z + this.radius + 0.05,
			this.scratchColliders
		);
		BloodPoolClipper.clipPoolToColliders(this.x, this.y, this.z, this.radius, this.scratchColliders, this.scratchPatches);
		if (this.scratchPatches.isEmpty()) {
			return;
		}

		float coag = Mth.clamp(this.ageSeconds / 8.0f, 0.0f, 1.0f);
		float dark = Mth.lerp(coag, 1.0f, 0.66f);
		//? if modern_render {
		int color = ARGB.colorFromFloat(finalAlpha, this.profile.r() * dark, this.profile.g() * dark, this.profile.b() * dark);
		//?} else if >=1.21 {
		/*int color = FastColor.ARGB32.colorFromFloat(finalAlpha, this.profile.r() * dark, this.profile.g() * dark, this.profile.b() * dark);*/
		//?} else {
		/*int alphaInt = Mth.clamp(Math.round(finalAlpha * 255.0f), 0, 255);
		int redInt = Mth.clamp(Math.round(this.profile.r() * dark * 255.0f), 0, 255);
		int greenInt = Mth.clamp(Math.round(this.profile.g() * dark * 255.0f), 0, 255);
		int blueInt = Mth.clamp(Math.round(this.profile.b() * dark * 255.0f), 0, 255);
		int color = FastColor.ARGB32.color(alphaInt, redInt, greenInt, blueInt);*/
		//?}

		//? if modern_render {
		List<PatchItem> items = new ArrayList<>(this.scratchPatches.size());
		for (int i = 0; i < this.scratchPatches.size(); i++) {
			BloodPoolClipper.ClippedPatch p = this.scratchPatches.get(i);
			BlockPos lightPos = BlockPos.containing((p.minX() + p.maxX()) * 0.5, p.y() + 0.05, (p.minZ() + p.maxZ()) * 0.5);
			int light = LightTexture.pack(
				level.getBrightness(LightLayer.BLOCK, lightPos),
				level.getBrightness(LightLayer.SKY, lightPos)
			);
			items.add(new PatchItem(
				(float) (p.minX() - cameraPos.x),
				(float) (p.y() + 0.0012f - cameraPos.y),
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

		Identifier texId = BloodTextureRegistry.getSpatterTexture(this.variant);
		submitNodeCollector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texId, false), (pose, vc) -> {
			for (int i = 0; i < items.size(); i++) {
				PatchItem q = items.get(i);
				emitVertex(pose, vc, q.x0, q.y, q.z0, q.u0, q.v0, color, q.light);
				emitVertex(pose, vc, q.x0, q.y, q.z1, q.u0, q.v1, color, q.light);
				emitVertex(pose, vc, q.x1, q.y, q.z1, q.u1, q.v1, color, q.light);
				emitVertex(pose, vc, q.x1, q.y, q.z0, q.u1, q.v0, color, q.light);
			}
		});
		//?} else {
		/*ResourceLocation texId = BloodTextureRegistry.getSpatterTexture(this.variant);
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
			float y = (float) (p.y() + 0.0012f - cameraPos.y);
			float z0 = (float) (p.minZ() - cameraPos.z);
			float x1 = (float) (p.maxX() - cameraPos.x);
			float z1 = (float) (p.maxZ() - cameraPos.z);
			emitVertex(pose, vc, x0, y, z0, p.u0(), p.v0(), color, light);
			emitVertex(pose, vc, x0, y, z1, p.u0(), p.v1(), color, light);
			emitVertex(pose, vc, x1, y, z1, p.u1(), p.v1(), color, light);
			emitVertex(pose, vc, x1, y, z0, p.u1(), p.v0(), color, light);
		}*/
		//?}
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
		//? if >=1.21 {
		vc.addVertex(pose, x, y, z)
			.setColor(color)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, 0.0f, 1.0f, 0.0f);
		//?} else {
		/*vc.vertex(pose.pose(), x, y, z)
			.color(color)
			.uv(u, v)
			.overlayCoords(OverlayTexture.NO_OVERLAY)
			.uv2(light)
			.normal(pose.normal(), 0.0f, 1.0f, 0.0f)
			.endVertex();*/
		//?}
	}

	//? if modern_render {
	private record PatchItem(
		float x0, float y, float z0, float x1, float z1,
		float u0, float v0, float u1, float v1, int light
	) {
	}
	//?}
}
