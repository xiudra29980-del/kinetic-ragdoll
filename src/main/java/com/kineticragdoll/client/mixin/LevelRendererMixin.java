package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.RagdollManager;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.LevelRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class LevelRendererMixin {
	@Shadow
	private @Nullable ClientLevel level;

	@Inject(method = "extractVisibleEntities", at = @At("HEAD"))
	private void kineticRagdoll$stepPhysics(
		Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState levelRenderState, CallbackInfo ci
	) {
		if (this.level != null) {
			RagdollManager.getInstance().stepFrame(this.level);
		}
	}

	@Inject(method = "extractVisibleEntities", at = @At("RETURN"))
	private void kineticRagdoll$emitRagdollRenderStates(
		Camera camera, Frustum frustum, DeltaTracker deltaTracker, LevelRenderState levelRenderState, CallbackInfo ci
	) {
		if (this.level != null) {
			RagdollManager.getInstance().collectVisibleRenderStates(
				this.level,
				frustum,
				camera.position(),
				levelRenderState.entityRenderStates
			);
		}
	}

	@Inject(method = "submitEntities", at = @At("HEAD"))
	private void kineticRagdoll$submitWorldProps(
		PoseStack poseStack, LevelRenderState levelRenderState, SubmitNodeCollector submitNodeCollector, CallbackInfo ci
	) {
		if (this.level != null) {
			RagdollManager.getInstance().submitWorldProps(
				this.level,
				poseStack,
				submitNodeCollector,
				levelRenderState.cameraRenderState.pos
			);
		}
	}
}
