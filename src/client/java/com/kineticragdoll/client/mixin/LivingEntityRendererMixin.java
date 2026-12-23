package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.ragdoll.LivingEntityRenderStateDuck;
import com.kineticragdoll.client.ragdoll.ModelPoseApplier;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntityRenderer.class)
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
				&& cfg.stuckArrowsEnabled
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
		if (!cfg.enabled || !cfg.stuckArrowsEnabled) {
			return;
		}
		RagdollManager manager = RagdollManager.getInstance();
		if (!manager.hasArrowsForEntity(entityId)) {
			return;
		}
		this.model.setupAnim(state);
		manager.bindAndRenderLiveArrows(
			entityId,
			(LivingEntityRenderer<T, S, M>) (Object) this,
			this.model,
			state,
			poseStack,
			submitNodeCollector
		);
	}

	@Inject(method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$hideCorpseCircleShadow(S state, CallbackInfoReturnable<Float> cir) {
		if (state instanceof LivingEntityRenderStateDuck duck && duck.kineticRagdoll$getPose() != null) {
			cir.setReturnValue(0.0F);
		}
	}
}
