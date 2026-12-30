package com.kineticragdoll.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
//? if >=1.21.11 {
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jspecify.annotations.Nullable;
//?} else {
/*import net.minecraft.client.renderer.RenderType;
import org.jetbrains.annotations.Nullable;
*///?}
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntityRenderer.class)
//? if >=1.21.11 {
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
//?} else if >=1.21 {
/*public interface LivingEntityRendererAccessor<T extends LivingEntity, M extends EntityModel<T>> {
	@Invoker("scale")
	void kineticRagdoll$invokeScale(T entity, PoseStack poseStack, float partialTick);

	@Invoker("setupRotations")
	void kineticRagdoll$invokeSetupRotations(T entity, PoseStack poseStack, float bob, float bodyRot, float partialTick, float scale);

	@Invoker("isBodyVisible")
	boolean kineticRagdoll$invokeIsBodyVisible(T entity);

	@Invoker("getRenderType")
	@Nullable RenderType kineticRagdoll$invokeGetRenderType(T entity, boolean bodyVisible, boolean translucent, boolean glowing);

	@Invoker("getWhiteOverlayProgress")
	float kineticRagdoll$invokeGetWhiteOverlayProgress(T entity, float partialTick);

	@Invoker("getAttackAnim")
	float kineticRagdoll$invokeGetAttackAnim(T entity, float partialTick);

	@Invoker("getBob")
	float kineticRagdoll$invokeGetBob(T entity, float partialTick);
}
*///?} else {
/*public interface LivingEntityRendererAccessor<T extends LivingEntity, M extends EntityModel<T>> {
	@Invoker("scale")
	void kineticRagdoll$invokeScale(T entity, PoseStack poseStack, float partialTick);

	@Invoker("setupRotations")
	void kineticRagdoll$invokeSetupRotations(T entity, PoseStack poseStack, float bob, float bodyRot, float partialTick);

	@Invoker("isBodyVisible")
	boolean kineticRagdoll$invokeIsBodyVisible(T entity);

	@Invoker("getRenderType")
	@Nullable RenderType kineticRagdoll$invokeGetRenderType(T entity, boolean bodyVisible, boolean translucent, boolean glowing);

	@Invoker("getWhiteOverlayProgress")
	float kineticRagdoll$invokeGetWhiteOverlayProgress(T entity, float partialTick);

	@Invoker("getAttackAnim")
	float kineticRagdoll$invokeGetAttackAnim(T entity, float partialTick);

	@Invoker("getBob")
	float kineticRagdoll$invokeGetBob(T entity, float partialTick);
}
*///?}
