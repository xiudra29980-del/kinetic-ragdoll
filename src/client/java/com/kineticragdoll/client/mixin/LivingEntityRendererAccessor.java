package com.kineticragdoll.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntityRenderer.class)
public interface LivingEntityRendererAccessor<T extends LivingEntity, M extends EntityModel<T>> {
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
