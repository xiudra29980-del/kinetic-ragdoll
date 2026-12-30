package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AgeableListModel.class)
public abstract class AgeableListModelMixin<E extends net.minecraft.world.entity.Entity> extends EntityModel<E> {
	@Shadow
	protected abstract Iterable<ModelPart> headParts();

	@Shadow
	protected abstract Iterable<ModelPart> bodyParts();

	@Inject(method = "renderToBuffer", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$applyPoseAndBabyScale(
		//? if >=1.21 {
		PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, int color, CallbackInfo ci
		//?} else {
		/*PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, CallbackInfo ci
		*///?}
	) {
		RagdollPoseSnapshot pose = RagdollRenderContext.currentPose();
		if (pose == null) {
			return;
		}
		ModelPoseApplier.apply(this, pose);
		if (!this.young) {
			return;
		}

		AgeableListModelAccessor acc = (AgeableListModelAccessor) this;
		float headScale = acc.kineticRagdoll$getScaleHead() ? 1.5F / acc.kineticRagdoll$getBabyHeadScale() : 1.0F;
		float bodyScale = 1.0F / acc.kineticRagdoll$getBabyBodyScale();

		//? if >=1.21 {
		kineticRagdoll$renderScaledParts(this.headParts(), headScale, poseStack, vertexConsumer, packedLight, packedOverlay, color);
		kineticRagdoll$renderScaledParts(this.bodyParts(), bodyScale, poseStack, vertexConsumer, packedLight, packedOverlay, color);
		//?} else {
		/*kineticRagdoll$renderScaledParts(this.headParts(), headScale, poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		kineticRagdoll$renderScaledParts(this.bodyParts(), bodyScale, poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
		*///?}
		ci.cancel();
	}

	@Unique
	private static void kineticRagdoll$renderScaledParts(
		Iterable<ModelPart> parts,
		float groupScale,
		PoseStack poseStack,
		VertexConsumer vertexConsumer,
		int packedLight,
		int packedOverlay,
		//? if >=1.21 {
		int color
		//?} else {
		/*float red,
		float green,
		float blue,
		float alpha
		*///?}
	) {
		for (ModelPart part : parts) {
			float sx = part.xScale;
			float sy = part.yScale;
			float sz = part.zScale;
			part.xScale = sx * groupScale;
			part.yScale = sy * groupScale;
			part.zScale = sz * groupScale;
			try {
				//? if >=1.21 {
				part.render(poseStack, vertexConsumer, packedLight, packedOverlay, color);
				//?} else {
				/*part.render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
				*///?}
			} finally {
				part.xScale = sx;
				part.yScale = sy;
				part.zScale = sz;
			}
		}
	}
}
