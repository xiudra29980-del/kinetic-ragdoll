package com.kineticragdoll.client.ragdoll;

import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Thread-local render scope used while drawing a RagdollCorpse via vanilla LivingEntityRenderer
 * in Minecraft 1.21.1 so base models, armor layers, outer layers, and held items synchronize
 * with the live physics simulation without mutating shared entity or model state.
 */
public final class RagdollRenderContext {
	public record ActiveRender(
		RagdollCorpse corpse,
		RagdollPoseSnapshot pose,
		boolean suppressRedOverlay,
		boolean disarmMainHand,
		boolean disarmOffHand
	) {
		public boolean isHandDisarmed(LivingEntity entity, HumanoidArm arm) {
			boolean isMain = (arm == entity.getMainArm());
			return isMain ? this.disarmMainHand : this.disarmOffHand;
		}
	}

	private static final ThreadLocal<ActiveRender> CURRENT = new ThreadLocal<>();

	private RagdollRenderContext() {
	}

	public static Scope enter(
		RagdollCorpse corpse,
		RagdollPoseSnapshot pose,
		boolean suppressRedOverlay,
		boolean disarmMainHand,
		boolean disarmOffHand
	) {
		ActiveRender prev = CURRENT.get();
		CURRENT.set(new ActiveRender(corpse, pose, suppressRedOverlay, disarmMainHand, disarmOffHand));
		return new Scope(prev);
	}

	public static @Nullable ActiveRender current() {
		return CURRENT.get();
	}

	public static @Nullable RagdollPoseSnapshot currentPose() {
		ActiveRender active = CURRENT.get();
		return active != null ? active.pose() : null;
	}

	public static boolean isActive() {
		return CURRENT.get() != null;
	}

	public static final class Scope implements AutoCloseable {
		private final @Nullable ActiveRender previous;

		Scope(@Nullable ActiveRender previous) {
			this.previous = previous;
		}

		@Override
		public void close() {
			if (this.previous == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(this.previous);
			}
		}
	}
}
