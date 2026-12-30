package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.LivingEntityRenderStateDuck;
import com.kineticragdoll.client.ragdoll.RagdollPoseSnapshot;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
public class LivingEntityRenderStateMixin implements LivingEntityRenderStateDuck {
	@Unique
	private @Nullable RagdollPoseSnapshot kineticRagdoll$pose;

	@Unique
	private int kineticRagdoll$entityId = -1;

	@Override
	public @Nullable RagdollPoseSnapshot kineticRagdoll$getPose() {
		return this.kineticRagdoll$pose;
	}

	@Override
	public void kineticRagdoll$setPose(@Nullable RagdollPoseSnapshot pose) {
		this.kineticRagdoll$pose = pose;
	}

	@Override
	public int kineticRagdoll$getEntityId() {
		return this.kineticRagdoll$entityId;
	}

	@Override
	public void kineticRagdoll$setEntityId(int entityId) {
		this.kineticRagdoll$entityId = entityId;
	}
}
