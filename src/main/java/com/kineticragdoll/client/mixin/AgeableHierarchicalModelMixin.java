package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.AgeableHierarchicalModel;
import net.minecraft.client.model.HierarchicalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AgeableHierarchicalModel.class)
public abstract class AgeableHierarchicalModelMixin<E extends net.minecraft.world.entity.Entity> extends HierarchicalModel<E> {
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
		if (this.young) {
			poseStack.pushPose();
			float f = ((AgeableHierarchicalModelAccessor) this).kineticRagdoll$getYoungScaleFactor();
			poseStack.scale(f, f, f);
			//? if >=1.21 {
			this.root().render(poseStack, vertexConsumer, packedLight, packedOverlay, color);
			//?} else {
			/*this.root().render(poseStack, vertexConsumer, packedLight, packedOverlay, red, green, blue, alpha);
			*///?}
			poseStack.popPose();
			ci.cancel();
		}
	}
}
