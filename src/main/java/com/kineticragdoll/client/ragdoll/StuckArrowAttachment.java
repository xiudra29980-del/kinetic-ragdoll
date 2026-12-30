package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.physics.RigidBodyPart;
import com.mojang.blaze3d.vertex.PoseStack;
//? if modern_render {
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.projectile.ArrowModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
//?} else {
/*import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;*/
//?}
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.entity.SpectralArrowRenderer;
import net.minecraft.client.renderer.entity.TippableArrowRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Attaches an arrow in the local frame of the struck RigidBodyPart so stuck arrows
 * tumble accurately with that exact head/torso/limb (and even ride severed limbs if gibbed).
 */
public final class StuckArrowAttachment {
	public enum ArrowKind {
		NORMAL,
		TIPPED,
		SPECTRAL
	}

	//? if modern_render {
	private static ArrowModel sharedArrowModel;
	private static final ArrowRenderState SHARED_ARROW_STATE = new ArrowRenderState();
	//?}

	public RigidBodyPart attachedPart;
	public final Vector3f localOffset = new Vector3f();
	public final Vector3f localDirection = new Vector3f(1.0f, 0.0f, 0.0f);
	public final ArrowKind kind;
	public boolean wallPinArrow;

	public StuckArrowAttachment(
		RigidBodyPart attachedPart,
		Vector3f worldHitPos,
		Vector3f worldFlightDir,
		ArrowKind kind
	) {
		this.attachedPart = attachedPart;
		this.kind = kind;

		// Clamp local attachment offset onto the struck part's surface/interior so it never floats
		Vector3f rel = new Vector3f(worldHitPos).sub(attachedPart.pos);
		Vector3f local = attachedPart.rot.transformInverse(rel, new Vector3f());
		local.x = Math.max(-attachedPart.halfExtents.x * 0.85f, Math.min(attachedPart.halfExtents.x * 0.85f, local.x));
		local.y = Math.max(-attachedPart.halfExtents.y * 0.85f, Math.min(attachedPart.halfExtents.y * 0.85f, local.y));
		local.z = Math.max(-attachedPart.halfExtents.z * 0.85f, Math.min(attachedPart.halfExtents.z * 0.85f, local.z));
		this.localOffset.set(local);

		Vector3f dirNorm = worldFlightDir.lengthSquared() > 1e-4f
			? new Vector3f(worldFlightDir).normalize()
			: new Vector3f(0.0f, -0.3f, 1.0f).normalize();
		attachedPart.rot.transformInverse(dirNorm, this.localDirection).normalize();
	}

	//? if modern_render {
	public void submit(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		float sinkY
	) {
		submit(level, poseStack, submitNodeCollector, cameraPos, sinkY, null);
	}

	public void submit(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		float sinkY,
		com.kineticragdoll.physics.RagdollSimulation.WallPinConstraint activeWallPin
	) {
	//?} else {
	/*public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		float sinkY
	) {
		render(level, poseStack, bufferSource, cameraPos, sinkY, null);
	}

	public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		float sinkY,
		com.kineticragdoll.physics.RagdollSimulation.WallPinConstraint activeWallPin
	) {*/
	//?}
		if (this.attachedPart == null) {
			return;
		}

		Vector3f worldPos;
		Vector3f worldDir;
		if (this.wallPinArrow && activeWallPin != null && activeWallPin.isLocked()) {
			// While pinned to a solid wall, keep the arrow shaft firmly embedded straight into the wall face
			worldDir = new Vector3f(activeWallPin.getArrowDirWorld()).normalize();
			worldPos = new Vector3f(activeWallPin.getWallSurfacePos()).fma(-0.07f, worldDir);
			worldPos.y -= sinkY;
		} else {
			worldPos = this.attachedPart.rot.transform(this.localOffset, new Vector3f()).add(this.attachedPart.pos);
			worldPos.y -= sinkY;
			worldDir = this.attachedPart.rot.transform(this.localDirection, new Vector3f()).normalize();
		}

		double dx = worldPos.x - cameraPos.x;
		double dy = worldPos.y - cameraPos.y;
		double dz = worldPos.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 72.0 * 72.0) {
			return;
		}

		BlockPos probePos = BlockPos.containing(worldPos.x, worldPos.y + 0.1, worldPos.z);
		int light = LightTexture.pack(
			level.getBrightness(LightLayer.BLOCK, probePos),
			level.getBrightness(LightLayer.SKY, probePos)
		);

		// ArrowModel points along +X (shaft -12..+4 px). Orient +X along worldDir so tip embeds inside body.
		Quaternionf rot = new Quaternionf().rotationTo(1.0f, 0.0f, 0.0f, worldDir.x, worldDir.y, worldDir.z);

		poseStack.pushPose();
		poseStack.translate((float) dx, (float) dy, (float) dz);
		poseStack.mulPose(rot);
		//? if modern_render {
		submitArrowModel(poseStack, submitNodeCollector, this.kind, light, 0);
		//?} else {
		/*renderArrowMesh(poseStack, bufferSource, this.kind, light);*/
		//?}
		poseStack.popPose();
	}

	//? if modern_render {
	/**
	 * Shared submission helper used for corpse/limb-attached arrows as well as live NPC wound arrows.
	 */
	public static void submitArrowModel(
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		ArrowKind kind,
		int light,
		int outlineColor
	) {
		if (sharedArrowModel == null) {
			sharedArrowModel = new ArrowModel(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.ARROW));
		}

		Identifier tex = switch (kind) {
			case SPECTRAL -> SpectralArrowRenderer.SPECTRAL_ARROW_LOCATION;
			case TIPPED -> TippableArrowRenderer.TIPPED_ARROW_LOCATION;
			case NORMAL -> TippableArrowRenderer.NORMAL_ARROW_LOCATION;
		};

		submitNodeCollector.submitModel(
			sharedArrowModel,
			SHARED_ARROW_STATE,
			poseStack,
			RenderTypes.entityCutout(tex),
			light,
			OverlayTexture.NO_OVERLAY,
			outlineColor,
			null
		);
	}
	//?} else {
	/*public static void renderArrowMesh(
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		ArrowKind kind,
		int light
	) {
		ResourceLocation tex = switch (kind) {
			case SPECTRAL -> SpectralArrowRenderer.SPECTRAL_ARROW_LOCATION;
			case TIPPED -> TippableArrowRenderer.TIPPED_ARROW_LOCATION;
			case NORMAL -> TippableArrowRenderer.NORMAL_ARROW_LOCATION;
		};

		poseStack.pushPose();
		poseStack.mulPose(Axis.XP.rotationDegrees(45.0F));
		poseStack.scale(0.05625F, 0.05625F, 0.05625F);
		poseStack.translate(-4.0F, 0.0F, 0.0F);

		VertexConsumer vc = bufferSource.getBuffer(RenderType.entityCutout(tex));
		PoseStack.Pose pose = poseStack.last();

		arrowVertex(pose, vc, -7, -2, -2, 0.0F, 0.15625F, -1, 0, 0, light);
		arrowVertex(pose, vc, -7, -2, 2, 0.15625F, 0.15625F, -1, 0, 0, light);
		arrowVertex(pose, vc, -7, 2, 2, 0.15625F, 0.3125F, -1, 0, 0, light);
		arrowVertex(pose, vc, -7, 2, -2, 0.0F, 0.3125F, -1, 0, 0, light);
		arrowVertex(pose, vc, -7, 2, -2, 0.0F, 0.15625F, 1, 0, 0, light);
		arrowVertex(pose, vc, -7, 2, 2, 0.15625F, 0.15625F, 1, 0, 0, light);
		arrowVertex(pose, vc, -7, -2, 2, 0.15625F, 0.3125F, 1, 0, 0, light);
		arrowVertex(pose, vc, -7, -2, -2, 0.0F, 0.3125F, 1, 0, 0, light);

		for (int i = 0; i < 4; i++) {
			poseStack.mulPose(Axis.XP.rotationDegrees(90.0F));
			PoseStack.Pose finPose = poseStack.last();
			arrowVertex(finPose, vc, -8, -2, 0, 0.0F, 0.0F, 0, 1, 0, light);
			arrowVertex(finPose, vc, 8, -2, 0, 0.5F, 0.0F, 0, 1, 0, light);
			arrowVertex(finPose, vc, 8, 2, 0, 0.5F, 0.15625F, 0, 1, 0, light);
			arrowVertex(finPose, vc, -8, 2, 0, 0.0F, 0.15625F, 0, 1, 0, light);
		}

		poseStack.popPose();
	}

	private static void arrowVertex(
		PoseStack.Pose pose,
		VertexConsumer vc,
		int x,
		int y,
		int z,
		float u,
		float v,
		int nx,
		int ny,
		int nz,
		int light
	) {
		arrowVertexImpl(pose, vc, x, y, z, u, v, nx, ny, nz, light);
	}*/
	//?}

	//? if legacy_render && >=1.21 {
	/*private static void arrowVertexImpl(
		PoseStack.Pose pose,
		VertexConsumer vc,
		int x,
		int y,
		int z,
		float u,
		float v,
		int nx,
		int ny,
		int nz,
		int light
	) {
		vc.addVertex(pose, (float) x, (float) y, (float) z)
			.setColor(-1)
			.setUv(u, v)
			.setOverlay(OverlayTexture.NO_OVERLAY)
			.setLight(light)
			.setNormal(pose, (float) nx, (float) nz, (float) ny);
	}*/
	//?} else if legacy_render {
	/*private static void arrowVertexImpl(
		PoseStack.Pose pose,
		VertexConsumer vc,
		int x,
		int y,
		int z,
		float u,
		float v,
		int nx,
		int ny,
		int nz,
		int light
	) {
		vc.vertex(pose.pose(), (float) x, (float) y, (float) z)
			.color(-1)
			.uv(u, v)
			.overlayCoords(OverlayTexture.NO_OVERLAY)
			.uv2(light)
			.normal(pose.normal(), (float) nx, (float) nz, (float) ny)
			.endVertex();
	}*/
	//?}
}
