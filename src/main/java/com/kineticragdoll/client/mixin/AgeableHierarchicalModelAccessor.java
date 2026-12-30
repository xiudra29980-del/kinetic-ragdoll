package com.kineticragdoll.client.mixin;

import net.minecraft.client.model.AgeableHierarchicalModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AgeableHierarchicalModel.class)
public interface AgeableHierarchicalModelAccessor {
	@Accessor("youngScaleFactor")
	float kineticRagdoll$getYoungScaleFactor();

	@Accessor("bodyYOffset")
	float kineticRagdoll$getBodyYOffset();
}
