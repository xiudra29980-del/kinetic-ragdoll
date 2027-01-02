package com.kineticragdoll.client.blood;

import com.kineticragdoll.physics.RigidBodyPart;
import com.kineticragdoll.physics.WoundSurfaceProjector;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.WitherSkeleton;*/
//?}
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Surface-projected pixel-art wound decal glued flush onto an individual RigidBodyPart's
 * exterior face (crimson/ichor slashes & arrow punctures on fleshy mobs, pale bone cracks
 * on skeletons, dark steel gouges on Iron Golems).
 */
public final class WoundDecalAttachment {
	public enum WoundKind {
		SLASH,
		PUNCTURE
	}

	public enum WoundMaterial {
		NONE,
		FLESH,
		BONE,
		METAL
	}

	public static final float SURFACE_OFFSET = 0.0045f;

	public RigidBodyPart attachedPart;
	public final WoundKind kind;
	public final WoundMaterial material;
	public final int variant;
	public final int argbColor;
	public final WoundSurfaceProjector.ProjectedQuad localQuad;

	public WoundDecalAttachment(
		RigidBodyPart attachedPart,
		WoundKind kind,
		WoundMaterial material,
		int variant,
		int argbColor,
		WoundSurfaceProjector.ProjectedQuad localQuad
	) {
		this.attachedPart = attachedPart;
		this.kind = kind;
		this.material = material;
		this.variant = variant;
		this.argbColor = argbColor;
		this.localQuad = localQuad;
	}

	public static WoundMaterial classifyMaterial(LivingEntity entity, BloodProfile bloodProfile) {
		if (entity instanceof AbstractSkeleton) {
			return WoundMaterial.BONE;
		}
		if (entity instanceof IronGolem) {
			return WoundMaterial.METAL;
		}
		if (bloodProfile != null && bloodProfile.hasBlood()) {
			return WoundMaterial.FLESH;
		}
		return WoundMaterial.NONE;
	}

	public static int computeColor(WoundMaterial material, BloodProfile bloodProfile, boolean isWitherSkeleton) {
		return switch (material) {
			case FLESH -> {
				float r = bloodProfile != null ? Math.min(1.0f, bloodProfile.r() * 1.18f) : 0.56f;
				float g = bloodProfile != null ? Math.min(1.0f, bloodProfile.g() * 1.05f) : 0.04f;
				float b = bloodProfile != null ? Math.min(1.0f, bloodProfile.b() * 1.05f) : 0.04f;
				yield packArgb(0.95f, r, g, b);
			}
			case BONE -> isWitherSkeleton ? packArgb(0.92f, 0.72f, 0.72f, 0.74f) : packArgb(0.94f, 1.0f, 1.0f, 1.0f);
			case METAL -> packArgb(0.94f, 1.0f, 1.0f, 1.0f);
			case NONE -> 0;
		};
	}

	public static float targetHalfSize(WoundKind kind, WoundMaterial material) {
		if (kind == WoundKind.PUNCTURE) {
			return material == WoundMaterial.METAL ? 0.088f : 0.095f;
		}
		return material == WoundMaterial.METAL ? 0.175f : 0.145f;
	}

	public static WoundDecalAttachment createOnRigidPart(
		RigidBodyPart part,
		Vector3f worldHitPos,
		Vector3f worldInwardDir,
		WoundKind kind,
		WoundMaterial material,
		int argbColor,
		int seed
	) {
		if (part == null || material == WoundMaterial.NONE) {
			return null;
		}
		Vector3f localHit = part.rot.transformInverse(new Vector3f(worldHitPos).sub(part.pos), new Vector3f());
		Vector3f localInward = (worldInwardDir != null && worldInwardDir.lengthSquared() > 1e-5f)
			? part.rot.transformInverse(new Vector3f(worldInwardDir).normalize(), new Vector3f()).normalize()
			: new Vector3f(0.0f, 0.0f, 1.0f);
		float half = targetHalfSize(kind, material);
		WoundSurfaceProjector.ProjectedQuad quad = WoundSurfaceProjector.projectOntoSymmetricBox(
			part.halfExtents, localHit, localInward, half, half, SURFACE_OFFSET, seed
		);
		return new WoundDecalAttachment(part, kind, material, Math.floorMod(seed >>> 3, 3), argbColor, quad);
	}

	//? if modern_render {
	public void submit(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		float sinkY
	) {
		if (this.attachedPart == null || this.material == WoundMaterial.NONE) {
			return;
		}
		Vector3f c0 = new Vector3f();
		Vector3f c1 = new Vector3f();
		Vector3f c2 = new Vector3f();
		Vector3f c3 = new Vector3f();
		this.localQuad.writeCorners(c0, c1, c2, c3);

		this.attachedPart.rot.transform(c0).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c1).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c2).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c3).add(this.attachedPart.pos);
		c0.y -= sinkY;
		c1.y -= sinkY;
		c2.y -= sinkY;
		c3.y -= sinkY;

		Vector3f centerW = new Vector3f(c0).add(c2).mul(0.5f);
		double dx = centerW.x - cameraPos.x;
		double dy = centerW.y - cameraPos.y;
		double dz = centerW.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) {
			return;
		}

		Vector3f nW = this.attachedPart.rot.transform(this.localQuad.normalLocal(), new Vector3f()).normalize();
		BlockPos lightPos = BlockPos.containing(centerW.x + nW.x * 0.08, centerW.y + nW.y * 0.08, centerW.z + nW.z * 0.08);
		int light = LightTexture.pack(
			level.getBrightness(LightLayer.BLOCK, lightPos),
			level.getBrightness(LightLayer.SKY, lightPos)
		);

		c0.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c1.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c2.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c3.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);

		submitWorldQuad(
			poseStack, submitNodeCollector,
			c0, c1, c2, c3, nW,
			this.kind, this.material, this.variant,
			this.localQuad.flipU(), this.localQuad.flipV(), this.localQuad.swapUV(),
			this.argbColor, light
		);
	}

	public static void submitWorldQuad(
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vector3f c0, Vector3f c1, Vector3f c2, Vector3f c3,
		Vector3f normal,
		WoundKind kind,
		WoundMaterial material,
		int variant,
		boolean flipU,
		boolean flipV,
		boolean swapUV,
		int argbColor,
		int light
	) {
		Identifier tex = resolveTexture(kind, material, variant);
		if (tex == null) {
			return;
		}
		float[] uvs = computeCornerUvs(flipU, flipV, swapUV);
		Vector3f p0 = new Vector3f(c0);
		Vector3f p1 = new Vector3f(c1);
		Vector3f p2 = new Vector3f(c2);
		Vector3f p3 = new Vector3f(c3);
		Vector3f n = new Vector3f(normal);
		submitNodeCollector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(tex, false), (pose, vc) -> {
			emitVertex(pose, vc, p0, uvs[0], uvs[1], n, argbColor, light);
			emitVertex(pose, vc, p1, uvs[2], uvs[3], n, argbColor, light);
			emitVertex(pose, vc, p2, uvs[4], uvs[5], n, argbColor, light);
			emitVertex(pose, vc, p3, uvs[6], uvs[7], n, argbColor, light);
		});
	}

	private static Identifier resolveTexture(WoundKind kind, WoundMaterial material, int variant) {
		return switch (material) {
			case FLESH -> kind == WoundKind.PUNCTURE
				? BloodTextureRegistry.getWoundPunctureTexture(variant)
				: BloodTextureRegistry.getWoundSlashTexture(variant);
			case BONE -> BloodTextureRegistry.getBoneCrackTexture(variant);
			case METAL -> BloodTextureRegistry.getMetalScratchTexture(variant);
			case NONE -> null;
		};
	}
	//?} else {
	/*public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		float sinkY
	) {
		if (this.attachedPart == null || this.material == WoundMaterial.NONE) {
			return;
		}
		Vector3f c0 = new Vector3f();
		Vector3f c1 = new Vector3f();
		Vector3f c2 = new Vector3f();
		Vector3f c3 = new Vector3f();
		this.localQuad.writeCorners(c0, c1, c2, c3);

		this.attachedPart.rot.transform(c0).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c1).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c2).add(this.attachedPart.pos);
		this.attachedPart.rot.transform(c3).add(this.attachedPart.pos);
		c0.y -= sinkY;
		c1.y -= sinkY;
		c2.y -= sinkY;
		c3.y -= sinkY;

		Vector3f centerW = new Vector3f(c0).add(c2).mul(0.5f);
		double dx = centerW.x - cameraPos.x;
		double dy = centerW.y - cameraPos.y;
		double dz = centerW.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 64.0 * 64.0) {
			return;
		}

		Vector3f nW = this.attachedPart.rot.transform(this.localQuad.normalLocal(), new Vector3f()).normalize();
		BlockPos lightPos = BlockPos.containing(centerW.x + nW.x * 0.08, centerW.y + nW.y * 0.08, centerW.z + nW.z * 0.08);
		int light = LightTexture.pack(
			level.getBrightness(LightLayer.BLOCK, lightPos),
			level.getBrightness(LightLayer.SKY, lightPos)
		);

		c0.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c1.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c2.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);
		c3.sub((float) cameraPos.x, (float) cameraPos.y, (float) cameraPos.z);

		renderLocalOrWorldQuad(
			poseStack, bufferSource,
			c0, c1, c2, c3, nW,
			this.kind, this.material, this.variant,
			this.localQuad.flipU(), this.localQuad.flipV(), this.localQuad.swapUV(),
			this.argbColor, light
		);
	}

	public static void renderLocalOrWorldQuad(
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vector3f c0, Vector3f c1, Vector3f c2, Vector3f c3,
		Vector3f normal,
		WoundKind kind,
		WoundMaterial material,
		int variant,
		boolean flipU,
		boolean flipV,
		boolean swapUV,
		int argbColor,
		int light
	) {
		ResourceLocation tex = resolveTexture(kind, material, variant);
		if (tex == null) {
			return;
		}
		float[] uvs = computeCornerUvs(flipU, flipV, swapUV);
		VertexConsumer vc = bufferSource.getBuffer(RenderType.entityTranslucent(tex, false));
		PoseStack.Pose pose = poseStack.last();
		emitVertex(pose, vc, c0, uvs[0], uvs[1], normal, argbColor, light);
		emitVertex(pose, vc, c1, uvs[2], uvs[3], normal, argbColor, light);
		emitVertex(pose, vc, c2, uvs[4], uvs[5], normal, argbColor, light);
		emitVertex(pose, vc, c3, uvs[6], uvs[7], normal, argbColor, light);
	}

	private static ResourceLocation resolveTexture(WoundKind kind, WoundMaterial material, int variant) {
		return switch (material) {
			case FLESH -> kind == WoundKind.PUNCTURE
				? BloodTextureRegistry.getWoundPunctureTexture(variant)
				: BloodTextureRegistry.getWoundSlashTexture(variant);
			case BONE -> BloodTextureRegistry.getBoneCrackTexture(variant);
			case METAL -> BloodTextureRegistry.getMetalScratchTexture(variant);
			case NONE -> null;
		};
	}*/
	//?}

	private static float[] computeCornerUvs(boolean flipU, boolean flipV, boolean swapUV) {
		float u0 = flipU ? 1.0f : 0.0f;
		float u1 = flipU ? 0.0f : 1.0f;
		float v0 = flipV ? 1.0f : 0.0f;
		float v1 = flipV ? 0.0f : 1.0f;
		if (swapUV) {
			return new float[] { v0, u0, v0, u1, v1, u1, v1, u0 };
		}
		return new float[] { u0, v0, u1, v0, u1, v1, u0, v1 };
	}

	private static void emitVertex(
		PoseStack.Pose pose,
		VertexConsumer vc,
		Vector3f pos,
		float u,
		float v,
		Vector3f normal,
		int color,
		int light
	) {
		//? if >=1.21 {
		vc.addVertex(pose, pos.x, pos.y, pos.z)
			.setColor(color)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, normal.x, normal.y, normal.z);
		//?} else {
		/*vc.vertex(pose.pose(), pos.x, pos.y, pos.z)
			.color(color)
			.uv(u, v)
			.overlayCoords(OverlayTexture.NO_OVERLAY)
			.uv2(light)
			.normal(pose.normal(), normal.x, normal.y, normal.z)
			.endVertex();*/
		//?}
	}

	private static int packArgb(float a, float r, float g, float b) {
		//? if modern_render {
		return ARGB.colorFromFloat(a, r, g, b);
		//?} else if >=1.21 {
		/*return FastColor.ARGB32.colorFromFloat(a, r, g, b);*/
		//?} else {
		/*return FastColor.ARGB32.color(
			Mth.clamp(Math.round(a * 255.0f), 0, 255),
			Mth.clamp(Math.round(r * 255.0f), 0, 255),
			Mth.clamp(Math.round(g * 255.0f), 0, 255),
			Mth.clamp(Math.round(b * 255.0f), 0, 255)
		);*/
		//?}
	}
}
