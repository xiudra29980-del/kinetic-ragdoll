package com.kineticragdoll.client.ragdoll;

import org.jspecify.annotations.Nullable;

public interface LivingEntityRenderStateDuck {
	@Nullable RagdollPoseSnapshot kineticRagdoll$getPose();

	void kineticRagdoll$setPose(@Nullable RagdollPoseSnapshot pose);

	default int kineticRagdoll$getEntityId() {
		return -1;
	}

	default void kineticRagdoll$setEntityId(int entityId) {
	}
}
