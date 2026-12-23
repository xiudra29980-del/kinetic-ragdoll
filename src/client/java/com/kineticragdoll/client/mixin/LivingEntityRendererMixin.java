package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
	@Shadow
	protected M model;

	@Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$cancelVanillaDeathRotation(
		T entity, PoseStack poseStack, float bob, float bodyRot, float partialTick, float scale, CallbackInfo ci
	) {
		if (RagdollRenderContext.isActive()) {
			ci.cancel();
		}
	}

	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseNameplate(T entity, CallbackInfoReturnable<Boolean> cir) {
		if (RagdollRenderContext.isActive()) {
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "getShadowRadius(Lnet/minecraft/world/entity/LivingEntity;)F", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseCircleShadow(T entity, CallbackInfoReturnable<Float> cir) {
		if (RagdollRenderContext.isActive()) {
			cir.setReturnValue(0.0F);
		}
	}

	@Inject(method = "getOverlayCoords", at = @At("HEAD"), cancellable = true)
	private static void kineticRagdoll$suppressDeathRedTint(
		LivingEntity entity, float whiteOverlayProgress, CallbackInfoReturnable<Integer> cir
	) {
		RagdollRenderContext.ActiveRender active = RagdollRenderContext.current();
		if (active != null && active.suppressRedOverlay()) {
			cir.setReturnValue(OverlayTexture.pack(OverlayTexture.u(whiteOverlayProgress), OverlayTexture.v(false)));
		}
	}

	@Inject(
		method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/model/EntityModel;prepareMobModel(Lnet/minecraft/world/entity/Entity;FFF)V",
			shift = At.Shift.BEFORE
		)
	)
	private void kineticRagdoll$snapshotCleanModelBeforeCorpsePose(
		T entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, CallbackInfo ci
	) {
		RagdollRenderContext.ActiveRender active = RagdollRenderContext.current();
		if (active != null) {
			active.snapshotModelIfAbsent(this.model);
		}
	}

	@Inject(
		method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V",
			shift = At.Shift.AFTER
		)
	)
	private void kineticRagdoll$applyPoseAfterSetupAnim(
		T entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, CallbackInfo ci
	) {
		RagdollPoseSnapshot pose = RagdollRenderContext.currentPose();
		if (pose != null) {
			ModelPoseApplier.apply(this.model, pose);
		}
	}

	@Inject(
		method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
		at = @At(
			value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"
		)
	)
	@SuppressWarnings("unchecked")
	private void kineticRagdoll$renderLiveStuckArrows(
		T entity, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight, CallbackInfo ci
	) {
		if (RagdollRenderContext.isActive() || entity.isInvisible() || entity instanceof Player || entity.isDeadOrDying() || entity.deathTime > 0) {
			return;
		}
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || !cfg.stuckArrowsEnabled) {
			return;
		}
		RagdollManager manager = RagdollManager.getInstance();
		if (!manager.hasArrowsForEntity(entity.getId()) || !manager.shouldRagdoll(entity)) {
			return;
		}
		manager.bindAndRenderLiveArrows(
			entity,
			(LivingEntityRenderer<T, M>) (Object) this,
			this.model,
			poseStack,
			bufferSource,
			packedLight,
			partialTick
		);
	}
}
