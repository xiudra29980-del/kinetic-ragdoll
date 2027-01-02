package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.config.RagdollConfig;
//? if modern_render {
import com.kineticragdoll.client.ragdoll.LivingEntityRenderStateDuck;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
//?} else {
/*import com.kineticragdoll.client.ragdoll.RagdollRenderContext;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;*/
//?}
import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
//? if modern_render {
public abstract class LivingEntityRendererMixin<T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> {
	@Shadow
	protected M model;

	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void kineticRagdoll$captureEntityIdForLiveArrows(
		T entity, S state, float partialTick, CallbackInfo ci
	) {
		if (state instanceof LivingEntityRenderStateDuck duck) {
			RagdollConfig cfg = RagdollConfig.get();
			boolean eligible = cfg.enabled
				&& (cfg.stuckArrowsEnabled || cfg.woundDecalsEnabled)
				&& !(entity instanceof Player)
				&& !entity.isDeadOrDying()
				&& entity.deathTime == 0
				&& RagdollManager.getInstance().shouldRagdoll(entity);
			duck.kineticRagdoll$setEntityId(eligible ? entity.getId() : -1);
		}
	}

	@Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$cancelVanillaDeathRotation(
		S state, PoseStack poseStack, float bodyRot, float scale, CallbackInfo ci
	) {
		if (state instanceof LivingEntityRenderStateDuck duck && duck.kineticRagdoll$getPose() != null) {
			ci.cancel();
		}
	}

	@Inject(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V",
			shift = At.Shift.AFTER
		)
	)
	private void kineticRagdoll$applyPoseBeforeLayers(
		S state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState cameraRenderState, CallbackInfo ci
	) {
		if (state instanceof LivingEntityRenderStateDuck duck) {
			RagdollPoseSnapshot pose = duck.kineticRagdoll$getPose();
			if (pose != null) {
				ModelPoseApplier.apply(this.model, pose);
			}
		}
	}

	@Inject(
		method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/CameraRenderState;)V",
		at = @At(
			value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;popPose()V"
		)
	)
	@SuppressWarnings("unchecked")
	private void kineticRagdoll$renderLiveStuckArrows(
		S state, PoseStack poseStack, SubmitNodeCollector submitNodeCollector, CameraRenderState cameraRenderState, CallbackInfo ci
	) {
		if (!(state instanceof LivingEntityRenderStateDuck duck) || duck.kineticRagdoll$getPose() != null || state.isInvisible) {
			return;
		}
		int entityId = duck.kineticRagdoll$getEntityId();
		if (entityId < 0) {
			return;
		}
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || (!cfg.stuckArrowsEnabled && !cfg.woundDecalsEnabled)) {
			return;
		}
		RagdollManager manager = RagdollManager.getInstance();
		boolean renderArrows = cfg.stuckArrowsEnabled && manager.hasArrowsForEntity(entityId);
		boolean renderWounds = cfg.woundDecalsEnabled && manager.hasWoundsForEntity(entityId);
		if (!renderArrows && !renderWounds) {
			return;
		}
		this.model.setupAnim(state);
		if (renderArrows) {
			manager.bindAndRenderLiveArrows(
				entityId,
				(LivingEntityRenderer<T, S, M>) (Object) this,
				this.model,
				state,
				poseStack,
				submitNodeCollector
			);
		}
		if (renderWounds) {
			manager.bindAndRenderLiveWounds(
				entityId,
				(LivingEntityRenderer<T, S, M>) (Object) this,
				this.model,
				state,
				poseStack,
				submitNodeCollector,
				cfg.bloodEnabled
			);
		}
	}

	@Inject(method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseCircleShadow(S state, CallbackInfoReturnable<Float> cir) {
		if (state instanceof LivingEntityRenderStateDuck duck && duck.kineticRagdoll$getPose() != null) {
			cir.setReturnValue(0.0F);
		}
	}
}
//?} else {
/*public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
	@Shadow
	protected M model;

	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;)Z", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseNameplate(T entity, CallbackInfoReturnable<Boolean> cir) {
		if (RagdollRenderContext.isActive()) {
			cir.setReturnValue(false);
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
		if (!cfg.enabled || (!cfg.stuckArrowsEnabled && !cfg.woundDecalsEnabled)) {
			return;
		}
		RagdollManager manager = RagdollManager.getInstance();
		boolean renderArrows = cfg.stuckArrowsEnabled && manager.hasArrowsForEntity(entity.getId());
		boolean renderWounds = cfg.woundDecalsEnabled && manager.hasWoundsForEntity(entity.getId());
		if ((!renderArrows && !renderWounds) || !manager.shouldRagdoll(entity)) {
			return;
		}
		if (renderArrows) {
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
		if (renderWounds) {
			manager.bindAndRenderLiveWounds(
				entity,
				(LivingEntityRenderer<T, M>) (Object) this,
				this.model,
				poseStack,
				bufferSource,
				packedLight,
				partialTick,
				cfg.bloodEnabled
			);
		}
	}*/
//?}
	//? if legacy_render && >=1.21 {
	/*@Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$cancelVanillaDeathRotation(
		T entity, PoseStack poseStack, float bob, float bodyRot, float partialTick, float scale, CallbackInfo ci
	) {
		if (RagdollRenderContext.isActive()) {
			ci.cancel();
		}
	}

	@Inject(method = "getShadowRadius(Lnet/minecraft/world/entity/LivingEntity;)F", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseCircleShadow(T entity, CallbackInfoReturnable<Float> cir) {
		if (RagdollRenderContext.isActive()) {
			cir.setReturnValue(0.0F);
		}
	}
}*/
	//?} else if legacy_render {
	/*@Inject(method = "setupRotations", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$cancelVanillaDeathRotation(
		T entity, PoseStack poseStack, float bob, float bodyRot, float partialTick, CallbackInfo ci
	) {
		if (RagdollRenderContext.isActive()) {
			ci.cancel();
		}
	}
}*/
	//?}
