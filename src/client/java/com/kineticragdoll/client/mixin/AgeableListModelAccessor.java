package com.kineticragdoll.client.mixin;

import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AgeableListModel.class)
public interface AgeableListModelAccessor {
	@Accessor("scaleHead")
	boolean kineticRagdoll$getScaleHead();

	@Accessor("babyYHeadOffset")
	float kineticRagdoll$getBabyYHeadOffset();

	@Accessor("babyZHeadOffset")
	float kineticRagdoll$getBabyZHeadOffset();

	@Accessor("babyHeadScale")
	float kineticRagdoll$getBabyHeadScale();

	@Accessor("babyBodyScale")
	float kineticRagdoll$getBabyBodyScale();

	@Accessor("bodyYOffset")
	float kineticRagdoll$getBodyYOffset();

	@Invoker("headParts")
	Iterable<ModelPart> kineticRagdoll$invokeHeadParts();

	@Invoker("bodyParts")
	Iterable<ModelPart> kineticRagdoll$invokeBodyParts();
}
