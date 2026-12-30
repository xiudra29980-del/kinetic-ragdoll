package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HierarchicalModel.class)
public abstract class HierarchicalModelMixin<E extends Entity> extends EntityModel<E> {
	@Inject(method = "renderToBuffer", at = @At("HEAD"))
	private void kineticRagdoll$applyPoseBeforeLayerRender(
		//? if >=1.21 {
		PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, int color, CallbackInfo ci
		//?} else {
		/*PoseStack poseStack, VertexConsumer vertexConsumer, int packedLight, int packedOverlay, float red, float green, float blue, float alpha, CallbackInfo ci
		*///?}
	) {
		RagdollPoseSnapshot pose = RagdollRenderContext.currentPose();
		if (pose != null) {
			ModelPoseApplier.apply(this, pose);
		}
	}
}
