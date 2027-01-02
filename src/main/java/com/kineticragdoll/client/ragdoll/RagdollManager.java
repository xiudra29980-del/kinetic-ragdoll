package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.KineticRagdollMod;
import com.kineticragdoll.client.KineticRagdollClient;
import com.kineticragdoll.client.blood.BloodParticleEffects;
import com.kineticragdoll.client.blood.BloodPool;
import com.kineticragdoll.client.blood.BloodProfile;
import com.kineticragdoll.client.blood.BloodSpatter;
import com.kineticragdoll.client.blood.GibProfile;
import com.kineticragdoll.client.blood.WoundDecalAttachment;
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
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.equipment.Equippable;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ArmorMaterials;*/
//?}
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
//? if >=1.21 {
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
//?} else {
/*import net.minecraft.world.item.enchantment.EnchantmentHelper;*/
//?}
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
//? if >=1.21 {
import net.minecraft.world.phys.shapes.CollisionContext;
//?}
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

	private record StrikeProfile(
		int knockbackLevel,
		int sweepingLevel,
		boolean sprintHit,
		boolean critHit,
		boolean axeHit,
		boolean maceSmash,
		float maceFallDistance
	) {
		static final StrikeProfile NONE = new StrikeProfile(0, 0, false, false, false, false, 0.0f);

		boolean hasHeavyBonus() {
			return this.knockbackLevel > 0 || this.sweepingLevel > 0
				|| this.sprintHit || this.critHit || this.axeHit || this.maceSmash;
		}

		boolean suppressesStagger() {
			return this.knockbackLevel >= 1 || this.sweepingLevel >= 2 || this.maceSmash;
		}
	}

	private static final class HitRecord {
		Vec3 sourcePos;
		Vec3 hitPoint;
		Vec3 impactDir;
		Vec3 lastMotionPerTick;
		float hitHeightRatio = 0.55f;
		boolean isExplosion;
		long timestampMs;
		long damagePacketMs;
		long lastArrowBloodMs;
		long lastArrowRecordMs;
		int lastArrowEntityId = -1;
		boolean isArrow;
		StuckArrowAttachment.ArrowKind lastArrowKind = StuckArrowAttachment.ArrowKind.NORMAL;
		StrikeProfile damageStrike = StrikeProfile.NONE;
		// Local player attack fallback when server skips DamageEventPacket/knockback (e.g. invulnerableTime lethal hit)
		Vec3 localHitPoint;
		Vec3 localImpactDir;
		float localHitHeightRatio = 0.58f;
		long localAttackMs;
		StrikeProfile localStrike = StrikeProfile.NONE;
	}

	private record RemovedArrowSnapshot(
		int entityId,
		Vec3 pos,
		Vec3 vel,
		StuckArrowAttachment.ArrowKind kind,
		long timestampMs
	) {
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
	private final Map<Integer, RemovedArrowSnapshot> recentRemovedArrows = new HashMap<>();
	private final LiveArrowTracker liveArrowTracker = new LiveArrowTracker();
	private final LiveWoundTracker liveWoundTracker = new LiveWoundTracker();
	private final Map<Integer, Long> lastCombatBloodMs = new HashMap<>();
	private final Map<Integer, RagdollCorpse> corpsesByEntityId = new HashMap<>();
	private final Deque<Integer> spawnOrder = new ArrayDeque<>();
	private final Map<Integer, Long> handledDeathEntities = new HashMap<>();
	private final List<RigidItemProp> itemProps = new ArrayList<>();
	private final List<SeveredLimbProp> severedLimbs = new ArrayList<>();
	private final List<LingeringPool> lingeringPools = new ArrayList<>();
	private final List<BloodSpatter> combatSpatters = new ArrayList<>();
	private final List<WorldCollider.ColliderBox> spatterProbeBoxes = new ArrayList<>(8);
	private final Map<Integer, Vec3> trackedArrowPrevPos = new HashMap<>();
	private final Map<Integer, Long> trackedArrowLastMoveMs = new HashMap<>();
	private final Map<Integer, Long> suppressedArrowIds = new HashMap<>();
	private final Map<Integer, Long> liveConsumedArrowIds = new HashMap<>();
	private final CorpsePileSolver pileSolver = new CorpsePileSolver();

	private Vec3 lastExplosionCenter;
	private float lastExplosionRadius;
	private long lastExplosionTimestampMs;
	private long lastFrameNanoTime;
	private RagdollCorpse grabbedCorpse;
	private float grabHoldDistance = 1.85f;
	private float grabHudRefreshTimer;

	private RagdollManager() {
	}

	public static RagdollManager getInstance() {
		return INSTANCE;
	}

	public boolean isDraggingCorpse() {
		return this.grabbedCorpse != null
			&& this.grabbedCorpse.isBeingDragged()
			&& this.corpsesByEntityId.containsKey(this.grabbedCorpse.entityId);
	}

	public void clearAll() {
		releaseGrabbedCorpse(null);
		this.recentHits.clear();
		this.recentRemovedArrows.clear();
		this.liveArrowTracker.clearAll();
		this.liveWoundTracker.clearAll();
		this.lastCombatBloodMs.clear();
		this.corpsesByEntityId.clear();
		this.spawnOrder.clear();
		this.handledDeathEntities.clear();
		this.itemProps.clear();
		this.severedLimbs.clear();
		this.lingeringPools.clear();
		this.combatSpatters.clear();
		this.trackedArrowPrevPos.clear();
		this.trackedArrowLastMoveMs.clear();
		this.suppressedArrowIds.clear();
		this.liveConsumedArrowIds.clear();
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

	public boolean hasCorpseForEntity(int entityId) {
		return this.corpsesByEntityId.containsKey(entityId) || wasDeathHandled(entityId);
	}

	public boolean shouldSuppressArrowRender(AbstractArrow arrow) {
		return arrow != null && this.suppressedArrowIds.containsKey(arrow.getId());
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

	public boolean hasWoundsForEntity(int entityId) {
		return this.liveWoundTracker.hasWounds(entityId);
	}

	//? if modern_render {
	public <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> void bindAndRenderLiveArrows(
		int entityId,
		LivingEntityRenderer<T, S, M> renderer,
		M model,
		S state,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector
	) {
		this.liveArrowTracker.bindAndRenderLiveArrows(entityId, renderer, model, state, poseStack, submitNodeCollector);
	}

	public <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> void bindAndRenderLiveWounds(
		int entityId,
		LivingEntityRenderer<T, S, M> renderer,
		M model,
		S state,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		boolean allowFleshWounds
	) {
		this.liveWoundTracker.bindAndRenderLiveWounds(entityId, renderer, model, state, poseStack, submitNodeCollector, allowFleshWounds);
	}
	//?} else {
	/*public <T extends LivingEntity, M extends EntityModel<T>> void bindAndRenderLiveArrows(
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

	public <T extends LivingEntity, M extends EntityModel<T>> void bindAndRenderLiveWounds(
		T entity,
		LivingEntityRenderer<T, M> renderer,
		M model,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		int packedLight,
		float partialTick,
		boolean allowFleshWounds
	) {
		this.liveWoundTracker.bindAndRenderLiveWounds(entity, renderer, model, poseStack, bufferSource, packedLight, partialTick, allowFleshWounds);
	}*/
	//?}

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

	public void recordRemovedArrow(AbstractArrow arrow) {
		if (arrow == null || arrow instanceof ThrownTrident) {
			return;
		}
		long now = System.currentTimeMillis();
		if (this.recentRemovedArrows.size() >= 64) {
			this.recentRemovedArrows.values().removeIf(s -> (now - s.timestampMs()) > 600L);
		}
		Vec3 vel = arrow.getDeltaMovement();
		if (vel.lengthSqr() < 1e-5) {
			vel = new Vec3(arrow.getX() - arrow.xOld, arrow.getY() - arrow.yOld, arrow.getZ() - arrow.zOld);
		}
		this.recentRemovedArrows.put(
			arrow.getId(),
			new RemovedArrowSnapshot(
				arrow.getId(),
				arrow.position(),
				vel,
				LiveArrowTracker.classifyArrowKind(arrow),
				now
			)
		);
	}

	public void recordLocalPlayerAttack(LocalPlayer player, LivingEntity victim, Vec3 hitLocation) {
		if (!shouldRagdoll(victim) || player == null) {
			return;
		}
		long now = System.currentTimeMillis();
		HitRecord rec = this.recentHits.computeIfAbsent(victim.getId(), k -> new HitRecord());
		rec.localAttackMs = now;
		rec.localHitPoint = hitLocation != null
			? clampPointToEntityBox(victim, hitLocation)
			: victim.position().add(0.0, victim.getBbHeight() * 0.62, 0.0);
		double relY = (rec.localHitPoint.y - victim.getY()) / Math.max(victim.getBbHeight(), 0.2);
		rec.localHitHeightRatio = (float) Mth.clamp(relY, 0.05, 0.98);
		rec.localImpactDir = computeMeleeImpactDir(player, victim);
		rec.localStrike = inspectWeaponStrike(player);
	}

	private static StrikeProfile inspectWeaponStrike(LivingEntity attacker) {
		if (attacker == null) {
			return StrikeProfile.NONE;
		}
		ItemStack stack = attacker.getMainHandItem();
		int kb = 0;
		int sweep = 0;
		boolean maceSmash = false;
		float maceFall = 0.0f;
		if (!stack.isEmpty()) {
			//? if >=1.21 {
			ItemEnchantments enchants = stack.getEnchantments();
			for (Holder<Enchantment> ench : enchants.keySet()) {
				int lvl = enchants.getLevel(ench);
				if (ench.is(Enchantments.KNOCKBACK)) {
					kb = lvl;
				} else if (ench.is(Enchantments.SWEEPING_EDGE)) {
					sweep = lvl;
				}
			}
			if (stack.is(Items.MACE) && attacker.fallDistance > 1.5f) {
				maceSmash = true;
				maceFall = (float) attacker.fallDistance;
			}
			//?} else {
			/*kb = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.KNOCKBACK, stack);
			sweep = EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SWEEPING_EDGE, stack);*/
			//?}
		}
		boolean sprintHit = attacker.isSprinting();
		boolean critHit = attacker.fallDistance > 0.0f && !attacker.onGround() && !attacker.onClimbable() && !attacker.isInWater();
		boolean axeHit = !stack.isEmpty() && stack.getItem() instanceof AxeItem;
		return new StrikeProfile(kb, sweep, sprintHit, critHit, axeHit, maceSmash, maceFall);
	}

	private static Vec3 computeMeleeImpactDir(LivingEntity attacker, LivingEntity victim) {
		Vec3 victimCenter = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
		double dx = victim.getX() - attacker.getX();
		double dz = victim.getZ() - attacker.getZ();
		double horizSq = dx * dx + dz * dz;
		if (horizSq < 0.04) {
			Vec3 look = attacker.getLookAngle();
			dx = look.x;
			dz = look.z;
			horizSq = dx * dx + dz * dz;
		}
		if (horizSq < 1e-4) {
			return new Vec3(0.0, 0.2, 1.0).normalize();
		}
		double invH = 1.0 / Math.sqrt(horizSq);
		Vec3 raw = victimCenter.subtract(attacker.getEyePosition());
		double rawLen = raw.length();
		// Keep melee knockback primarily horizontal so hovering above in Creative or fighting on stairs
		// never hammers the mob straight down into the floor with zero horizontal momentum.
		double pitchY = rawLen > 1e-3 ? Mth.clamp(raw.y / rawLen, -0.14, 0.28) : 0.12;
		return new Vec3(dx * invH, pitchY, dz * invH).normalize();
	}

	private RemovedArrowSnapshot findMatchingRemovedArrow(LivingEntity victim, int directEntityId, long now) {
		if (directEntityId >= 0) {
			RemovedArrowSnapshot exact = this.recentRemovedArrows.get(directEntityId);
			if (exact != null && (now - exact.timestampMs()) < 600L) {
				return exact;
			}
		}
		AABB expanded = victim.getBoundingBox().inflate(0.40);
		RemovedArrowSnapshot best = null;
		double bestDistSq = Double.POSITIVE_INFINITY;
		for (RemovedArrowSnapshot snap : this.recentRemovedArrows.values()) {
			if ((now - snap.timestampMs()) > 350L) {
				continue;
			}
			Vec3 dir = snap.vel().lengthSqr() > 1e-5 ? snap.vel().normalize() : new Vec3(0.0, 0.0, 1.0);
			Vec3 p0 = snap.pos().subtract(dir.scale(2.0));
			Vec3 p1 = snap.pos().add(dir.scale(1.6));
			if (expanded.contains(snap.pos()) || expanded.clip(p0, p1).isPresent()) {
				double dSq = snap.pos().distanceToSqr(victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0));
				if (dSq < bestDistSq) {
					bestDistSq = dSq;
					best = snap;
				}
			}
		}
		return best;
	}

	private static StuckArrowAttachment.ArrowKind inferHeldArrowKind(Entity attacker) {
		if (attacker instanceof LivingEntity le) {
			ItemStack off = le.getOffhandItem();
			if (off.is(Items.SPECTRAL_ARROW)) {
				return StuckArrowAttachment.ArrowKind.SPECTRAL;
			}
			if (off.is(Items.TIPPED_ARROW)) {
				return StuckArrowAttachment.ArrowKind.TIPPED;
			}
			ItemStack main = le.getMainHandItem();
			if (main.is(Items.SPECTRAL_ARROW)) {
				return StuckArrowAttachment.ArrowKind.SPECTRAL;
			}
			if (main.is(Items.TIPPED_ARROW)) {
				return StuckArrowAttachment.ArrowKind.TIPPED;
			}
		}
		return StuckArrowAttachment.ArrowKind.NORMAL;
	}

	public void recordDamage(LivingEntity victim, DamageSource source) {
		recordDamage(victim, source, -1);
	}

	public void recordDamage(LivingEntity victim, DamageSource source, int directEntityId) {
		if (!shouldRagdoll(victim)) {
			return;
		}
		long now = System.currentTimeMillis();
		HitRecord rec = this.recentHits.computeIfAbsent(victim.getId(), k -> new HitRecord());
		rec.timestampMs = now;
		rec.damagePacketMs = now;
		rec.isExplosion = source.is(DamageTypeTags.IS_EXPLOSION);

		Vec3 victimCenter = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
		Vec3 sourcePos = source.getSourcePosition();
		rec.sourcePos = sourcePos;

		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		boolean isTrident = direct instanceof ThrownTrident || source.is(DamageTypes.TRIDENT);
		boolean isArrowDamage = !isTrident
			&& ((direct instanceof AbstractArrow) || source.is(DamageTypes.ARROW));
		boolean isProjectileBlood = isArrowDamage || (!isTrident && source.is(DamageTypeTags.IS_PROJECTILE));

		RemovedArrowSnapshot removedArrow = null;
		if (isArrowDamage && !(direct instanceof AbstractArrow)) {
			removedArrow = findMatchingRemovedArrow(victim, directEntityId, now);
		}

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
		} else if (removedArrow != null) {
			Vec3 vel = removedArrow.vel();
			rec.impactDir = vel.lengthSqr() > 1e-4
				? vel.normalize()
				: (attacker != null && victimCenter.distanceToSqr(attacker.getEyePosition()) > 1e-4
					? victimCenter.subtract(attacker.getEyePosition()).normalize()
					: new Vec3(0.0, -0.1, 1.0).normalize());
			Vec3 rayStart = removedArrow.pos().subtract(rec.impactDir.scale(1.4));
			Vec3 rayEnd = removedArrow.pos().add(rec.impactDir.scale(1.6));
			Optional<Vec3> surfaceHit = victim.getBoundingBox().inflate(0.10).clip(rayStart, rayEnd);
			Vec3 arrowPos = removedArrow.pos();
			rec.hitPoint = surfaceHit.orElseGet(() -> clampPointToEntityBox(victim, arrowPos));
			double relY = (rec.hitPoint.y - victim.getY()) / Math.max(victim.getBbHeight(), 0.2);
			rec.hitHeightRatio = (float) Mth.clamp(relY, 0.05, 0.98);
		} else if (isArrowDamage && attacker instanceof LivingEntity shooter) {
			// Point-blank 1-tick lethal arrow kill: arrow was discarded server-side before client spawned it.
			// Reconstruct exact shot trajectory along shooter's aim ray onto victim's hitbox.
			Vec3 eye = shooter.getEyePosition();
			Vec3 look = shooter.getLookAngle();
			Optional<Vec3> boxHit = victim.getBoundingBox().inflate(0.18).clip(eye, eye.add(look.scale(64.0)));
			if (boxHit.isPresent()) {
				rec.hitPoint = boxHit.get();
				rec.impactDir = look.normalize();
			} else {
				rec.hitPoint = victimCenter.add(0.0, victim.getBbHeight() * 0.12, 0.0);
				rec.impactDir = victimCenter.subtract(eye).lengthSqr() > 1e-4
					? victimCenter.subtract(eye).normalize()
					: look.normalize();
			}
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
				rec.impactDir = computeMeleeImpactDir(meleeAttacker, victim);
				rec.damageStrike = inspectWeaponStrike(meleeAttacker);
			} else if (sourcePos != null) {
				rec.impactDir = victimCenter.subtract(sourcePos).normalize();
				rec.hitPoint = victimCenter;
				rec.hitHeightRatio = 0.55f;
			}
		}

		RagdollConfig cfg = RagdollConfig.get();

		// Record stuck arrow hit coordinates in victim-local horizontal frame so arrows stick live and persist onto death rig,
		// including one-shot kills where the server discarded the arrow before the client processed the damage packet.
		rec.isArrow = isArrowDamage;
		if (isArrowDamage) {
			StuckArrowAttachment.ArrowKind kind;
			if (direct instanceof AbstractArrow arrow) {
				kind = LiveArrowTracker.classifyArrowKind(arrow);
				rec.lastArrowEntityId = arrow.getId();
			} else if (removedArrow != null) {
				kind = removedArrow.kind();
				rec.lastArrowEntityId = removedArrow.entityId();
			} else {
				kind = inferHeldArrowKind(attacker);
				if (directEntityId >= 0) {
					rec.lastArrowEntityId = directEntityId;
				}
			}
			rec.lastArrowKind = kind;
			if (cfg.stuckArrowsEnabled && !(victim instanceof Player)) {
				Vec3 hitWorld = rec.hitPoint != null ? rec.hitPoint : victimCenter;
				Vec3 dirWorld = rec.impactDir != null ? rec.impactDir : new Vec3(0.0, -0.2, 1.0);
				this.liveArrowTracker.recordHit(victim, kind, hitWorld, dirWorld, now);
				rec.lastArrowRecordMs = now;
			}
		}

		// Record persistent surface wound decals (flesh slashes/punctures, skeleton bone cracks, Iron Golem metal scratches)
		if (cfg.woundDecalsEnabled && !(victim instanceof Player) && !rec.isExplosion && isKineticBloodDamage(source)) {
			BloodProfile woundBlood = BloodProfile.forEntity(victim, cfg.realisticMobBloodColors);
			Vec3 hitW = rec.hitPoint != null ? rec.hitPoint : victimCenter;
			Vec3 dirW = rec.impactDir != null ? rec.impactDir : new Vec3(0.0, -0.15, 1.0);
			WoundDecalAttachment.WoundKind wKind = isArrowDamage
				? WoundDecalAttachment.WoundKind.PUNCTURE
				: WoundDecalAttachment.WoundKind.SLASH;
			this.liveWoundTracker.recordHit(victim, woundBlood, wKind, hitW, dirW, now);
		}

		// Spawn crisp localized arrow-hit blood mist (including lethal arrows and rapid shots)
		// or restrained vanilla-style ballistic fluid droplets for melee kinetic hits.
		if (cfg.bloodEnabled && cfg.combatBloodEnabled && cfg.bloodMistEnabled
			&& isKineticBloodDamage(source) && victim.level() instanceof ClientLevel level) {
			BloodProfile profile = BloodProfile.forEntity(victim, cfg.realisticMobBloodColors);
			if (profile.hasBlood()) {
				Vec3 hp = rec.hitPoint != null ? rec.hitPoint : victimCenter;
				Vec3 idir = rec.impactDir != null ? rec.impactDir : new Vec3(0.0, 0.25, 0.0);
				if (isProjectileBlood) {
					int arrowId = direct != null ? direct.getId() : directEntityId;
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
			//? if >=1.21 {
			|| source.is(DamageTypeTags.BURN_FROM_STEPPING)) {
			//?} else {
			/*|| source.is(DamageTypes.HOT_FLOOR)) {*/
			//?}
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
		rec.lastMotionPerTick = motionPerTick;
		rec.timestampMs = now;

		RagdollCorpse corpse = this.corpsesByEntityId.get(entityId);
		if (corpse != null && !corpse.hasAppliedMotionPacketImpulse() && corpse.simulation.getAgeSeconds() < 0.12f) {
			corpse.markAppliedMotionPacketImpulse();
			if (corpse.simulation.isActiveStaggering() || corpse.simulation.isPinnedToWall()) {
				return;
			}
			RagdollConfig cfg = RagdollConfig.get();
			Vector3f packetVel = new Vector3f(
				(float) motionPerTick.x * 20.0f,
				(float) motionPerTick.y * 20.0f,
				(float) motionPerTick.z * 20.0f
			);
			RigidBodyPart root = corpse.simulation.getRootPart();
			Vector3f currentVel = root != null ? new Vector3f(root.vel) : new Vector3f();
			Vector3f deltaVel = packetVel.sub(currentVel).mul(cfg.deathImpulseMultiplier);
			if (deltaVel.lengthSquared() > 0.2f) {
				Vector3f imp = deltaVel.mul(corpse.simulation.getTotalMass());
				Vector3f hitPt = rec.hitPoint != null
					? new Vector3f((float) rec.hitPoint.x, (float) rec.hitPoint.y, (float) rec.hitPoint.z)
					: corpse.getCorePosition().add(0.0f, 0.2f, 0.0f);
				corpse.simulation.applyImpulseAtPoint(hitPt, imp, 0.65f);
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
				if (this.grabbedCorpse == victim) {
					releaseGrabbedCorpse(Minecraft.getInstance().player);
				}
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
		//? if modern_render {
		EntityRenderer<? super LivingEntity, ?> rawRenderer = dispatcher.getRenderer(entity);
		if (!(rawRenderer instanceof LivingEntityRenderer<?, ?, ?>)) {
			return;
		}
		//?} else {
		/*EntityRenderer<? super LivingEntity> rawRenderer = dispatcher.getRenderer(entity);
		if (!(rawRenderer instanceof LivingEntityRenderer<?, ?>)) {
			return;
		}*/
		//?}

		try {
			//? if modern_render {
			LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?> renderer =
				(LivingEntityRenderer<LivingEntity, LivingEntityRenderState, ?>) rawRenderer;
			EntityRenderState extracted = dispatcher.extractEntity(entity, 1.0F);
			if (!(extracted instanceof LivingEntityRenderState state)) {
				return;
			}
			// Reset vanilla death tilt so initial extract matches standing pose at exact moment of death
			state.deathTime = 0.0f;

			RagdollConfig cfg = RagdollConfig.get();
			PhysicsConfig physCfg = cfg.toPhysicsConfig();
			ModelRigExtractor.ExtractedRig rig = ModelRigExtractor.extract(entity, renderer, state, physCfg);
			// Prevent LivingEntityRenderer bed-offset translation after extraction
			state.pose = net.minecraft.world.entity.Pose.STANDING;
			state.bedOrientation = null;
			//?} else {
			/*LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>> renderer =
				(LivingEntityRenderer<LivingEntity, EntityModel<LivingEntity>>) rawRenderer;

			RagdollConfig cfg = RagdollConfig.get();
			PhysicsConfig physCfg = cfg.toPhysicsConfig();
			ModelRigExtractor.ExtractedRig rig = ModelRigExtractor.extract(entity, renderer, physCfg);*/
			//?}
			RagdollSimulation sim = rig.simulation();

			// Base entity momentum
			Vec3 motion = entity.getDeltaMovement();
			Vec3 stepVel = new Vec3(entity.getX() - entity.xOld, entity.getY() - entity.yOld, entity.getZ() - entity.zOld);
			Vec3 baseVel = motion.lengthSqr() > stepVel.lengthSqr() ? motion : stepVel;

			long now = System.currentTimeMillis();
			HitRecord rec = this.recentHits.get(entity.getId());
			boolean recent = rec != null && (now - rec.timestampMs) < 900L;
			if (recent && rec.lastMotionPerTick != null && rec.lastMotionPerTick.lengthSqr() > baseVel.lengthSqr()) {
				baseVel = rec.lastMotionPerTick;
			}

			Vector3f rawVel = new Vector3f(
				(float) baseVel.x * 20.0f,
				(float) baseVel.y * 20.0f,
				(float) baseVel.z * 20.0f
			);

			Vector3f impactDir = (recent && rec.impactDir != null)
				? new Vector3f((float) rec.impactDir.x, (float) rec.impactDir.y, (float) rec.impactDir.z)
				: new Vector3f(rawVel);
			float hitRatio = recent ? rec.hitHeightRatio : 0.55f;
			boolean isExplosion = recent && rec.isExplosion;
			boolean isArrowKill = recent && rec.isArrow;
			StuckArrowAttachment.ArrowKind killArrowKind = recent ? rec.lastArrowKind : StuckArrowAttachment.ArrowKind.NORMAL;
			int killArrowId = recent ? rec.lastArrowEntityId : -1;

			// Fallback for lethal hits during invulnerableTime (server sets bl2=false and skips DamageEventPacket & knockback)
			boolean usedLocalAttackFallback = false;
			if (!isExplosion && rec != null && rec.localImpactDir != null
				&& (now - rec.localAttackMs) < 420L
				&& rec.damagePacketMs < rec.localAttackMs - 40L) {
				impactDir.set((float) rec.localImpactDir.x, (float) rec.localImpactDir.y, (float) rec.localImpactDir.z);
				hitRatio = rec.localHitHeightRatio;
				usedLocalAttackFallback = true;
				isArrowKill = false;
			}

			// Fallback for rapid second arrow kills where invulnerableTime skipped DamageEventPacket:
			// recover intersecting recently-removed or live flying arrows so stuck arrow, wall pin & knockback direction are preserved.
			Vec3 strayArrowHitPoint = null;
			if (!isExplosion && !(entity instanceof Player)
				&& (rec == null || (now - rec.lastArrowRecordMs) > 200L)) {
				RemovedArrowSnapshot strayArrow = findMatchingRemovedArrow(entity, -1, now);
				if (strayArrow == null && mc.level != null) {
					AABB box = entity.getBoundingBox().inflate(0.35);
					for (Entity other : mc.level.entitiesForRendering()) {
						if (other instanceof AbstractArrow liveArrow && !(liveArrow instanceof ThrownTrident) && !liveArrow.isRemoved()) {
							Vec3 v = liveArrow.getDeltaMovement();
							if (v.lengthSqr() > 0.002) {
								Vec3 d = v.normalize();
								if (box.contains(liveArrow.position())
									|| box.clip(liveArrow.position().subtract(d.scale(1.5)), liveArrow.position().add(d.scale(1.5))).isPresent()) {
									strayArrow = new RemovedArrowSnapshot(
										liveArrow.getId(), liveArrow.position(), v, LiveArrowTracker.classifyArrowKind(liveArrow), now
									);
									break;
								}
							}
						}
					}
				}
				if (strayArrow != null) {
					Vec3 dir = strayArrow.vel().lengthSqr() > 1e-4 ? strayArrow.vel().normalize() : new Vec3(0.0, -0.15, 1.0).normalize();
					Optional<Vec3> clip = entity.getBoundingBox().inflate(0.10).clip(
						strayArrow.pos().subtract(dir.scale(1.5)), strayArrow.pos().add(dir.scale(1.5))
					);
					Vec3 strayPos = strayArrow.pos();
					Vec3 hitW = clip.orElseGet(() -> clampPointToEntityBox(entity, strayPos));
					if (cfg.stuckArrowsEnabled) {
						this.liveArrowTracker.recordHit(entity, strayArrow.kind(), hitW, dir, now);
					}
					isArrowKill = true;
					killArrowKind = strayArrow.kind();
					killArrowId = strayArrow.entityId();
					if (rec != null) {
						rec.lastArrowRecordMs = now;
						rec.lastArrowEntityId = killArrowId;
						rec.lastArrowKind = killArrowKind;
					}
					if (impactDir.lengthSquared() <= 1e-4f) {
						impactDir.set((float) dir.x, (float) dir.y, (float) dir.z);
						hitRatio = (float) Mth.clamp((hitW.y - entity.getY()) / Math.max(entity.getBbHeight(), 0.2), 0.05, 0.98);
						strayArrowHitPoint = hitW;
					}
				}
			}

			Vec3 blastCenterVec = (recent && rec.sourcePos != null) ? rec.sourcePos : null;
			if (!isExplosion && this.lastExplosionCenter != null && (now - this.lastExplosionTimestampMs) < 250L) {
				double blastDistSq = entity.position().distanceToSqr(this.lastExplosionCenter);
				float checkRad = computeEffectiveGibExplosionDist(cfg.gibExplosionMaxDist, this.lastExplosionRadius);
				if (blastDistSq <= (double) (checkRad * checkRad)) {
					isExplosion = true;
					isArrowKill = false;
					blastCenterVec = this.lastExplosionCenter;
					impactDir = new Vector3f(
						(float) (entity.getX() - blastCenterVec.x),
						(float) (entity.getY() + entity.getBbHeight() * 0.5 - blastCenterVec.y),
						(float) (entity.getZ() - blastCenterVec.z)
					);
				}
			}

			boolean metallic = entity instanceof IronGolem;
			boolean skeletal = entity instanceof AbstractSkeleton;
			boolean witherSkeletal = entity instanceof WitherSkeleton;
			boolean isSlime = entity instanceof Slime;
			long deathSeed = entity.getUUID().getLeastSignificantBits() ^ entity.tickCount;

			StrikeProfile strike = StrikeProfile.NONE;
			if (!isExplosion && !isArrowKill && rec != null) {
				if (usedLocalAttackFallback && rec.localStrike != null) {
					strike = rec.localStrike;
				} else if (rec.damageStrike != null && rec.damageStrike.hasHeavyBonus()) {
					strike = rec.damageStrike;
				} else if (rec.localStrike != null && (now - rec.localAttackMs) < 550L) {
					strike = rec.localStrike;
				}
			}
			boolean heavyLaunchActive = cfg.heavyWeaponLaunchEnabled && !isExplosion && !isArrowKill && strike.hasHeavyBonus();

			// Compute killing-blow hit point before deciding between HL2 wall-pin, skeleton collapse, and GTA IV active stagger
			Vector3f hitPoint = usedLocalAttackFallback && rec.localHitPoint != null
				? new Vector3f((float) rec.localHitPoint.x, (float) rec.localHitPoint.y, (float) rec.localHitPoint.z)
				: (strayArrowHitPoint != null
					? new Vector3f((float) strayArrowHitPoint.x, (float) strayArrowHitPoint.y, (float) strayArrowHitPoint.z)
					: ((recent && rec.hitPoint != null)
						? new Vector3f((float) rec.hitPoint.x, (float) rec.hitPoint.y, (float) rec.hitPoint.z)
						: new Vector3f((float) entity.getX(), (float) (entity.getY() + entity.getBbHeight() * hitRatio), (float) entity.getZ())));

			// Probe wall-pin eligibility FIRST so arrow kills near a wall reliably pin instead of staggering away
			boolean willWallPin = isArrowKill && !isExplosion && cfg.wallPinEnabled && mc.level != null
				&& !metallic && !isSlime && sim.getTotalMass() <= 160.0f
				&& impactDir.lengthSquared() > 1e-4f
				&& hasPinWallBehind(mc.level, entity, hitPoint, new Vector3f(impactDir).normalize(), cfg.wallPinMaxDist);

			// True anatomical skeleton collapse: sever skeleton's own model joints so its skull, ribcage & limbs rattle apart
			boolean willCollapseSkeleton = false;
			if (skeletal && cfg.skeletonCollapseEnabled && !willWallPin && !isExplosion) {
				float collapseProb = cfg.skeletonCollapseChance;
				if (heavyLaunchActive || hitRatio > 0.72f || entity.fallDistance > 4.0f) {
					collapseProb = Math.min(1.0f, collapseProb + 0.22f);
				}
				willCollapseSkeleton = collapseProb > 0.0f && entity.getRandom().nextFloat() < collapseProb;
			}

			boolean triggerActiveStagger = !isExplosion
				&& !willWallPin
				&& !willCollapseSkeleton
				&& !(heavyLaunchActive && strike.suppressesStagger())
				&& cfg.activeStaggerEnabled
				&& !metallic
				&& !isSlime
				&& sim.canActivateStagger()
				&& cfg.activeStaggerChance > 0.0f
				&& entity.getRandom().nextFloat() < Math.min(1.0f, cfg.activeStaggerChance + (isArrowKill ? 0.12f : 0.0f));

			Vector3f initialVel = new Vector3f(rawVel);
			if (triggerActiveStagger) {
				initialVel.x *= 0.28f;
				initialVel.z *= 0.28f;
				float horizSpeed = (float) Math.sqrt(initialVel.x * initialVel.x + initialVel.z * initialVel.z);
				float maxInitHoriz = 2.4f * Math.max(0.6f, Math.min(1.6f, cfg.deathImpulseMultiplier));
				if (horizSpeed > maxInitHoriz) {
					float s = maxInitHoriz / horizSpeed;
					initialVel.x *= s;
					initialVel.z *= s;
				}
				initialVel.y = Mth.clamp(initialVel.y * 0.12f, -1.8f, 0.25f);
			}
			sim.setInitialVelocity(initialVel);
			sim.configureEuphoriaReflex(impactDir, hitRatio, isExplosion, deathSeed);

			if (triggerActiveStagger) {
				float staggerDur = cfg.activeStaggerDuration * (0.85f + entity.getRandom().nextFloat() * 0.40f);
				sim.activateActiveStagger(impactDir, hitPoint, staggerDur, deathSeed);
			}

			// Add localized killing-blow torque impulse
			if (impactDir.lengthSquared() > 1e-4f) {
				Vector3f dirNorm = new Vector3f(impactDir).normalize();
				if (triggerActiveStagger) {
					Vector3f staggerKickDir = new Vector3f(dirNorm.x, Mth.clamp(dirNorm.y * 0.18f, -0.08f, 0.08f), dirNorm.z);
					if (staggerKickDir.lengthSquared() > 1e-4f) {
						staggerKickDir.normalize();
					} else {
						staggerKickDir.set(dirNorm);
					}
					float maxHitY = (float) (entity.getY() + entity.getBbHeight() * 0.80);
					float minHitY = (float) (entity.getY() + entity.getBbHeight() * 0.25);
					hitPoint.y = Mth.clamp(hitPoint.y, minHitY, maxHitY);
					float desiredSpeed = (isArrowKill ? 2.55f : 2.10f) * Math.max(0.75f, Math.min(1.35f, cfg.deathImpulseMultiplier));
					float alreadyAlong = Math.max(0.0f, initialVel.x * staggerKickDir.x + initialVel.z * staggerKickDir.z);
					float extraSpeed = Mth.clamp(desiredSpeed - alreadyAlong, 0.65f, 1.95f);
					Vector3f punchImpulse = new Vector3f(staggerKickDir).mul(extraSpeed * sim.getTotalMass());
					sim.applyImpulseAtPoint(hitPoint, punchImpulse, 0.52f, 2.3f);
				} else {
					float punchSpeed = isExplosion ? 9.5f : Math.max(2.6f, Math.min(8.5f, initialVel.length() * 0.75f + 2.4f));
					Vector3f punchImpulse = new Vector3f(dirNorm).mul(punchSpeed * cfg.deathImpulseMultiplier * sim.getTotalMass());
					punchImpulse.y += (isExplosion ? 2.5f : 0.65f) * sim.getTotalMass();
					sim.applyImpulseAtPoint(hitPoint, punchImpulse, 0.55f);

					if (heavyLaunchActive) {
						applyWeightedHeavyWeaponLaunch(sim, dirNorm, hitPoint, strike, cfg.deathImpulseMultiplier, deathSeed);
					}
				}
			} else {
				// Gentle directional slump when killed by poison/fire/starvation without knockback
				float yawRad = (float) Math.toRadians(entity.yBodyRot);
				Vector3f slumpDir = new Vector3f((float) -Math.sin(yawRad) * 0.4f, -0.3f, (float) Math.cos(yawRad) * 0.4f);
				sim.applyImpulseAtPoint(
					new Vector3f((float) entity.getX(), (float) (entity.getY() + entity.getBbHeight() * 0.8f), (float) entity.getZ()),
					slumpDir.mul(sim.getTotalMass() * 1.4f),
					0.5f
				);
			}

			// Species-specific post-impulse anatomical behaviors (spider belly-up curl, pig side collapse, skeleton collapse)
			if (rig.archetype() == ModelRigExtractor.RigArchetype.SPIDER && cfg.spiderDeathCurlEnabled) {
				sim.activateSpiderDeathCurl(impactDir, isExplosion, deathSeed);
			} else if (rig.archetype() == ModelRigExtractor.RigArchetype.PIG && !isExplosion) {
				sim.applyPigSideCollapse(impactDir, deathSeed);
			}

			if (willCollapseSkeleton) {
				sim.collapseSkeletonJoints(impactDir, deathSeed);
			}
			if (cfg.lavaBurnEnabled && entity.isOnFire()) {
				sim.ignite(6.5f);
			}

			//? if modern_render {
			// Disarm held weapons with configured probability before corpse/gib fork
			if (cfg.disarmOnDeath && cfg.disarmChance > 0.0f && state instanceof ArmedEntityRenderState armed) {
				disarmHeldWeapons(entity, armed, sim, impactDir, cfg, physCfg);
			}
			//?}

			sim.setWaterBuoyancyScale(metallic ? 0.62f : 1.85f);
			ArmorAcoustics armorAcoustics = classifyArmorAcoustics(entity);
			//? if >=1.21 {
			float pitch = Math.max(0.65f, Math.min(1.35f, 1.0f / Math.max(entity.getScale(), 0.5f)));
			//?} else {
			/*float pitch = entity.isBaby() ? 1.30f : 1.0f;*/
			//?}
			BloodProfile bloodProfile = BloodProfile.forEntity(entity, cfg.realisticMobBloodColors);
			GibProfile gibProfile = GibProfile.forEntity(entity);

			RagdollCorpse corpse = new RagdollCorpse(
				entity.getId(),
				//? if modern_render {
				state,
				//?} else {
				/*entity,*/
				//?}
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
				//? if modern_render {
				rig.syncedSiblingOffsets()
				//?} else {
				/*rig.syncedSiblings()*/
				//?}
			);
			if (recent && rec.lastMotionPerTick != null) {
				corpse.markAppliedMotionPacketImpulse();
			}

			//? if legacy_render {
			/*if (cfg.disarmOnDeath && cfg.disarmChance > 0.0f) {
				disarmHeldWeapons(entity, corpse, sim, impactDir, cfg, physCfg);
			}*/
			//?}

			// Transfer both live-bound arrows and any pending final-hit arrows onto nearest/exact simulated limbs
			if (cfg.stuckArrowsEnabled && this.liveArrowTracker.hasArrows(entity.getId())) {
				//? if modern_render {
				this.liveArrowTracker.transferToCorpse(entity, renderer, state, corpse, now);
				//?} else {
				/*this.liveArrowTracker.transferToCorpse(entity, renderer, corpse, now);*/
				//?}
			} else if (mc.level != null) {
				this.liveArrowTracker.pruneStale(mc.level, now);
			}

			// Transfer live surface wound decals (and record final fallback slash/arrow puncture if server skipped DamageEventPacket)
			if (cfg.woundDecalsEnabled && !(entity instanceof Player)) {
				if (usedLocalAttackFallback && rec.localHitPoint != null) {
					this.liveWoundTracker.recordHit(
						entity,
						bloodProfile,
						WoundDecalAttachment.WoundKind.SLASH,
						rec.localHitPoint,
						rec.localImpactDir != null ? rec.localImpactDir : new Vec3(0.0, -0.15, 1.0),
						now
					);
				} else if (strayArrowHitPoint != null) {
					this.liveWoundTracker.recordHit(
						entity,
						bloodProfile,
						WoundDecalAttachment.WoundKind.PUNCTURE,
						strayArrowHitPoint,
						new Vec3(impactDir.x, impactDir.y, impactDir.z),
						now
					);
				}
				if (this.liveWoundTracker.hasWounds(entity.getId())) {
					//? if modern_render {
					this.liveWoundTracker.transferToCorpse(entity, renderer, state, corpse, now);
					//?} else {
					/*this.liveWoundTracker.transferToCorpse(entity, renderer, corpse, now);*/
					//?}
				} else if (mc.level != null) {
					this.liveWoundTracker.pruneStale(mc.level, now);
				}
			}

			if (killArrowId != -1) {
				this.liveConsumedArrowIds.put(killArrowId, now);
			}

			// Half-Life 2 crossbow-style wall-pinning on fatal arrow hits near a vertical wall
			if (willWallPin && mc.level != null && impactDir.lengthSquared() > 1e-4f) {
				tryArmWallPin(mc.level, corpse, null, hitPoint, new Vector3f(impactDir).normalize(), killArrowKind, cfg);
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

			if (willCollapseSkeleton && mc.level != null) {
				spawnSkeletonCollapseBoneShards(mc.level, corpse, impactDir, cfg, physCfg);
				if (cfg.impactSounds) {
					playSkeletonCollapseSound(mc.level, corpse);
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

	//? if modern_render {
	private void disarmHeldWeapons(
		LivingEntity entity,
		ArmedEntityRenderState armed,
		RagdollSimulation sim,
		Vector3f impactDir,
		RagdollConfig cfg,
		PhysicsConfig physCfg
	) {
		RandomSource rng = entity.getRandom();
		if (!armed.rightHandItemStack.isEmpty() && rng.nextFloat() < cfg.disarmChance) {
			ItemStack dropped = armed.rightHandItemStack.copy();
			armed.rightHandItemState.clear();
			armed.rightHandItemStack = ItemStack.EMPTY;
			spawnDisarmedWeaponProp(dropped, sim, "right_arm", impactDir, rng, cfg, physCfg);
		}
		if (!armed.leftHandItemStack.isEmpty() && rng.nextFloat() < cfg.disarmChance * 0.72f) {
			ItemStack dropped = armed.leftHandItemStack.copy();
			armed.leftHandItemState.clear();
			armed.leftHandItemStack = ItemStack.EMPTY;
			spawnDisarmedWeaponProp(dropped, sim, "left_arm", impactDir, rng, cfg, physCfg);
		}
	}
	//?} else {
	/*private void disarmHeldWeapons(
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
	}*/
	//?}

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
		int guard = this.spawnOrder.size();
		while (this.corpsesByEntityId.size() >= maxActive && !this.spawnOrder.isEmpty() && guard-- > 0) {
			Integer oldestId = this.spawnOrder.pollFirst();
			if (oldestId == null) {
				break;
			}
			RagdollCorpse existing = this.corpsesByEntityId.get(oldestId);
			if (existing != null && existing.isBeingDragged()) {
				// Never evict a corpse currently being dragged by the player
				this.spawnOrder.addLast(oldestId);
				continue;
			}
			this.corpsesByEntityId.remove(oldestId);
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
		if (!this.liveWoundTracker.isEmpty()) {
			this.liveWoundTracker.pruneStale(level, System.currentTimeMillis());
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
			updateCorpseGrab(level, player, dt, cfg);
			updateArrowCorpseIntersections(level, cfg);

			List<RagdollCorpse> corpseList = new ArrayList<>(this.corpsesByEntityId.values());
			List<RagdollSimulation> simList = new ArrayList<>(corpseList.size());
			for (int i = 0; i < corpseList.size(); i++) {
				RagdollCorpse corpse = corpseList.get(i);
				if (cfg.playerPushCorpses && player != null && !player.isSpectator() && !corpse.isBeingDragged()) {
					applyPlayerBodyPush(corpse, player);
				}
				corpse.prepareConfig(cfg);
				simList.add(corpse.simulation);
			}

			// Step all corpses together in lockstep so colliding ragdolls stack cleanly onto each other
			this.pileSolver.stepWorld(simList, dt, collider);

			for (int i = 0; i < corpseList.size(); i++) {
				RagdollCorpse corpse = corpseList.get(i);
				float maxImpact = corpse.tickTimersAndConsumeMaxImpact(dt);
				float coreImpact = corpse.simulation.consumeCoreImpactSpeed();
				Vector3f limbImpactPos = new Vector3f();
				float limbImpact = corpse.simulation.consumeLimbImpact(limbImpactPos);
				Vector3f splashPos = new Vector3f();
				float waterSplash = corpse.simulation.consumeWaterSplash(splashPos);
				Vector3f lavaSplashPos = new Vector3f();
				float lavaSplash = corpse.simulation.consumeLavaSplash(lavaSplashPos);
				boolean extinguishedInWater = corpse.simulation.consumeWaterExtinguishEvent();
				Vector3f pinWallPos = new Vector3f();
				Vector3f pinWallNormal = new Vector3f();
				if (corpse.simulation.consumeWallPinLockEvent(pinWallPos, pinWallNormal)) {
					if (cfg.impactSounds) {
						level.playLocalSound(
							pinWallPos.x, pinWallPos.y, pinWallPos.z,
							SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 0.90f, 0.85f, false
						);
						playCoreImpactSound(level, corpse, 0.72f);
					}
					if (cfg.bloodEnabled && cfg.bloodMistEnabled && corpse.bloodProfile.hasBlood()) {
						BloodParticleEffects.spawnArrowHitBlood(
							level, corpse.bloodProfile, pinWallPos, pinWallNormal, cfg.bloodIntensity * 0.95f
						);
					}
				}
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
				if (cfg.lavaBurnEnabled) {
					float lavaStrength = corpse.evaluateLavaSplashStrength(lavaSplash);
					if (lavaStrength > 0.02f) {
						BloodParticleEffects.spawnLavaSplash(level, lavaSplashPos, lavaSplash);
						if (cfg.impactSounds) {
							float vol = Math.min(0.85f, 0.30f + lavaStrength * 0.50f);
							level.playLocalSound(lavaSplashPos.x, lavaSplashPos.y, lavaSplashPos.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, vol, 0.95f + level.random.nextFloat() * 0.25f, false);
							level.playLocalSound(lavaSplashPos.x, lavaSplashPos.y, lavaSplashPos.z, SoundEvents.LAVA_POP, SoundSource.NEUTRAL, vol * 0.85f, 0.85f + level.random.nextFloat() * 0.25f, false);
						}
					}
					if (extinguishedInWater) {
						Vector3f coreP = corpse.getCorePosition();
						BloodParticleEffects.spawnExtinguishSteam(level, coreP);
						if (cfg.impactSounds) {
							level.playLocalSound(coreP.x, coreP.y, coreP.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.65f, 1.15f + level.random.nextFloat() * 0.20f, false);
						}
					}
					if (corpse.simulation.isOnFire() && corpse.shouldEmitFireParticles(dt)) {
						List<RigidBodyPart> fireParts = corpse.simulation.getParts();
						if (!fireParts.isEmpty()) {
							RigidBodyPart chosen = fireParts.get(level.random.nextInt(fireParts.size()));
							BloodParticleEffects.spawnBurningCorpseFlames(level, chosen.pos, corpse.simulation.isInLava());
							if (cfg.impactSounds && corpse.consumeFireSoundReady()) {
								SoundEvent fireSnd = corpse.simulation.isInLava() ? SoundEvents.LAVA_POP : SoundEvents.FIRE_AMBIENT;
								level.playLocalSound(chosen.pos.x, chosen.pos.y, chosen.pos.z, fireSnd, SoundSource.NEUTRAL, 0.32f, 0.90f + level.random.nextFloat() * 0.25f, false);
							}
						}
					}
				}

				if (cfg.bloodEnabled && cfg.bloodMistEnabled && corpse.shouldEmitImpactBlood(maxImpact)) {
					BloodParticleEffects.spawnGroundImpactSpatter(
						level, corpse.bloodProfile, corpse.getCorePosition(), maxImpact, cfg.bloodIntensity
					);
				}

				if (cfg.impactSounds) {
					if (corpse.simulation.isCollapsedSkeleton()) {
						List<RagdollSimulation.BoneImpactEvent> boneEvents = new ArrayList<>(8);
						corpse.simulation.drainBoneImpactEvents(boneEvents);
						int played = 0;
						for (int b = 0; b < boneEvents.size() && played < 4; b++) {
							playCollapsedBoneImpactSound(level, corpse, boneEvents.get(b));
							played++;
						}
					} else {
						float coreStrength = corpse.evaluateCoreImpactSoundStrength(coreImpact);
						if (coreStrength > 0.05f) {
							playCoreImpactSound(level, corpse, coreStrength);
						}
						float limbStrength = corpse.evaluateLimbImpactSoundStrength(limbImpact);
						if (limbStrength > 0.05f) {
							playLimbImpactSound(level, corpse, limbImpactPos, limbStrength);
						}
					}
				}

				if (corpse.isExpired(cfg.corpseLifetimeSeconds)) {
					if (this.grabbedCorpse == corpse) {
						releaseGrabbedCorpse(player);
					}
					this.corpsesByEntityId.remove(corpse.entityId);
				}
			}
		} else if (this.grabbedCorpse != null) {
			releaseGrabbedCorpse(player);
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

	/**
	 * Lets players shoot active staggering or fallen ragdolls with bows/crossbows:
	 * attaches stuck arrows at the exact limb hit, sprays arrow blood mist, cancels stagger,
	 * imparts ballistic knockback, and triggers Half-Life 2 wall-pinning when a vertical wall sits behind.
	 */
	private void updateArrowCorpseIntersections(ClientLevel level, RagdollConfig cfg) {
		long now = System.currentTimeMillis();
		Set<Integer> seenArrows = new HashSet<>();

		for (Entity e : level.entitiesForRendering()) {
			if (!(e instanceof AbstractArrow arrow) || e instanceof ThrownTrident) {
				continue;
			}
			int arrowId = arrow.getId();
			seenArrows.add(arrowId);
			if (this.suppressedArrowIds.containsKey(arrowId)) {
				continue;
			}
			Long consumedTs = this.liveConsumedArrowIds.get(arrowId);
			if (consumedTs != null && (now - consumedTs) < 1_500L) {
				continue;
			}

			Vec3 currPos = arrow.position();
			Vec3 prevPos = this.trackedArrowPrevPos.put(arrowId, currPos);
			Vec3 deltaVel = arrow.getDeltaMovement();
			boolean firstSeen = (prevPos == null);
			if (firstSeen) {
				if (arrow.onGround() || deltaVel.lengthSqr() < 0.0025) {
					continue;
				}
				prevPos = currPos.subtract(deltaVel);
				this.trackedArrowLastMoveMs.put(arrowId, now);
			}
			Vec3 seg = currPos.subtract(prevPos);
			double segLen = seg.length();
			if (segLen >= 0.015) {
				this.trackedArrowLastMoveMs.put(arrowId, now);
			} else {
				// Skip stationary arrows embedded in blocks even if stale client deltaMovement wasn't zeroed
				Long lastMove = this.trackedArrowLastMoveMs.get(arrowId);
				if (arrow.onGround() || deltaVel.lengthSqr() < 0.0025 || lastMove == null || (now - lastMove) > 120L) {
					continue;
				}
			}
			Vec3 rayDir = segLen >= 0.04 ? seg.scale(1.0 / segLen) : deltaVel.normalize();
			double rayLen = Math.max(segLen, deltaVel.length()) + 0.25;
			Vec3 rayOrigin = prevPos.subtract(rayDir.scale(0.15));

			RagdollCorpse bestCorpse = null;
			RagdollCorpse.HitResult bestHit = null;
			double bestDist = rayLen + 0.15;

			for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
				if (corpse.simulation.getAgeSeconds() < 0.04f) {
					continue;
				}
				RagdollCorpse.HitResult hit = corpse.raycast(rayOrigin, rayDir, bestDist);
				if (hit != null && hit.distance() < bestDist) {
					bestDist = hit.distance();
					bestCorpse = corpse;
					bestHit = hit;
				}
			}

			if (bestCorpse == null || bestHit == null) {
				continue;
			}

			this.suppressedArrowIds.put(arrowId, now);
			StuckArrowAttachment.ArrowKind kind = LiveArrowTracker.classifyArrowKind(arrow);
			Vector3f dirVec = new Vector3f((float) rayDir.x, (float) rayDir.y, (float) rayDir.z).normalize();

			if (cfg.stuckArrowsEnabled) {
				bestCorpse.addStuckArrowToPart(bestHit.part(), bestHit.hitPoint(), dirVec, kind);
			}
			if (cfg.woundDecalsEnabled) {
				bestCorpse.addWoundToPart(bestHit.part(), bestHit.hitPoint(), dirVec, WoundDecalAttachment.WoundKind.PUNCTURE);
			}
			bestCorpse.simulation.cancelActiveStagger();

			float arrowSpeed = (float) Math.max(1.2, Math.min(4.2, deltaVel.length() * 20.0 * 0.12));
			float impulseSpeed = Mth.clamp(3.2f + arrowSpeed * 0.9f, 3.6f, 6.8f) * cfg.deathImpulseMultiplier;
			if (bestCorpse.simulation.isCollapsedSkeleton()) {
				Vector3f singleImp = new Vector3f(dirVec).mul(impulseSpeed * 1.15f * bestHit.part().mass);
				singleImp.y += 0.35f * bestHit.part().mass;
				bestCorpse.simulation.applyImpulseToPart(bestHit.part(), bestHit.hitPoint(), singleImp, 8.5f);
			} else {
				Vector3f imp = new Vector3f(dirVec).mul(impulseSpeed * bestCorpse.simulation.getTotalMass());
				imp.y += 0.28f * bestCorpse.simulation.getTotalMass();
				bestCorpse.simulation.applyImpulseAtPoint(bestHit.hitPoint(), imp, 0.50f, 4.6f);
			}

			if (cfg.wallPinEnabled) {
				tryArmWallPin(level, bestCorpse, bestHit.part(), bestHit.hitPoint(), dirVec, kind, cfg);
			}

			if (cfg.bloodEnabled && cfg.bloodMistEnabled && bestCorpse.bloodProfile.hasBlood()) {
				BloodParticleEffects.spawnArrowHitBlood(level, bestCorpse.bloodProfile, bestHit.hitPoint(), dirVec, cfg.bloodIntensity);
			}
			if (cfg.impactSounds) {
				level.playLocalSound(
					bestHit.hitPoint().x, bestHit.hitPoint().y, bestHit.hitPoint().z,
					SoundEvents.ARROW_HIT, SoundSource.NEUTRAL, 0.85f, 1.05f + (level.random.nextFloat() - 0.5f) * 0.16f, false
				);
			}
		}

		this.trackedArrowPrevPos.keySet().removeIf(id -> !seenArrows.contains(id));
		this.trackedArrowLastMoveMs.keySet().removeIf(id -> !seenArrows.contains(id));
		if (this.suppressedArrowIds.size() > 128) {
			long cutoff = now - 30_000L;
			this.suppressedArrowIds.values().removeIf(ts -> ts < cutoff);
		}
		if (this.liveConsumedArrowIds.size() > 128) {
			long cutoff = now - 10_000L;
			this.liveConsumedArrowIds.values().removeIf(ts -> ts < cutoff);
		}
	}

	private static boolean hasPinWallBehind(ClientLevel level, Entity contextEntity, Vector3f hitPoint, Vector3f arrowDirNorm, float maxDist) {
		if (Math.abs(arrowDirNorm.y) > 0.72f) {
			return false;
		}
		Vec3 start = new Vec3(hitPoint.x, hitPoint.y, hitPoint.z);
		Vec3 end = start.add(
			(double) arrowDirNorm.x * maxDist,
			(double) arrowDirNorm.y * maxDist,
			(double) arrowDirNorm.z * maxDist
		);
		BlockHitResult clip = level.clip(new ClipContext(
			//? if >=1.21 {
			start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
			//?} else {
			/*start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, contextEntity*/
			//?}
		));
		return clip.getType() == HitResult.Type.BLOCK && clip.getDirection().getAxis().isHorizontal();
	}

	private boolean tryArmWallPin(
		ClientLevel level,
		RagdollCorpse corpse,
		RigidBodyPart preferredPart,
		Vector3f hitPoint,
		Vector3f arrowDirNorm,
		StuckArrowAttachment.ArrowKind arrowKind,
		RagdollConfig cfg
	) {
		if (!cfg.wallPinEnabled || corpse.isMetallic || corpse.isSlime || corpse.simulation.getTotalMass() > 160.0f) {
			return false;
		}
		if (Math.abs(arrowDirNorm.y) > 0.72f) {
			return false;
		}
		Vec3 start = new Vec3(hitPoint.x, hitPoint.y, hitPoint.z);
		Vec3 end = start.add(
			(double) arrowDirNorm.x * cfg.wallPinMaxDist,
			(double) arrowDirNorm.y * cfg.wallPinMaxDist,
			(double) arrowDirNorm.z * cfg.wallPinMaxDist
		);
		BlockHitResult clip = level.clip(new ClipContext(
			//? if >=1.21 {
			start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
			//?} else {
			/*start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, corpse.entity*/
			//?}
		));
		if (clip.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		Direction face = clip.getDirection();
		if (!face.getAxis().isHorizontal()) {
			return false;
		}

		RigidBodyPart pinnedPart = preferredPart != null ? preferredPart : corpse.findClosestPart(hitPoint);
		if (pinnedPart == null) {
			return false;
		}

		BlockPos hitPos = clip.getBlockPos();
		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		List<WorldCollider.ColliderBox> wallBoxes = new ArrayList<>(4);
		collider.collectBlockColliders(
			hitPos.getX() - 0.05, hitPos.getY() - 0.05, hitPos.getZ() - 0.05,
			hitPos.getX() + 1.05, hitPos.getY() + 1.05, hitPos.getZ() + 1.05,
			wallBoxes
		);
		Vec3 hitLoc = clip.getLocation();
		WorldCollider.ColliderBox bestBox = null;
		double bestBoxDistSq = Double.POSITIVE_INFINITY;
		for (int i = 0; i < wallBoxes.size(); i++) {
			WorldCollider.ColliderBox b = wallBoxes.get(i);
			double cx = Mth.clamp(hitLoc.x, b.minX(), b.maxX());
			double cy = Mth.clamp(hitLoc.y, b.minY(), b.maxY());
			double cz = Mth.clamp(hitLoc.z, b.minZ(), b.maxZ());
			double dSq = (cx - hitLoc.x) * (cx - hitLoc.x) + (cy - hitLoc.y) * (cy - hitLoc.y) + (cz - hitLoc.z) * (cz - hitLoc.z);
			if (dSq < bestBoxDistSq) {
				bestBoxDistSq = dSq;
				bestBox = b;
			}
		}
		if (bestBox == null) {
			return false;
		}

		Vector3f wallNormal = new Vector3f(face.getStepX(), face.getStepY(), face.getStepZ());
		float clampedPinY = (float) Mth.clamp(hitLoc.y + 0.10, bestBox.minY() + 0.06, bestBox.maxY() - 0.06);
		Vector3f wallSurfacePos = new Vector3f((float) hitLoc.x, clampedPinY, (float) hitLoc.z);
		float minHalf = Math.min(pinnedPart.halfExtents.x, Math.min(pinnedPart.halfExtents.y, pinnedPart.halfExtents.z));
		float standoff = Mth.clamp(minHalf + 0.045f, 0.14f, 0.22f);
		Vector3f worldPinPos = new Vector3f(wallSurfacePos).fma(standoff, wallNormal);

		boolean armed = corpse.simulation.armWallPin(
			pinnedPart, hitPoint, worldPinPos, wallSurfacePos, wallNormal, arrowDirNorm, bestBox
		);
		if (armed && cfg.stuckArrowsEnabled) {
			corpse.ensureWallPinArrow(pinnedPart, hitPoint, arrowDirNorm, arrowKind);
		}
		return armed;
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
		if (!cfg.enabled || (this.corpsesByEntityId.isEmpty() && this.itemProps.isEmpty()) || player == null) {
			return false;
		}
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();

		RagdollCorpse bestCorpse = null;
		RagdollCorpse.HitResult bestHit = null;
		RigidItemProp bestProp = null;
		double bestDist = maxReach;

		for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
			if (!cfg.corpseMeleeInteraction && !corpse.simulation.isActiveStaggering()) {
				continue;
			}
			RagdollCorpse.HitResult hit = corpse.raycast(eye, look, bestDist);
			if (hit != null && hit.distance() < bestDist) {
				bestDist = hit.distance();
				bestCorpse = corpse;
				bestHit = hit;
			}
		}

		if (cfg.corpseMeleeInteraction) {
			for (int i = 0; i < this.itemProps.size(); i++) {
				RigidItemProp prop = this.itemProps.get(i);
				if (prop.kind != RigidItemProp.PropKind.BONE_GIB
					&& prop.kind != RigidItemProp.PropKind.SKULL_GIB
					&& prop.kind != RigidItemProp.PropKind.DISARMED_WEAPON) {
					continue;
				}
				double d = prop.raycastDistance(eye, look, bestDist);
				if (d >= 0.0 && d < bestDist) {
					bestDist = d;
					bestProp = prop;
					bestCorpse = null;
					bestHit = null;
				}
			}
		}

		if (bestProp != null) {
			Vector3f kickDir = new Vector3f((float) look.x, (float) Math.max(0.28, look.y + 0.34), (float) look.z).normalize();
			Vector3f hitPos = new Vector3f(
				(float) (eye.x + look.x * bestDist),
				(float) (eye.y + look.y * bestDist),
				(float) (eye.z + look.z * bestDist)
			);
			bestProp.applySingleMeleeKick(hitPos, kickDir, 5.8f * Mth.clamp(cfg.deathImpulseMultiplier, 0.5f, 1.8f));
			if (cfg.impactSounds && player.level() instanceof ClientLevel level) {
				SoundEvent snd = bestProp.kind == RigidItemProp.PropKind.DISARMED_WEAPON
					? SoundEvents.CHAIN_HIT
					: SoundEvents.BONE_BLOCK_HIT;
				float pitch = Mth.clamp(1.05f + (level.random.nextFloat() - 0.5f) * 0.34f, 0.80f, 1.48f);
				level.playLocalSound(hitPos.x, hitPos.y, hitPos.z, snd, SoundSource.NEUTRAL, 0.58f, pitch, false);
			}
			return true;
		}

		if (bestCorpse == null || bestHit == null) {
			return false;
		}

		float strength = 6.2f * cfg.deathImpulseMultiplier;
		Vector3f hitDirNorm = new Vector3f((float) look.x, (float) Math.max(0.22, look.y + 0.28), (float) look.z).normalize();
		bestCorpse.simulation.cancelActiveStagger();
		if (bestCorpse.simulation.isWallPinLocked()) {
			bestCorpse.simulation.damageWallPinAndCheckReleased();
		}

		boolean wasAlreadyCollapsed = bestCorpse.simulation.isCollapsedSkeleton();
		if (wasAlreadyCollapsed) {
			// Strictly kick ONLY the single bone struck by the player; neighboring bones only react via real collisions
			Vector3f singleImp = new Vector3f(hitDirNorm).mul(strength * 0.92f * bestHit.part().mass);
			bestCorpse.simulation.applyImpulseToPart(bestHit.part(), bestHit.hitPoint(), singleImp, 8.8f);
		} else {
			Vector3f imp = new Vector3f(hitDirNorm)
				.mul(strength * Math.min(85.0f, bestCorpse.simulation.getTotalMass() * 0.65f));
			bestCorpse.simulation.applyImpulseAtPoint(bestHit.hitPoint(), imp, 0.45f);
		}

		if (player.level() instanceof ClientLevel level) {
			if (cfg.woundDecalsEnabled) {
				bestCorpse.addWoundToPart(
					bestHit.part(),
					bestHit.hitPoint(),
					new Vector3f((float) look.x, (float) look.y, (float) look.z),
					WoundDecalAttachment.WoundKind.SLASH
				);
			}
			if (bestCorpse.isSkeletal && cfg.skeletonCollapseEnabled && !wasAlreadyCollapsed) {
				Vector3f lookVec = new Vector3f((float) look.x, (float) look.y, (float) look.z);
				bestCorpse.simulation.collapseSkeletonJoints(lookVec, System.nanoTime() ^ bestCorpse.entityId);
				spawnSkeletonCollapseBoneShards(level, bestCorpse, lookVec, cfg, cfg.toPhysicsConfig());
				if (cfg.impactSounds) {
					playSkeletonCollapseSound(level, bestCorpse);
				}
			}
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
				if (wasAlreadyCollapsed) {
					Vector3f hp = bestHit.hitPoint();
					float pitch = Mth.clamp(
						(bestHit.part().role == RigidBodyPart.PartRole.HEAD ? 0.88f : 1.16f)
							+ (level.random.nextFloat() - 0.5f) * 0.28f,
						0.78f, 1.50f
					);
					level.playLocalSound(hp.x, hp.y, hp.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, 0.65f, pitch, false);
					level.playLocalSound(hp.x, hp.y, hp.z, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, 0.42f, pitch * 0.92f, false);
				} else {
					playCoreImpactSound(level, bestCorpse, 0.65f);
				}
			}

			if (cfg.gibEnabled && !wasAlreadyCollapsed) {
				float hitWeight = computeBashWeight(player);
				if (bestCorpse.recordBashAndShouldGib(hitWeight, cfg.gibBashHitsRequired)) {
					if (this.grabbedCorpse == bestCorpse) {
						releaseGrabbedCorpse(player);
					}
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

	/**
	 * Applies weighted, low-arc Source-Engine launch momentum for Knockback, Sweeping Edge,
	 * Crits, Axe cleaves, and Mace smashes — deliberately capping vertical float and spin so
	 * heavy corpses slam and skid across terrain instead of feeling like weightless paper.
	 */
	private static void applyWeightedHeavyWeaponLaunch(
		RagdollSimulation sim,
		Vector3f dirNorm,
		Vector3f hitPoint,
		StrikeProfile strike,
		float impulseMultiplier,
		long seed
	) {
		float totalMass = Math.max(15.0f, sim.getTotalMass());
		float massResist = Mth.clamp((float) Math.sqrt(105.0f / totalMass), 0.34f, 1.12f);

		Vector3f horizDir = new Vector3f(dirNorm.x, 0.0f, dirNorm.z);
		if (horizDir.lengthSquared() > 1e-4f) {
			horizDir.normalize();
		} else {
			horizDir.set(1.0f, 0.0f, 0.0f);
		}
		Vector3f rightDir = new Vector3f(-horizDir.z, 0.0f, horizDir.x);

		float extraHoriz = 0.0f;
		float extraUp = 0.0f;
		float sweepSide = 0.0f;
		float sweepSpin = 0.0f;

		if (strike.knockbackLevel() > 0) {
			int kb = Math.min(strike.knockbackLevel(), 3);
			extraHoriz += 2.15f * kb;
			extraUp += 0.45f * Math.min(kb, 2);
		}
		if (strike.sweepingLevel() > 0) {
			int sw = Math.min(strike.sweepingLevel(), 3);
			float sign = (seed & 1L) == 0L ? 1.0f : -1.0f;
			extraHoriz += 0.85f * sw;
			extraUp += 0.30f * Math.min(sw, 2);
			sweepSide = sign * (0.95f + 0.35f * sw);
			sweepSpin = sign * (2.2f + 0.65f * sw);
		}
		if (strike.critHit()) {
			extraHoriz += 1.05f;
			extraUp += 0.32f;
		}
		if (strike.sprintHit()) {
			extraHoriz += 0.70f;
			extraUp += 0.18f;
		}
		if (strike.axeHit()) {
			extraHoriz += 0.55f;
			extraUp += 0.15f;
		}
		if (strike.maceSmash()) {
			float fallBonus = Math.min(5.2f, strike.maceFallDistance() * 0.52f);
			extraHoriz += 3.1f + fallBonus;
			extraUp += 0.95f + Math.min(0.85f, fallBonus * 0.16f);
		}

		float mult = Mth.clamp(impulseMultiplier, 0.4f, 2.2f);
		extraHoriz = Math.min(8.2f, extraHoriz * massResist * mult);
		// Strict vertical cap guarantees a heavy, driving low ballistic arc rather than balloon floatiness
		extraUp = Math.min(strike.maceSmash() ? 2.05f : 1.48f, extraUp * massResist * Math.min(mult, 1.35f));

		Vector3f launchVel = new Vector3f(
			horizDir.x * extraHoriz + rightDir.x * (sweepSide * massResist),
			extraUp,
			horizDir.z * extraHoriz + rightDir.z * (sweepSide * massResist)
		);
		Vector3f impulse = new Vector3f(launchVel).mul(totalMass);
		sim.applyImpulseAtPoint(hitPoint, impulse, 0.75f, extraHoriz + 2.4f);

		RigidBodyPart core = sim.getRootPart();
		if (core != null && Math.abs(sweepSpin) > 0.01f) {
			core.angVel.y += sweepSpin * massResist;
		}

		// Clamp angular velocity across every part so heavy launches tumble with mass rather than cartwheeling wildly
		List<RigidBodyPart> parts = sim.getParts();
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			float maxAng = (p == core || p.role == RigidBodyPart.PartRole.CORE) ? 5.2f : 7.5f;
			float angSq = p.angVel.lengthSquared();
			if (angSq > maxAng * maxAng) {
				p.angVel.mul(maxAng / (float) Math.sqrt(angSq));
			}
		}
	}

	private void updateCorpseGrab(ClientLevel level, LocalPlayer player, float dt, RagdollConfig cfg) {
		boolean keyDown = cfg.enabled && cfg.corpseGrabEnabled
			&& player != null && !player.isSpectator() && player.isAlive()
			&& KineticRagdollClient.isGrabKeyDown();

		if (!keyDown) {
			if (this.grabbedCorpse != null) {
				releaseGrabbedCorpse(player);
			}
			return;
		}

		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();

		// Acquire grab target on initial hold
		if (this.grabbedCorpse == null) {
			double maxReach = 3.4;
			BlockHitResult blockHit = level.clip(new ClipContext(
				//? if >=1.21 {
				eye, eye.add(look.scale(maxReach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
				//?} else {
				/*eye, eye.add(look.scale(maxReach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player*/
				//?}
			));
			if (blockHit.getType() == HitResult.Type.BLOCK) {
				maxReach = Math.min(maxReach, eye.distanceTo(blockHit.getLocation()) + 0.15);
			}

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
				return;
			}
			if (bestCorpse.simulation.startGrab(
				bestHit.part(),
				bestHit.hitPoint(),
				bestCorpse.getDragArmorWeightFactor(),
				cfg.corpseGrabStrength
			)) {
				bestCorpse.setBeingDragged(true);
				this.grabbedCorpse = bestCorpse;
				this.grabHoldDistance = (float) Mth.clamp(bestHit.distance(), 1.35, 2.35);
				this.grabHudRefreshTimer = 0.0f;
				if (cfg.impactSounds) {
					playGrabStartSound(level, bestCorpse, bestHit.hitPoint());
				}
			}
			return;
		}

		// Validate currently grabbed corpse still exists
		RagdollCorpse corpse = this.grabbedCorpse;
		if (!this.corpsesByEntityId.containsKey(corpse.entityId) || !corpse.simulation.isGrabbed()) {
			releaseGrabbedCorpse(player);
			return;
		}

		RagdollSimulation.GrabConstraint grab = corpse.simulation.getGrabConstraint();
		if (grab == null) {
			releaseGrabbedCorpse(player);
			return;
		}

		Vector3f grabPt = grab.getGrabPointWorld(new Vector3f());
		double distFromEye = Math.sqrt(
			(grabPt.x - eye.x) * (grabPt.x - eye.x)
			+ (grabPt.y - eye.y) * (grabPt.y - eye.y)
			+ (grabPt.z - eye.z) * (grabPt.z - eye.z)
		);
		if (distFromEye > 5.2) {
			// Snagged behind geometry while player walked away — release cleanly and reset despawn timer
			releaseGrabbedCorpse(player);
			return;
		}

		float effMass = grab.getEffectiveDraggedMass();
		// Heavier corpses naturally sag lower near waist/knee level while dragged instead of floating at eye level
		float heavySagY = Mth.clamp((effMass - 38.0f) / 145.0f, 0.0f, 0.56f);
		Vec3 rawTarget = eye.add(look.scale(this.grabHoldDistance)).subtract(0.0, heavySagY, 0.0);

		BlockHitResult wallCheck = level.clip(new ClipContext(
			//? if >=1.21 {
			eye, rawTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()
			//?} else {
			/*eye, rawTarget, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player*/
			//?}
		));
		Vec3 finalTarget = wallCheck.getType() == HitResult.Type.BLOCK
			? wallCheck.getLocation().subtract(look.scale(0.22))
			: rawTarget;

		corpse.simulation.updateGrabTarget(
			new Vector3f((float) finalTarget.x, (float) finalTarget.y, (float) finalTarget.z),
			cfg.corpseGrabStrength
		);

		// Subtle HUD prompt & weighty drag scrape audio / smeared blood trail
		this.grabHudRefreshTimer -= dt;
		if (this.grabHudRefreshTimer <= 0.0f) {
			this.grabHudRefreshTimer = 0.40f;
			String hudKey = effMass > 260.0f ? "kinetic_ragdoll.hud.dragging_heavy" : "kinetic_ragdoll.hud.dragging";
			player.displayClientMessage(Component.translatable(hudKey), true);
		}

		RigidBodyPart core = corpse.simulation.getRootPart();
		if (core != null && !corpse.simulation.isInWater()) {
			float horizSpeedSq = core.vel.x * core.vel.x + core.vel.z * core.vel.z;
			if (horizSpeedSq > 0.65f * 0.65f) {
				if (cfg.impactSounds && corpse.consumeDragScrapeSoundReady()) {
					playDragScrapeSound(level, corpse, core.pos, (float) Math.sqrt(horizSpeedSq));
				}
				if (cfg.bloodEnabled && cfg.bloodPoolEnabled && corpse.bloodProfile.hasBlood()
					&& corpse.simulation.getAgeSeconds() < 16.0f && corpse.consumeDragBloodTrailReady()) {
					spawnCombatBloodSpatter(level, core.pos.x, core.pos.y, core.pos.z, corpse.bloodProfile, 0.85f);
				}
			}
		}
	}

	public boolean heaveAndReleaseDraggedCorpse(LocalPlayer player) {
		RagdollCorpse corpse = this.grabbedCorpse;
		if (corpse == null || player == null || !this.corpsesByEntityId.containsKey(corpse.entityId)) {
			releaseGrabbedCorpse(player);
			return false;
		}
		RagdollConfig cfg = RagdollConfig.get();
		Vec3 look = player.getLookAngle();
		Vector3f lookVec = new Vector3f((float) look.x, (float) look.y, (float) look.z);
		boolean heaved = corpse.simulation.heaveAndReleaseGrab(lookVec, cfg.corpseGrabStrength);
		corpse.setBeingDragged(false);
		this.grabbedCorpse = null;
		this.grabHudRefreshTimer = 0.0f;
		if (heaved && cfg.impactSounds && player.level() instanceof ClientLevel level) {
			Vector3f p = corpse.getCorePosition();
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 0.45f, 0.78f, false);
		}
		return heaved;
	}

	private void releaseGrabbedCorpse(LocalPlayer player) {
		if (this.grabbedCorpse != null) {
			this.grabbedCorpse.simulation.releaseGrab();
			// Resets despawnElapsedSeconds to 0 so full disappearance countdown restarts fresh after drag ends
			this.grabbedCorpse.setBeingDragged(false);
			this.grabbedCorpse = null;
		}
		this.grabHudRefreshTimer = 0.0f;
	}

	private static void playGrabStartSound(ClientLevel level, RagdollCorpse corpse, Vector3f p) {
		if (corpse.isMetallic || corpse.armorAudioStyle == RagdollCorpse.ArmorAudioStyle.PLATE) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 0.45f, 0.85f, false);
		} else if (corpse.isSkeletal) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, 0.45f, corpse.basePitch, false);
		} else {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.WOOL_STEP, SoundSource.NEUTRAL, 0.45f, 0.78f, false);
		}
	}

	private static void playDragScrapeSound(ClientLevel level, RagdollCorpse corpse, Vector3f p, float speed) {
		float vol = Mth.clamp(0.14f + speed * 0.08f, 0.14f, 0.42f);
		float jitter = (level.random.nextFloat() - 0.5f) * 0.12f;
		if (corpse.isMetallic || corpse.armorAudioStyle == RagdollCorpse.ArmorAudioStyle.PLATE) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, vol * 1.15f, Mth.clamp(0.76f + jitter, 0.60f, 0.96f), false);
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.METAL_STEP, SoundSource.NEUTRAL, vol * 0.85f, Mth.clamp(0.80f + jitter, 0.62f, 1.00f), false);
		} else if (corpse.armorAudioStyle == RagdollCorpse.ArmorAudioStyle.CHAIN) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, vol, Mth.clamp(0.88f + jitter, 0.70f, 1.08f), false);
		} else if (corpse.isSkeletal) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_STEP, SoundSource.NEUTRAL, vol, Mth.clamp(corpse.basePitch + jitter, 0.70f, 1.30f), false);
		} else {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.PACKED_MUD_STEP, SoundSource.NEUTRAL, vol * 0.85f, Mth.clamp(0.72f + jitter, 0.56f, 0.92f), false);
		}
	}

	/**
	 * Supplements the skeleton's own collapsing anatomical limbs/head/ribcage with 7-9 compact
	 * physical rib/joint bone shards + bone dust so the shatter reads richly on the ground and
	 * produces cascading staggered bone clatter as pieces bounce and settle.
	 */
	private void spawnSkeletonCollapseBoneShards(
		ClientLevel level,
		RagdollCorpse corpse,
		Vector3f impactDir,
		RagdollConfig cfg,
		PhysicsConfig physCfg
	) {
		RandomSource rng = level.random;
		Vector3f corePos = corpse.getCorePosition();
		BloodParticleEffects.spawnBoneShatterDust(level, corePos, corpse.isWitherSkeleton);

		Vector3f blowDir = (impactDir != null && impactDir.lengthSquared() > 1e-4f)
			? new Vector3f(impactDir).normalize()
			: new Vector3f();
		RigidBodyPart core = corpse.simulation.getRootPart();
		Vector3f baseVel = core != null ? new Vector3f(core.vel).mul(0.55f) : new Vector3f();
		float shardLifetime = Math.min(20.0f, cfg.corpseLifetimeSeconds);
		int count = 7 + rng.nextInt(3); // 7 to 9 compact rib/joint bone shards

		for (int i = 0; i < count; i++) {
			float angle = (float) ((i / (double) count) * Math.PI * 2.0 + (rng.nextFloat() - 0.5f) * 0.65f);
			float radius = 0.08f + rng.nextFloat() * 0.22f;
			Vector3f pos = new Vector3f(
				corePos.x + (float) Math.cos(angle) * radius,
				corePos.y + (rng.nextFloat() - 0.35f) * 0.62f,
				corePos.z + (float) Math.sin(angle) * radius
			);
			float outSpeed = 1.15f + rng.nextFloat() * 2.05f;
			Vector3f vel = new Vector3f(
				baseVel.x + (float) Math.cos(angle) * outSpeed + blowDir.x * (0.65f + rng.nextFloat() * 0.85f),
				Math.max(0.45f, baseVel.y + 0.65f + rng.nextFloat() * 1.95f),
				baseVel.z + (float) Math.sin(angle) * outSpeed + blowDir.z * (0.65f + rng.nextFloat() * 0.85f)
			);
			Item shardItem = (corpse.isWitherSkeleton && (i % 3 == 0)) ? Items.COAL : Items.BONE;
			float visScale = 0.50f + rng.nextFloat() * 0.22f;
			addItemProp(new RigidItemProp(
				RigidItemProp.PropKind.BONE_GIB,
				new ItemStack(shardItem),
				pos,
				randomQuat(rng),
				vel,
				randomAngVel(rng, 18.0f),
				new Vector3f(0.13f, 0.038f, 0.055f),
				1.35f,
				visScale,
				true,
				BloodProfile.NONE,
				shardLifetime,
				physCfg
			));
		}
	}

	private static void playSkeletonCollapseSound(ClientLevel level, RagdollCorpse corpse) {
		Vector3f p = corpse.getCorePosition();
		float pitch = Mth.clamp(corpse.basePitch, 0.72f, 1.25f);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.NEUTRAL, 0.95f, pitch * 0.96f, false);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, 0.82f, pitch * 1.18f, false);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.SKELETON_STEP, SoundSource.NEUTRAL, 0.72f, pitch * 1.05f, false);
	}

	private static void playCollapsedBoneImpactSound(
		ClientLevel level,
		RagdollCorpse corpse,
		RagdollSimulation.BoneImpactEvent ev
	) {
		Vector3f p = ev.pos();
		float strength = Mth.clamp((ev.speed() - 0.62f) / 4.2f, 0.10f, 1.0f);
		float rolePitch = switch (ev.role()) {
			case HEAD -> 0.84f;
			case CORE -> 0.94f;
			case LEG -> 1.10f;
			default -> 1.24f;
		};
		float pitch = Mth.clamp(corpse.basePitch * rolePitch + (level.random.nextFloat() - 0.5f) * 0.26f, 0.72f, 1.56f);
		float vol = Mth.clamp(0.22f + strength * 0.48f, 0.22f, 0.72f);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, vol, pitch, false);
		level.playLocalSound(p.x, p.y, p.z, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, vol * 0.82f, Mth.clamp(pitch * 0.92f, 0.68f, 1.48f), false);
		if (ev.speed() > 1.75f) {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.SKELETON_STEP, SoundSource.NEUTRAL, vol * 0.62f, Mth.clamp(pitch * 1.08f, 0.82f, 1.56f), false);
		}
		if (corpse.hasArmor && ev.speed() > 1.45f) {
			playArmorCrashLayers(level, p, corpse, strength * 0.85f, ev.role() != RigidBodyPart.PartRole.CORE);
		}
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
			//? if modern_render {
			if (stack.isEmpty()) {
				continue;
			}
			Equippable eq = stack.get(DataComponents.EQUIPPABLE);
			if (eq == null || eq.slot() != slots[i]) {
				continue;
			}
			SoundEvent eqSound = eq.equipSound().value();
			if (eqSound == SoundEvents.ARMOR_EQUIP_LEATHER.value()
				|| eqSound == SoundEvents.ARMOR_EQUIP_TURTLE.value()
				|| eqSound == SoundEvents.ARMOR_EQUIP_WOLF.value()
				|| eqSound == SoundEvents.ARMOR_EQUIP_ELYTRA.value()
				|| eqSound == SoundEvents.ARMOR_EQUIP_NAUTILUS.value()) {
				leatherCoverage += weights[i];
				if (bestStyle == RagdollCorpse.ArmorAudioStyle.NONE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.LEATHER;
				}
			} else if (eqSound == SoundEvents.ARMOR_EQUIP_CHAIN.value()) {
				plateOrChainCoverage += weights[i];
				if (bestStyle != RagdollCorpse.ArmorAudioStyle.PLATE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.CHAIN;
				}
			} else {
				plateOrChainCoverage += weights[i];
				bestStyle = RagdollCorpse.ArmorAudioStyle.PLATE;
			}
			//?} else if >=1.21 {
			/*if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor)) {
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
			}*/
			//?} else {
			/*if (stack.isEmpty() || !(stack.getItem() instanceof ArmorItem armor)) {
				continue;
			}
			ArmorMaterial mat = armor.getMaterial();
			if (mat == ArmorMaterials.LEATHER || mat == ArmorMaterials.TURTLE) {
				leatherCoverage += weights[i];
				if (bestStyle == RagdollCorpse.ArmorAudioStyle.NONE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.LEATHER;
				}
			} else if (mat == ArmorMaterials.CHAIN) {
				plateOrChainCoverage += weights[i];
				if (bestStyle != RagdollCorpse.ArmorAudioStyle.PLATE) {
					bestStyle = RagdollCorpse.ArmorAudioStyle.CHAIN;
				}
			} else {
				plateOrChainCoverage += weights[i];
				bestStyle = RagdollCorpse.ArmorAudioStyle.PLATE;
			}*/
			//?}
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
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.HEAVY_CORE_FALL, SoundSource.NEUTRAL, Math.min(0.88f, (0.34f + strength * 0.54f) * scale), Mth.clamp(0.72f + jitter, 0.55f, 0.95f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.NETHERITE_BLOCK_FALL, SoundSource.NEUTRAL, Math.min(0.88f, (0.34f + strength * 0.54f) * scale), Mth.clamp(0.72f + jitter, 0.55f, 0.95f), false);*/
					//?}
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, Math.min(0.82f, (0.30f + strength * 0.52f) * scale), Mth.clamp(0.96f + jitter * 1.1f, 0.72f, 1.25f), false);
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.METAL_FALL, SoundSource.NEUTRAL, Math.min(0.80f, (0.28f + strength * 0.50f) * scale), Mth.clamp(0.74f + jitter, 0.56f, 1.02f), false);
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, Math.min(0.85f, (0.38f + strength * 0.46f) * scale), Mth.clamp(0.80f + jitter * 1.2f, 0.62f, 1.10f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.NEUTRAL, Math.min(0.85f, (0.38f + strength * 0.46f) * scale), Mth.clamp(0.80f + jitter * 1.2f, 0.62f, 1.10f), false);*/
					//?}
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.58f, (0.20f + strength * 0.36f) * scale), Mth.clamp(0.72f + jitter, 0.55f, 0.98f), false);
					if (strength > 0.40f && scale >= 0.60f) {
						level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_HURT, SoundSource.NEUTRAL, Math.min(0.52f, (0.16f + strength * 0.34f) * scale), Mth.clamp(0.82f + jitter, 0.65f, 1.05f), false);
					}
				} else {
					// Articulated greave / gauntlet / helmet secondary rattle & clank
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.METAL_HIT, SoundSource.NEUTRAL, Math.min(0.66f, (0.20f + strength * 0.44f) * scale), Mth.clamp(0.86f + jitter * 1.4f, 0.65f, 1.18f), false);
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, Math.min(0.68f, (0.24f + strength * 0.42f) * scale), Mth.clamp(0.88f + jitter * 1.3f, 0.66f, 1.18f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_IRON, SoundSource.NEUTRAL, Math.min(0.68f, (0.24f + strength * 0.42f) * scale), Mth.clamp(0.88f + jitter * 1.3f, 0.66f, 1.18f), false);*/
					//?}
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_FALL, SoundSource.NEUTRAL, Math.min(0.50f, (0.14f + strength * 0.34f) * scale), Mth.clamp(0.76f + jitter, 0.58f, 1.02f), false);
					if (strength > 0.40f) {
						level.playLocalSound(p.x, p.y, p.z, SoundEvents.IRON_GOLEM_DAMAGE, SoundSource.NEUTRAL, Math.min(0.48f, (0.14f + strength * 0.32f) * scale), Mth.clamp(1.06f + jitter, 0.80f, 1.28f), false);
					}
				}
			}
			case CHAIN -> {
				if (!isLimb) {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_FALL, SoundSource.NEUTRAL, Math.min(0.68f, (0.24f + strength * 0.44f) * scale), Mth.clamp(0.80f + jitter, 0.62f, 1.05f), false);
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, Math.min(0.72f, (0.28f + strength * 0.44f) * scale), Mth.clamp(0.84f + jitter, 0.65f, 1.08f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.NEUTRAL, Math.min(0.72f, (0.28f + strength * 0.44f) * scale), Mth.clamp(0.84f + jitter, 0.65f, 1.08f), false);*/
					//?}
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.48f, (0.16f + strength * 0.32f) * scale), Mth.clamp(0.76f + jitter, 0.58f, 1.00f), false);
				} else {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, Math.min(0.44f, (0.14f + strength * 0.30f) * scale), Mth.clamp(0.88f + jitter, 0.68f, 1.12f), false);
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.30f) * scale), Mth.clamp(0.92f + jitter, 0.72f, 1.15f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_CHAIN, SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.30f) * scale), Mth.clamp(0.92f + jitter, 0.72f, 1.15f), false);*/
					//?}
				}
			}
			case LEATHER -> {
				if (!isLimb) {
					//? if >=1.21 {
					level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.28f) * scale), Mth.clamp(0.88f + jitter, 0.70f, 1.10f), false);
					//?} else {
					/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.NEUTRAL, Math.min(0.46f, (0.16f + strength * 0.28f) * scale), Mth.clamp(0.88f + jitter, 0.70f, 1.10f), false);*/
					//?}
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
			//? if >=1.21 {
			level.playLocalSound(p.x, p.y, p.z, SoundEvents.HEAVY_CORE_FALL, SoundSource.NEUTRAL, Math.min(0.85f, 0.25f + strength * 0.52f), pitch, false);
			//?} else {
			/*level.playLocalSound(p.x, p.y, p.z, SoundEvents.NETHERITE_BLOCK_FALL, SoundSource.NEUTRAL, Math.min(0.85f, 0.25f + strength * 0.52f), pitch, false);*/
			//?}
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

	//? if modern_render {
	public void submitWorldProps(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos
	) {
		RagdollConfig cfg = RagdollConfig.get();
		if (!cfg.enabled || level == null) {
			return;
		}
		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.combatSpatters.isEmpty()) {
			for (int i = 0; i < this.combatSpatters.size(); i++) {
				this.combatSpatters.get(i).submitGeometry(level, poseStack, submitNodeCollector, cameraPos);
			}
		}
		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.lingeringPools.isEmpty()) {
			for (int i = 0; i < this.lingeringPools.size(); i++) {
				LingeringPool lp = this.lingeringPools.get(i);
				lp.pool.submitGeometry(level, poseStack, submitNodeCollector, cameraPos, lp.remainingSeconds, cfg);
			}
		}
		if (!this.corpsesByEntityId.isEmpty()) {
			for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
				corpse.submitBloodPools(level, poseStack, submitNodeCollector, cameraPos, cfg);
				corpse.submitStuckArrows(level, poseStack, submitNodeCollector, cameraPos, cfg);
				corpse.submitWounds(level, poseStack, submitNodeCollector, cameraPos, cfg);
			}
		}
		for (int i = 0; i < this.itemProps.size(); i++) {
			this.itemProps.get(i).submit(level, poseStack, submitNodeCollector, cameraPos, cfg);
		}
		for (int i = 0; i < this.severedLimbs.size(); i++) {
			this.severedLimbs.get(i).submit(level, poseStack, submitNodeCollector, cameraPos, cfg);
		}
	}

	public void collectVisibleRenderStates(
		ClientLevel level,
		Frustum frustum,
		Vec3 cameraPos,
		List<EntityRenderState> outRenderStates
	) {
		if (!RagdollConfig.get().enabled || this.corpsesByEntityId.isEmpty() || level == null) {
			return;
		}
		RagdollConfig cfg = RagdollConfig.get();
		for (RagdollCorpse corpse : this.corpsesByEntityId.values()) {
			if (corpse.isVisible(frustum, cameraPos)) {
				outRenderStates.add(corpse.prepareRenderState(level, cfg));
			}
		}
	}
	//?} else {
	/*public void renderWorld(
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
					corpse.renderWounds(level, poseStack, bufferSource, cameraPos, cfg);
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
	}*/
	//?}
}
