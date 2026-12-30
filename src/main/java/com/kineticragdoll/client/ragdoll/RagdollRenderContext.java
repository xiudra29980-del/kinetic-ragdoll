package com.kineticragdoll.client.ragdoll;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

/**
 * Thread-local render scope used while drawing a RagdollCorpse via vanilla LivingEntityRenderer
 * in Minecraft 1.21.1 so base models, armor layers, outer layers, and held items synchronize
 * with the live physics simulation AND all shared ModelPart state is restored immediately on exit.
 */
public final class RagdollRenderContext {
	private record PartPoseSnapshot(
		float x, float y, float z,
		float xRot, float yRot, float zRot,
		float xScale, float yScale, float zScale
	) {
		static PartPoseSnapshot capture(ModelPart part) {
			return new PartPoseSnapshot(
				part.x, part.y, part.z,
				part.xRot, part.yRot, part.zRot,
				part.xScale, part.yScale, part.zScale
			);
		}

		void restore(ModelPart part) {
			part.x = this.x;
			part.y = this.y;
			part.z = this.z;
			part.xRot = this.xRot;
			part.yRot = this.yRot;
			part.zRot = this.zRot;
			part.xScale = this.xScale;
			part.yScale = this.yScale;
			part.zScale = this.zScale;
		}
	}

	public static final class ActiveRender {
		private final RagdollCorpse corpse;
		private final RagdollPoseSnapshot pose;
		private final boolean suppressRedOverlay;
		private final boolean disarmMainHand;
		private final boolean disarmOffHand;
		private final Map<ModelPart, PartPoseSnapshot> savedParts = new IdentityHashMap<>();
		private final Map<Model, Boolean> snapshottedModels = new IdentityHashMap<>();
		private final Map<Model, Boolean> resetOnCloseModels = new IdentityHashMap<>();

		ActiveRender(
			RagdollCorpse corpse,
			RagdollPoseSnapshot pose,
			boolean suppressRedOverlay,
			boolean disarmMainHand,
			boolean disarmOffHand
		) {
			this.corpse = corpse;
			this.pose = pose;
			this.suppressRedOverlay = suppressRedOverlay;
			this.disarmMainHand = disarmMainHand;
			this.disarmOffHand = disarmOffHand;
		}

		public RagdollCorpse corpse() {
			return this.corpse;
		}

		public RagdollPoseSnapshot pose() {
			return this.pose;
		}

		public boolean suppressRedOverlay() {
			return this.suppressRedOverlay;
		}

		public boolean isHandDisarmed(LivingEntity entity, HumanoidArm arm) {
			boolean isMain = (arm == entity.getMainArm());
			return isMain ? this.disarmMainHand : this.disarmOffHand;
		}

		public void snapshotModelIfAbsent(Model model) {
			if (model == null || this.snapshottedModels.putIfAbsent(model, Boolean.TRUE) != null) {
				return;
			}
			List<ModelPart> parts = ModelRigHelper.collectAllUniqueParts(model);
			for (int i = 0; i < parts.size(); i++) {
				ModelPart mp = parts.get(i);
				this.savedParts.computeIfAbsent(mp, PartPoseSnapshot::capture);
			}
		}

		public void trackSecondaryModelForReset(Model model) {
			if (model == null || this.snapshottedModels.containsKey(model)) {
				return;
			}
			this.resetOnCloseModels.putIfAbsent(model, Boolean.TRUE);
		}

		void restoreAllParts() {
			for (Map.Entry<ModelPart, PartPoseSnapshot> entry : this.savedParts.entrySet()) {
				entry.getValue().restore(entry.getKey());
			}
			for (Model secondary : this.resetOnCloseModels.keySet()) {
				ModelRigHelper.resetModelPoses(secondary);
			}
			this.savedParts.clear();
			this.snapshottedModels.clear();
			this.resetOnCloseModels.clear();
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
		ActiveRender next = new ActiveRender(corpse, pose, suppressRedOverlay, disarmMainHand, disarmOffHand);
		CURRENT.set(next);
		return new Scope(next, prev);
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
		private final ActiveRender owned;
		private final @Nullable ActiveRender previous;

		Scope(ActiveRender owned, @Nullable ActiveRender previous) {
			this.owned = owned;
			this.previous = previous;
		}

		@Override
		public void close() {
			try {
				this.owned.restoreAllParts();
			} finally {
				if (this.previous == null) {
					CURRENT.remove();
				} else {
					CURRENT.set(this.previous);
				}
			}
		}
	}
}
