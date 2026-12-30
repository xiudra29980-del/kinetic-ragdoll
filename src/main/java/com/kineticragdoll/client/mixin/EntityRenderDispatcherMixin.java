package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.RagdollManager;
//? if <1.21 {
/*import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
//? if >=1.21.11 {
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
//?} else {
/*import net.minecraft.world.entity.projectile.AbstractArrow;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void kineticRagdoll$suppressOriginalEntityRender(
		E entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir
	) {
		if (entity instanceof LivingEntity living && RagdollManager.getInstance().shouldSuppressVanillaRender(living)) {
			cir.setReturnValue(false);
		} else if (entity instanceof AbstractArrow arrow && RagdollManager.getInstance().shouldSuppressArrowRender(arrow)) {
			cir.setReturnValue(false);
		}
	}

//? if <1.21 {
	/*@Inject(method = "renderShadow", at = @At("HEAD"), cancellable = true)
	private static void kineticRagdoll$hideCorpseCircleShadow(
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Entity entity,
		float weight,
		float partialTick,
		LevelReader level,
		float radius,
		CallbackInfo ci
	) {
		if (RagdollRenderContext.isActive()) {
			ci.cancel();
		}
	}
*///?}
}
