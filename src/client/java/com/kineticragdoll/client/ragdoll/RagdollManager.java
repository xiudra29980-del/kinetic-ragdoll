package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.client.blood.BloodParticleEffects;
import com.kineticragdoll.client.blood.BloodPool;
import com.kineticragdoll.client.blood.BloodProfile;
import com.kineticragdoll.client.blood.BloodSpatter;
import com.kineticragdoll.client.blood.GibProfile;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.CorpsePileSolver;
import com.kineticragdoll.physics.PhysicsConfig;
import com.kineticragdoll.physics.RagdollSimulation;
import com.kineticragdoll.physics.RigidBodyPart;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Coordinates client-side ragdoll spawning, hit-impulse & arrow capture, frame-rate physics
 * stepping, weapon disarming, Half-Life 1 style gibbing, and render state emission.
 */
public final class RagdollManager {
	private static final RagdollManager INSTANCE = new RagdollManager();

	private static final int MAX_ITEM_PROPS = 72;
	private static final int MAX_SEVERED_LIMBS = 48;
	private static final int MAX_COMBAT_SPATTERS = 96;
	private static final long COMBAT_BLOOD_COOLDOWN_MS = 140L;
	private static final long ARROW_BLOOD_COOLDOWN_MS = 45L;

	private static final class HitRecord {
		Vec3 sourcePos;
		Vec3 hitPoint;
		Vec3 impactDir;
		Vec3 lastMotionPerTick;
		float hitHeightRatio = 0.55f;
		boolean isExplosion;
		boolean isProjectile;
		long damageTimestampMs;
		long motionTimestampMs;
		long localAttackTimestampMs;
		Vec3 localAttackDir;
		Vec3 localAttackHitPoint;
		float localAttackHitRatio = 0.55f;
		float localAttackPower = 1.0f;
		long lastArrowBloodMs;
		int lastArrowEntityId = -1;
	}

	private static final class LingeringPool {
		final BloodPool pool;
		float remainingSeconds;

		LingeringPool(BloodPool pool, float remainingSeconds) {
			this.pool = pool;
			this.remainingSeconds = remainingSeconds;
		}
	}

	private final Map<Integer, HitRecord> recentHits = new HashMap<>();
	private final LiveArrowTracker liveArrowTracker = new LiveArrowTracker();
	private final Map<Integer, Long> lastCombatBloodMs = new HashMap<>();
	private final Map<Integer, RagdollCorpse> corpsesByEntityId = new HashMap<>();
	private final Deque<Integer> spawnOrder = new ArrayDeque<>();
	private final Map<Integer, Long> handledDeathEntities = new HashMap<>();
	private final List<RigidItemProp> itemProps = new ArrayList<>();
	private final List<SeveredLimbProp> severedLimbs = new ArrayList<>();
	private final List<LingeringPool> lingeringPools = new ArrayList<>();
	private final List<BloodSpatter> combatSpatters = new ArrayList<>();
	private final List<WorldCollider.ColliderBox> spatterProbeBoxes = new ArrayList<>(8);
	private final CorpsePileSolver pileSolver = new CorpsePileSolver();

	private Vec3 lastExplosionCenter;
	private float lastExplosionRadius;
	private long lastExplosionTimestampMs;
	private long lastFrameNanoTime;

	private RagdollManager() {
	}

	public static RagdollManager getInstance() {
		return INSTANCE;
	}

	public void clearAll() {
		this.recentHits.clear();
		this.liveArrowTracker.clearAll();
		this.lastCombatBloodMs.clear();
		this.corpsesByEntityId.clear();
		this.spawnOrder.clear();
		this.handledDeathEntities.clear();
		this.itemProps.clear();
		this.severedLimbs.clear();
		this.lingeringPools.clear();
		this.combatSpatters.clear();
		this.pileSolver.clear();
		this.lastExplosionCenter = null;
		this.lastFrameNanoTime = 0L;
	}

	public int getActiveCount() {
		return this.corpsesByEntityId.size();
	}

	public boolean hasRagdoll(int entityId) {
		return this.corpsesByEntityId.containsKey(entityId);
	}

	public boolean wasDeathHandled(int entityId) {
		if (this.corpsesByEntityId.containsKey(entityId)) {
			return true;
		}
		Long ts = this.handledDeathEntities.get(entityId);
		return ts != null && (System.currentTimeMillis() - ts) < 60_000L;
	}

	public boolean shouldSuppressVanillaRender(LivingEntity entity) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || entity == null) {
			return false;
		}
		int id = entity.getId();
		if (this.corpsesByEntityId.containsKey(id)) {
			return true;
		}
		if (entity instanceof Player && entity.isAlive() && entity.deathTime == 0 && !entity.isDeadOrDying()) {
			this.handledDeathEntities.remove(id);
			return false;
		}
		if (wasDeathHandled(id)) {
			return true;
		}
		if ((entity.deathTime > 0 || entity.isDeadOrDying()) && shouldRagdoll(entity) && entity.level().isClientSide()) {
			onEntityDeath(entity);
			return this.corpsesByEntityId.containsKey(id) || wasDeathHandled(id);
		}
		return false;
	}

	public boolean hasArrowsForEntity(int entityId) {
		return this.liveArrowTracker.hasArrows(entityId);
	}

	public <T extends LivingEntity, M extends EntityModel<T>> void bindAndRenderLiveArrows(
		T entity,
		LivingEntityRenderer<T, M> renderer,
		M model,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		int packedLight,
		float partialTick
	) {
		this.liveArrowTracker.bindAndRenderLiveArrows(entity, renderer, model, poseStack, bufferSource, packedLight, partialTick);
	}

	public boolean shouldRagdoll(LivingEntity entity) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || entity == null || entity.isRemoved()) {
			return false;
		}
		if (entity instanceof ArmorStand || entity instanceof EnderDragon) {
			return false;
		}
		if (entity instanceof Player && !cfg.ragdollPlayers) {
			return false;
		}
		return true;
	}

	public void recordLocalPlayerAttack(LivingEntity victim, LocalPlayer player, Vec3 hitLocation) {
		if (!shouldRagdoll(victim) || player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		HitRecord rec = this.recentHits.computeIfAbsent(victim.getId(), k -> new HitRecord());
		Vec3 victimCenter = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
		Vec3 hitPt = hitLocation != null
			? clampPointToEntityBox(victim, hitLocation)
			: victimCenter.add(0.0, victim.getBbHeight() * 0.12, 0.0);
		double relY = (hitPt.y - victim.getY()) / Math.max(victim.getBbHeight(), 0.2);

		Vec3 away = victimCenter.subtract(player.position());
		away = new Vec3(away.x, 0.0, away.z);
		if (away.lengthSqr() > 1e-4) {
			away = away.normalize();
		} else {
			Vec3 look = player.getLookAngle();
			away = new Vec3(look.x, 0.0, look.z).normalize();
		}
		Vec3 lookHoriz = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z);
		if (lookHoriz.lengthSqr() > 1e-4) {
			lookHoriz = lookHoriz.normalize();
		}
		Vec3 dir = away.scale(0.65).add(lookHoriz.scale(0.35)).add(0.0, 0.06, 0.0).normalize();
		float power = (0.78f + 0.24f * player.getAttackStrengthScale(0.5f)) * (player.isSprinting() ? 1.15f : 1.0f);

		rec.localAttackDir = dir;
		rec.localAttackHitPoint = hitPt;
		rec.localAttackHitRatio = (float) Mth.clamp(relY, 0.08, 0.98);
		rec.localAttackPower = power;
		rec.localAttackTimestampMs = now;
	}

	public void spawnCombatBloodSpatter(
		ClientLevel level,
		double x,
		double y,
		double z,
		BloodProfile profile,
		float scale
	) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || !cfg.bloodEnabled || !cfg.bloodPoolEnabled || level == null || !profile.hasBlood()) {
			return;
		}
		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		this.spatterProbeBoxes.clear();
		collider.collectBlockColliders(x - 0.12, y - 0.45, z - 0.12, x + 0.12, y + 0.18, z + 0.12, this.spatterProbeBoxes);
		double bestY = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < this.spatterProbeBoxes.size(); i++) {
			WorldCollider.ColliderBox box = this.spatterProbeBoxes.get(i);
			if (box.minX() <= x + 0.02 && box.maxX() >= x - 0.02
				&& box.minZ() <= z + 0.02 && box.maxZ() >= z - 0.02
				&& box.maxY() <= y + 0.16 && box.maxY() > bestY) {
				bestY = box.maxY();
			}
		}
		if (bestY == Double.NEGATIVE_INFINITY) {
			return;
		}
		for (int i = 0; i < this.combatSpatters.size(); i++) {
			BloodSpatter existing = this.combatSpatters.get(i);
			if (Math.abs(existing.y - bestY) < 0.06 && existing.distanceSqXZ(x, z) < 0.085 * 0.085) {
				return;
			}
		}
		while (this.combatSpatters.size() >= MAX_COMBAT_SPATTERS) {
			this.combatSpatters.remove(0);
		}
		RandomSource rng = level.random;
		float radius = Mth.clamp(
			(0.080f + rng.nextFloat() * 0.065f) * scale * (0.75f + 0.25f * cfg.bloodIntensity),
			0.065f,
			0.17f
		);
		this.combatSpatters.add(new BloodSpatter(
			x, bestY, z, rng.nextInt(4), profile, radius, 22.0f + rng.nextFloat() * 6.0f
		));
	}

	public void recordDamage(LivingEntity victim, DamageSource source) {
		if (!shouldRagdoll(victim)) {
			return;
		}
		long now = System.currentTimeMillis();
		HitRecord rec = this.recentHits.computeIfAbsent(victim.getId(), k -> new HitRecord());
		rec.damageTimestampMs = now;
		rec.isExplosion = source.is(DamageTypeTags.IS_EXPLOSION);

		Vec3 victimCenter = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
		Vec3 sourcePos = source.getSourcePosition();
		rec.sourcePos = sourcePos;

		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		boolean isArrowHit = (direct instanceof AbstractArrow && !(direct instanceof ThrownTrident))
			|| source.is(DamageTypeTags.IS_PROJECTILE);
		rec.isProjectile = isArrowHit || (direct != null && !(direct instanceof LivingEntity));

		if (rec.isExplosion && sourcePos != null) {
			rec.impactDir = victimCenter.subtract(sourcePos).normalize();
			rec.hitPoint = victimCenter;
			rec.hitHeightRatio = 0.5f;
		} else if (direct != null && !(direct instanceof LivingEntity)) {
			Vec3 vel = direct.getDeltaMovement();
			rec.impactDir = vel.lengthSqr() > 1e-4
				? vel.normalize()
				: (victimCenter.distanceToSqr(direct.position()) > 1e-4
					? victimCenter.subtract(direct.position()).normalize()
					: (attacker != null && victimCenter.distanceToSqr(attacker.position()) > 1e-4
						? victimCenter.subtract(attacker.position()).normalize()
						: new Vec3(0.0, 0.2, 0.0)));
			Vec3 rayDir = rec.impactDir.lengthSqr() > 1e-4 ? rec.impactDir : new Vec3(0.0, 0.0, 1.0);
			Vec3 rayStart = direct.position().subtract(rayDir.scale(1.2));
			Vec3 rayEnd = direct.position().add(rayDir.scale(1.4));
			Optional<Vec3> surfaceHit = victim.getBoundingBox().inflate(0.08).clip(rayStart, rayEnd);
			rec.hitPoint = surfaceHit.orElseGet(() -> clampPointToEntityBox(victim, direct.position()));
			double relY = (rec.hitPoint.y - victim.getY()) / Math.max(victim.getBbHeight(), 0.2);
			rec.hitHeightRatio = (float) Mth.clamp(relY, 0.05, 0.98);
		} else {
			LivingEntity meleeAttacker = direct instanceof LivingEntity le ? le : (attacker instanceof LivingEntity le2 ? le2 : null);
			if (meleeAttacker != null) {
				Vec3 eye = meleeAttacker.getEyePosition();
				Vec3 look = meleeAttacker.getLookAngle();
				Optional<Vec3> boxHit = victim.getBoundingBox().inflate(0.15).clip(eye, eye.add(look.scale(7.0)));
				if (boxHit.isPresent()) {
					rec.hitPoint = boxHit.get();
					double relY = (rec.hitPoint.y - victim.getY()) / Math.max(victim.getBbHeight(), 0.2);
					rec.hitHeightRatio = (float) Mth.clamp(relY, 0.05, 0.98);
				} else {
					rec.hitPoint = victimCenter.add(0.0, victim.getBbHeight() * 0.15, 0.0);
					rec.hitHeightRatio = 0.62f;
				}
				rec.impactDir = victimCenter.subtract(meleeAttacker.position()).normalize();
			} else if (sourcePos != null) {
				rec.impactDir = victimCenter.subtract(sourcePos).normalize();
				rec.hitPoint = victimCenter;
				rec.hitHeightRatio = 0.55f;
			}
		}

		RagdollConfig cfg = RagdollConfig.get();

		// Record stuck arrow hit coordinates in victim-local horizontal frame so arrows stick live and persist onto death rig.
		// ThrownTrident extends AbstractArrow in 1.21.x, so explicitly exclude tridents from leaving stuck arrows.
		if (cfg.stuckArrowsEnabled && !(victim instanceof Player)
			&& direct instanceof AbstractArrow arrow && !(direct instanceof ThrownTrident)) {
			Vec3 hitWorld = rec.hitPoint != null ? rec.hitPoint : victimCenter;
			Vec3 dirWorld = rec.impactDir != null ? rec.impactDir : new Vec3(0.0, -0.2, 1.0);
			this.liveArrowTracker.recordHit(victim, arrow, hitWorld, dirWorld, now);
		}

		// Spawn crisp localized arrow-hit blood mist (including lethal arrows and rapid shots)
		// or restrained vanilla-style ballistic fluid droplets for melee kinetic hits.
		if (cfg.bloodEnabled && cfg.combatBloodEnabled && cfg.bloodMistEnabled
			&& isKineticBloodDamage(source) && victim.level() instanceof ClientLevel level) {
			BloodProfile profile = BloodProfile.forEntity(victim, cfg.realisticMobBloodColors);
			if (profile.hasBlood()) {
				Vec3 hp = rec.hitPoint != null ? rec.hitPoint : victimCenter;
				Vec3 idir = rec.impactDir != null ? rec.impactDir : new Vec3(0.0, 0.25, 0.0);
				if (isArrowHit) {
					int arrowId = direct != null ? direct.getId() : -1;
					boolean distinctArrow = arrowId != -1 && arrowId != rec.lastArrowEntityId;
					if (distinctArrow || (now - rec.lastArrowBloodMs) >= ARROW_BLOOD_COOLDOWN_MS) {
						rec.lastArrowBloodMs = now;
						rec.lastArrowEntityId = arrowId;
						BloodParticleEffects.spawnArrowHitBlood(
							level,
							profile,
							new Vector3f((float) hp.x, (float) hp.y, (float) hp.z),
							new Vector3f((float) idir.x, (float) idir.y, (float) idir.z),
							cfg.bloodIntensity
						);
					}
				} else if (victim.isAlive() && victim.getHealth() > 0.0f && !victim.isDeadOrDying()) {
					Long lastSpray = this.lastCombatBloodMs.get(victim.getId());
					if (lastSpray == null || (now - lastSpray) >= COMBAT_BLOOD_COOLDOWN_MS) {
						this.lastCombatBloodMs.put(victim.getId(), now);
						BloodParticleEffects.spawnCombatSpray(
							level,
							profile,
							new Vector3f((float) hp.x, (float) hp.y, (float) hp.z),
							new Vector3f((float) idir.x, (float) idir.y, (float) idir.z),
							cfg.bloodIntensity
						);
					}
				}
			}
		}
	}

	private static boolean isKineticBloodDamage(DamageSource source) {
		if (source.is(DamageTypeTags.IS_FIRE)
			|| source.is(DamageTypeTags.IS_DROWNING)
			|| source.is(DamageTypeTags.IS_FREEZING)
			|| source.is(DamageTypeTags.NO_IMPACT)
			|| source.is(DamageTypeTags.BURN_FROM_STEPPING)) {
			return false;
		}
		return source.getDirectEntity() != null || source.getEntity() != null || source.is(DamageTypeTags.IS_FALL);
	}

	private static Vec3 clampPointToEntityBox(LivingEntity victim, Vec3 pt) {
		AABB box = victim.getBoundingBox();
		return new Vec3(
			Mth.clamp(pt.x, box.minX, box.maxX),
			Mth.clamp(pt.y, box.minY, box.maxY),
			Mth.clamp(pt.z, box.minZ, box.maxZ)
		);
	}

	public void recordMotionPacket(int entityId, Vec3 motionPerTick) {
		long now = System.currentTimeMillis();
		HitRecord rec = this.recentHits.computeIfAbsent(entityId, k -> new HitRecord());
		double horizSq = motionPerTick.x * motionPerTick.x + motionPerTick.z * motionPerTick.z;
		if (horizSq > 0.0025 || rec.lastMotionPerTick == null || (now - rec.motionTimestampMs) > 450L) {
			rec.lastMotionPerTick = motionPerTick;
			rec.motionTimestampMs = now;
		}

		RagdollCorpse corpse = this.corpsesByEntityId.get(entityId);
		if (corpse != null && !corpse.hasAppliedMotionPacketImpulse() && corpse.simulation.getAgeSeconds() < 0.12f) {
			corpse.markAppliedMotionPacketImpulse();
			RagdollConfig cfg = RagdollConfig.get();
			// Grounded heavy corpse cap: late knockback packets add only a restrained residual nudge, never orbiting launches
			float rawVx = (float) motionPerTick.x * 20.0f;
			float rawVy = (float) motionPerTick.y * 20.0f;
			float rawVz = (float) motionPerTick.z * 20.0f;
			float packetHoriz = (float) Math.sqrt(rawVx * rawVx + rawVz * rawVz);
			float maxPacketHoriz = (rec.isProjectile ? 6.2f : 3.8f) * Math.max(0.5f, Math.min(1.5f, cfg.deathImpulseMultiplier));
			if (packetHoriz > maxPacketHoriz) {
				float s = maxPacketHoriz / packetHoriz;
				rawVx *= s;
				rawVz *= s;
			}
			rawVy = Mth.clamp(rawVy * (rec.isProjectile ? 0.35f : 0.25f), -3.5f, rec.isProjectile ? 1.4f : 0.8f);
			RigidBodyPart root = corpse.simulation.getRootPart();
			Vector3f currentVel = root != null ? new Vector3f(root.vel) : new Vector3f();
			Vector3f deltaVel = new Vector3f(rawVx - currentVel.x, rawVy - currentVel.y, rawVz - currentVel.z);
			float maxDeltaH = rec.isProjectile ? 3.8f : 2.2f;
			float dHorizSq = deltaVel.x * deltaVel.x + deltaVel.z * deltaVel.z;
			if (dHorizSq > maxDeltaH * maxDeltaH) {
				float s = maxDeltaH / (float) Math.sqrt(dHorizSq);
				deltaVel.x *= s;
				deltaVel.z *= s;
			}
			deltaVel.y = Mth.clamp(deltaVel.y, -1.5f, rec.isProjectile ? 0.9f : 0.4f);
			if (deltaVel.lengthSquared() > 0.25f) {
				Vector3f imp = deltaVel.mul(corpse.simulation.getTotalMass() * 0.72f);
				Vector3f hitPt = rec.hitPoint != null
					? new Vector3f((float) rec.hitPoint.x, (float) rec.hitPoint.y, (float) rec.hitPoint.z)
					: corpse.getCorePosition().add(0.0f, 0.12f, 0.0f);
				corpse.simulation.applyImpulseAtPoint(hitPt, imp, 0.56f, 3.6f);
			}
		}
	}

	public void onExplosion(Vec3 center, float radius) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled) {
			return;
		}
		this.lastExplosionCenter = center;
		this.lastExplosionRadius = radius;
		this.lastExplosionTimestampMs = System.currentTimeMillis();

		if (!cfg.corpseExplosionInteraction) {
			return;
		}
		Vector3f c = new Vector3f((float) center.x, (float) center.y, (float) center.z);
		float effectiveRadius = Math.max(3.5f, radius * 2.4f);
		float strength = Math.max(10.0f, radius * 4.5f) * cfg.deathImpulseMultiplier;

		for (int i = 0; i < this.itemProps.size(); i++) {
			this.itemProps.get(i).applyExplosion(c, effectiveRadius, strength * 0.7f, center.hashCode() ^ i);
		}
		for (int i = 0; i < this.severedLimbs.size(); i++) {
			this.severedLimbs.get(i).applyExplosion(c, effectiveRadius, strength * 0.85f, center.hashCode() ^ (i * 17));
		}

		ClientLevel level = Minecraft.getInstance().level;
		float gibMaxDist = computeEffectiveGibExplosionDist(cfg.gibExplosionMaxDist, radius);
		List<RagdollCorpse> toGib = null;

		for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
			corpse.simulation.applyRadialExplosion(c, effectiveRadius, strength, center.hashCode() ^ corpse.entityId);
			if (cfg.gibEnabled && level != null) {
				float dist = corpse.getCorePosition().distance(c);
				if (shouldExplosionGib(dist, gibMaxDist, level.random)) {
					if (toGib == null) {
						toGib = new ArrayList<>();
					}
					toGib.add(corpse);
				}
			}
		}

		if (toGib != null && level != null) {
			for (int i = 0; i < toGib.size(); i++) {
				RagdollCorpse victim = toGib.get(i);
				this.corpsesByEntityId.remove(victim.entityId);
				Vector3f outDir = victim.getCorePosition().sub(c);
				gibCorpse(level, victim, c, outDir, cfg, true);
			}
		}
	}

	private static float computeEffectiveGibExplosionDist(float baseMaxDist, float radius) {
		float scale = Math.max(0.8f, radius / 3.0f);
		return Mth.clamp(baseMaxDist * scale, 1.5f, baseMaxDist * 1.45f);
	}

	private static boolean shouldExplosionGib(float dist, float maxDist, RandomSource rng) {
		if (dist > maxDist) {
			return false;
		}
		if (dist <= 1.8f) {
			return rng.nextFloat() < 0.90f;
		}
		float t = (dist - 1.8f) / Math.max(0.25f, maxDist - 1.8f);
		float prob = 0.85f * (1.0f - t) * (1.0f - t);
		return rng.nextFloat() < prob;
	}

	@SuppressWarnings("unchecked")
	public void onEntityDeath(LivingEntity entity) {
		if (!shouldRagdoll(entity)) {
			return;
		}
		if (this.corpsesByEntityId.containsKey(entity.getId()) || wasDeathHandled(entity.getId())) {
			return;
		}

		Minecraft mc = Minecraft.getInstance();
		EntityRenderDispatcher dispatcher = mc.getEntityRenderDispatcher();
		EntityRenderer<? super LivingEntity> rawRenderer = dispatcher.getRenderer(entity);
		if (!(rawRenderer instanceof LivingEntityRenderer<?, ?>)) {
			return;
		}

		try {
			LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>> renderer =
				(LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>>) rawRenderer;

			RagdollConfig cfg = RagdollConfig.get();
			PhysicsConfig physCfg = cfg.toPhysicsConfig();
			ModelRigExtractor.ExtractedRig rig = ModelRigExtractor.extract(entity, renderer, physCfg);
			RagdollSimulation sim = rig.simulation();

			// Base entity momentum
			Vec3 motion = entity.getDeltaMovement();
			Vec3 stepVel = new Vec3(entity.getX() - entity.xOld, entity.getY() - entity.yOld, entity.getZ() - entity.zOld);
			Vec3 baseVel = motion.lengthSqr() > stepVel.lengthSqr() ? motion : stepVel;

			long now = System.currentTimeMillis();
			HitRecord rec = this.recentHits.get(entity.getId());
			boolean recentDamage = rec != null && (now - rec.damageTimestampMs) < 900L;
			boolean recentMotion = rec != null && rec.lastMotionPerTick != null && (now - rec.motionTimestampMs) < 600L;
			boolean recentLocal = rec != null && rec.localAttackDir != null && (now - rec.localAttackTimestampMs) < 600L;
			if (recentMotion && rec.lastMotionPerTick.lengthSqr() > baseVel.lengthSqr()) {
				baseVel = rec.lastMotionPerTick;
			}

			Vector3f rawVel = new Vector3f(
				(float) baseVel.x * 20.0f,
				(float) baseVel.y * 20.0f,
				(float) baseVel.z * 20.0f
			);

			Vector3f impactDir;
			float hitRatio;
			Vec3 chosenHitPoint = null;
			float localPowerScale = 1.0f;
			boolean isExplosion = recentDamage && rec.isExplosion;
			boolean isProjectile = recentDamage && rec.isProjectile && !isExplosion;

			if (recentDamage && rec.impactDir != null && rec.impactDir.lengthSqr() > 1e-4) {
				impactDir = new Vector3f((float) rec.impactDir.x, (float) rec.impactDir.y, (float) rec.impactDir.z);
				hitRatio = rec.hitHeightRatio;
				chosenHitPoint = rec.hitPoint;
			} else if (recentLocal) {
				// Fallback when MC skips damage/knockback packets during invulnerableTime > 10 lethal follow-ups
				impactDir = new Vector3f((float) rec.localAttackDir.x, (float) rec.localAttackDir.y, (float) rec.localAttackDir.z);
				hitRatio = rec.localAttackHitRatio;
				chosenHitPoint = rec.localAttackHitPoint;
				localPowerScale = rec.localAttackPower;
			} else {
				impactDir = new Vector3f(rawVel);
				hitRatio = recentDamage ? rec.hitHeightRatio : 0.55f;
				chosenHitPoint = recentDamage ? rec.hitPoint : null;
			}

			Vec3 blastCenterVec = (recentDamage && rec.sourcePos != null) ? rec.sourcePos : null;
			if (!isExplosion && this.lastExplosionCenter != null && (now - this.lastExplosionTimestampMs) < 250L) {
				double blastDistSq = entity.position().distanceToSqr(this.lastExplosionCenter);
				float checkRad = computeEffectiveGibExplosionDist(cfg.gibExplosionMaxDist, this.lastExplosionRadius);
				if (blastDistSq <= (double) (checkRad * checkRad)) {
					isExplosion = true;
					blastCenterVec = this.lastExplosionCenter;
					impactDir = new Vector3f(
						(float) (entity.getX() - blastCenterVec.x),
						(float) (entity.getY() + entity.getBbHeight() * 0.5 - blastCenterVec.y),
						(float) (entity.getZ() - blastCenterVec.z)
					);
				}
			}

			// Scale down arcade MC knockback velocity for melee deaths so corpses feel heavy and grounded,
			// while preserving stronger ballistic knockback for arrows/projectiles (e.g. Punch bows & stair launches).
			Vector3f initialVel = new Vector3f(rawVel);
			if (!isExplosion) {
				float velScale = isProjectile ? 0.62f : 0.36f;
				initialVel.x *= velScale;
				initialVel.z *= velScale;
				float horizSpeed = (float) Math.sqrt(initialVel.x * initialVel.x + initialVel.z * initialVel.z);
				float maxInitHoriz = (isProjectile ? 6.2f : 3.2f) * Math.max(0.6f, Math.min(1.6f, cfg.deathImpulseMultiplier));
				if (horizSpeed > maxInitHoriz) {
					float s = maxInitHoriz / horizSpeed;
					initialVel.x *= s;
					initialVel.z *= s;
				}
				initialVel.y = Mth.clamp(initialVel.y * (isProjectile ? 0.38f : 0.25f), -3.5f, isProjectile ? 1.8f : 0.9f);
			}
			sim.setInitialVelocity(initialVel);

			long deathSeed = entity.getUUID().getLeastSignificantBits() ^ entity.tickCount;
			sim.configureEuphoriaReflex(impactDir, hitRatio, isExplosion, deathSeed);

			// Add localized killing-blow torque impulse WITHOUT double-stacking full initialVel + full punchSpeed
			Vector3f hitPoint = chosenHitPoint != null
				? new Vector3f((float) chosenHitPoint.x, (float) chosenHitPoint.y, (float) chosenHitPoint.z)
				: new Vector3f((float) entity.getX(), (float) (entity.getY() + entity.getBbHeight() * hitRatio), (float) entity.getZ());

			if (impactDir.lengthSquared() > 1e-4f) {
				Vector3f dirNorm = new Vector3f(impactDir).normalize();
				if (isExplosion) {
					float punchSpeed = 9.5f;
					Vector3f punchImpulse = dirNorm.mul(punchSpeed * cfg.deathImpulseMultiplier * sim.getTotalMass());
					punchImpulse.y += 2.5f * sim.getTotalMass();
					sim.applyImpulseAtPoint(hitPoint, punchImpulse, 0.55f);
				} else if (isProjectile) {
					// Crisp ballistic arrow knockback: strong enough to blast mobs down stairs & honor Punch enchants without orbiting
					Vector3f projDir = new Vector3f(dirNorm.x, Mth.clamp(dirNorm.y * 0.40f, -0.18f, 0.22f), dirNorm.z);
					if (projDir.lengthSquared() > 1e-4f) {
						projDir.normalize();
					} else {
						projDir.set(dirNorm);
					}
					float maxHitY = (float) (entity.getY() + entity.getBbHeight() * 0.84);
					float minHitY = (float) (entity.getY() + entity.getBbHeight() * 0.22);
					hitPoint.y = Mth.clamp(hitPoint.y, minHitY, maxHitY);

					float rawHoriz = (float) Math.sqrt(rawVel.x * rawVel.x + rawVel.z * rawVel.z);
					float desiredSpeed = Mth.clamp(3.9f + Math.min(3.5f, rawHoriz * 0.36f), 3.9f, 7.4f) * cfg.deathImpulseMultiplier;
					float alreadyAlong = Math.max(0.0f, initialVel.x * projDir.x + initialVel.z * projDir.z);
					float extraSpeed = Math.max(1.85f, desiredSpeed - alreadyAlong);
					extraSpeed = Math.min(extraSpeed, 4.8f * Math.max(0.6f, Math.min(1.6f, cfg.deathImpulseMultiplier)));

					Vector3f punchImpulse = new Vector3f(projDir).mul(extraSpeed * sim.getTotalMass());
					punchImpulse.y += 0.36f * sim.getTotalMass();
					sim.applyImpulseAtPoint(hitPoint, punchImpulse, 0.52f, 4.8f);
				} else {
					// Flatten excessive upward angle & clamp hit height so tall mobs (e.g. Pillagers) tilt instead of backflipping
					Vector3f horizDir = new Vector3f(dirNorm.x, Mth.clamp(dirNorm.y * 0.30f, -0.15f, 0.14f), dirNorm.z);
					if (horizDir.lengthSquared() > 1e-4f) {
						horizDir.normalize();
					} else {
						horizDir.set(dirNorm);
					}
					float maxHitY = (float) (entity.getY() + entity.getBbHeight() * 0.78);
					float minHitY = (float) (entity.getY() + entity.getBbHeight() * 0.25);
					hitPoint.y = Mth.clamp(hitPoint.y, minHitY, maxHitY);

					float sideSign = (deathSeed & 1L) == 0L ? 1.0f : -1.0f;
					Vector3f perp = new Vector3f(-horizDir.z, 0.0f, horizDir.x);
					if (perp.lengthSquared() > 1e-4f) {
						perp.normalize();
						hitPoint.fma(0.06f * sideSign, perp);
					}

					// Target total grounded speed (~2.4-4.2 m/s scaled gently by config); only add residual impulse
					float rawHoriz = (float) Math.sqrt(rawVel.x * rawVel.x + rawVel.z * rawVel.z);
					float desiredSpeed = Mth.clamp(
						(2.25f + Math.min(1.6f, rawHoriz * 0.18f)) * localPowerScale,
						2.2f,
						4.1f
					) * cfg.deathImpulseMultiplier;
					float alreadyAlong = Math.max(0.0f, initialVel.x * horizDir.x + initialVel.z * horizDir.z);
					float extraSpeed = Math.max(1.05f, desiredSpeed - alreadyAlong);
					extraSpeed = Math.min(extraSpeed, 3.0f * Math.max(0.6f, Math.min(1.5f, cfg.deathImpulseMultiplier)));

					Vector3f punchImpulse = new Vector3f(horizDir).mul(extraSpeed * sim.getTotalMass());
					punchImpulse.y += 0.14f * sim.getTotalMass();
					sim.applyImpulseAtPoint(hitPoint, punchImpulse, 0.48f, 3.8f);
				}
			} else {
				// Off-center upper-body stumble when killed without knockback so knees/hips still fold naturally
				float yawRad = (float) Math.toRadians(entity.yBodyRot);
				float sideSign = (deathSeed & 1L) == 0L ? 1.0f : -1.0f;
				Vector3f forward = new Vector3f((float) -Math.sin(yawRad), 0.0f, (float) Math.cos(yawRad));
				Vector3f right = new Vector3f((float) Math.cos(yawRad), 0.0f, (float) Math.sin(yawRad));
				Vector3f slumpDir = new Vector3f(forward).mul(0.55f).fma(0.28f * sideSign, right);
				slumpDir.y = -0.25f;
				Vector3f shoulderPt = new Vector3f((float) entity.getX(), (float) (entity.getY() + entity.getBbHeight() * 0.78f), (float) entity.getZ())
					.fma(0.08f * sideSign, right);
				sim.applyImpulseAtPoint(shoulderPt, slumpDir.mul(sim.getTotalMass() * 1.75f), 0.42f, 3.2f);
			}

			boolean metallic = entity instanceof IronGolem;
			boolean skeletal = entity instanceof AbstractSkeleton;
			boolean witherSkeletal = entity instanceof WitherSkeleton;
			boolean isSlime = entity instanceof Slime;
			sim.setWaterBuoyancyScale(metallic ? 0.62f : 1.85f);
			ArmorAcoustics armorAcoustics = classifyArmorAcoustics(entity);
			float pitch = Math.max(0.65f, Math.min(1.35f, 1.0f / Math.max(entity.getScale(), 0.5f)));
			BloodProfile bloodProfile = BloodProfile.forEntity(entity, cfg.realisticMobBloodColors);
			GibProfile gibProfile = GibProfile.forEntity(entity);

			RagdollCorpse corpse = new RagdollCorpse(
				entity.getId(),
				entity,
				sim,
				rig.renderBaseInv(),
				bloodProfile,
				gibProfile,
				metallic,
				skeletal,
				witherSkeletal,
				isSlime,
				armorAcoustics.style(),
				armorAcoustics.coverage(),
				pitch,
				rig.baseRenderType(),
				rig.modelTint(),
				rig.modelPartsByName(),
				rig.partScaleByName(),
				rig.syncedSiblings()
			);
			if (recentMotion && rec.lastMotionPerTick.horizontalDistanceSqr() > 0.012) {
				corpse.markAppliedMotionPacketImpulse();
			}

			// Disarm held weapons with configured probability before corpse/gib fork
			if (cfg.disarmOnDeath && cfg.disarmChance > 0.0f) {
				disarmHeldWeapons(entity, corpse, sim, impactDir, cfg, physCfg);
			}

			// Transfer both live-bound arrows and any pending final-hit arrows onto nearest/exact simulated limbs
			if (cfg.stuckArrowsEnabled && this.liveArrowTracker.hasArrows(entity.getId())) {
				this.liveArrowTracker.transferToCorpse(entity, renderer, corpse, now);
			} else if (mc.level != null) {
				this.liveArrowTracker.pruneStale(mc.level, now);
			}

			// Immediate HL1 gibbing on close-range explosion death
			if (cfg.gibEnabled && isExplosion && blastCenterVec != null && mc.level != null) {
				Vector3f blastCenter = new Vector3f((float) blastCenterVec.x, (float) blastCenterVec.y, (float) blastCenterVec.z);
				float dist = corpse.getCorePosition().distance(blastCenter);
				float maxDist = computeEffectiveGibExplosionDist(cfg.gibExplosionMaxDist, this.lastExplosionRadius > 0.5f ? this.lastExplosionRadius : 3.0f);
				if (shouldExplosionGib(dist, maxDist, entity.getRandom())) {
					gibCorpse(mc.level, corpse, blastCenter, impactDir, cfg, true);
					this.handledDeathEntities.put(entity.getId(), now);
					return;
				}
			}

			if (cfg.bloodEnabled && cfg.bloodMistEnabled && bloodProfile.hasBlood() && mc.level != null) {
				float deathSprayIntensity = (rec != null && (now - rec.lastArrowBloodMs) < 120L)
					? cfg.bloodIntensity * 0.55f
					: cfg.bloodIntensity;
				BloodParticleEffects.spawnDeathSpray(mc.level, bloodProfile, hitPoint, impactDir, isExplosion, deathSprayIntensity);
			}

			addCorpse(corpse, cfg.maxActiveRagdolls);
			this.handledDeathEntities.put(entity.getId(), now);
		} catch (Throwable t) {
			KineticRagdollMod.LOGGER.warn("Failed to create ragdoll for entity {}", entity.getType(), t);
		}
	}

	private void disarmHeldWeapons(
		LivingEntity entity,
		RagdollCorpse corpse,
		RagdollSimulation sim,
		Vector3f impactDir,
		RagdollConfig cfg,
		PhysicsConfig physCfg
	) {
		RandomSource rng = entity.getRandom();
		String mainArmName = entity.getMainArm() == HumanoidArm.LEFT ? "left_arm" : "right_arm";
		String offArmName = entity.getMainArm() == HumanoidArm.LEFT ? "right_arm" : "left_arm";

		ItemStack mainHand = entity.getMainHandItem();
		if (!mainHand.isEmpty() && rng.nextFloat() < cfg.disarmChance) {
			corpse.disarmedMainHand = true;
			spawnDisarmedWeaponProp(mainHand.copy(), sim, mainArmName, impactDir, rng, cfg, physCfg);
		}
		ItemStack offHand = entity.getOffhandItem();
		if (!offHand.isEmpty() && rng.nextFloat() < cfg.disarmChance * 0.72f) {
			corpse.disarmedOffHand = true;
			spawnDisarmedWeaponProp(offHand.copy(), sim, offArmName, impactDir, rng, cfg, physCfg);
		}
	}

	private void spawnDisarmedWeaponProp(
		ItemStack stack,
		RagdollSimulation sim,
		String preferredArm,
		Vector3f impactDir,
		RandomSource rng,
		RagdollConfig cfg,
		PhysicsConfig physCfg
	) {
		RigidBodyPart part = findPartByNameSubstring(sim, preferredArm);
		if (part == null) {
			part = sim.getRootPart();
		}
		if (part == null) {
			return;
		}
		Vector3f spawnPos = new Vector3f(part.pos);
		Vector3f dir = impactDir.lengthSquared() > 1e-4f
			? new Vector3f(impactDir).normalize()
			: new Vector3f((rng.nextFloat() - 0.5f) * 2.0f, 0.2f, (rng.nextFloat() - 0.5f) * 2.0f).normalize();

		Vector3f initVel = new Vector3f(part.vel)
			.add(dir.x * (1.5f + rng.nextFloat() * 2.0f), 1.8f + rng.nextFloat() * 1.9f, dir.z * (1.5f + rng.nextFloat() * 2.0f))
			.add((rng.nextFloat() - 0.5f) * 1.8f, 0.0f, (rng.nextFloat() - 0.5f) * 1.8f);
		Vector3f angVel = new Vector3f(
			(rng.nextFloat() - 0.5f) * 16.0f,
			(rng.nextFloat() - 0.5f) * 16.0f,
			(rng.nextFloat() - 0.5f) * 14.0f
		);
		Quaternionf rot = new Quaternionf(part.rot);
		addItemProp(new RigidItemProp(
			RigidItemProp.PropKind.DISARMED_WEAPON,
			stack,
			spawnPos,
			rot,
			initVel,
			angVel,
			new Vector3f(0.22f, 0.04f, 0.22f),
			2.4f,
			1.0f,
			true,
			BloodProfile.NONE,
			Math.min(18.0f, cfg.corpseLifetimeSeconds),
			physCfg
		));
	}

	private static RigidBodyPart findPartByNameSubstring(RagdollSimulation sim, String key) {
		List<RigidBodyPart> parts = sim.getParts();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			if (p.name.toLowerCase(Locale.ROOT).contains(key)) {
				return p;
			}
		}
		return null;
	}

	private void addCorpse(RagdollCorpse corpse, int maxActive) {
		while (this.corpsesByEntityId.size() >= maxActive && !this.spawnOrder.isEmpty()) {
			Integer oldestId = this.spawnOrder.pollFirst();
			if (oldestId != null) {
				this.corpsesByEntityId.remove(oldestId);
			}
		}
		this.corpsesByEntityId.put(corpse.entityId, corpse);
		this.spawnOrder.addLast(corpse.entityId);
	}

	private void addItemProp(RigidItemProp prop) {
		while (this.itemProps.size() >= MAX_ITEM_PROPS) {
			this.itemProps.remove(0);
		}
		this.itemProps.add(prop);
	}

	private void addSeveredLimb(SeveredLimbProp limb) {
		while (this.severedLimbs.size() >= MAX_SEVERED_LIMBS) {
			this.severedLimbs.remove(0);
		}
		this.severedLimbs.add(limb);
	}

	public void stepFrame(ClientLevel level) {
		if (level == null) {
			return;
		}
		long now = System.nanoTime();
		if (this.lastFrameNanoTime == 0L) {
			this.lastFrameNanoTime = now;
			return;
		}
		float dt = (now - this.lastFrameNanoTime) * 1.0e-9f;
		this.lastFrameNanoTime = now;

		Minecraft mc = Minecraft.getInstance();
		if (mc.isPaused() || dt <= 0.0f) {
			return;
		}
		if (!this.liveArrowTracker.isEmpty()) {
			this.liveArrowTracker.pruneStale(level, System.currentTimeMillis());
		}
		if (this.corpsesByEntityId.isEmpty() && this.itemProps.isEmpty()
			&& this.severedLimbs.isEmpty() && this.lingeringPools.isEmpty()
			&& this.combatSpatters.isEmpty()) {
			return;
		}

		RagdollConfig cfg = RagdollConfig.get();
		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		LocalPlayer player = mc.player;

		if (!this.corpsesByEntityId.isEmpty()) {
			List<RagdollCorpse> corpseList = new ArrayList<>(this.corpsesByEntityId.values());
			List<RagdollSimulation> simList = new ArrayList<>(corpseList.size());
			for (int i = 0; i < corpseList.size(); i++) {
				RagdollCorpse corpse = corpseList.get(i);
				if (cfg.playerPushCorpses && player != null && !player.isSpectator()) {
					applyPlayerBodyPush(corpse, player);
				}
				corpse.prepareConfig(cfg);
				simList.add(corpse.simulation);
			}

			this.pileSolver.stepWorld(simList, dt, collider);

			for (int i = 0; i < corpseList.size(); i++) {
				RagdollCorpse corpse = corpseList.get(i);
				float maxImpact = corpse.tickTimersAndConsumeMaxImpact(dt);
				float coreImpact = corpse.simulation.consumeCoreImpactSpeed();
				Vector3f limbImpactPos = new Vector3f();
				float limbImpact = corpse.simulation.consumeLimbImpact(limbImpactPos);
				Vector3f splashPos = new Vector3f();
				float waterSplash = corpse.simulation.consumeWaterSplash(splashPos);
				corpse.updateBleeding(level, dt, cfg);

				float splashStrength = corpse.evaluateWaterSplashStrength(waterSplash);
				if (splashStrength > 0.02f) {
					BloodParticleEffects.spawnWaterSplash(level, splashPos, waterSplash);
					if (cfg.impactSounds) {
						SoundEvent splashSound = waterSplash > 5.0f ? SoundEvents.PLAYER_SPLASH_HIGH_SPEED : SoundEvents.GENERIC_SPLASH;
						float vol = Math.min(0.95f, 0.28f + splashStrength * 0.60f);
						float pitch = corpse.isMetallic ? 0.72f : Mth.clamp(corpse.basePitch * (0.95f + 0.1f * (1.0f - splashStrength)), 0.65f, 1.30f);
						level.playLocalSound(splashPos.x, splashPos.y, splashPos.z, splashSound, SoundSource.NEUTRAL, vol, pitch, false);
					}
				}
				if (corpse.simulation.isInWater() && corpse.shouldEmitWaterRipple()) {
					RigidBodyPart core = corpse.simulation.getRootPart();
					if (core != null && (core.vel.lengthSquared() > 0.08f || corpse.simulation.getAgeSeconds() < 4.0f)) {
						BloodParticleEffects.spawnWaterFloatRipples(level, core.pos);
					}
				}

				if (cfg.bloodEnabled && cfg.bloodMistEnabled && corpse.shouldEmitImpactBlood(maxImpact)) {
					BloodParticleEffects.spawnGroundImpactSpatter(
						level, corpse.bloodProfile, corpse.getCorePosition(), maxImpact, cfg.bloodIntensity
					);
				}

				if (cfg.impactSounds) {
					float coreStrength = corpse.evaluateCoreImpactSoundStrength(coreImpact);
					if (coreStrength > 0.05f) {
						playCoreImpactSound(level, corpse, coreStrength);
					}
					float limbStrength = corpse.evaluateLimbImpactSoundStrength(limbImpact);
					if (limbStrength > 0.05f) {
						playLimbImpactSound(level, corpse, limbImpactPos, limbStrength);
					}
				}

				if (corpse.isExpired(cfg.corpseLifetimeSeconds)) {
					this.corpsesByEntityId.remove(corpse.entityId);
				}
			}
		}

		Iterator<RigidItemProp> itemIt = this.itemProps.iterator();
		while (itemIt.hasNext()) {
			RigidItemProp prop = itemIt.next();
			prop.step(level, dt, collider, cfg);
			if (prop.isExpired()) {
				itemIt.remove();
			}
		}

		Iterator<SeveredLimbProp> limbIt = this.severedLimbs.iterator();
		while (limbIt.hasNext()) {
			SeveredLimbProp limb = limbIt.next();
			limb.step(level, dt, collider, cfg);
			if (limb.isExpired()) {
				limbIt.remove();
			}
		}

		Iterator<LingeringPool> poolIt = this.lingeringPools.iterator();
		while (poolIt.hasNext()) {
			LingeringPool lp = poolIt.next();
			lp.pool.step(dt);
			lp.remainingSeconds -= dt;
			if (lp.remainingSeconds <= 0.0f) {
				poolIt.remove();
			}
		}

		Iterator<BloodSpatter> spatterIt = this.combatSpatters.iterator();
		while (spatterIt.hasNext()) {
			BloodSpatter sp = spatterIt.next();
			sp.step(dt);
			if (sp.isExpired()) {
				spatterIt.remove();
			}
		}

		if (this.handledDeathEntities.size() > 256) {
			long cutoff = System.currentTimeMillis() - 60_000L;
			this.handledDeathEntities.values().removeIf(ts -> ts < cutoff);
		}
	}

	private static void applyPlayerBodyPush(RagdollCorpse corpse, LocalPlayer player) {
		AABB pBox = player.getBoundingBox().inflate(0.15);
		if (!corpse.computeWorldBounds().intersects(pBox)) {
			return;
		}
		Vec3 playerCenter = player.position().add(0.0, player.getBbHeight() * 0.45, 0.0);
		Vec3 pVel = new Vec3(player.getX() - player.xOld, player.getY() - player.yOld, player.getZ() - player.zOld).scale(20.0);
		List<RigidBodyPart> parts = corpse.simulation.getParts();

		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart part = parts.get(i);
			double dx = part.pos.x - playerCenter.x;
			double dy = part.pos.y - playerCenter.y;
			double dz = part.pos.z - playerCenter.z;
			double distSq = dx * dx + dy * dy + dz * dz;
			double minDist = part.boundingRadius + 0.42;
			if (distSq < minDist * minDist && distSq > 1e-6) {
				double dist = Math.sqrt(distSq);
				Vector3f pushDir = new Vector3f((float) (dx / dist), 0.15f, (float) (dz / dist)).normalize();
				float pushScale = Math.min(1.0f, 35.0f / Math.max(part.mass, 5.0f));
				Vector3f impulse = new Vector3f(
					pushDir.x * 1.4f + (float) pVel.x * 0.25f,
					pushDir.y * 0.8f,
					pushDir.z * 1.4f + (float) pVel.z * 0.25f
				).mul(part.mass * pushScale * 0.18f);
				part.applyImpulseAtOffset(impulse, new Vector3f(), new Matrix3f());
				corpse.simulation.wakeUp();
			}
		}
	}

	/**
	 * Attempts a left-click melee strike on a ragdoll corpse in front of the player.
	 * Accumulated bashing triggers Half-Life 1 style gibbing when enabled.
	 */
	public boolean tryMeleeCorpse(LocalPlayer player, double maxReach) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || !cfg.corpseMeleeInteraction || this.corpsesByEntityId.isEmpty() || player == null) {
			return false;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();

		RagdollCorpse bestCorpse = null;
		RagdollCorpse.HitResult bestHit = null;
		double bestDist = maxReach;

		for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
			RagdollCorpse.HitResult hit = corpse.raycast(eye, look, bestDist);
			if (hit != null && hit.distance() < bestDist) {
				bestDist = hit.distance();
				bestCorpse = corpse;
				bestHit = hit;
			}
		}

		if (bestCorpse == null || bestHit == null) {
			return false;
		}

		float strength = 6.2f * cfg.deathImpulseMultiplier;
		Vector3f imp = new Vector3f((float) look.x, (float) Math.max(0.22, look.y + 0.28), (float) look.z)
			.normalize()
			.mul(strength * Math.min(85.0f, bestCorpse.simulation.getTotalMass() * 0.65f));
		bestCorpse.simulation.applyImpulseAtPoint(bestHit.hitPoint(), imp, 0.45f);

		if (player.level() instanceof ClientLevel level) {
			if (cfg.bloodEnabled && bestCorpse.bloodProfile.hasBlood()) {
				if (cfg.bloodMistEnabled) {
					BloodParticleEffects.spawnMeleeHitSpray(
						level,
						bestCorpse.bloodProfile,
						bestHit.hitPoint(),
						new Vector3f((float) look.x, (float) look.y, (float) look.z),
						cfg.bloodIntensity
					);
				}
				if (cfg.bloodPoolEnabled) {
					bestCorpse.addImpactBloodSpatter(level, bestHit.hitPoint(), cfg);
				}
			}

			if (cfg.impactSounds) {
				playCoreImpactSound(level, bestCorpse, 0.65f);
			}

			if (cfg.gibEnabled) {
				float hitWeight = computeBashWeight(player);
				if (bestCorpse.recordBashAndShouldGib(hitWeight, cfg.gibBashHitsRequired)) {
					this.corpsesByEntityId.remove(bestCorpse.entityId);
					Vector3f blastCenter = new Vector3f(bestHit.hitPoint()).sub(
						(float) look.x * 0.35f, (float) look.y * 0.35f + 0.15f, (float) look.z * 0.35f
					);
					Vector3f dirHint = new Vector3f((float) look.x, (float) Math.max(0.25, look.y + 0.35), (float) look.z);
					gibCorpse(level, bestCorpse, blastCenter, dirHint, cfg, false);
				}
			}
		}
		return true;
	}

	private static float computeBashWeight(LocalPlayer player) {
		float base = player.getMainHandItem().isEmpty() ? 0.90f : 1.05f;
		float swing = player.getAttackStrengthScale(0.5f);
		return swing >= 0.85f ? base * 1.40f : base * 0.85f;
	}

	private record ArmorAcoustics(RagdollCorpse.ArmorAudioStyle style, float coverage) {
	}

	private static ArmorAcoustics classifyArmorAcoustics(LivingEntity entity) {
		EquipmentSlot[] slots = { EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET };
		float[] weights = { 0.20f, 0.32f, 0.28f, 0.20f };

		RagdollCorpse.ArmorAudioStyle bestStyle = RagdollCorpse.ArmorAudioStyle.NONE;
		float plateOrChainCoverage = 0.0f;
		float leatherCoverage = 0.0f;

		for (int i = 0; i < slots.length; i++) {
			ItemStack stack = entity.getItemBySlot(slots[i]);
			if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor)) {
				continue;
			}
			ArmorMaterial mat = armor.getMaterial().value();
			if (mat == ArmorMaterials.LEATHER.value() || mat == ArmorMaterials.TURTLE.value() || mat == ArmorMaterials.ARMADILLO.value()) {
				leatherCoverage += weights[i];
				if (bestStyle == RagdollCorpse.ArmorAudioStyle.NONE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.LEATHER;
				}
			} else if (mat == ArmorMaterials.CHAIN.value()) {
				plateOrChainCoverage += weights[i];
				if (bestStyle != RagdollCorpse.ArmorAudioStyle.PLATE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.CHAIN;
				}
			} else {
				plateOrChainCoverage += weights[i];
				bestStyle = RagdollCorpse.ArmorAudioStyle.PLATE;
			}
		}

		float coverage = bestStyle == RagdollCorpse.ArmorAudioStyle.LEATHER ? leatherCoverage : plateOrChainCoverage;
		return new ArmorAcoustics(bestStyle, Math.min(1.0f, coverage));
	}

	private static void playArmorCrashLayers(ClientLevel level, Vector3f p, RagdollCorpse corpse, float strength, boolean isLimb) {
		if (!corpse.hasArmor) {
			return;
		}
		float scale = Mth.clamp(0.42f + 0.58f * corpse.armorCoverage, 0.42f, 1.0f);
		float jitter = (level.random.nextFloat() - 0.5f) * 0.12f;

		switch (corpse.armorAudioStyle) {
			case PLATE -> {
				if (!isLimb) {
					// Theatrical heavy riveted steel plate-armor crash (Macbeth battle armor hitting mud/stone)
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.HEAVY_CORE_FALL, SoundSource.NEUTRAL, Math.min(0.88f, (0.34f + strength * 0.54f) * scale), Mth.clamp(0.72f + jitter, 0.55f, 0.95f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, Math.min(0.82f, (0.30f + strength * 0.52f) * scale), Mth.clamp(0.96f + jitter * 1.1f, 0.72f, 1.25f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.METAL_FALL, SoundSource.NEUTRAL, Math.min(0.80f, (0.28f + strength * 0.50f) * scale), Mth.clamp(0.74f + jitter, 0.56f, 1.02f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, Math.min(0.85f, (0.38f + strength * 0.46f) * scale), Mth.clamp(0.80f + jitter * 1.2f, 0.62f, 1.10f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.58f, (0.20f + strength * 0.36f) * scale), Mth.clamp(0.72f + jitter, 0.55f, 0.98f), false);
					if (strength > 0.40f && scale >= 0.60f) {
						level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_HURT, SoundSource.NEUTRAL, Math.min(0.52f, (0.16f + strength * 0.34f) * scale), Mth.clamp(0.82f + jitter, 0.65f, 1.05f), false);
					}
				} else {
					// Articulated greave / gauntlet / helmet secondary rattle & clank
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.METAL_HIT, SoundSource.NEUTRAL, Math.min(0.66f, (0.20f + strength * 0.44f) * scale), Mth.clamp(0.86f + jitter * 1.4f, 0.65f, 1.18f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, Math.min(0.68f, (0.24f + strength * 0.42f) * scale), Mth.clamp(0.88f + jitter * 1.3f, 0.66f, 1.18f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_FALL, SoundSource.NEUTRAL, Math.min(0.50f, (0.14f + strength * 0.34f) * scale), Mth.clamp(0.76f + jitter, 0.58f, 1.02f), false);
					if (strength > 0.40f) {
						level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, Math.min(0.48f, (0.14f + strength * 0.32f) * scale), Mth.clamp(1.06f + jitter, 0.80f, 1.28f), false);
					}
				}
			}
			case CHAIN -> {
				if (!isLimb) {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_FALL, SoundSource.NEUTRAL, Math.min(0.68f, (0.24f + strength * 0.44f) * scale), Mth.clamp(0.80f + jitter, 0.62f, 1.05f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, Math.min(0.72f, (0.28f + strength * 0.44f) * scale), Mth.clamp(0.84f + jitter, 0.65f, 1.08f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.48f, (0.16f + strength * 0.32f) * scale), Mth.clamp(0.76f + jitter, 0.58f, 1.00f), false);
				} else {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.44f, (0.14f + strength * 0.30f) * scale), Mth.clamp(0.88f + jitter, 0.68f, 1.12f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.30f) * scale), Mth.clamp(0.92f + jitter, 0.72f, 1.15f), false);
				}
			}
			case LEATHER -> {
				if (!isLimb) {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.28f) * scale), Mth.clamp(0.88f + jitter, 0.70f, 1.10f), false);
				}
			}
			case NONE -> {
			}
		}
	}

	private static void playCoreImpactSound(ClientLevel level, RagdollCorpse corpse, float strength) {
		Vector3f p = corpse.getCorePosition();
		if (corpse.isMetallic) {
			float pitch = Mth.clamp(corpse.basePitch * (0.76f + 0.12f * (1.0f - strength)), 0.5f, 1.2f);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.HEAVY_CORE_FALL, SoundSource.NEUTRAL, Math.min(0.85f, 0.25f + strength * 0.52f), pitch, false);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, Math.min(0.55f, 0.18f + strength * 0.32f), pitch * 0.92f, false);
			return;
		}
		if (corpse.isSkeletal) {
			float pitch = Mth.clamp(corpse.basePitch * (0.94f + 0.16f * (1.0f - strength)), 0.65f, 1.35f);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, Math.min(0.75f, 0.22f + strength * 0.45f), pitch, false);
			if (strength > 0.38f) {
				level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.NEUTRAL, Math.min(0.32f, strength * 0.28f), pitch * 1.05f, false);
			}
			playArmorCrashLayers(level, p, corpse, strength, false);
			return;
		}
		if (corpse.isSlime) {
			float pitch = Mth.clamp(corpse.basePitch * 0.85f, 0.60f, 1.15f);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.SLIME_BLOCK_FALL, SoundSource.NEUTRAL, Math.min(0.70f, 0.20f + strength * 0.44f), pitch, false);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, Math.min(0.45f, 0.15f + strength * 0.30f), pitch * 0.92f, false);
			return;
		}

		// Source-Engine / HL2 style heavy fleshy torso thud: sub-bass packed mud + low-pitched body fall + plate/chain armor crash
		float armorAtten = corpse.armorAudioStyle == RagdollCorpse.ArmorAudioStyle.PLATE ? (1.0f - 0.38f * corpse.armorCoverage) : 1.0f;
		float thumpPitch = Mth.clamp(corpse.basePitch * (0.60f + 0.10f * (1.0f - strength)), 0.46f, 0.95f);
		float fallPitch = Mth.clamp(corpse.basePitch * (0.76f + 0.12f * (1.0f - strength)), 0.56f, 1.08f);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.PACKED_MUD_FALL, SoundSource.NEUTRAL, Math.min(0.85f, (0.26f + strength * 0.54f) * armorAtten), thumpPitch, false);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.PLAYER_BIG_FALL, SoundSource.NEUTRAL, Math.min(0.65f, (0.18f + strength * 0.42f) * armorAtten), fallPitch, false);
		playArmorCrashLayers(level, p, corpse, strength, false);
	}

	private static void playLimbImpactSound(ClientLevel level, RagdollCorpse corpse, Vector3f limbPos, float strength) {
		if (corpse.isMetallic) {
			level.playLocalSound(limbPos.x, limbPos.y, limbPos.z, SoundEvents.CHAIN_FALL, SoundSource.NEUTRAL, Math.min(0.42f, 0.12f + strength * 0.28f), 0.82f, false);
			return;
		}
		if (corpse.isSkeletal) {
			level.playLocalSound(limbPos.x, limbPos.y, limbPos.z, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, Math.min(0.38f, 0.12f + strength * 0.25f), corpse.basePitch * 1.18f, false);
			playArmorCrashLayers(level, limbPos, corpse, strength, true);
			return;
		}
		if (corpse.isSlime) {
			return;
		}
		// Secondary HL2 limb-slap / stair-roll cadence + armor greave/gauntlet clatter
		float armorAtten = corpse.armorAudioStyle == RagdollCorpse.ArmorAudioStyle.PLATE ? (1.0f - 0.35f * corpse.armorCoverage) : 1.0f;
		float slapPitch = Mth.clamp(corpse.basePitch * (0.80f + 0.12f * (1.0f - strength)), 0.58f, 1.15f);
		level.playLocalSound(limbPos.x, limbPos.y, limbPos.z, SoundEvents.PLAYER_SMALL_FALL, SoundSource.NEUTRAL, Math.min(0.45f, (0.14f + strength * 0.28f) * armorAtten), slapPitch, false);
		level.playLocalSound(limbPos.x, limbPos.y, limbPos.z, SoundEvents.PACKED_MUD_HIT, SoundSource.NEUTRAL, Math.min(0.30f, (0.08f + strength * 0.20f) * armorAtten), slapPitch * 0.86f, false);
		playArmorCrashLayers(level, limbPos, corpse, strength, true);
	}

	private void gibCorpse(
		ClientLevel level,
		RagdollCorpse corpse,
		Vector3f blastCenter,
		Vector3f directionHint,
		RagdollConfig cfg,
		boolean isExplosionGib
	) {
		RandomSource rng = level.random;
		PhysicsConfig physCfg = cfg.toPhysicsConfig();
		GibProfile gibProfile = corpse.gibProfile;
		Vector3f corePos = corpse.getCorePosition();
		float chunkLifetime = Math.min(20.0f, cfg.corpseLifetimeSeconds);

		// Preserve existing ground blood pools that the corpse had already bled out
		List<BloodPool> oldPools = corpse.drainBloodPools();
		float rem = Math.max(4.0f, cfg.corpseLifetimeSeconds - corpse.simulation.getAgeSeconds());
		for (int i = 0; i < oldPools.size(); i++) {
			this.lingeringPools.add(new LingeringPool(oldPools.get(i), rem));
		}

		// 1. Custom head / skull item replacement when applicable (Skeletons, Iron Golems, Creepers)
		Item primaryHead = gibProfile.pickPrimaryHeadItem();
		if (primaryHead != null) {
			RigidBodyPart headPart = findPartByNameSubstring(corpse.simulation, "head");
			Vector3f skullPos = headPart != null ? new Vector3f(headPart.pos) : new Vector3f(corePos).add(0.0f, 0.45f, 0.0f);
			Vector3f skullVel = computeGibLaunchVel(skullPos, blastCenter, directionHint, 4.5f, 3.8f, rng);
			RigidItemProp.PropKind headKind = gibProfile.propKindForChunk(primaryHead);
			addItemProp(new RigidItemProp(
				headKind,
				new ItemStack(primaryHead),
				skullPos,
				headPart != null ? new Quaternionf(headPart.rot) : new Quaternionf(),
				skullVel,
				randomAngVel(rng, 14.0f),
				new Vector3f(0.18f, 0.18f, 0.18f),
				headKind == RigidItemProp.PropKind.METAL_GIB ? 5.0f : 3.8f,
				0.95f,
				false,
				BloodProfile.NONE,
				chunkLifetime,
				physCfg
			));
		}

		// 2. Isolated detached ModelPart limbs for organic & creeper mobs (retaining original skin & stuck arrows)
		if (gibProfile.hasSeveredLimbs() && corpse.baseRenderType != null) {
			Set<ModelPart> rigidParts = new HashSet<>(corpse.modelParts.values());
			List<RigidBodyPart> simParts = corpse.simulation.getParts();
			List<StuckArrowAttachment> corpseArrows = corpse.getStuckArrows();

			for (int i = 0; i < simParts.size(); i++) {
				RigidBodyPart part = simParts.get(i);
				if (gibProfile.replaceHeadWithCustomSkull() && part.role == RigidBodyPart.PartRole.HEAD) {
					continue;
				}
				ModelPart mp = corpse.modelParts.get(part.name);
				if (mp == null) {
					continue;
				}
				float scale = corpse.partScales.getOrDefault(part.name, 1.0f);
				Vector3f launchVel = computeGibLaunchVel(part.pos, blastCenter, directionHint, 4.8f, 3.6f, rng);
				Vector3f launchImpulse = launchVel.mul(part.mass, new Vector3f());

				SeveredLimbProp limb = new SeveredLimbProp(
					mp,
					rigidParts,
					corpse.baseRenderType,
					scale,
					corpse.baseTintColor,
					part,
					launchImpulse,
					randomAngVel(rng, 14.0f),
					corpse.bloodProfile,
					chunkLifetime,
					physCfg
				);

				for (int a = 0; a < corpseArrows.size(); a++) {
					StuckArrowAttachment arrow = corpseArrows.get(a);
					if (arrow.attachedPart == part) {
						limb.attachArrow(arrow);
					}
				}
				addSeveredLimb(limb);
			}
		}

		// 3. Species-accurate Half-Life 1 gib chunks (TNT/redstone, slime gel, rotten flesh, meat, or bones)
		int chunkCount = gibProfile.chunkCount(rng);
		for (int i = 0; i < chunkCount; i++) {
			Vector3f gPos = new Vector3f(corePos).add(
				(rng.nextFloat() - 0.5f) * 0.55f,
				0.10f + rng.nextFloat() * 0.50f,
				(rng.nextFloat() - 0.5f) * 0.55f
			);
			Item chunkItem = gibProfile.pickChunkItem(i, chunkCount, rng);
			RigidItemProp.PropKind kind = gibProfile.propKindForChunk(chunkItem);
			boolean isBlockChunk = (chunkItem == Items.TNT || chunkItem == Items.SLIME_BLOCK
				|| chunkItem == Items.MAGMA_BLOCK || chunkItem == Items.SCULK);
			float visScale = isBlockChunk ? (0.52f + rng.nextFloat() * 0.16f) : (0.78f + rng.nextFloat() * 0.16f);
			boolean flatRest = !isBlockChunk;
			BloodProfile chunkBlood = (kind == RigidItemProp.PropKind.FLESH_GIB || kind == RigidItemProp.PropKind.SLIME_GIB)
				? corpse.bloodProfile
				: BloodProfile.NONE;

			addItemProp(new RigidItemProp(
				kind,
				new ItemStack(chunkItem),
				gPos,
				randomQuat(rng),
				computeGibLaunchVel(gPos, blastCenter, directionHint, 5.8f, 4.4f, rng),
				randomAngVel(rng, 19.0f),
				isBlockChunk ? new Vector3f(0.18f, 0.18f, 0.18f) : new Vector3f(0.16f, 0.045f, 0.16f),
				isBlockChunk ? 3.0f : 1.9f,
				visScale,
				flatRest,
				chunkBlood,
				chunkLifetime,
				physCfg
			));
		}

		// 4. Particles: bone dust / war-movie explosion crimson fog + liquid droplets / slime gel spray
		if (gibProfile.isSkeletalOnly() || gibProfile == GibProfile.IRON_GOLEM || gibProfile == GibProfile.MAGMA_CUBE) {
			BloodParticleEffects.spawnBoneShatterDust(level, corePos, gibProfile == GibProfile.WITHER_SKELETON);
		} else if (cfg.bloodEnabled && corpse.bloodProfile.hasBlood()) {
			if (cfg.bloodMistEnabled) {
				boolean movieFog = isExplosionGib && gibProfile != GibProfile.CREEPER && gibProfile != GibProfile.SLIME;
				BloodParticleEffects.spawnGibExplosion(level, corpse.bloodProfile, corePos, cfg.bloodIntensity, movieFog);
			}
			if (cfg.bloodPoolEnabled && gibProfile != GibProfile.CREEPER) {
				corpse.addImpactBloodSpatter(level, corePos, cfg);
				for (BloodPool p : corpse.drainBloodPools()) {
					this.lingeringPools.add(new LingeringPool(p, Math.max(8.0f, chunkLifetime)));
				}
			}
		}

		// 5. Impact / gib burst sound tailored to species
		if (cfg.impactSounds) {
			switch (gibProfile) {
				case SKELETON, WITHER_SKELETON ->
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.NEUTRAL, 1.0f, corpse.basePitch, false);
				case IRON_GOLEM ->
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, 1.0f, 0.78f, false);
				case CREEPER -> {
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.SAND_BREAK, SoundSource.NEUTRAL, 0.95f, 0.78f, false);
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.PACKED_MUD_BREAK, SoundSource.NEUTRAL, 0.75f, 0.85f, false);
				}
				case SLIME, MAGMA_CUBE -> {
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.SLIME_BLOCK_BREAK, SoundSource.NEUTRAL, 0.95f, 0.82f, false);
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.85f, 0.78f, false);
				}
				case WARDEN -> {
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.SCULK_BLOCK_BREAK, SoundSource.NEUTRAL, 0.95f, 0.75f, false);
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.MUD_BREAK, SoundSource.NEUTRAL, 0.85f, 0.80f, false);
				}
				default -> {
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.92f, 0.76f + rng.nextFloat() * 0.16f, false);
					level.playLocalSound(corePos.x, corePos.y, corePos.z, SoundEvents.PACKED_MUD_BREAK, SoundSource.NEUTRAL, 0.88f, 0.72f, false);
				}
			}
		}
	}

	private static Vector3f computeGibLaunchVel(
		Vector3f partPos,
		Vector3f blastCenter,
		Vector3f directionHint,
		float radialSpeed,
		float upBoost,
		RandomSource rng
	) {
		Vector3f out = new Vector3f(partPos).sub(blastCenter);
		if (out.lengthSquared() < 1e-4f) {
			out.set((rng.nextFloat() - 0.5f) * 2.0f, 0.5f, (rng.nextFloat() - 0.5f) * 2.0f);
		}
		out.normalize();
		if (directionHint != null && directionHint.lengthSquared() > 1e-4f) {
			Vector3f hint = new Vector3f(directionHint).normalize();
			out.lerp(hint, 0.35f).normalize();
		}
		float speedScale = 0.75f + rng.nextFloat() * 0.65f;
		return new Vector3f(
			out.x * radialSpeed * speedScale + (rng.nextFloat() - 0.5f) * 2.2f,
			Math.max(1.2f, out.y * radialSpeed * 0.6f + upBoost * (0.65f + rng.nextFloat() * 0.55f)),
			out.z * radialSpeed * speedScale + (rng.nextFloat() - 0.5f) * 2.2f
		);
	}

	private static Vector3f randomAngVel(RandomSource rng, float maxRate) {
		return new Vector3f(
			(rng.nextFloat() - 0.5f) * maxRate,
			(rng.nextFloat() - 0.5f) * maxRate,
			(rng.nextFloat() - 0.5f) * maxRate
		);
	}

	private static Quaternionf randomQuat(RandomSource rng) {
		return new Quaternionf()
			.rotateYXZ(rng.nextFloat() * Mth.TWO_PI, rng.nextFloat() * Mth.TWO_PI, rng.nextFloat() * Mth.TWO_PI)
			.normalize();
	}

	public void renderWorld(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Frustum frustum,
		Vec3 cameraPos
	) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || level == null || poseStack == null || bufferSource == null) {
			return;
		}
		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.combatSpatters.isEmpty()) {
			for (int i = 0; i < this.combatSpatters.size(); i++) {
				this.combatSpatters.get(i).render(level, poseStack, bufferSource, cameraPos);
			}
		}
		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.lingeringPools.isEmpty()) {
			for (int i = 0; i < this.lingeringPools.size(); i++) {
				LingeringPool lp = this.lingeringPools.get(i);
				lp.pool.render(level, poseStack, bufferSource, cameraPos, lp.remainingSeconds, cfg);
			}
		}
		if (!this.corpsesByEntityId.isEmpty()) {
			for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
				if (corpse.isVisible(frustum, cameraPos)) {
					corpse.render(level, poseStack, bufferSource, cameraPos, cfg);
					corpse.renderStuckArrows(level, poseStack, bufferSource, cameraPos, cfg);
				}
				corpse.renderBloodPools(level, poseStack, bufferSource, cameraPos, cfg);
			}
		}
		for (int i = 0; i < this.itemProps.size(); i++) {
			this.itemProps.get(i).render(level, poseStack, bufferSource, cameraPos, cfg);
		}
		for (int i = 0; i < this.severedLimbs.size(); i++) {
			this.severedLimbs.get(i).render(level, poseStack, bufferSource, cameraPos, cfg);
		}
		if (bufferSource instanceof MultiBufferSource.BufferSource bs) {
			bs.endLastBatch();
		}
	}
}
