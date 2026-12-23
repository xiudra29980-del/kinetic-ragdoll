package com.kineticragdoll.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererAccessor<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {
	@Invoker("scale")
	void kineticRagdoll$invokeScale(S renderState, PoseStack poseStack);

	@Invoker("setupRotations")
	void kineticRagdoll$invokeSetupRotations(S renderState, PoseStack poseStack, float bodyRot, float scale);

	@Invoker("isBodyVisible")
	boolean kineticRagdoll$invokeIsBodyVisible(S renderState);

	@Invoker("getRenderType")
	@Nullable RenderType kineticRagdoll$invokeGetRenderType(S renderState, boolean bodyVisible, boolean translucent, boolean glowing);

	@Invoker("getModelTint")
	int kineticRagdoll$invokeGetModelTint(S renderState);
}
