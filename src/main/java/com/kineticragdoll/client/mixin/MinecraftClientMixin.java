package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.RagdollManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
//? if >=1.21.11 {
import org.jspecify.annotations.Nullable;
//?} else {
/*import org.jetbrains.annotations.Nullable;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftClientMixin {
	@Shadow
	public @Nullable LocalPlayer player;

	@Shadow
	public @Nullable HitResult hitResult;

	@Inject(
		method = "startAttack",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/phys/HitResult;getType()Lnet/minecraft/world/phys/HitResult$Type;"
		),
		cancellable = true
	)
	private void kineticRagdoll$meleeCorpseStrike(CallbackInfoReturnable<Boolean> cir) {
		if (this.player == null || this.hitResult == null) {
			return;
		}
		if (RagdollManager.getInstance().isDraggingCorpse()) {
			if (RagdollManager.getInstance().heaveAndReleaseDraggedCorpse(this.player)) {
				this.player.resetAttackStrengthTicker();
				if (!this.player.isSpectator()) {
					this.player.swing(InteractionHand.MAIN_HAND);
				}
				cir.setReturnValue(false);
				return;
			}
		}
		HitResult.Type type = this.hitResult.getType();
		if (type == HitResult.Type.ENTITY) {
			if (this.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof LivingEntity target) {
				if (target.isAlive() && !RagdollManager.getInstance().hasCorpseForEntity(target.getId())) {
					RagdollManager.getInstance().recordLocalPlayerAttack(this.player, target, ehr.getLocation());
					return;
				}
			} else {
				return;
			}
		}
		//? if >=1.21 {
		double reach = Math.max(4.2, this.player.entityInteractionRange());
		//?} else {
		/*double reach = this.player.isCreative() ? 5.0 : 4.2;
		*///?}
		if (type == HitResult.Type.BLOCK) {
			double blockDist = this.player.getEyePosition().distanceTo(this.hitResult.getLocation());
			reach = Math.min(reach, blockDist);
		}
		if (RagdollManager.getInstance().tryMeleeCorpse(this.player, reach)) {
			this.player.resetAttackStrengthTicker();
			if (!this.player.isSpectator()) {
				this.player.swing(InteractionHand.MAIN_HAND);
			}
			cir.setReturnValue(false);
		}
	}
}
