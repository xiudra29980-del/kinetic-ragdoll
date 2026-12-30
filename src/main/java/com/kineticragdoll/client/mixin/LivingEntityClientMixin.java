package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.ragdoll.RagdollManager;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityClientMixin extends Entity {
	protected LivingEntityClientMixin(EntityType<?> entityType, Level level) {
		super(entityType, level);
	}

	@Inject(method = "handleEntityEvent", at = @At("HEAD"), cancellable = true)
	private void kineticRagdoll$suppressDeathPoof(byte eventId, CallbackInfo ci) {
		if (eventId == 60 && this.level().isClientSide()
			&& RagdollConfig.get().suppressDeathPoof
			&& RagdollManager.getInstance().wasDeathHandled(this.getId())) {
			ci.cancel();
		}
	}

	@Inject(method = "handleEntityEvent", at = @At("RETURN"))
	private void kineticRagdoll$spawnRagdollOnDeathEvent(byte eventId, CallbackInfo ci) {
		if (eventId == 3 && this.level().isClientSide()) {
			RagdollManager.getInstance().onEntityDeath((LivingEntity) (Object) this);
		}
	}

	@Inject(method = "tickDeath", at = @At("HEAD"))
	private void kineticRagdoll$fallbackSpawnOnTickDeath(CallbackInfo ci) {
		if (this.level().isClientSide()) {
			LivingEntity self = (LivingEntity) (Object) this;
			if (!RagdollManager.getInstance().wasDeathHandled(self.getId())) {
				RagdollManager.getInstance().onEntityDeath(self);
			}
		}
	}
}
