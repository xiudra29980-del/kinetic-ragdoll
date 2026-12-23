package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.LivingEntityRenderStateDuck;
import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.OutlineBufferSource;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelFeatureRenderer.class)
public class ModelFeatureRendererMixin {
	@Inject(
		method = "renderModel",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V",
			shift = At.Shift.AFTER
		)
	)
	private <S> void kineticRagdoll$applyPoseAfterModelSetupAnim(
		SubmitNodeStorage.ModelSubmit<S> modelSubmit,
		RenderType renderType,
		VertexConsumer vertexConsumer,
		OutlineBufferSource outlineBufferSource,
		MultiBufferSource.BufferSource bufferSource,
		CallbackInfo ci
	) {
		if (modelSubmit.state() instanceof LivingEntityRenderStateDuck duck) {
			RagdollPoseSnapshot pose = duck.kineticRagdoll$getPose();
			if (pose != null) {
				ModelPoseApplier.apply(modelSubmit.model(), pose);
			}
		}
	}
}
