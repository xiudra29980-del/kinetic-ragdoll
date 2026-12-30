package com.kineticragdoll.client.mixin;

import com.kineticragdoll.client.ragdoll.RagdollManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
//? if >=1.21.11 {
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
//?} else {
/*import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.phys.Vec3;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
	@Shadow
	private ClientLevel level;

	@Inject(method = "handleDamageEvent", at = @At("RETURN"))
	private void kineticRagdoll$onDamagePacket(ClientboundDamageEventPacket packet, CallbackInfo ci) {
		if (this.level == null) {
			return;
		}
		Entity entity = this.level.getEntity(packet.entityId());
		if (entity instanceof LivingEntity living) {
			RagdollManager.getInstance().recordDamage(living, packet.getSource(this.level), packet.sourceDirectId());
		}
	}

	@Inject(method = "handleRemoveEntities", at = @At("HEAD"))
	private void kineticRagdoll$cacheRemovedArrows(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
		if (this.level == null) {
			return;
		}
		packet.getEntityIds().forEach(id -> {
			Entity entity = this.level.getEntity(id);
			if (entity instanceof AbstractArrow arrow && !(entity instanceof ThrownTrident)) {
				RagdollManager.getInstance().recordRemovedArrow(arrow);
			}
		});
	}

	@Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
	private void kineticRagdoll$onMotionPacket(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		if (this.level != null) {
			//? if >=1.21.11 {
			RagdollManager.getInstance().recordMotionPacket(packet.getId(), packet.getMovement());
			//?} else if >=1.21 {
			/*RagdollManager.getInstance().recordMotionPacket(
				packet.getId(),
				new Vec3(packet.getXa(), packet.getYa(), packet.getZa())
			);
			*///?} else {
			/*RagdollManager.getInstance().recordMotionPacket(
				packet.getId(),
				new Vec3(packet.getXa() / 8000.0, packet.getYa() / 8000.0, packet.getZa() / 8000.0)
			);
			*///?}
		}
	}

	@Inject(method = "handleExplosion", at = @At("RETURN"))
	private void kineticRagdoll$onExplosionPacket(ClientboundExplodePacket packet, CallbackInfo ci) {
		//? if >=1.21.11 {
		RagdollManager.getInstance().onExplosion(packet.center(), packet.radius());
		//?} else {
		/*RagdollManager.getInstance().onExplosion(
			new Vec3(packet.getX(), packet.getY(), packet.getZ()),
			packet.getPower()
		);
		*///?}
	}
}
