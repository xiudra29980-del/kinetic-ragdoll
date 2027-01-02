package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.blood.BloodParticleEffects;
import com.kineticragdoll.client.blood.BloodPool;
import com.kineticragdoll.client.blood.BloodProfile;
import com.kineticragdoll.client.blood.GibProfile;
import com.kineticragdoll.client.blood.WoundDecalAttachment;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.JointSeamResolver;
import com.kineticragdoll.physics.RagdollSimulation;
import com.kineticragdoll.physics.RigidBodyPart;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.jspecify.annotations.Nullable;
//?} else {
/*import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;*/
//?}
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Live client-side ragdoll corpse owning both its detached RenderState snapshot,
 * its articulated RagdollSimulation, and any expanding ground blood pools.
 */
public final class RagdollCorpse {
	public enum ArmorAudioStyle {
		NONE,
		LEATHER,
		CHAIN,
		PLATE
	}

	public final int entityId;
	//? if modern_render {
	public final LivingEntityRenderState renderState;
	//?} else {
	/*public final LivingEntity entity;*/
	//?}
	public final RagdollSimulation simulation;
	public final Matrix4f renderBaseInv;
	public final BloodProfile bloodProfile;
	public final GibProfile gibProfile;
	public final boolean isMetallic;
	public final boolean isSkeletal;
	public final boolean isWitherSkeleton;
	public final boolean isSlime;
	public final WoundDecalAttachment.WoundMaterial woundMaterial;
	public final int defaultWoundColor;
	public final boolean hasArmor;
	public final ArmorAudioStyle armorAudioStyle;
	public final float armorCoverage;
	public final float basePitch;
	public final @Nullable RenderType baseRenderType;
	public final int baseTintColor;
	public final Map<String, ModelPart> modelParts;
	public final Map<String, Float> partScales;
	//? if modern_render {
	public final Map<String, Vector3f> syncedSiblingOffsets;
	//?} else {
	/*public final Map<String, ModelRigExtractor.SyncedSibling> syncedSiblings;
	public boolean disarmedMainHand;
	public boolean disarmedOffHand;*/
	//?}

	private final List<BloodPool> bloodPools = new ArrayList<>(3);
	private final List<StuckArrowAttachment> stuckArrows = new ArrayList<>(4);
	private final List<WoundDecalAttachment> woundDecals = new ArrayList<>(6);
	private final List<WorldCollider.ColliderBox> probeBoxes = new ArrayList<>(8);

	private float soundCooldownSeconds;
	private float limbSoundCooldownSeconds;
	private float spatterCooldownSeconds;
	private float waterSplashCooldownSeconds;
	private float lavaSplashCooldownSeconds;
	private float fireParticleTimer;
	private float fireSoundCooldownSeconds;
	private float dragSoundCooldownSeconds;
	private float dragBloodCooldownSeconds;
	private float waterRippleTimer;
	private float waterBloodTimer;
	private float bleedDripTimer;
	private float bashAccumulatedDamage;
	private long lastBashTimeMs;
	private boolean appliedMotionPacketImpulse;
	private float despawnElapsedSeconds;
	private boolean beingDragged;
	private final float initialHurtFlashSeconds;
	private int woundSeedCounter = 1;

	public RagdollCorpse(
		int entityId,
		//? if modern_render {
		LivingEntityRenderState renderState,
		//?} else {
		/*LivingEntity entity,*/
		//?}
		RagdollSimulation simulation,
		Matrix4f renderBaseInv,
		BloodProfile bloodProfile,
		GibProfile gibProfile,
		boolean isMetallic,
		boolean isSkeletal,
		boolean isWitherSkeleton,
		boolean isSlime,
		ArmorAudioStyle armorAudioStyle,
		float armorCoverage,
		float basePitch,
		@Nullable RenderType baseRenderType,
		int baseTintColor,
		Map<String, ModelPart> modelParts,
		Map<String, Float> partScales,
		//? if modern_render {
		Map<String, Vector3f> syncedSiblingOffsets
		//?} else {
		/*Map<String, ModelRigExtractor.SyncedSibling> syncedSiblings*/
		//?}
	) {
		this.entityId = entityId;
		//? if modern_render {
		this.renderState = renderState;
		//?} else {
		/*this.entity = entity;*/
		//?}
		this.simulation = simulation;
		this.renderBaseInv = renderBaseInv;
		this.bloodProfile = bloodProfile;
		this.gibProfile = gibProfile;
		this.isMetallic = isMetallic;
		this.isSkeletal = isSkeletal;
		this.isWitherSkeleton = isWitherSkeleton;
		this.isSlime = isSlime;
		if (isSkeletal) {
			this.woundMaterial = WoundDecalAttachment.WoundMaterial.BONE;
		} else if (isMetallic) {
			this.woundMaterial = WoundDecalAttachment.WoundMaterial.METAL;
		} else if (bloodProfile != null && bloodProfile.hasBlood() && !isSlime) {
			this.woundMaterial = WoundDecalAttachment.WoundMaterial.FLESH;
		} else {
			this.woundMaterial = WoundDecalAttachment.WoundMaterial.NONE;
		}
		this.defaultWoundColor = WoundDecalAttachment.computeColor(this.woundMaterial, bloodProfile, isWitherSkeleton);
		this.armorAudioStyle = armorAudioStyle != null ? armorAudioStyle : ArmorAudioStyle.NONE;
		this.armorCoverage = Math.max(0.0f, Math.min(1.0f, armorCoverage));
		this.hasArmor = this.armorAudioStyle != ArmorAudioStyle.NONE && this.armorCoverage > 0.0f;
		this.basePitch = basePitch;
		this.baseRenderType = baseRenderType;
		this.baseTintColor = baseTintColor;
		this.modelParts = modelParts;
		this.partScales = partScales;
		//? if modern_render {
		this.syncedSiblingOffsets = syncedSiblingOffsets;
		//?} else {
		/*this.syncedSiblings = syncedSiblings;*/
		//?}
		this.initialHurtFlashSeconds = 0.12f;
	}

	public RigidBodyPart findPartByName(String name) {
		if (name == null) {
			return null;
		}
		List<RigidBodyPart> parts = this.simulation.getParts();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			if (p.name.equals(name)) {
				return p;
			}
		}
		return null;
	}

	public RigidBodyPart findClosestPart(Vector3f worldPos) {
		List<RigidBodyPart> parts = this.simulation.getParts();
		RigidBodyPart best = this.simulation.getRootPart();
		float bestScore = Float.POSITIVE_INFINITY;
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			float surfaceDist = p.pos.distance(worldPos) - p.boundingRadius;
			if (surfaceDist < bestScore) {
				bestScore = surfaceDist;
				best = p;
			}
		}
		return best;
	}

	public void addStuckArrow(Vector3f worldHitPos, Vector3f worldFlightDir, StuckArrowAttachment.ArrowKind kind) {
		RigidBodyPart target = findClosestPart(worldHitPos);
		if (target != null) {
			this.stuckArrows.add(new StuckArrowAttachment(target, worldHitPos, worldFlightDir, kind));
		}
	}

	public void addStuckArrowToPart(
		RigidBodyPart target,
		Vector3f worldHitPos,
		Vector3f worldFlightDir,
		StuckArrowAttachment.ArrowKind kind
	) {
		if (target != null) {
			this.stuckArrows.add(new StuckArrowAttachment(target, worldHitPos, worldFlightDir, kind));
		}
	}

	public void ensureWallPinArrow(
		RigidBodyPart target,
		Vector3f worldHitPos,
		Vector3f worldFlightDir,
		StuckArrowAttachment.ArrowKind kind
	) {
		if (target == null) {
			return;
		}
		for (int i = this.stuckArrows.size() - 1; i >= 0; i--) {
			StuckArrowAttachment att = this.stuckArrows.get(i);
			if (att.attachedPart == target) {
				Vector3f posW = target.rot.transform(att.localOffset, new Vector3f()).add(target.pos);
				if (posW.distanceSquared(worldHitPos) < 0.35f * 0.35f) {
					att.wallPinArrow = true;
					return;
				}
			}
		}
		StuckArrowAttachment pinArrow = new StuckArrowAttachment(target, worldHitPos, worldFlightDir, kind);
		pinArrow.wallPinArrow = true;
		this.stuckArrows.add(pinArrow);
	}

	public List<StuckArrowAttachment> getStuckArrows() {
		return this.stuckArrows;
	}

	public void addWound(
		Vector3f worldHitPos,
		Vector3f worldInwardDir,
		WoundDecalAttachment.WoundKind kind,
		WoundDecalAttachment.WoundMaterial material,
		int argbColor,
		int seed
	) {
		RigidBodyPart target = findClosestPart(worldHitPos);
		if (target != null) {
			addWoundToPart(target, worldHitPos, worldInwardDir, kind, material, argbColor, seed);
		}
	}

	public void addWoundToPart(
		RigidBodyPart target,
		Vector3f worldHitPos,
		Vector3f worldInwardDir,
		WoundDecalAttachment.WoundKind kind
	) {
		if (this.woundMaterial == WoundDecalAttachment.WoundMaterial.NONE) {
			return;
		}
		int seed = (this.entityId * 31) ^ (this.woundSeedCounter++ * 0x9E3779B9);
		addWoundToPart(target, worldHitPos, worldInwardDir, kind, this.woundMaterial, this.defaultWoundColor, seed);
	}

	public void addWoundToPart(
		RigidBodyPart target,
		Vector3f worldHitPos,
		Vector3f worldInwardDir,
		WoundDecalAttachment.WoundKind kind,
		WoundDecalAttachment.WoundMaterial material,
		int argbColor,
		int seed
	) {
		if (target == null || material == WoundDecalAttachment.WoundMaterial.NONE) {
			return;
		}
		WoundDecalAttachment decal = WoundDecalAttachment.createOnRigidPart(
			target, worldHitPos, worldInwardDir, kind, material, argbColor, seed
		);
		if (decal == null) {
			return;
		}
		while (this.woundDecals.size() >= 14) {
			this.woundDecals.remove(0);
		}
		this.woundDecals.add(decal);
	}

	public List<WoundDecalAttachment> getWoundDecals() {
		return this.woundDecals;
	}

	public boolean recordBashAndShouldGib(float hitWeight, int hitsRequired) {
		long now = System.currentTimeMillis();
		if (now - this.lastBashTimeMs > 12_000L) {
			this.bashAccumulatedDamage = 0.0f;
		}
		this.lastBashTimeMs = now;
		this.bashAccumulatedDamage += Math.max(0.5f, hitWeight);
		return this.bashAccumulatedDamage >= Math.max(1, hitsRequired);
	}

	public List<BloodPool> drainBloodPools() {
		List<BloodPool> drained = new ArrayList<>(this.bloodPools);
		this.bloodPools.clear();
		return drained;
	}

	public boolean hasAppliedMotionPacketImpulse() {
		return this.appliedMotionPacketImpulse;
	}

	public void markAppliedMotionPacketImpulse() {
		this.appliedMotionPacketImpulse = true;
	}

	public void prepareConfig(RagdollConfig config) {
		this.simulation.setConfig(config.toPhysicsConfig());
	}

	public float step(float dt, WorldCollider collider, RagdollConfig config) {
		prepareConfig(config);
		this.simulation.step(dt, collider);
		return tickTimersAndConsumeMaxImpact(dt);
	}

	public boolean isBeingDragged() {
		return this.beingDragged;
	}

	/**
	 * Freezes corpse expiration while dragged and resets the despawn countdown cleanly
	 * whenever a drag starts or finishes so dragged corpses never vanish mid-drag or immediately after drop.
	 */
	public void setBeingDragged(boolean dragging) {
		if (dragging) {
			this.beingDragged = true;
			this.despawnElapsedSeconds = 0.0f;
		} else if (this.beingDragged) {
			this.beingDragged = false;
			this.despawnElapsedSeconds = 0.0f;
		}
	}

	public void resetDespawnTimer() {
		this.despawnElapsedSeconds = 0.0f;
	}

	public float getDespawnElapsedSeconds() {
		return this.despawnElapsedSeconds;
	}

	public float getDragArmorWeightFactor() {
		return switch (this.armorAudioStyle) {
			case PLATE -> 1.0f + 0.30f * this.armorCoverage;
			case CHAIN -> 1.0f + 0.16f * this.armorCoverage;
			case LEATHER -> 1.0f + 0.05f * this.armorCoverage;
			case NONE -> 1.0f;
		};
	}

	public boolean consumeDragScrapeSoundReady() {
		if (this.dragSoundCooldownSeconds > 0.0f) {
			return false;
		}
		this.dragSoundCooldownSeconds = this.hasArmor ? 0.24f : 0.29f;
		return true;
	}

	public boolean consumeDragBloodTrailReady() {
		if (this.dragBloodCooldownSeconds > 0.0f) {
			return false;
		}
		this.dragBloodCooldownSeconds = 0.34f;
		return true;
	}

	public float tickTimersAndConsumeMaxImpact(float dt) {
		if (!this.beingDragged) {
			this.despawnElapsedSeconds += dt;
		}
		if (this.soundCooldownSeconds > 0.0f) {
			this.soundCooldownSeconds = Math.max(0.0f, this.soundCooldownSeconds - dt);
		}
		if (this.limbSoundCooldownSeconds > 0.0f) {
			this.limbSoundCooldownSeconds = Math.max(0.0f, this.limbSoundCooldownSeconds - dt);
		}
		if (this.spatterCooldownSeconds > 0.0f) {
			this.spatterCooldownSeconds = Math.max(0.0f, this.spatterCooldownSeconds - dt);
		}
		if (this.waterSplashCooldownSeconds > 0.0f) {
			this.waterSplashCooldownSeconds = Math.max(0.0f, this.waterSplashCooldownSeconds - dt);
		}
		if (this.lavaSplashCooldownSeconds > 0.0f) {
			this.lavaSplashCooldownSeconds = Math.max(0.0f, this.lavaSplashCooldownSeconds - dt);
		}
		if (this.fireSoundCooldownSeconds > 0.0f) {
			this.fireSoundCooldownSeconds = Math.max(0.0f, this.fireSoundCooldownSeconds - dt);
		}
		if (this.dragSoundCooldownSeconds > 0.0f) {
			this.dragSoundCooldownSeconds = Math.max(0.0f, this.dragSoundCooldownSeconds - dt);
		}
		if (this.dragBloodCooldownSeconds > 0.0f) {
			this.dragBloodCooldownSeconds = Math.max(0.0f, this.dragBloodCooldownSeconds - dt);
		}
		if (this.simulation.isInWater()) {
			this.waterRippleTimer += dt;
		} else {
			this.waterRippleTimer = 0.0f;
		}
		for (int i = 0; i < this.bloodPools.size(); i++) {
			this.bloodPools.get(i).step(dt);
		}
		return this.simulation.consumeMaxImpactSpeed();
	}

	public float evaluateWaterSplashStrength(float entrySpeed) {
		if (this.waterSplashCooldownSeconds > 0.0f || entrySpeed < 1.15f) {
			return 0.0f;
		}
		this.waterSplashCooldownSeconds = 0.22f;
		return Math.min(1.0f, (entrySpeed - 0.8f) / 7.5f);
	}

	public float evaluateLavaSplashStrength(float entrySpeed) {
		if (this.lavaSplashCooldownSeconds > 0.0f || entrySpeed < 1.0f) {
			return 0.0f;
		}
		this.lavaSplashCooldownSeconds = 0.30f;
		return Math.min(1.0f, (entrySpeed - 0.6f) / 6.8f);
	}

	public boolean shouldEmitFireParticles(float dt) {
		this.fireParticleTimer += dt;
		float interval = this.simulation.isInLava() ? 0.048f : 0.070f;
		if (this.fireParticleTimer < interval) {
			return false;
		}
		this.fireParticleTimer = 0.0f;
		return true;
	}

	public boolean consumeFireSoundReady() {
		if (this.fireSoundCooldownSeconds > 0.0f) {
			return false;
		}
		this.fireSoundCooldownSeconds = this.simulation.isInLava() ? 0.52f : 0.85f;
		return true;
	}

	public boolean shouldEmitWaterRipple() {
		if (this.waterRippleTimer < 0.24f) {
			return false;
		}
		this.waterRippleTimer = 0.0f;
		return true;
	}

	public float evaluateCoreImpactSoundStrength(float coreImpact) {
		if (this.soundCooldownSeconds > 0.0f || coreImpact < 1.95f) {
			return 0.0f;
		}
		this.soundCooldownSeconds = 0.15f;
		return Math.min(1.0f, (coreImpact - 1.6f) / 7.5f);
	}

	public float evaluateLimbImpactSoundStrength(float limbImpact) {
		float threshold = this.simulation.isCollapsedSkeleton()
			? 1.15f
			: ((this.armorAudioStyle == ArmorAudioStyle.PLATE && this.armorCoverage >= 0.35f) ? 1.30f : 1.55f);
		if (this.limbSoundCooldownSeconds > 0.0f || limbImpact < threshold) {
			return 0.0f;
		}
		this.limbSoundCooldownSeconds = this.simulation.isCollapsedSkeleton() ? 0.038f : 0.075f;
		return Math.min(1.0f, (limbImpact - threshold + 0.20f) / 6.5f);
	}

	public boolean shouldEmitImpactBlood(float maxImpact) {
		if (!this.bloodProfile.hasBlood() || this.spatterCooldownSeconds > 0.0f || maxImpact < 3.2f) {
			return false;
		}
		this.spatterCooldownSeconds = 0.18f;
		return true;
	}

	public void updateBleeding(ClientLevel level, float dt, RagdollConfig cfg) {
		if (!cfg.bloodEnabled || !this.bloodProfile.hasBlood()) {
			return;
		}
		RigidBodyPart torso = this.simulation.getRootPart();
		if (torso == null) {
			return;
		}

		// When floating or submerged in water, diffuse subtle crimson clouds instead of flat dry pools
		if (this.simulation.isInWater()) {
			if (cfg.bloodMistEnabled && this.simulation.getAgeSeconds() < cfg.bloodBleedDurationSeconds + 2.5f) {
				this.waterBloodTimer += dt;
				if (this.waterBloodTimer >= 0.36f) {
					this.waterBloodTimer = 0.0f;
					BloodParticleEffects.spawnUnderwaterBloodCloud(level, this.bloodProfile, torso.pos);
				}
			}
			return;
		}

		if (cfg.bloodMistEnabled && this.simulation.isActiveStaggering()) {
			this.bleedDripTimer += dt;
			if (this.bleedDripTimer >= 0.16f) {
				this.bleedDripTimer = 0.0f;
				BloodParticleEffects.spawnBleedDrip(level, this.bloodProfile, torso.pos);
			}
		} else if (cfg.bloodMistEnabled && this.simulation.isWallPinLocked()
			&& this.simulation.getAgeSeconds() < cfg.bloodBleedDurationSeconds + 1.5f) {
			this.bleedDripTimer += dt;
			if (this.bleedDripTimer >= 0.28f) {
				this.bleedDripTimer = 0.0f;
				BloodParticleEffects.spawnBleedDrip(level, this.bloodProfile, torso.pos);
			}
		}

		if (!cfg.bloodPoolEnabled) {
			return;
		}

		// Find supporting surface directly beneath torso
		float torsoSpeed = torso.vel.length();
		if (torsoSpeed < 2.4f || this.simulation.getAgeSeconds() > 0.45f) {
			Double groundY = findSupportingGroundY(level, torso.pos.x, torso.pos.y, torso.pos.z, torso.boundingRadius + 0.35);
			if (groundY != null) {
				BloodPool active = getActiveFeedingPool();
				if (active == null) {
					if (this.bloodPools.size() < 3 && this.simulation.getAgeSeconds() < cfg.bloodBleedDurationSeconds + 1.5f) {
						//? if modern_render {
						float sizeScale = Math.max(0.55f, Math.min(1.5f, this.renderState.boundingBoxWidth / 0.6f));
						//?} else {
						/*float sizeScale = Math.max(0.55f, Math.min(1.5f, this.entity.getBbWidth() / 0.6f));*/
						//?}
						float maxRad = cfg.bloodPoolMaxRadius * this.bloodProfile.poolScale() * sizeScale;
						int variant = (this.entityId ^ this.bloodPools.size() * 31) & 3;
						this.bloodPools.add(new BloodPool(
							torso.pos.x,
							groundY,
							torso.pos.z,
							variant,
							this.bloodProfile,
							maxRad,
							cfg.bloodBleedDurationSeconds
						));
					}
				} else if (active.distanceSqXZ(torso.pos.x, torso.pos.z) > 0.42 * 0.42) {
					// Body slid or was blasted away: leave current pool behind and bleed a secondary one
					active.stopFeeding();
					if (this.bloodPools.size() < 3) {
						float maxRad = cfg.bloodPoolMaxRadius * 0.62f * this.bloodProfile.poolScale();
						int variant = (this.entityId + this.bloodPools.size()) & 3;
						this.bloodPools.add(new BloodPool(
							torso.pos.x,
							groundY,
							torso.pos.z,
							variant,
							this.bloodProfile,
							maxRad,
							cfg.bloodBleedDurationSeconds * 0.55f
						));
					}
				}
			}
		}

		// Drip small crimson droplets from torso into expanding pool while actively bleeding
		BloodPool active = getActiveFeedingPool();
		if (cfg.bloodMistEnabled && active != null && active.isFeeding()) {
			this.bleedDripTimer += dt;
			if (this.bleedDripTimer >= 0.32f) {
				this.bleedDripTimer = 0.0f;
				BloodParticleEffects.spawnBleedDrip(level, this.bloodProfile, torso.pos);
			}
		}
	}

	public void addImpactBloodSpatter(ClientLevel level, Vector3f hitPoint, RagdollConfig cfg) {
		if (!cfg.bloodEnabled || !cfg.bloodPoolEnabled || !this.bloodProfile.hasBlood()) {
			return;
		}
		Double groundY = findSupportingGroundY(level, hitPoint.x, hitPoint.y, hitPoint.z, 1.0);
		if (groundY == null) {
			return;
		}
		// If close to an existing pool, let it expand naturally; otherwise add a small spatter pool
		for (int i = 0; i < this.bloodPools.size(); i++) {
			if (this.bloodPools.get(i).distanceSqXZ(hitPoint.x, hitPoint.z) < 0.35 * 0.35) {
				return;
			}
		}
		if (this.bloodPools.size() >= 4) {
			return;
		}
		int variant = (this.entityId + this.bloodPools.size() * 7) & 3;
		this.bloodPools.add(new BloodPool(
			hitPoint.x,
			groundY,
			hitPoint.z,
			variant,
			this.bloodProfile,
			cfg.bloodPoolMaxRadius * 0.55f * this.bloodProfile.poolScale(),
			1.8f
		));
	}

	//? if modern_render {
	public void submitBloodPools(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.bloodEnabled || !cfg.bloodPoolEnabled || this.bloodPools.isEmpty()) {
			return;
		}
		float remaining = this.beingDragged
			? cfg.corpseLifetimeSeconds
			: (cfg.corpseLifetimeSeconds - this.despawnElapsedSeconds);
		for (int i = 0; i < this.bloodPools.size(); i++) {
			this.bloodPools.get(i).submitGeometry(level, poseStack, submitNodeCollector, cameraPos, remaining, cfg);
		}
	}

	public void submitStuckArrows(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.stuckArrowsEnabled || this.stuckArrows.isEmpty()) {
			return;
		}
		float sinkY = computeSinkY(cfg);
		RagdollSimulation.WallPinConstraint wallPin = this.simulation.getWallPin();
		for (int i = 0; i < this.stuckArrows.size(); i++) {
			this.stuckArrows.get(i).submit(level, poseStack, submitNodeCollector, cameraPos, sinkY, wallPin);
		}
	}

	public void submitWounds(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.woundDecalsEnabled || this.woundDecals.isEmpty()) {
			return;
		}
		float sinkY = computeSinkY(cfg);
		for (int i = 0; i < this.woundDecals.size(); i++) {
			WoundDecalAttachment w = this.woundDecals.get(i);
			if (w.material == WoundDecalAttachment.WoundMaterial.FLESH && !cfg.bloodEnabled) {
				continue;
			}
			w.submit(level, poseStack, submitNodeCollector, cameraPos, sinkY);
		}
	}
	//?} else {
	/*public void renderBloodPools(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.bloodEnabled || !cfg.bloodPoolEnabled || this.bloodPools.isEmpty()) {
			return;
		}
		float remaining = this.beingDragged
			? cfg.corpseLifetimeSeconds
			: (cfg.corpseLifetimeSeconds - this.despawnElapsedSeconds);
		for (int i = 0; i < this.bloodPools.size(); i++) {
			this.bloodPools.get(i).render(level, poseStack, bufferSource, cameraPos, remaining, cfg);
		}
	}

	public void renderStuckArrows(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.stuckArrowsEnabled || this.stuckArrows.isEmpty()) {
			return;
		}
		float sinkY = computeSinkY(cfg);
		RagdollSimulation.WallPinConstraint wallPin = this.simulation.getWallPin();
		for (int i = 0; i < this.stuckArrows.size(); i++) {
			this.stuckArrows.get(i).render(level, poseStack, bufferSource, cameraPos, sinkY, wallPin);
		}
	}

	public void renderWounds(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (!cfg.woundDecalsEnabled || this.woundDecals.isEmpty()) {
			return;
		}
		float sinkY = computeSinkY(cfg);
		for (int i = 0; i < this.woundDecals.size(); i++) {
			WoundDecalAttachment w = this.woundDecals.get(i);
			if (w.material == WoundDecalAttachment.WoundMaterial.FLESH && !cfg.bloodEnabled) {
				continue;
			}
			w.render(level, poseStack, bufferSource, cameraPos, sinkY);
		}
	}*/
	//?}

	private float computeSinkY(RagdollConfig config) {
		if (this.beingDragged) {
			return 0.0f;
		}
		float fadeWindow = Math.min(1.6f, config.corpseLifetimeSeconds * 0.2f);
		float remaining = config.corpseLifetimeSeconds - this.despawnElapsedSeconds;
		return remaining < fadeWindow ? (1.0f - Math.max(0.0f, remaining / Math.max(fadeWindow, 0.01f))) * 0.65f : 0.0f;
	}

	private BloodPool getActiveFeedingPool() {
		for (int i = this.bloodPools.size() - 1; i >= 0; i--) {
			BloodPool pool = this.bloodPools.get(i);
			if (pool.isFeeding()) {
				return pool;
			}
		}
		return null;
	}

	private Double findSupportingGroundY(ClientLevel level, double x, double y, double z, double maxSearchDown) {
		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		this.probeBoxes.clear();
		collider.collectBlockColliders(
			x - 0.15, y - maxSearchDown, z - 0.15,
			x + 0.15, y + 0.15, z + 0.15,
			this.probeBoxes
		);
		double bestY = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < this.probeBoxes.size(); i++) {
			WorldCollider.ColliderBox box = this.probeBoxes.get(i);
			if (x >= box.minX() - 0.05 && x <= box.maxX() + 0.05
				&& z >= box.minZ() - 0.05 && z <= box.maxZ() + 0.05
				&& box.maxY() <= y + 0.15 && box.maxY() > bestY) {
				bestY = box.maxY();
			}
		}
		return bestY > Double.NEGATIVE_INFINITY ? bestY : null;
	}

	public boolean isExpired(float maxLifetimeSeconds) {
		return !this.beingDragged && this.despawnElapsedSeconds >= maxLifetimeSeconds;
	}

	public Vector3f getCorePosition() {
		RigidBodyPart root = this.simulation.getRootPart();
		//? if modern_render {
		return root != null ? new Vector3f(root.pos) : new Vector3f((float) this.renderState.x, (float) this.renderState.y, (float) this.renderState.z);
		//?} else {
		/*return root != null ? new Vector3f(root.pos) : new Vector3f((float) this.entity.getX(), (float) this.entity.getY(), (float) this.entity.getZ());*/
		//?}
	}

	public AABB computeWorldBounds() {
		List<RigidBodyPart> parts = this.simulation.getParts();
		if (parts.isEmpty()) {
			//? if modern_render {
			return new AABB(
				this.renderState.x - 0.5, this.renderState.y, this.renderState.z - 0.5,
				this.renderState.x + 0.5, this.renderState.y + 1.0, this.renderState.z + 0.5
			);
			//?} else {
			/*double x = this.entity.getX();
			double y = this.entity.getY();
			double z = this.entity.getZ();
			return new AABB(x - 0.5, y, z - 0.5, x + 0.5, y + 1.0, z + 0.5);*/
			//?}
		}
		double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			double r = p.boundingRadius + 0.1;
			minX = Math.min(minX, p.pos.x - r);
			minY = Math.min(minY, p.pos.y - r);
			minZ = Math.min(minZ, p.pos.z - r);
			maxX = Math.max(maxX, p.pos.x + r);
			maxY = Math.max(maxY, p.pos.y + r);
			maxZ = Math.max(maxZ, p.pos.z + r);
		}
		return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
	}

	//? if modern_render {
	public boolean isVisible(Frustum frustum, Vec3 camPos) {
		double dx = this.renderState.x - camPos.x;
		double dy = this.renderState.y - camPos.y;
		double dz = this.renderState.z - camPos.z;
		if (dx * dx + dy * dy + dz * dz > 96.0 * 96.0) {
			return false;
		}
		return frustum.isVisible(computeWorldBounds().inflate(0.35));
	}

	public LivingEntityRenderState prepareRenderState(ClientLevel level, RagdollConfig config) {
		float age = this.simulation.getAgeSeconds();
		float sinkY = computeSinkY(config);

		Vector3f origin = getCorePosition();
		origin.y -= sinkY;

		this.renderState.x = origin.x;
		this.renderState.y = origin.y;
		this.renderState.z = origin.z;
		this.renderState.deathTime = 0.0f;
		this.renderState.pose = Pose.STANDING;
		this.renderState.bedOrientation = null;
		this.renderState.nameTag = null;
		this.renderState.leashStates = null;
		this.renderState.shadowRadius = 0.0f;
		this.renderState.shadowPieces.clear();
		this.renderState.passengerOffset = null;

		if (config.disableDeathRedOverlay) {
			this.renderState.hasRedOverlay = age < this.initialHurtFlashSeconds;
		}

		this.renderState.displayFireAnimation = config.lavaBurnEnabled
			&& this.simulation.isOnFire()
			&& !this.simulation.isCollapsedSkeleton();

		BlockPos probePos = BlockPos.containing(origin.x, origin.y + 0.25, origin.z);
		int blockLight = (this.renderState.displayFireAnimation || (config.lavaBurnEnabled && (this.simulation.isOnFire() || this.simulation.isInLava())))
			? 15
			: level.getBrightness(LightLayer.BLOCK, probePos);
		int skyLight = level.getBrightness(LightLayer.SKY, probePos);
		this.renderState.lightCoords = LightTexture.pack(blockLight, skyLight);

		List<RigidBodyPart> parts = this.simulation.getParts();
		Vector3f[] visualPivots = JointSeamResolver.computeVisualPivots(this.simulation);
		Map<String, RagdollPoseSnapshot.PartTarget> targets = new HashMap<>((parts.size() + this.syncedSiblingOffsets.size()) * 2);
		Vector3f tmpPivot = new Vector3f();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			tmpPivot.set(visualPivots[i]);
			tmpPivot.y -= sinkY;
			targets.put(p.name, RagdollPoseSnapshot.computeTarget(this.renderBaseInv, tmpPivot, origin, p.rot));
		}

		RigidBodyPart corePart = this.simulation.getRootPart();
		if (corePart != null && !this.syncedSiblingOffsets.isEmpty()) {
			Vector3f corePivot = new Vector3f(visualPivots[corePart.index]);
			corePivot.y -= sinkY;
			Vector3f sibPivot = new Vector3f();
			for (Map.Entry<String, Vector3f> entry : this.syncedSiblingOffsets.entrySet()) {
				corePart.rot.transform(entry.getValue(), sibPivot).add(corePivot);
				targets.put(entry.getKey(), RagdollPoseSnapshot.computeTarget(this.renderBaseInv, sibPivot, origin, corePart.rot));
			}
		}

		((LivingEntityRenderStateDuck) this.renderState).kineticRagdoll$setPose(new RagdollPoseSnapshot(targets, sinkY));
		return this.renderState;
	}
	//?} else {
	/*public boolean isVisible(@Nullable Frustum frustum, Vec3 camPos) {
		Vector3f core = getCorePosition();
		double dx = core.x - camPos.x;
		double dy = core.y - camPos.y;
		double dz = core.z - camPos.z;
		if (dx * dx + dy * dy + dz * dz > 96.0 * 96.0) {
			return false;
		}
		return frustum == null || frustum.isVisible(computeWorldBounds().inflate(0.35));
	}

	public RagdollPoseSnapshot preparePoseSnapshot(RagdollConfig config, Vector3f outOrigin) {
		float sinkY = computeSinkY(config);
		outOrigin.set(getCorePosition());
		outOrigin.y -= sinkY;

		List<RigidBodyPart> parts = this.simulation.getParts();
		Vector3f[] visualPivots = JointSeamResolver.computeVisualPivots(this.simulation);
		Map<String, RagdollPoseSnapshot.PartTarget> targets = new HashMap<>((parts.size() + this.syncedSiblings.size()) * 2);
		Vector3f tmpPivot = new Vector3f();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			tmpPivot.set(visualPivots[i]);
			tmpPivot.y -= sinkY;
			targets.put(p.name, RagdollPoseSnapshot.computeTarget(this.renderBaseInv, tmpPivot, outOrigin, p.rot));
		}

		if (!this.syncedSiblings.isEmpty()) {
			Vector3f sibPivot = new Vector3f();
			for (Map.Entry<String, ModelRigExtractor.SyncedSibling> entry : this.syncedSiblings.entrySet()) {
				ModelRigExtractor.SyncedSibling binding = entry.getValue();
				RigidBodyPart owner = findPartByName(binding.ownerPartName());
				if (owner == null) {
					owner = this.simulation.getRootPart();
				}
				if (owner != null) {
					Vector3f ownerPivot = (owner.index >= 0 && owner.index < visualPivots.length)
						? new Vector3f(visualPivots[owner.index])
						: owner.getPivotWorldPos(new Vector3f());
					ownerPivot.y -= sinkY;
					owner.rot.transform(binding.localOffsetScaled(), sibPivot).add(ownerPivot);
					targets.put(entry.getKey(), RagdollPoseSnapshot.computeTarget(this.renderBaseInv, sibPivot, outOrigin, owner.rot));
				}
			}
		}

		return new RagdollPoseSnapshot(targets, sinkY);
	}

	@SuppressWarnings("unchecked")
	public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		EntityRenderer<? super LivingEntity> rawRenderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(this.entity);
		if (!(rawRenderer instanceof LivingEntityRenderer<?, ?>)) {
			return;
		}
		LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>> renderer =
			(LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>>) rawRenderer;

		Vector3f origin = new Vector3f();
		RagdollPoseSnapshot snapshot = preparePoseSnapshot(cfg, origin);

		BlockPos probePos = BlockPos.containing(origin.x, origin.y + 0.25, origin.z);
		int blockLight = (this.entity.isOnFire() || (cfg.lavaBurnEnabled && (this.simulation.isOnFire() || this.simulation.isInLava())))
			? 15
			: level.getBrightness(LightLayer.BLOCK, probePos);
		int skyLight = level.getBrightness(LightLayer.SKY, probePos);
		int packedLight = LightTexture.pack(blockLight, skyLight);

		float age = this.simulation.getAgeSeconds();
		boolean suppressRed = cfg.disableDeathRedOverlay && age >= this.initialHurtFlashSeconds;

		Pose savedPose = this.entity.getPose();
		int savedDeathTime = this.entity.deathTime;
		int savedHurtTime = this.entity.hurtTime;

		if (savedPose == Pose.SLEEPING) {
			this.entity.setPose(Pose.STANDING);
		}
		this.entity.deathTime = 0;
		if (suppressRed) {
			this.entity.hurtTime = 0;
		}

		poseStack.pushPose();
		poseStack.translate(origin.x - cameraPos.x, origin.y - cameraPos.y, origin.z - cameraPos.z);
		try (RagdollRenderContext.Scope ignored = RagdollRenderContext.enter(
			this, snapshot, suppressRed, this.disarmedMainHand, this.disarmedOffHand
		)) {
			renderer.render(this.entity, 0.0F, 1.0F, poseStack, bufferSource, packedLight);
		} finally {
			poseStack.popPose();
			if (savedPose == Pose.SLEEPING) {
				this.entity.setPose(Pose.SLEEPING);
			}
			this.entity.deathTime = savedDeathTime;
			this.entity.hurtTime = savedHurtTime;
		}
	}*/
	//?}

	public HitResult raycast(Vec3 rayOrigin, Vec3 rayDir, double maxDist) {
		Vector3f orig = new Vector3f((float) rayOrigin.x, (float) rayOrigin.y, (float) rayOrigin.z);
		Vector3f dir = new Vector3f((float) rayDir.x, (float) rayDir.y, (float) rayDir.z).normalize();

		double bestT = maxDist;
		RigidBodyPart bestPart = null;
		Vector3f bestPoint = null;

		List<RigidBodyPart> parts = this.simulation.getParts();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			Vector3f localOrig = p.rot.transformInverse(new Vector3f(orig).sub(p.pos));
			Vector3f localDir = p.rot.transformInverse(new Vector3f(dir));

			float tHit = intersectRayAabb(localOrig, localDir, p.halfExtents);
			if (tHit >= 0.0f && tHit < bestT) {
				bestT = tHit;
				bestPart = p;
				bestPoint = new Vector3f(orig).fma(tHit, dir);
			}
		}

		return bestPart != null ? new HitResult(bestT, bestPart, bestPoint) : null;
	}

	private static float intersectRayAabb(Vector3f o, Vector3f d, Vector3f half) {
		float tMin = 0.0f;
		float tMax = 1e6f;

		for (int axis = 0; axis < 3; axis++) {
			float oa = axis == 0 ? o.x : (axis == 1 ? o.y : o.z);
			float da = axis == 0 ? d.x : (axis == 1 ? d.y : d.z);
			float h = (axis == 0 ? half.x : (axis == 1 ? half.y : half.z)) + 0.06f;

			if (Math.abs(da) < 1e-6f) {
				if (oa < -h || oa > h) {
					return -1.0f;
				}
			} else {
				float invD = 1.0f / da;
				float t1 = (-h - oa) * invD;
				float t2 = (h - oa) * invD;
				if (t1 > t2) {
					float tmp = t1;
					t1 = t2;
					t2 = tmp;
				}
				tMin = Math.max(tMin, t1);
				tMax = Math.min(tMax, t2);
				if (tMin > tMax) {
					return -1.0f;
				}
			}
		}
		return tMin;
	}

	public record HitResult(double distance, RigidBodyPart part, Vector3f hitPoint) {
	}
}
