package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public class ItemInHandLayerMixin {
	@Redirect(
		method = "render(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;ILnet/minecraft/world/entity/LivingEntity;FFFFFF)V",
		at = @At(
			value = "FIELD",
			target = "Lnet/minecraft/client/model/EntityModel;young:Z"
		)
	)
	private boolean kineticRagdoll$skipPreHandBabyTranslate(EntityModel<?> model) {
		return !RagdollRenderContext.isActive() && model.young;
	}

	@Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideDisarmedWeapon(
		LivingEntity livingEntity,
		ItemStack itemStack,
		ItemDisplayContext displayContext,
		HumanoidArm arm,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		int packedLight,
		CallbackInfo ci
	) {
		RagdollRenderContext.ActiveRender active = RagdollRenderContext.current();
		if (active != null && active.isHandDisarmed(livingEntity, arm)) {
			ci.cancel();
		}
	}
}
