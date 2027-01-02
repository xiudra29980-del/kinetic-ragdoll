package com.kineticragdoll.physics;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Full articulated ragdoll simulation combining XPBD rigid-body joints, asymmetric
 * swing-twist limits, GTA IV Euphoria dying muscle reflex decay, and Source Engine
 * point-of-impact momentum conservation.
 */
public final class RagdollSimulation {
	private final List<RigidBodyPart> parts = new ArrayList<>();
	private final List<RagdollJoint> joints = new ArrayList<>();
	private final Set<Long> connectedPairs = new HashSet<>();
	private final List<WorldCollider.ColliderBox> cachedColliders = new ArrayList<>(64);
	private final List<WorldCollider.ColliderBox> sleepSupportBoxes = new ArrayList<>(16);
	private final List<ObbAabbContactSolver.ContactPoint> stepContacts = new ArrayList<>(32);
	private final ObbAabbContactSolver contactSolver = new ObbAabbContactSolver();
	private final Matrix3f tmpInvI = new Matrix3f();

	private PhysicsConfig config;
	private RigidBodyPart rootPart;
	private float accumulator;
	private float ageSeconds;
	private float sleepTimerSeconds;
	private boolean sleeping;
	private boolean hadWorldSupportAtSleep;
	private float maxRecentImpactSpeed;
	private float maxCoreImpactSpeed;
	private float maxLimbImpactSpeed;
	private final Vector3f maxLimbImpactPos = new Vector3f();

	/**
	 * GTA IV Euphoria-inspired dying active ragdoll controller:
	 * momentarily fights gravity, stumbles backward 1-3 steps, clutches the actual
	 * wound coordinate with the nearer arm, then smoothly decays into a limp collapse.
	 */
	public static final class ActiveStaggerState {
		final RigidBodyPart body;
		final RigidBodyPart head;
		final RigidBodyPart leftLeg;
		final RigidBodyPart rightLeg;
		final RigidBodyPart clutchArm;
		final RigidBodyPart freeArm;
		final RagdollJoint headJoint;
		final RagdollJoint leftLegJoint;
		final RagdollJoint rightLegJoint;
		final RagdollJoint clutchArmJoint;
		final RagdollJoint freeArmJoint;

		final Vector3f rootUpLocal = new Vector3f(0.0f, 1.0f, 0.0f);
		final Vector3f staggerDirXZ = new Vector3f(0.0f, 0.0f, 1.0f);
		final Vector3f woundLocalOnBody = new Vector3f();
		final float clutchSign;
		final float freeSign;
		final float woundHeightNorm;
		final float clutchArmRestPitch;
		final float freeArmRestPitch;
		final float leftLegRestPitch;
		final float rightLegRestPitch;
		final float standComY;
		final float duration;
		final float baseShuffleSpeed;
		final float swaySign;
		final Matrix3f scratchMat = new Matrix3f();

		float elapsed;
		float stamina = 1.0f;
		float stepPhase;

		ActiveStaggerState(
			RigidBodyPart body,
			RigidBodyPart head,
			RigidBodyPart leftLeg,
			RigidBodyPart rightLeg,
			RigidBodyPart clutchArm,
			RigidBodyPart freeArm,
			RagdollJoint headJoint,
			RagdollJoint leftLegJoint,
			RagdollJoint rightLegJoint,
			RagdollJoint clutchArmJoint,
			RagdollJoint freeArmJoint,
			Vector3f staggerDirXZ,
			Vector3f hitPointWorld,
			float woundHeightNorm,
			float duration,
			long seed
		) {
			this.body = body;
			this.head = head;
			this.leftLeg = leftLeg;
			this.rightLeg = rightLeg;
			this.clutchArm = clutchArm;
			this.freeArm = freeArm;
			this.headJoint = headJoint;
			this.leftLegJoint = leftLegJoint;
			this.rightLegJoint = rightLegJoint;
			this.clutchArmJoint = clutchArmJoint;
			this.freeArmJoint = freeArmJoint;
			this.staggerDirXZ.set(staggerDirXZ);
			this.body.rot.transformInverse(new Vector3f(0.0f, 1.0f, 0.0f), this.rootUpLocal).normalize();
			this.body.rot.transformInverse(new Vector3f(hitPointWorld).sub(this.body.pos), this.woundLocalOnBody);
			boolean clutchLeft = clutchArm.name.toLowerCase(java.util.Locale.ROOT).contains("left");
			this.clutchSign = clutchLeft ? -1.0f : 1.0f;
			this.freeSign = -this.clutchSign;
			this.woundHeightNorm = Math.max(0.0f, Math.min(1.0f, woundHeightNorm));
			this.clutchArmRestPitch = extractRestPitchX(clutchArmJoint, -1.65f, 0.50f);
			this.freeArmRestPitch = extractRestPitchX(freeArmJoint, -1.65f, 0.50f);
			this.leftLegRestPitch = extractRestPitchX(leftLegJoint, -1.10f, 0.85f);
			this.rightLegRestPitch = extractRestPitchX(rightLegJoint, -1.10f, 0.85f);
			this.standComY = body.pos.y;
			this.duration = Math.max(0.45f, duration);
			Random rng = new Random(seed);
			this.baseShuffleSpeed = 1.15f + rng.nextFloat() * 0.55f;
			this.swaySign = rng.nextBoolean() ? 1.0f : -1.0f;
			this.stepPhase = rng.nextFloat() * (float) (Math.PI * 0.6);
		}

		private static float extractRestPitchX(RagdollJoint joint, float minRad, float maxRad) {
			if (joint == null) {
				return 0.0f;
			}
			Quaternionf r = joint.restRelRot;
			float sign = r.w < 0.0f ? -1.0f : 1.0f;
			float angle = 2.0f * (float) Math.atan2(r.x * sign, Math.max(r.w * sign, 1e-6f));
			return Math.max(minRad, Math.min(maxRad, angle));
		}
	}

	/**
	 * Half-Life 2 crossbow-style wall pin constraint:
	 * guides the arrow-struck limb rapidly back to a nearby vertical wall face,
	 * locks it with a stiff XPBD positional pin so the rest of the ragdoll dangles naturally,
	 * and drops immediately if the supporting wall block is mined or blasted away.
	 */
	public static final class WallPinConstraint {
		public final RigidBodyPart part;
		public final Vector3f anchorLocal = new Vector3f();
		public final Vector3f worldPinPos = new Vector3f();
		public final Vector3f wallSurfacePos = new Vector3f();
		public final Vector3f wallNormal = new Vector3f();
		public final Vector3f arrowDirWorld = new Vector3f();
		public final WorldCollider.ColliderBox wallBlockBox;

		boolean locked;
		boolean pendingLockEvent;
		float flightElapsed;
		int meleeHitsRemaining = 2;

		final Vector3f r = new Vector3f();
		final Vector3f pWorld = new Vector3f();
		final Vector3f diff = new Vector3f();
		final Vector3f n = new Vector3f();
		final Vector3f c = new Vector3f();
		final Vector3f tmp = new Vector3f();
		final Matrix3f invI = new Matrix3f();

		WallPinConstraint(
			RigidBodyPart part,
			Vector3f hitPointWorld,
			Vector3f worldPinPos,
			Vector3f wallSurfacePos,
			Vector3f wallNormal,
			Vector3f arrowDirWorld,
			WorldCollider.ColliderBox wallBlockBox
		) {
			this.part = part;
			Vector3f rel = new Vector3f(hitPointWorld).sub(part.pos);
			part.rot.transformInverse(rel, this.anchorLocal);
			this.anchorLocal.x = Math.max(-part.halfExtents.x * 0.78f, Math.min(part.halfExtents.x * 0.78f, this.anchorLocal.x));
			this.anchorLocal.y = Math.max(-part.halfExtents.y * 0.78f, Math.min(part.halfExtents.y * 0.78f, this.anchorLocal.y));
			this.anchorLocal.z = Math.max(-part.halfExtents.z * 0.78f, Math.min(part.halfExtents.z * 0.78f, this.anchorLocal.z));
			this.worldPinPos.set(worldPinPos);
			this.wallSurfacePos.set(wallSurfacePos);
			this.wallNormal.set(wallNormal).normalize();
			this.arrowDirWorld.set(arrowDirWorld).normalize();
			this.wallBlockBox = wallBlockBox;
		}

		public boolean isLocked() {
			return this.locked;
		}

		public Vector3f getWorldPinPos() {
			return this.worldPinPos;
		}

		public Vector3f getWallSurfacePos() {
			return this.wallSurfacePos;
		}

		public Vector3f getWallNormal() {
			return this.wallNormal;
		}

		public Vector3f getArrowDirWorld() {
			return this.arrowDirWorld;
		}
	}

	private ActiveStaggerState activeStagger;
	private WallPinConstraint wallPin;
	private SpiderCurlState spiderCurl;
	private PigTipState pigTip;
	private GrabConstraint grabConstraint;
	private boolean collapsedSkeleton;
	private float collapseCollisionGraceSeconds;
	private float[] boneImpactCooldowns = new float[0];
	private final List<BoneImpactEvent> pendingBoneImpacts = new ArrayList<>(12);
	private float waterBuoyancyScale = 1.85f;
	private boolean inWaterThisStep;
	private boolean inLavaThisStep;
	private float maxWaterSplashSpeed;
	private final Vector3f maxWaterSplashPos = new Vector3f();
	private float maxLavaSplashSpeed;
	private final Vector3f maxLavaSplashPos = new Vector3f();
	private float fireSeconds;
	private boolean waterExtinguishedEvent;

	public record BoneImpactEvent(int partIndex, RigidBodyPart.PartRole role, Vector3f pos, float speed) {
	}

	/**
	 * Dedicated side-topple assist for Minecraft Pigs (wide boxy torso on 4 short stubby legs)
	 * so dead pigs smoothly flop onto their flank instead of freezing upright on all 4 legs.
	 */
	private static final class PigTipState {
		final RigidBodyPart body;
		final Vector3f bodyUpLocal = new Vector3f(0.0f, 1.0f, 0.0f);
		final Vector3f spineFwdLocal = new Vector3f(0.0f, 0.0f, 1.0f);
		final float rollSign;
		float elapsed;

		PigTipState(RigidBodyPart body, Vector3f spineFwdWorld, float rollSign) {
			this.body = body;
			this.rollSign = rollSign >= 0.0f ? 1.0f : -1.0f;
			body.rot.transformInverse(new Vector3f(0.0f, 1.0f, 0.0f), this.bodyUpLocal).normalize();
			body.rot.transformInverse(new Vector3f(spineFwdWorld).normalize(), this.spineFwdLocal).normalize();
		}
	}

	/**
	 * Realistic dead-spider hydraulic pressure loss: gently flips the spider onto its back
	 * (legs pointing up) and pulls all 8 legs inward over its upturned belly into a tight curl.
	 */
	public static final class SpiderCurlState {
		final RigidBodyPart body;
		final Vector3f bodyUpLocal = new Vector3f(0.0f, 1.0f, 0.0f);
		final Vector3f bellyDirLocal = new Vector3f(0.0f, -1.0f, 0.0f);
		final Vector3f forwardLocal = new Vector3f(0.0f, 0.0f, 1.0f);
		final float rollSign;
		final boolean allowFlipAssist;
		float elapsed;
		boolean curlFinished;

		SpiderCurlState(RigidBodyPart body, Vector3f forwardWorld, float rollSign, boolean allowFlipAssist) {
			this.body = body;
			this.rollSign = rollSign >= 0.0f ? 1.0f : -1.0f;
			this.allowFlipAssist = allowFlipAssist;
			body.rot.transformInverse(new Vector3f(0.0f, 1.0f, 0.0f), this.bodyUpLocal).normalize();
			this.bellyDirLocal.set(this.bodyUpLocal).negate();
			if (forwardWorld != null && forwardWorld.lengthSquared() > 1e-4f) {
				body.rot.transformInverse(new Vector3f(forwardWorld).normalize(), this.forwardLocal).normalize();
			} else {
				body.rot.transformInverse(new Vector3f(0.0f, 0.0f, 1.0f), this.forwardLocal).normalize();
			}
		}
	}

	/**
	 * Weight-respecting player grab & drag constraint: applies a force-clamped spring-damper
	 * at the grabbed limb point so light bones can be lifted while heavy corpses drag across
	 * terrain with real friction and sluggish inertia (Iron Golems resist lifting entirely).
	 */
	public static final class GrabConstraint {
		public final RigidBodyPart part;
		public final Vector3f grabLocal = new Vector3f();
		public final Vector3f targetWorld = new Vector3f();
		public final float connectedMass;
		public final float armorWeightFactor;
		public float strengthScale;
		float pullWallPinElapsed;

		final Vector3f rWorld = new Vector3f();
		final Vector3f pWorld = new Vector3f();
		final Vector3f vPoint = new Vector3f();
		final Vector3f err = new Vector3f();
		final Vector3f force = new Vector3f();
		final Matrix3f invI = new Matrix3f();

		GrabConstraint(RigidBodyPart part, Vector3f hitPointWorld, float connectedMass, float armorWeightFactor, float strengthScale) {
			this.part = part;
			this.connectedMass = Math.max(1.5f, connectedMass);
			this.armorWeightFactor = Math.max(1.0f, armorWeightFactor);
			this.strengthScale = Math.max(0.35f, strengthScale);
			Vector3f rel = new Vector3f(hitPointWorld).sub(part.pos);
			part.rot.transformInverse(rel, this.grabLocal);
			this.grabLocal.x = Math.max(-part.halfExtents.x * 0.80f, Math.min(part.halfExtents.x * 0.80f, this.grabLocal.x));
			this.grabLocal.y = Math.max(-part.halfExtents.y * 0.80f, Math.min(part.halfExtents.y * 0.80f, this.grabLocal.y));
			this.grabLocal.z = Math.max(-part.halfExtents.z * 0.80f, Math.min(part.halfExtents.z * 0.80f, this.grabLocal.z));
			this.targetWorld.set(hitPointWorld);
		}

		public Vector3f getGrabPointWorld(Vector3f out) {
			return this.part.rot.transform(this.grabLocal, out).add(this.part.pos);
		}

		public float getEffectiveDraggedMass() {
			return this.connectedMass * this.armorWeightFactor;
		}
	}

	public RagdollSimulation(PhysicsConfig config) {
		this.config = config;
	}

	public void setConfig(PhysicsConfig config) {
		this.config = config;
	}

	public void setWaterBuoyancyScale(float scale) {
		this.waterBuoyancyScale = Math.max(0.2f, Math.min(3.5f, scale));
	}

	public boolean isInWater() {
		return this.inWaterThisStep;
	}

	public boolean isInLava() {
		return this.inLavaThisStep;
	}

	public boolean isOnFire() {
		return this.fireSeconds > 0.0f || this.inLavaThisStep;
	}

	public void ignite(float durationSeconds) {
		if (durationSeconds > this.fireSeconds) {
			this.fireSeconds = durationSeconds;
		}
	}

	public float consumeLavaSplash(Vector3f outPos) {
		float v = this.maxLavaSplashSpeed;
		if (v > 0.0f && outPos != null) {
			outPos.set(this.maxLavaSplashPos);
		}
		this.maxLavaSplashSpeed = 0.0f;
		return v;
	}

	public boolean consumeWaterExtinguishEvent() {
		if (this.waterExtinguishedEvent) {
			this.waterExtinguishedEvent = false;
			return true;
		}
		return false;
	}

	public boolean isActiveStaggering() {
		return this.activeStagger != null;
	}

	public float getActiveStaggerStamina() {
		return this.activeStagger != null ? this.activeStagger.stamina : 0.0f;
	}

	public void cancelActiveStagger() {
		this.activeStagger = null;
	}

	public boolean isPinnedToWall() {
		return this.wallPin != null;
	}

	public boolean isSpiderCurling() {
		return this.spiderCurl != null;
	}

	public boolean isCollapsedSkeleton() {
		return this.collapsedSkeleton;
	}

	public boolean isGrabbed() {
		return this.grabConstraint != null;
	}

	public GrabConstraint getGrabConstraint() {
		return this.grabConstraint;
	}

	/**
	 * Computes total mass of the joint-connected component containing {@code startPart}.
	 * For an intact corpse this equals the full body mass; for a collapsed skeleton bone it
	 * equals just that individual bone so single skulls/limbs feel realistically light to pick up.
	 */
	public float computeConnectedComponentMass(RigidBodyPart startPart) {
		if (startPart == null) {
			return getTotalMass();
		}
		if (this.joints.isEmpty()) {
			return startPart.mass;
		}
		Set<Integer> visited = new HashSet<>();
		List<RigidBodyPart> queue = new ArrayList<>(this.parts.size());
		visited.add(startPart.index);
		queue.add(startPart);
		float massSum = startPart.mass;
		int head = 0;
		while (head < queue.size()) {
			RigidBodyPart curr = queue.get(head++);
			for (int i = 0; i < this.joints.size(); i++) {
				RagdollJoint j = this.joints.get(i);
				RigidBodyPart next = null;
				if (j.parent == curr) {
					next = j.child;
				} else if (j.child == curr) {
					next = j.parent;
				}
				if (next != null && visited.add(next.index)) {
					massSum += next.mass;
					queue.add(next);
				}
			}
		}
		return massSum;
	}

	public boolean startGrab(RigidBodyPart part, Vector3f hitPointWorld, float armorWeightFactor, float strengthScale) {
		if (part == null || hitPointWorld == null) {
			return false;
		}
		cancelActiveStagger();
		float compMass = computeConnectedComponentMass(part);
		this.grabConstraint = new GrabConstraint(part, hitPointWorld, compMass, armorWeightFactor, strengthScale);
		wakeUp();
		return true;
	}

	public void updateGrabTarget(Vector3f targetWorld, float strengthScale) {
		if (this.grabConstraint != null && targetWorld != null) {
			this.grabConstraint.targetWorld.set(targetWorld);
			this.grabConstraint.strengthScale = Math.max(0.35f, strengthScale);
			wakeUp();
		}
	}

	public void releaseGrab() {
		if (this.grabConstraint != null) {
			this.grabConstraint = null;
			wakeUp();
		}
	}

	/**
	 * Heaves the currently grabbed corpse/bone forward with mass-scaled force and releases grab.
	 */
	public boolean heaveAndReleaseGrab(Vector3f lookDirWorld, float strengthScale) {
		GrabConstraint grab = this.grabConstraint;
		if (grab == null || lookDirWorld == null || lookDirWorld.lengthSquared() < 1e-4f) {
			releaseGrab();
			return false;
		}
		Vector3f dir = new Vector3f(lookDirWorld).normalize();
		float effMass = grab.getEffectiveDraggedMass();
		// Heavy corpses barely budge on heave; light bones / zombies toss convincingly with low arc
		float launchSpeed = Math.max(0.85f, Math.min(7.8f, (460.0f * strengthScale) / (effMass + 32.0f)));
		float liftSpeed = Math.min(2.1f, launchSpeed * 0.32f);
		Vector3f heaveVel = new Vector3f(dir.x * launchSpeed, dir.y * launchSpeed * 0.45f + liftSpeed, dir.z * launchSpeed);

		if (this.joints.isEmpty()) {
			grab.part.vel.add(heaveVel);
			grab.part.angVel.add(
				(dir.z) * Math.min(5.0f, launchSpeed * 0.7f),
				0.0f,
				(-dir.x) * Math.min(5.0f, launchSpeed * 0.7f)
			);
		} else {
			Vector3f grabPt = grab.getGrabPointWorld(new Vector3f());
			Vector3f imp = new Vector3f(heaveVel).mul(grab.connectedMass);
			unpinFromWall();
			applyImpulseAtPoint(grabPt, imp, 0.72f, launchSpeed * 1.25f);
		}
		this.grabConstraint = null;
		wakeUp();
		return true;
	}

	/**
	 * Activates realistic dead-spider hydraulic pressure loss: flips spider belly-up
	 * and curls all 8 legs inward over its sternum.
	 */
	public boolean activateSpiderDeathCurl(Vector3f impactDirWorld, boolean isExplosion, long seed) {
		if (this.rootPart == null) {
			return false;
		}
		int legCount = 0;
		for (int i = 0; i < this.parts.size(); i++) {
			if (this.parts.get(i).role == RigidBodyPart.PartRole.LEG) {
				legCount++;
			}
		}
		if (legCount < 6) {
			return false;
		}

		RigidBodyPart head = findPartByRole(RigidBodyPart.PartRole.HEAD);
		Vector3f fwdWorld = new Vector3f(0.0f, 0.0f, 1.0f);
		if (head != null) {
			Vector3f d = new Vector3f(head.pos).sub(this.rootPart.pos);
			d.y = 0.0f;
			if (d.lengthSquared() > 1e-4f) {
				fwdWorld.set(d).normalize();
			}
		}
		float rollSign;
		if (impactDirWorld != null && (impactDirWorld.x * impactDirWorld.x + impactDirWorld.z * impactDirWorld.z) > 1e-4f) {
			Vector3f hImp = new Vector3f(impactDirWorld.x, 0.0f, impactDirWorld.z).normalize();
			float crossY = fwdWorld.x * hImp.z - fwdWorld.z * hImp.x;
			rollSign = Math.abs(crossY) > 0.12f ? (crossY >= 0.0f ? -1.0f : 1.0f) : ((seed & 1L) == 0L ? 1.0f : -1.0f);
		} else {
			rollSign = (seed & 1L) == 0L ? 1.0f : -1.0f;
		}

		this.spiderCurl = new SpiderCurlState(this.rootPart, fwdWorld, rollSign, !isExplosion);

		// Program each spider leg's passive elastic flexor curl target (reflexBias):
		// Because Minecraft spider legs are rigid straight 1-piece rods without knees, pulling them
		// past 90 deg toward the centerline fuses all 8 sticks into a weird vertical chimney.
		// Instead, keep each leg's front-to-back fan and slight outward V-opening (~55-64 deg above
		// horizontal when belly-up) with subtle per-leg organic variation so dead spiders lie on
		// their back with 8 clearly separated, naturally curled legs!
		Vector3f bellyW = this.rootPart.rot.transform(this.spiderCurl.bellyDirLocal, new Vector3f()).normalize();
		Random curlRng = new Random(seed ^ 0x51d3c01L);
		Vector3f pivotW = new Vector3f();
		Vector3f legDirW = new Vector3f();
		Vector3f legHoriz = new Vector3f();
		Vector3f fwdPart = new Vector3f();
		Vector3f latPart = new Vector3f();
		Vector3f targetDirW = new Vector3f();
		Quaternionf qWorldCurl = new Quaternionf();
		Quaternionf qChildConj = new Quaternionf();
		for (int i = 0; i < this.joints.size(); i++) {
			RagdollJoint j = this.joints.get(i);
			if (j.child.role != RigidBodyPart.PartRole.LEG) {
				continue;
			}
			j.child.getPivotWorldPos(pivotW);
			legDirW.set(j.child.pos).sub(pivotW);
			if (legDirW.lengthSquared() < 1e-5f) {
				continue;
			}
			legDirW.normalize();
			float alongBelly = legDirW.dot(bellyW);
			legHoriz.set(legDirW).fma(-alongBelly, bellyW);
			float fwdDot = legHoriz.dot(fwdWorld);
			fwdPart.set(fwdWorld).mul(fwdDot);
			latPart.set(legHoriz).sub(fwdPart);

			float bellyWeight = 0.72f + curlRng.nextFloat() * 0.16f;
			float latWeight = 0.46f + curlRng.nextFloat() * 0.16f;
			float fwdWeight = 0.70f + curlRng.nextFloat() * 0.18f;
			targetDirW.set(bellyW).mul(bellyWeight).fma(latWeight, latPart).fma(fwdWeight, fwdPart);
			if (targetDirW.lengthSquared() < 1e-5f) {
				targetDirW.set(bellyW);
			} else {
				targetDirW.normalize();
			}
			qWorldCurl.rotationTo(legDirW, targetDirW);
			// reflexBias = qChild^-1 * qWorldCurl * qChild  =>  restRelRot * reflexBias = qParent^-1 * qWorldCurl * qChild
			j.child.rot.conjugate(qChildConj);
			j.reflexBias.set(qChildConj).mul(qWorldCurl).mul(j.child.rot).normalize();
		}

		// Coherent whole-body flip-over kick: modest COM death-spasm hop + coherent rotation around
		// the rolling-side shoulder pivot (v_i = lift + omega x r_i) so all 8 legs roll over cleanly
		// without clamping away the roll difference or jamming the down-side legs into the floor.
		if (!isExplosion) {
			Vector3f rollAxis = new Vector3f(fwdWorld).mul(rollSign);
			Vector3f sideAxis = new Vector3f(rollAxis.z, 0.0f, -rollAxis.x);
			float rollOmega = 8.4f;
			Vector3f pivot = new Vector3f(this.rootPart.pos).fma(-0.18f, sideAxis);
			float hopLift = 3.1f;
			Vector3f r = new Vector3f();
			Vector3f tang = new Vector3f();
			for (int i = 0; i < this.parts.size(); i++) {
				RigidBodyPart p = this.parts.get(i);
				r.set(p.pos).sub(pivot);
				tang.set(rollAxis).mul(rollOmega).cross(r);
				p.vel.add(tang);
				p.vel.y += hopLift;
				p.angVel.fma(rollOmega, rollAxis);
			}
		}
		wakeUp();
		return true;
	}

	/**
	 * True anatomical skeleton collapse: severs all articulated joints so the skeleton's own
	 * head, ribcage, arms, and legs (plus worn armor & stuck arrows) collapse into a rattling
	 * pile of independent colliding rigid bones.
	 */
	public boolean collapseSkeletonJoints(Vector3f impactDirWorld, long seed) {
		if (this.parts.size() <= 1 || this.collapsedSkeleton) {
			return false;
		}
		cancelActiveStagger();
		unpinFromWall();
		this.joints.clear();
		this.collapsedSkeleton = true;
		// Brief grace window prevents immediate socket-overlap pop on frame 0 before bones separate
		this.collapseCollisionGraceSeconds = 0.12f;
		this.boneImpactCooldowns = new float[this.parts.size()];
		this.pendingBoneImpacts.clear();

		Random rng = new Random(seed ^ 0x4b01e5L);
		Vector3f center = this.rootPart != null ? new Vector3f(this.rootPart.pos) : new Vector3f();
		Vector3f blowDir = (impactDirWorld != null && impactDirWorld.lengthSquared() > 1e-4f)
			? new Vector3f(impactDirWorld).normalize()
			: new Vector3f();

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			Vector3f out = new Vector3f(p.pos).sub(center);
			out.y = 0.0f;
			if (out.lengthSquared() < 1e-4f) {
				float ang = rng.nextFloat() * (float) (Math.PI * 2.0);
				out.set((float) Math.cos(ang), 0.0f, (float) Math.sin(ang));
			} else {
				out.normalize();
			}
			float radialDrift = p.role == RigidBodyPart.PartRole.HEAD
				? (0.95f + rng.nextFloat() * 0.85f)
				: (p.role == RigidBodyPart.PartRole.CORE ? (0.45f + rng.nextFloat() * 0.45f) : (0.85f + rng.nextFloat() * 0.90f));
			p.vel.x += out.x * radialDrift + blowDir.x * 0.65f + (rng.nextFloat() - 0.5f) * 0.65f;
			p.vel.z += out.z * radialDrift + blowDir.z * 0.65f + (rng.nextFloat() - 0.5f) * 0.65f;
			if (p.role == RigidBodyPart.PartRole.LEG) {
				p.vel.y += 0.25f + rng.nextFloat() * 0.45f;
			} else if (p.role == RigidBodyPart.PartRole.HEAD) {
				p.vel.y += 0.85f + rng.nextFloat() * 0.60f;
			} else if (p.role == RigidBodyPart.PartRole.ARM) {
				p.vel.y += 0.55f + rng.nextFloat() * 0.55f;
			} else {
				p.vel.y += 0.35f + rng.nextFloat() * 0.40f;
			}
			p.angVel.add(
				(rng.nextFloat() - 0.5f) * 9.5f,
				(rng.nextFloat() - 0.5f) * 7.5f,
				(rng.nextFloat() - 0.5f) * 9.5f
			);
		}
		wakeUp();
		return true;
	}

	/**
	 * Dedicated side-collapse for Minecraft Pigs (wide boxy torso on 4 short stubby legs):
	 * rolls the pig coherently around its falling-side foot hinge (verified right-hand-rule pivot)
	 * and folds all 4 stubby legs sideways so pigs smoothly flop onto their flank instead of standing dead.
	 */
	public void applyPigSideCollapse(Vector3f impactDirWorld, long seed) {
		if (this.rootPart == null) {
			return;
		}
		RigidBodyPart head = findPartByRole(RigidBodyPart.PartRole.HEAD);
		Vector3f spineFwd = new Vector3f(0.0f, 0.0f, 1.0f);
		if (head != null) {
			Vector3f d = new Vector3f(head.pos).sub(this.rootPart.pos);
			d.y = 0.0f;
			if (d.lengthSquared() > 1e-4f) {
				spineFwd.set(d).normalize();
			}
		}
		// Right-hand rule: rollAxis = spineFwd * rollSign; sideAxis = up x rollAxis;
		// positive roll around rollAxis tips top (+up) toward -sideAxis over the -sideAxis foot hinge!
		Vector3f baseRight = new Vector3f(spineFwd.z, 0.0f, -spineFwd.x);
		float rollSign;
		if (impactDirWorld != null && (impactDirWorld.x * impactDirWorld.x + impactDirWorld.z * impactDirWorld.z) > 1e-4f) {
			float sideDot = impactDirWorld.x * baseRight.x + impactDirWorld.z * baseRight.z;
			rollSign = Math.abs(sideDot) > 0.12f ? (sideDot >= 0.0f ? -1.0f : 1.0f) : ((seed & 1L) == 0L ? 1.0f : -1.0f);
		} else {
			rollSign = (seed & 1L) == 0L ? 1.0f : -1.0f;
		}

		Vector3f rollAxis = new Vector3f(spineFwd).mul(rollSign);
		Vector3f sideAxis = new Vector3f(rollAxis.z, 0.0f, -rollAxis.x);

		float minY = this.rootPart.pos.y;
		Matrix3f mat = new Matrix3f();
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			minY = Math.min(minY, p.pos.y - computeWorldHalfY(p, mat));
		}
		Vector3f pivot = new Vector3f(this.rootPart.pos.x, minY, this.rootPart.pos.z).fma(-0.22f, sideAxis);
		float rollOmega = 6.2f;
		Vector3f r = new Vector3f();
		Vector3f tang = new Vector3f();
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			r.set(p.pos).sub(pivot);
			tang.set(rollAxis).mul(rollOmega).cross(r);
			p.vel.add(tang);
			p.angVel.fma(rollOmega, rollAxis);
			if (p.role == RigidBodyPart.PartRole.LEG) {
				p.vel.fma(1.65f, sideAxis);
			}
		}

		// Program world-exact sideways buckle on all 4 stubby pig legs regardless of facing yaw
		Vector3f downW = new Vector3f(0.0f, -1.0f, 0.0f);
		Vector3f buckleDirW = new Vector3f(downW).fma(0.85f, sideAxis).normalize();
		Quaternionf qBuckleW = new Quaternionf().rotationTo(downW, buckleDirW);
		Quaternionf qChildConj = new Quaternionf();
		for (int i = 0; i < this.joints.size(); i++) {
			RagdollJoint j = this.joints.get(i);
			if (j.child.role == RigidBodyPart.PartRole.LEG) {
				j.child.rot.conjugate(qChildConj);
				j.reflexBias.set(qChildConj).mul(qBuckleW).mul(j.child.rot).normalize();
			}
		}
		this.pigTip = new PigTipState(this.rootPart, spineFwd, rollSign);
		wakeUp();
	}

	public boolean isWallPinLocked() {
		return this.wallPin != null && this.wallPin.locked;
	}

	public WallPinConstraint getWallPin() {
		return this.wallPin;
	}

	public void unpinFromWall() {
		if (this.wallPin != null) {
			this.wallPin = null;
			wakeUp();
		}
	}

	/**
	 * Called when the player strikes a wall-pinned corpse: first strike rattles it dramatically
	 * on the arrow; subsequent strikes rip it free from the wall.
	 */
	public boolean damageWallPinAndCheckReleased() {
		if (this.wallPin == null) {
			return false;
		}
		this.wallPin.meleeHitsRemaining--;
		if (this.wallPin.meleeHitsRemaining <= 0) {
			unpinFromWall();
			return true;
		}
		wakeUp();
		return false;
	}

	public boolean consumeWallPinLockEvent(Vector3f outWallSurfacePos, Vector3f outWallNormal) {
		if (this.wallPin != null && this.wallPin.pendingLockEvent) {
			this.wallPin.pendingLockEvent = false;
			if (outWallSurfacePos != null) {
				outWallSurfacePos.set(this.wallPin.wallSurfacePos);
			}
			if (outWallNormal != null) {
				outWallNormal.set(this.wallPin.wallNormal);
			}
			return true;
		}
		return false;
	}

	/**
	 * Arms an HL2-style arrow wall pin on {@code part}, pulling it rapidly back onto {@code worldPinPos}
	 * and locking it into an XPBD hanging anchor once it hits the wall face.
	 */
	public boolean armWallPin(
		RigidBodyPart part,
		Vector3f hitPointWorld,
		Vector3f worldPinPos,
		Vector3f wallSurfacePos,
		Vector3f wallNormal,
		Vector3f arrowDirWorld,
		WorldCollider.ColliderBox wallBlockBox
	) {
		if (part == null || hitPointWorld == null || worldPinPos == null || wallNormal == null || arrowDirWorld == null) {
			return false;
		}
		if (wallNormal.lengthSquared() < 1e-4f || arrowDirWorld.lengthSquared() < 1e-4f) {
			return false;
		}
		cancelActiveStagger();
		this.wallPin = new WallPinConstraint(
			part,
			hitPointWorld,
			worldPinPos,
			wallSurfacePos != null ? wallSurfacePos : worldPinPos,
			wallNormal,
			arrowDirWorld,
			wallBlockBox
		);
		Vector3f curAnchor = part.rot.transform(this.wallPin.anchorLocal, new Vector3f()).add(part.pos);
		if (curAnchor.distance(worldPinPos) <= 0.28f) {
			this.wallPin.locked = true;
			this.wallPin.pendingLockEvent = true;
		}
		wakeUp();
		return true;
	}

	public boolean canActivateStagger() {
		if (this.rootPart == null) {
			return false;
		}
		RigidBodyPart leftLeg = findLegOrArmPart(RigidBodyPart.PartRole.LEG, true);
		RigidBodyPart rightLeg = findLegOrArmPart(RigidBodyPart.PartRole.LEG, false);
		RigidBodyPart leftArm = findLegOrArmPart(RigidBodyPart.PartRole.ARM, true);
		RigidBodyPart rightArm = findLegOrArmPart(RigidBodyPart.PartRole.ARM, false);
		return leftLeg != null && rightLeg != null && (leftArm != null || rightArm != null);
	}

	/**
	 * Attempts to enter GTA IV-style dying active stagger: balances upright briefly,
	 * stumbles backward away from the hit, and clutches the nearest arm over the wound.
	 */
	public boolean activateActiveStagger(Vector3f impactDirWorld, Vector3f hitPointWorld, float durationSeconds, long seed) {
		if (!canActivateStagger() || hitPointWorld == null) {
			return false;
		}
		RigidBodyPart body = this.rootPart;
		RigidBodyPart leftLeg = findLegOrArmPart(RigidBodyPart.PartRole.LEG, true);
		RigidBodyPart rightLeg = findLegOrArmPart(RigidBodyPart.PartRole.LEG, false);
		RigidBodyPart leftArm = findLegOrArmPart(RigidBodyPart.PartRole.ARM, true);
		RigidBodyPart rightArm = findLegOrArmPart(RigidBodyPart.PartRole.ARM, false);
		RigidBodyPart head = findPartByRole(RigidBodyPart.PartRole.HEAD);
		if (body == null || leftLeg == null || rightLeg == null || (leftArm == null && rightArm == null)) {
			return false;
		}

		Vector3f dirXZ = new Vector3f(impactDirWorld.x, 0.0f, impactDirWorld.z);
		if (dirXZ.lengthSquared() < 1e-4f) {
			Random rng = new Random(seed ^ 0x5f3759dfL);
			float angle = rng.nextFloat() * (float) (Math.PI * 2.0);
			dirXZ.set((float) Math.cos(angle), 0.0f, (float) Math.sin(angle));
		} else {
			dirXZ.normalize();
		}

		RigidBodyPart clutchArm;
		RigidBodyPart freeArm;
		if (leftArm != null && rightArm != null) {
			float dLeft = leftArm.pos.distanceSquared(hitPointWorld);
			float dRight = rightArm.pos.distanceSquared(hitPointWorld);
			if (Math.abs(dLeft - dRight) < 0.04f) {
				boolean pickLeft = (seed & 1L) == 0L;
				clutchArm = pickLeft ? leftArm : rightArm;
				freeArm = pickLeft ? rightArm : leftArm;
			} else if (dLeft <= dRight) {
				clutchArm = leftArm;
				freeArm = rightArm;
			} else {
				clutchArm = rightArm;
				freeArm = leftArm;
			}
		} else {
			clutchArm = leftArm != null ? leftArm : rightArm;
			freeArm = null;
		}

		float legY = 0.5f * (leftLeg.pos.y + rightLeg.pos.y);
		float topY = head != null ? (head.pos.y + head.halfExtents.y) : (body.pos.y + 0.7f);
		float span = Math.max(0.55f, topY - legY);
		float woundNorm = (hitPointWorld.y - legY) / span;

		this.activeStagger = new ActiveStaggerState(
			body,
			head,
			leftLeg,
			rightLeg,
			clutchArm,
			freeArm,
			findJointForChild(head),
			findJointForChild(leftLeg),
			findJointForChild(rightLeg),
			findJointForChild(clutchArm),
			findJointForChild(freeArm),
			dirXZ,
			hitPointWorld,
			woundNorm,
			durationSeconds,
			seed
		);
		wakeUp();
		return true;
	}

	private RigidBodyPart findPartByRole(RigidBodyPart.PartRole role) {
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			if (p.role == role) {
				return p;
			}
		}
		return null;
	}

	private RigidBodyPart findLegOrArmPart(RigidBodyPart.PartRole role, boolean left) {
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			if (p.role != role) {
				continue;
			}
			String lower = p.name.toLowerCase(java.util.Locale.ROOT);
			if (left ? lower.contains("left") : lower.contains("right")) {
				return p;
			}
		}
		return null;
	}

	private RagdollJoint findJointForChild(RigidBodyPart child) {
		if (child == null) {
			return null;
		}
		for (int i = 0; i < this.joints.size(); i++) {
			RagdollJoint j = this.joints.get(i);
			if (j.child == child) {
				return j;
			}
		}
		return null;
	}

	public float consumeWaterSplash(Vector3f outPos) {
		float v = this.maxWaterSplashSpeed;
		if (v > 0.0f && outPos != null) {
			outPos.set(this.maxWaterSplashPos);
		}
		this.maxWaterSplashSpeed = 0.0f;
		return v;
	}

	public PhysicsConfig getConfig() {
		return this.config;
	}

	public int addPart(RigidBodyPart part, boolean isRoot) {
		this.parts.add(part);
		if (isRoot || this.rootPart == null) {
			this.rootPart = part;
		}
		return part.index;
	}

	public void addJoint(RagdollJoint joint) {
		this.joints.add(joint);
		this.connectedPairs.add(pairKey(joint.parent.index, joint.child.index));
	}

	public void ignoreSelfCollision(int indexA, int indexB) {
		this.connectedPairs.add(pairKey(indexA, indexB));
	}

	/**
	 * Marks any non-jointed part pairs that already touch/overlap in the resting spawn pose
	 * (such as tightly clustered spider leg sockets) so self-collision never fights joint anchors.
	 */
	public void finalizeRestPose() {
		Vector3f a0 = new Vector3f(), a1 = new Vector3f(), b0 = new Vector3f(), b1 = new Vector3f();
		Vector3f axisA = new Vector3f(), axisB = new Vector3f();
		Vector3f cA = new Vector3f(), cB = new Vector3f();
		int n = this.parts.size();
		for (int i = 0; i < n; i++) {
			RigidBodyPart pa = this.parts.get(i);
			pa.rot.transform(pa.capsuleAxisLocal, axisA);
			a0.set(pa.pos).fma(-pa.capsuleHalfLength, axisA);
			a1.set(pa.pos).fma(pa.capsuleHalfLength, axisA);
			for (int j = i + 1; j < n; j++) {
				RigidBodyPart pb = this.parts.get(j);
				long key = pairKey(pa.index, pb.index);
				if (this.connectedPairs.contains(key)) {
					continue;
				}
				pb.rot.transform(pb.capsuleAxisLocal, axisB);
				b0.set(pb.pos).fma(-pb.capsuleHalfLength, axisB);
				b1.set(pb.pos).fma(pb.capsuleHalfLength, axisB);
				closestPointsOnSegments(a0, a1, b0, b1, cA, cB);
				float minSep = (pa.capsuleRadius + pb.capsuleRadius) * 1.18f;
				if (cA.distanceSquared(cB) < minSep * minSep) {
					this.connectedPairs.add(key);
				}
			}
		}
	}

	public List<RigidBodyPart> getParts() {
		return this.parts;
	}

	public List<RagdollJoint> getJoints() {
		return this.joints;
	}

	public RigidBodyPart getRootPart() {
		return this.rootPart;
	}

	public float getAgeSeconds() {
		return this.ageSeconds;
	}

	public boolean isSleeping() {
		return this.sleeping;
	}

	public float consumeMaxImpactSpeed() {
		float v = this.maxRecentImpactSpeed;
		this.maxRecentImpactSpeed = 0.0f;
		return v;
	}

	public float consumeCoreImpactSpeed() {
		float v = this.maxCoreImpactSpeed;
		this.maxCoreImpactSpeed = 0.0f;
		return v;
	}

	public float consumeLimbImpact(Vector3f outPos) {
		float v = this.maxLimbImpactSpeed;
		if (v > 0.0f && outPos != null) {
			outPos.set(this.maxLimbImpactPos);
		}
		this.maxLimbImpactSpeed = 0.0f;
		return v;
	}

	public int drainBoneImpactEvents(List<BoneImpactEvent> out) {
		int count = this.pendingBoneImpacts.size();
		if (count > 0) {
			out.addAll(this.pendingBoneImpacts);
			this.pendingBoneImpacts.clear();
		}
		return count;
	}

	/**
	 * Applies an impulse strictly to ONE rigid body part without spreading across other parts.
	 * Used for hitting an individual bone of a collapsed skeleton so neighboring bones only move if collided into.
	 */
	public void applyImpulseToPart(RigidBodyPart targetPart, Vector3f worldPoint, Vector3f impulse, float maxDeltaSpeed) {
		if (targetPart == null || impulse == null || impulse.lengthSquared() < 1e-8f) {
			return;
		}
		wakeUp();
		Vector3f localImp = new Vector3f(impulse);
		if (Float.isFinite(maxDeltaSpeed) && maxDeltaSpeed > 0.0f) {
			float maxImp = maxDeltaSpeed * targetPart.mass;
			float impSq = localImp.lengthSquared();
			if (impSq > maxImp * maxImp) {
				localImp.mul(maxImp / (float) Math.sqrt(impSq));
			}
		}
		Vector3f r = worldPoint != null ? new Vector3f(worldPoint).sub(targetPart.pos) : new Vector3f();
		float rLen = r.length();
		if (rLen > 0.45f) {
			r.mul(0.45f / rLen);
		}
		targetPart.computeWorldInvInertia(this.tmpInvI);
		targetPart.applyImpulseAtOffset(localImp, r, this.tmpInvI);
	}

	public void wakeUp() {
		this.sleeping = false;
		this.sleepTimerSeconds = 0.0f;
		this.sleepSupportBoxes.clear();
		this.hadWorldSupportAtSleep = false;
		for (int i = 0; i < this.parts.size(); i++) {
			this.parts.get(i).sleeping = false;
		}
	}

	public float getTotalMass() {
		float total = 0.0f;
		for (int i = 0; i < this.parts.size(); i++) {
			total += this.parts.get(i).mass;
		}
		return total;
	}

	/**
	 * Applies linear velocity equally to all parts (e.g. preserving entity momentum at death).
	 */
	public void setInitialVelocity(Vector3f vel) {
		for (int i = 0; i < this.parts.size(); i++) {
			this.parts.get(i).vel.set(vel);
		}
		wakeUp();
	}

	/**
	 * Applies a Source-style localized impact impulse with real lever-arm torque (r x J).
	 * Hitting the head snaps the head & upper torso back; hitting legs sweeps legs out.
	 */
	public void applyImpulseAtPoint(Vector3f worldPoint, Vector3f impulse, float spreadRadius) {
		applyImpulseAtPoint(worldPoint, impulse, spreadRadius, Float.POSITIVE_INFINITY);
	}

	public void applyImpulseAtPoint(Vector3f worldPoint, Vector3f impulse, float spreadRadius, float maxPartDeltaSpeed) {
		if (this.parts.isEmpty() || impulse.lengthSquared() < 1e-8f) {
			return;
		}
		wakeUp();

		float[] weights = new float[this.parts.size()];
		float weightSum = 0.0f;
		float sigmaSq = Math.max(spreadRadius * spreadRadius, 0.08f);

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			float distSq = part.pos.distanceSquared(worldPoint);
			float w = (float) Math.exp(-distSq / sigmaSq);
			if (part.role == RigidBodyPart.PartRole.CORE) {
				w += 0.28f; // Torso always carries baseline linear transfer
			}
			weights[i] = w;
			weightSum += w;
		}
		if (weightSum < 1e-5f) {
			weightSum = 1.0f;
		}

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			float share = weights[i] / weightSum;
			if (share < 0.01f) {
				continue;
			}
			Vector3f localImp = new Vector3f(impulse).mul(share);
			if (Float.isFinite(maxPartDeltaSpeed) && maxPartDeltaSpeed > 0.0f) {
				float maxImp = maxPartDeltaSpeed * part.mass;
				float impSq = localImp.lengthSquared();
				if (impSq > maxImp * maxImp) {
					localImp.mul(maxImp / (float) Math.sqrt(impSq));
				}
			}
			Vector3f r = new Vector3f(worldPoint).sub(part.pos);
			// Clamp lever arm slightly so tiny extremity hits don't cause excessive spin
			float rLen = r.length();
			if (rLen > 0.65f) {
				r.mul(0.65f / rLen);
			}
			part.computeWorldInvInertia(this.tmpInvI);
			part.applyImpulseAtOffset(localImp, r, this.tmpInvI);
		}
	}

	/**
	 * Applies an outward blast wave with slight vertical lift and chaotic limb tumble.
	 */
	public void applyRadialExplosion(Vector3f center, float radius, float strength, long seed) {
		if (this.parts.isEmpty()) {
			return;
		}
		Random rng = new Random(seed);
		boolean anyAffected = false;
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			Vector3f delta = new Vector3f(part.pos).sub(center);
			float dist = Math.max(0.35f, delta.length());
			if (dist > radius) {
				continue;
			}
			anyAffected = true;
			float falloff = 1.0f - (dist / radius);
			falloff = falloff * falloff;
			Vector3f dir = delta.div(dist);
			dir.y += 0.45f + 0.2f * rng.nextFloat();
			dir.normalize();

			float impMag = strength * falloff * part.mass;
			Vector3f imp = dir.mul(impMag);
			Vector3f offset = new Vector3f(
				(rng.nextFloat() - 0.5f) * 0.25f,
				(rng.nextFloat() - 0.5f) * 0.25f,
				(rng.nextFloat() - 0.5f) * 0.25f
			);
			part.computeWorldInvInertia(this.tmpInvI);
			part.applyImpulseAtOffset(imp, offset, this.tmpInvI);
		}
		if (anyAffected) {
			cancelActiveStagger();
			unpinFromWall();
			wakeUp();
		}
	}

	/**
	 * Configures GTA IV Euphoria-inspired dying reflex joint targets based on where and
	 * how the NPC received its fatal blow (headshot back-snap, chest hunch, leg collapse, slump).
	 */
	public void configureEuphoriaReflex(Vector3f impactDirWorld, float hitHeightRatio, boolean isExplosion, long seed) {
		Random rng = new Random(seed);
		float sideSign = rng.nextBoolean() ? 1.0f : -1.0f;

		// Determine directional hit relative to body's facing (+Z or local)
		float forwardDot = 0.0f;
		if (this.rootPart != null && impactDirWorld.lengthSquared() > 1e-5f) {
			Vector3f dirLocal = this.rootPart.rot.transformInverse(new Vector3f(impactDirWorld).normalize());
			forwardDot = dirLocal.z; // >0 means hit from front moving backward
		}

		for (int i = 0; i < this.joints.size(); i++) {
			RagdollJoint joint = this.joints.get(i);
			RigidBodyPart.PartRole role = joint.child.role;
			joint.reflexBias.identity();

			if (isExplosion) {
				if (role == RigidBodyPart.PartRole.ARM) {
					float flare = (joint.child.name.contains("left") ? -1.0f : 1.0f) * (0.45f + 0.25f * rng.nextFloat());
					joint.reflexBias.rotateXYZ(-0.35f, 0.0f, flare);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					joint.reflexBias.rotateXYZ(0.25f, 0.0f, (rng.nextFloat() - 0.5f) * 0.06f);
				}
				continue;
			}

			if (hitHeightRatio > 0.72f) {
				// Headshot: head snaps away from blow, arms flare defensively, knees/hips buckle
				if (role == RigidBodyPart.PartRole.HEAD) {
					float pitch = forwardDot >= 0.0f ? -0.42f : 0.42f;
					joint.reflexBias.rotateXYZ(pitch, sideSign * 0.18f, sideSign * 0.14f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.45f, 0.0f, sign * 0.38f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					joint.reflexBias.rotateXYZ(0.32f + 0.12f * rng.nextFloat(), 0.0f, sideSign * 0.04f);
				}
			} else if (hitHeightRatio >= 0.38f) {
				// Body / chest shot: hunch forward toward impact, arms curl inward slightly, legs give out
				if (role == RigidBodyPart.PartRole.HEAD) {
					joint.reflexBias.rotateXYZ(0.35f, sideSign * 0.15f, 0.0f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.55f, sign * 0.28f, -sign * 0.15f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					joint.reflexBias.rotateXYZ(0.38f, 0.0f, 0.04f * (rng.nextFloat() - 0.5f));
				}
			} else {
				// Low hit / slump: head droops, legs buckle unevenly
				if (role == RigidBodyPart.PartRole.HEAD) {
					joint.reflexBias.rotateXYZ(0.42f, 0.0f, sideSign * 0.20f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					joint.reflexBias.rotateXYZ(0.45f, 0.0f, sideSign * 0.04f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.20f, 0.0f, sign * 0.18f);
				}
			}
		}
	}

	public float getCurrentMuscleTone() {
		float decayTone = 0.0f;
		if (this.config.euphoriaDuration() > 1e-4f && this.ageSeconds < this.config.euphoriaDuration() * 2.5f) {
			float tau = this.config.euphoriaDuration() * 0.5f;
			decayTone = this.config.initialMuscleTone() * (float) Math.exp(-this.ageSeconds / Math.max(tau, 0.05f));
		}
		if (this.activeStagger != null) {
			return Math.max(decayTone, this.activeStagger.stamina * 1.15f);
		}
		return decayTone;
	}

	void advanceAge(float dt) {
		this.ageSeconds += dt;
		if (this.fireSeconds > 0.0f && !this.inLavaThisStep) {
			this.fireSeconds = Math.max(0.0f, this.fireSeconds - dt);
		}
	}

	void collectNearbyBlockColliders(WorldCollider collider, float dt) {
		if (this.parts.isEmpty()) {
			return;
		}
		float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			float pad = p.boundingRadius + 0.35f + p.vel.length() * dt;
			minX = Math.min(minX, p.pos.x - pad);
			minY = Math.min(minY, p.pos.y - pad - 0.15f);
			minZ = Math.min(minZ, p.pos.z - pad);
			maxX = Math.max(maxX, p.pos.x + pad);
			maxY = Math.max(maxY, p.pos.y + pad);
			maxZ = Math.max(maxZ, p.pos.z + pad);
		}
		if (this.wallPin != null && this.wallPin.wallBlockBox != null) {
			WorldCollider.ColliderBox wb = this.wallPin.wallBlockBox;
			minX = Math.min(minX, (float) wb.minX() - 0.15f);
			minY = Math.min(minY, (float) wb.minY() - 0.15f);
			minZ = Math.min(minZ, (float) wb.minZ() - 0.15f);
			maxX = Math.max(maxX, (float) wb.maxX() + 0.15f);
			maxY = Math.max(maxY, (float) wb.maxY() + 0.15f);
			maxZ = Math.max(maxZ, (float) wb.maxZ() + 0.15f);
		}
		this.cachedColliders.clear();
		collider.collectBlockColliders(minX, minY, minZ, maxX, maxY, maxZ, this.cachedColliders);
		if (this.wallPin != null && this.wallPin.wallBlockBox != null
			&& !containsMatchingBox(this.cachedColliders, this.wallPin.wallBlockBox)) {
			// The pinned wall block was broken/removed — release immediately so the corpse drops!
			this.wallPin = null;
			wakeUp();
		}
	}

	boolean isSupportedByWorld(WorldCollider collider) {
		return isStillSupported(collider);
	}

	public void step(float frameDtSeconds, WorldCollider collider) {
		if (this.parts.isEmpty() || frameDtSeconds <= 0.0f) {
			return;
		}

		float clampedDt = Math.min(frameDtSeconds, 0.05f);
		advanceAge(clampedDt);
		collectNearbyBlockColliders(collider, clampedDt);

		// Wake sleeping ragdoll if floor underneath was broken or fluid arrived
		if (this.sleeping) {
			if (isStillSupported(collider)) {
				return;
			}
			wakeUp();
		}

		this.accumulator += clampedDt;
		float h = this.config.substepDt();
		int substeps = 0;
		while (this.accumulator >= h && substeps < this.config.maxSubstepsPerFrame()) {
			this.accumulator -= h;
			stepSubstep(h, collider);
			substeps++;
		}
		if (this.accumulator > h * 2.0f) {
			this.accumulator = 0.0f;
		}

		updateSleepState(clampedDt);
	}

	boolean hasWorldSupportVanished(WorldCollider collider) {
		if (this.wallPin != null && this.wallPin.wallBlockBox != null
			&& !containsMatchingBox(this.cachedColliders, this.wallPin.wallBlockBox)) {
			this.wallPin = null;
			return true;
		}
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			WorldCollider.FluidSample fluid = collider.sampleFluid(p.pos.x, p.pos.y, p.pos.z);
			if (fluid.submergedFactor() > 0.15f && (!fluid.isLava() || !p.wasInLava)) {
				return true;
			}
		}
		if (this.hadWorldSupportAtSleep) {
			for (int i = 0; i < this.sleepSupportBoxes.size(); i++) {
				WorldCollider.ColliderBox prev = this.sleepSupportBoxes.get(i);
				if (!containsMatchingBox(this.cachedColliders, prev)) {
					return true;
				}
			}
		}
		return false;
	}

	private void collectSupportingFloorBoxes(List<WorldCollider.ColliderBox> out) {
		out.clear();
		Matrix3f mat = new Matrix3f();
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			mat.set(p.rot);
			float whx = Math.abs(mat.m00) * p.halfExtents.x + Math.abs(mat.m10) * p.halfExtents.y + Math.abs(mat.m20) * p.halfExtents.z;
			float why = Math.abs(mat.m01) * p.halfExtents.x + Math.abs(mat.m11) * p.halfExtents.y + Math.abs(mat.m21) * p.halfExtents.z;
			float whz = Math.abs(mat.m02) * p.halfExtents.x + Math.abs(mat.m12) * p.halfExtents.y + Math.abs(mat.m22) * p.halfExtents.z;
			double probeMinY = p.pos.y - why - 0.08;
			double probeMaxY = p.pos.y + why;
			double minFloorY = p.pos.y - why - 0.10;
			double maxFloorY = p.pos.y + 0.05;
			for (int b = 0; b < this.cachedColliders.size(); b++) {
				WorldCollider.ColliderBox box = this.cachedColliders.get(b);
				if (box.maxY() <= maxFloorY && box.maxY() >= minFloorY
					&& box.intersects(p.pos.x - whx, probeMinY, p.pos.z - whz,
						p.pos.x + whx, probeMaxY, p.pos.z + whz)) {
					if (!containsMatchingBox(out, box)) {
						out.add(box);
					}
				}
			}
		}
	}

	private static boolean containsMatchingBox(List<WorldCollider.ColliderBox> list, WorldCollider.ColliderBox target) {
		final double eps = 1e-4;
		for (int i = 0; i < list.size(); i++) {
			WorldCollider.ColliderBox b = list.get(i);
			if (Math.abs(b.minX() - target.minX()) <= eps
				&& Math.abs(b.minY() - target.minY()) <= eps
				&& Math.abs(b.minZ() - target.minZ()) <= eps
				&& Math.abs(b.maxX() - target.maxX()) <= eps
				&& Math.abs(b.maxY() - target.maxY()) <= eps
				&& Math.abs(b.maxZ() - target.maxZ()) <= eps) {
				return true;
			}
		}
		return false;
	}

	private boolean isStillSupported(WorldCollider collider) {
		if (hasWorldSupportVanished(collider)) {
			return false;
		}
		if (this.wallPin != null && this.wallPin.locked) {
			return this.wallPin.wallBlockBox == null
				|| containsMatchingBox(this.cachedColliders, this.wallPin.wallBlockBox);
		}
		float totalMass = getTotalMass();
		float supportedMass = 0.0f;
		boolean rootSupported = false;
		Matrix3f mat = new Matrix3f();

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			mat.set(p.rot);
			float whx = Math.abs(mat.m00) * p.halfExtents.x + Math.abs(mat.m10) * p.halfExtents.y + Math.abs(mat.m20) * p.halfExtents.z;
			float why = Math.abs(mat.m01) * p.halfExtents.x + Math.abs(mat.m11) * p.halfExtents.y + Math.abs(mat.m21) * p.halfExtents.z;
			float whz = Math.abs(mat.m02) * p.halfExtents.x + Math.abs(mat.m12) * p.halfExtents.y + Math.abs(mat.m22) * p.halfExtents.z;
			double probeMinY = p.pos.y - why - 0.08;
			double probeMaxY = p.pos.y + why;
			double minFloorY = p.pos.y - why - 0.10;
			double maxFloorY = p.pos.y + 0.05;
			for (int b = 0; b < this.cachedColliders.size(); b++) {
				WorldCollider.ColliderBox box = this.cachedColliders.get(b);
				if (box.maxY() <= maxFloorY && box.maxY() >= minFloorY
					&& box.intersects(p.pos.x - whx, probeMinY, p.pos.z - whz,
						p.pos.x + whx, probeMaxY, p.pos.z + whz)) {
					supportedMass += p.mass;
					if (p == this.rootPart || p.role == RigidBodyPart.PartRole.CORE) {
						rootSupported = true;
					}
					break;
				}
			}
		}
		return rootSupported || supportedMass >= totalMass * 0.55f;
	}

	static float computeWorldHalfY(RigidBodyPart p, Matrix3f scratch) {
		scratch.set(p.rot);
		return Math.abs(scratch.m01) * p.halfExtents.x
			+ Math.abs(scratch.m11) * p.halfExtents.y
			+ Math.abs(scratch.m21) * p.halfExtents.z;
	}

	private void stepSubstep(float h, WorldCollider collider) {
		prepareSubstepPredict(h, collider);
		int iters = this.config.solverIterations();
		for (int iter = 0; iter < iters; iter++) {
			solveSubstepLocalConstraints(h);
			solveSubstepBlockContacts(h, iter == 0);
		}
		deriveSubstepVelocitiesAndDamping(h);
		solveSubstepBlockVelocitiesAndRecordImpacts(h);
	}

	void clearSubstepImpactFlags() {
		for (int i = 0; i < this.parts.size(); i++) {
			this.parts.get(i).lastImpactSpeed = 0.0f;
		}
	}

	void prepareSubstepPredict(float h, WorldCollider collider) {
		float linDrag = Math.max(0.0f, 1.0f - this.config.linearAirDrag() * h);
		float angDrag = Math.max(0.0f, 1.0f - this.config.angularAirDrag() * h);
		this.inWaterThisStep = false;
		this.inLavaThisStep = false;

		// 1. Integrate forces & predict positions/orientations
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			p.lastImpactSpeed = 0.0f;
			p.substepUpwardPushY = 0.0f;
			p.substepMaxFloorImpact = 0.0f;
			p.substepMaxCorpseImpact = 0.0f;
			p.prevPos.set(p.pos);
			p.prevRot.set(p.rot);

			p.vel.y += this.config.gravity() * h;

			float subHalf = Math.max(0.16f, p.boundingRadius * 0.55f);
			WorldCollider.FluidSample fluid = collider.sampleFluid(p.pos.x, p.pos.y, p.pos.z, subHalf);
			boolean nowInWater = fluid.submergedFactor() > 0.12f && !fluid.isLava();
			boolean nowInLava = fluid.submergedFactor() > 0.12f && fluid.isLava();
			if (!p.wasInWater && nowInWater) {
				float entrySpeed = Math.abs(p.vel.y) + p.vel.length() * 0.25f;
				if (entrySpeed > this.maxWaterSplashSpeed) {
					this.maxWaterSplashSpeed = entrySpeed;
					this.maxWaterSplashPos.set(p.pos);
				}
			}
			if (!p.wasInLava && nowInLava) {
				float entrySpeed = Math.max(1.8f, Math.abs(p.vel.y) + p.vel.length() * 0.25f);
				if (entrySpeed > this.maxLavaSplashSpeed) {
					this.maxLavaSplashSpeed = entrySpeed;
					this.maxLavaSplashPos.set(p.pos);
				}
				ignite(8.5f);
			}
			p.wasInWater = nowInWater;
			p.inWater = fluid.submergedFactor() > 0.05f && !fluid.isLava();
			p.wasInLava = nowInLava;
			p.inLava = fluid.submergedFactor() > 0.05f && fluid.isLava();

			if (fluid.submergedFactor() > 0.0f) {
				float sub = fluid.submergedFactor();
				boolean lava = fluid.isLava();
				if (lava) {
					this.inLavaThisStep = true;
					ignite(8.0f);
					// Viscous molten lava: buoyancy < 1.0 + heavy viscous drag makes corpses sink slowly and heavily
					float lavaBuoy = 0.68f;
					p.vel.y += (-this.config.gravity() * lavaBuoy) * sub * h;
					p.vel.x += (fluid.flowX() * 5.2f) * sub * h;
					p.vel.y += (fluid.flowY() * 5.2f) * sub * h;
					p.vel.z += (fluid.flowZ() * 5.2f) * sub * h;
					float horizDamp = (float) Math.exp(-9.2f * sub * h);
					float vertDamp = (float) Math.exp(-11.8f * sub * h);
					float angFluidDamp = (float) Math.exp(-9.6f * sub * h);
					p.vel.x *= horizDamp;
					p.vel.y *= vertDamp;
					p.vel.z *= horizDamp;
					p.angVel.mul(angFluidDamp);
				} else {
					this.inWaterThisStep = true;
					float buoy = this.waterBuoyancyScale;
					// Archimedian buoyancy: equilibrium sits cleanly at ~54% submerged right at the waterline
					p.vel.y += (-this.config.gravity() * buoy) * sub * h;

					// Surface wave bobbing and gentle rolling motion for buoyant bodies in water
					if (this.waterBuoyancyScale > 1.05f && sub > 0.10f && sub < 0.96f) {
						float wave = (float) Math.sin(this.ageSeconds * 2.8f + p.index * 1.35f);
						p.vel.y += wave * 1.75f * h;
						p.angVel.x += (float) Math.cos(this.ageSeconds * 2.1f + p.index) * 0.30f * h;
						p.angVel.z += (float) Math.sin(this.ageSeconds * 1.7f + p.index * 0.9f) * 0.30f * h;
					}

					// Water current advection & vertical damping (prevents surface bouncing while letting currents carry bodies)
					p.vel.x += (fluid.flowX() * 14.0f) * sub * h;
					p.vel.y += (fluid.flowY() * 14.0f) * sub * h;
					p.vel.z += (fluid.flowZ() * 14.0f) * sub * h;
					float horizDamp = (float) Math.exp(-2.8f * sub * h);
					float vertDamp = (float) Math.exp(-5.4f * sub * h);
					float angFluidDamp = (float) Math.exp(-4.6f * sub * h);
					p.vel.x *= horizDamp;
					p.vel.y *= vertDamp;
					p.vel.z *= horizDamp;
					p.angVel.mul(angFluidDamp);
				}
			}

			p.vel.mul(linDrag);
			p.angVel.mul(angDrag);

			// Clamp extreme velocity to keep collisions tunnel-free
			float speedSq = p.vel.lengthSquared();
			if (speedSq > 45.0f * 45.0f) {
				p.vel.mul(45.0f / (float) Math.sqrt(speedSq));
			}
			float angSq = p.angVel.lengthSquared();
			if (angSq > 32.0f * 32.0f) {
				p.angVel.mul(32.0f / (float) Math.sqrt(angSq));
			}
		}

		// Water immediately extinguishes burning corpses with a steam event
		if (this.inWaterThisStep && !this.inLavaThisStep && this.fireSeconds > 0.0f) {
			this.fireSeconds = 0.0f;
			this.waterExtinguishedEvent = true;
		}

		// 2. GTA IV active ragdoll balancing/stagger, HL2 wall-pin flight, spider curl, skeleton collapse grace & heavy grab
		if (this.collapseCollisionGraceSeconds > 0.0f) {
			this.collapseCollisionGraceSeconds -= h;
			if (this.collapseCollisionGraceSeconds <= 0.0f) {
				this.collapseCollisionGraceSeconds = 0.0f;
				this.connectedPairs.clear();
			}
		}
		if (this.activeStagger != null) {
			updateActiveStagger(h);
		}
		if (this.wallPin != null) {
			updateWallPinFlight(h);
		}
		if (this.spiderCurl != null) {
			updateSpiderDeathCurl(h);
		}
		if (this.pigTip != null) {
			updatePigTipAssist(h);
		}
		if (this.grabConstraint != null) {
			updateGrabForces(h);
		}
		if (this.boneImpactCooldowns.length > 0) {
			for (int i = 0; i < this.boneImpactCooldowns.length; i++) {
				if (this.boneImpactCooldowns[i] > 0.0f) {
					this.boneImpactCooldowns[i] = Math.max(0.0f, this.boneImpactCooldowns[i] - h);
				}
			}
		}

		// 3. Snapshot predicted vertical velocities & advance predicted poses
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			p.predictedVelY = p.vel.y;
			p.pos.fma(h, p.vel);
			p.applyWorldRotationDelta(p.angVel.x * h, p.angVel.y * h, p.angVel.z * h);
		}
	}

	private void updateActiveStagger(float h) {
		ActiveStaggerState st = this.activeStagger;
		if (st == null) {
			return;
		}

		st.elapsed += h;
		if (st.elapsed >= st.duration || this.inWaterThisStep) {
			this.activeStagger = null;
			return;
		}

		// Smooth stamina curve: stays strong for ~52% of duration, then gracefully gives out
		float progress = st.elapsed / st.duration;
		float stamina;
		if (progress <= 0.52f) {
			stamina = 1.0f;
		} else {
			float t = (progress - 0.52f) / 0.48f;
			float smooth = t * t * (3.0f - 2.0f * t);
			stamina = Math.max(0.0f, 1.0f - smooth);
		}
		st.stamina = stamina;
		if (stamina <= 0.02f) {
			this.activeStagger = null;
			return;
		}

		// Upright check: if tipped beyond ~47 deg, stop fighting and fall naturally
		Vector3f bodyUp = st.body.rot.transform(st.rootUpLocal, new Vector3f()).normalize();
		if (bodyUp.y < 0.68f) {
			this.activeStagger = null;
			return;
		}

		// Ground-under-feet check: abort immediately if stumbling off a cliff / ledge
		float leftFootY = st.leftLeg.pos.y - computeWorldHalfY(st.leftLeg, st.scratchMat);
		float rightFootY = st.rightLeg.pos.y - computeWorldHalfY(st.rightLeg, st.scratchMat);
		float lowestFootY = Math.min(leftFootY, rightFootY);
		boolean grounded = isLegSupportedByCachedColliders(st.leftLeg, lowestFootY)
			|| isLegSupportedByCachedColliders(st.rightLeg, lowestFootY);
		if (!grounded && st.elapsed > 0.12f) {
			this.activeStagger = null;
			return;
		}

		st.stepPhase += h * (8.5f + 2.8f * stamina);
		float stepSin = (float) Math.sin(st.stepPhase);
		float stepCos = (float) Math.cos(st.stepPhase);

		// Target upright axis with subtle backward stumble lean + forward hunch as stamina fades
		float leanBack = (0.14f * stamina) + (st.woundHeightNorm < 0.40f ? -0.18f : 0.0f);
		float hunch = (1.0f - stamina) * 0.22f;
		float leanAmount = leanBack - hunch;
		Vector3f sideDir = new Vector3f(-st.staggerDirXZ.z, 0.0f, st.staggerDirXZ.x);
		Vector3f targetUp = new Vector3f(
			st.staggerDirXZ.x * leanAmount + sideDir.x * (0.07f * st.swaySign * stepSin * stamina),
			1.0f,
			st.staggerDirXZ.z * leanAmount + sideDir.z * (0.07f * st.swaySign * stepSin * stamina)
		).normalize();

		// PD upright torque on torso body
		Vector3f tiltAxis = new Vector3f(bodyUp).cross(targetUp);
		float kpRot = 180.0f * stamina;
		float kdRot = 20.0f * (0.4f + 0.6f * stamina);
		Vector3f angAcc = new Vector3f(
			tiltAxis.x * kpRot - st.body.angVel.x * kdRot,
			-st.body.angVel.y * kdRot * 0.65f,
			tiltAxis.z * kpRot - st.body.angVel.z * kdRot
		);
		st.body.angVel.fma(h, angAcc);
		float bodyAngSq = st.body.angVel.lengthSquared();
		if (bodyAngSq > 5.0f * 5.0f) {
			st.body.angVel.mul(5.0f / (float) Math.sqrt(bodyAngSq));
		}

		// Vertical leg-support anti-gravity drive on upper body (only while feet have floor)
		if (grounded) {
			float antiG = -this.config.gravity() * stamina;
			float targetY = st.standComY - (1.0f - stamina) * 0.14f - Math.abs(stepSin) * 0.025f * stamina;
			float vertErr = targetY - st.body.pos.y;
			float bodyCorr = Math.max(-18.0f, Math.min(48.0f, vertErr * 135.0f - st.body.vel.y * 20.0f)) * stamina;
			st.body.vel.y += (antiG + bodyCorr) * h;
			if (st.head != null) {
				st.head.vel.y += antiG * h;
			}
			if (st.clutchArm != null) {
				st.clutchArm.vel.y += antiG * 0.90f * h;
			}
			if (st.freeArm != null) {
				st.freeArm.vel.y += antiG * 0.90f * h;
			}

			// Slight swing-foot lift so stepping legs clear floor friction instead of pinning heels
			float leftLift = Math.max(0.0f, stepSin) * 14.0f * stamina;
			float rightLift = Math.max(0.0f, -stepSin) * 14.0f * stamina;
			st.leftLeg.vel.y += leftLift * h;
			st.rightLeg.vel.y += rightLift * h;

			// Coherent backward stumbling shuffle across the whole skeleton
			float targetHoriz = st.baseShuffleSpeed * (0.35f + 0.65f * stamina);
			float curAlong = st.body.vel.x * st.staggerDirXZ.x + st.body.vel.z * st.staggerDirXZ.z;
			float curSide = st.body.vel.x * sideDir.x + st.body.vel.z * sideDir.z;
			float targetSide = 0.22f * st.swaySign * stepCos * stamina;
			float accelAlong = (targetHoriz - curAlong) * 7.0f * stamina;
			float accelSide = (targetSide - curSide) * 6.5f * stamina;
			float ax = st.staggerDirXZ.x * accelAlong + sideDir.x * accelSide;
			float az = st.staggerDirXZ.z * accelAlong + sideDir.z * accelSide;
			st.body.vel.x += ax * h;
			st.body.vel.z += az * h;
			if (st.head != null) {
				st.head.vel.x += ax * 0.85f * h;
				st.head.vel.z += az * 0.85f * h;
			}
			if (st.clutchArm != null) {
				st.clutchArm.vel.x += ax * 0.80f * h;
				st.clutchArm.vel.z += az * 0.80f * h;
			}
			if (st.freeArm != null) {
				st.freeArm.vel.x += ax * 0.80f * h;
				st.freeArm.vel.z += az * 0.80f * h;
			}
			float leftLagAlong = (st.body.pos.x - st.leftLeg.pos.x) * st.staggerDirXZ.x + (st.body.pos.z - st.leftLeg.pos.z) * st.staggerDirXZ.z;
			float rightLagAlong = (st.body.pos.x - st.rightLeg.pos.x) * st.staggerDirXZ.x + (st.body.pos.z - st.rightLeg.pos.z) * st.staggerDirXZ.z;
			float leftStepTarget = Math.max(0.0f, stepSin) * 0.20f * stamina;
			float rightStepTarget = Math.max(0.0f, -stepSin) * 0.20f * stamina;
			float leftAccel = accelAlong + (leftLagAlong + leftStepTarget) * 32.0f * stamina;
			float rightAccel = accelAlong + (rightLagAlong + rightStepTarget) * 32.0f * stamina;
			st.leftLeg.vel.x += (st.staggerDirXZ.x * leftAccel + sideDir.x * accelSide) * h;
			st.leftLeg.vel.z += (st.staggerDirXZ.z * leftAccel + sideDir.z * accelSide) * h;
			st.rightLeg.vel.x += (st.staggerDirXZ.x * rightAccel + sideDir.x * accelSide) * h;
			st.rightLeg.vel.z += (st.staggerDirXZ.z * rightAccel + sideDir.z * accelSide) * h;
		}

		// Alternating leg stepping reflex biases compensated for mid-stride spawn pitch
		if (st.leftLegJoint != null) {
			float desiredLPitch = -0.22f * stamina - 0.34f * Math.max(-1.0f, Math.min(1.0f, stepSin)) * stamina;
			float lPitch = Math.max(-1.10f, Math.min(0.30f, desiredLPitch - st.leftLegRestPitch));
			st.leftLegJoint.reflexBias.identity().rotateXYZ(lPitch, 0.0f, -0.02f);
		}
		if (st.rightLegJoint != null) {
			float desiredRPitch = -0.22f * stamina + 0.34f * Math.max(-1.0f, Math.min(1.0f, stepSin)) * stamina;
			float rPitch = Math.max(-1.10f, Math.min(0.30f, desiredRPitch - st.rightLegRestPitch));
			st.rightLegJoint.reflexBias.identity().rotateXYZ(rPitch, 0.0f, 0.02f);
		}

		// Wound-clutching arm reaches toward actual wound height (compensated for raised zombie arms vs hanging arms)
		if (st.clutchArmJoint != null) {
			float tremor = 0.06f * (float) Math.sin(st.elapsed * 22.0f);
			float desiredPitch;
			float clutchYaw;
			float clutchRoll;
			if (st.woundHeightNorm > 0.72f) {
				desiredPitch = -1.46f + tremor;
				clutchYaw = -st.clutchSign * 0.16f;
				clutchRoll = -st.clutchSign * 0.16f;
			} else if (st.woundHeightNorm >= 0.34f) {
				desiredPitch = -1.12f + tremor;
				clutchYaw = -st.clutchSign * 0.22f;
				clutchRoll = -st.clutchSign * 0.17f;
			} else {
				desiredPitch = -0.82f + tremor;
				clutchYaw = -st.clutchSign * 0.20f;
				clutchRoll = -st.clutchSign * 0.15f;
			}
			float clutchPitch = Math.max(-1.85f, Math.min(0.68f, desiredPitch - st.clutchArmRestPitch));
			st.clutchArmJoint.reflexBias.identity().rotateXYZ(clutchPitch, clutchYaw, clutchRoll);
		}

		// Opposite free arm flails outward for balance
		if (st.freeArmJoint != null) {
			float desiredFreePitch = -0.52f - 0.26f * stepSin * stamina;
			float freePitch = Math.max(-1.60f, Math.min(0.68f, desiredFreePitch - st.freeArmRestPitch));
			float freeRoll = st.freeSign * (0.46f + 0.18f * stepCos * stamina);
			st.freeArmJoint.reflexBias.identity().rotateXYZ(freePitch, 0.0f, freeRoll);
		}

		// Head tilts slightly toward the wound side in shock
		if (st.headJoint != null) {
			float headPitch = st.woundHeightNorm > 0.72f ? -0.22f : 0.28f;
			st.headJoint.reflexBias.identity().rotateXYZ(
				headPitch + 0.06f * stepSin,
				st.clutchSign * 0.24f,
				st.clutchSign * 0.18f
			);
		}
	}

	private boolean isLegSupportedByCachedColliders(RigidBodyPart leg, float refFootY) {
		double minFloorY = refFootY - 0.42;
		double maxFloorY = refFootY + 0.30;
		double pad = 0.20;
		for (int b = 0; b < this.cachedColliders.size(); b++) {
			WorldCollider.ColliderBox box = this.cachedColliders.get(b);
			if (box.maxY() >= minFloorY && box.maxY() <= maxFloorY
				&& box.maxX() >= leg.pos.x - pad && box.minX() <= leg.pos.x + pad
				&& box.maxZ() >= leg.pos.z - pad && box.minZ() <= leg.pos.z + pad) {
				return true;
			}
		}
		return false;
	}

	private void updateSpiderDeathCurl(float h) {
		SpiderCurlState curl = this.spiderCurl;
		if (curl == null) {
			return;
		}
		curl.elapsed += h;
		if (this.inWaterThisStep || this.grabConstraint != null) {
			return;
		}

		Vector3f bodyUpWorld = curl.body.rot.transform(curl.bodyUpLocal, new Vector3f()).normalize();

		// Coherent weighted flip-over assist so spider rolls belly-up onto its back (legs facing sky);
		// inward leg curling itself is maintained smoothly by XPBD elastic flexor tendons in solveSubstepLocalConstraints.
		if (curl.allowFlipAssist && curl.elapsed < 0.90f && bodyUpWorld.y > -0.65f) {
			float fade = 1.0f - (curl.elapsed / 0.90f);
			Vector3f fwdWorld = curl.body.rot.transform(curl.forwardLocal, new Vector3f()).normalize();
			Vector3f rollAxis = new Vector3f(fwdWorld).mul(curl.rollSign);
			Vector3f sideAxis = new Vector3f(rollAxis.z, 0.0f, -rollAxis.x);
			float sideLenSq = sideAxis.lengthSquared();
			if (sideLenSq > 1e-4f) {
				sideAxis.mul(1.0f / (float) Math.sqrt(sideLenSq));
			} else {
				sideAxis.set(1.0f, 0.0f, 0.0f);
			}
			float curRoll = curl.body.angVel.dot(rollAxis);
			float targetRoll = 7.2f * fade + 2.2f;
			float deltaRoll = Math.max(-2.6f, Math.min(2.6f, (targetRoll - curRoll) * 16.0f * h));
			Vector3f pivot = new Vector3f(curl.body.pos).fma(-0.18f, sideAxis);
			Vector3f r = new Vector3f();
			Vector3f tang = new Vector3f();
			for (int i = 0; i < this.parts.size(); i++) {
				RigidBodyPart p = this.parts.get(i);
				p.angVel.fma(deltaRoll, rollAxis);
				r.set(p.pos).sub(pivot);
				tang.set(rollAxis).mul(deltaRoll).cross(r);
				p.vel.add(tang);
			}
			if (bodyUpWorld.y > -0.10f && curl.body.vel.y < 1.2f) {
				float liftStep = 10.5f * fade * h;
				for (int i = 0; i < this.parts.size(); i++) {
					this.parts.get(i).vel.y += liftStep;
				}
			}
		}
		if (curl.elapsed >= 0.95f) {
			curl.curlFinished = true;
		}
	}

	private void updatePigTipAssist(float h) {
		PigTipState tip = this.pigTip;
		if (tip == null) {
			return;
		}
		tip.elapsed += h;
		if (tip.elapsed >= 0.48f || this.inWaterThisStep || this.grabConstraint != null) {
			this.pigTip = null;
			return;
		}
		Vector3f bodyUpWorld = tip.body.rot.transform(tip.bodyUpLocal, new Vector3f()).normalize();
		// Stop assisting as soon as the pig has tipped past ~72 deg and is committed to landing on its flank
		if (bodyUpWorld.y < 0.30f) {
			this.pigTip = null;
			return;
		}
		float fade = 1.0f - (tip.elapsed / 0.48f);
		Vector3f fwdWorld = tip.body.rot.transform(tip.spineFwdLocal, new Vector3f());
		fwdWorld.y = 0.0f;
		if (fwdWorld.lengthSquared() < 1e-4f) {
			return;
		}
		fwdWorld.normalize();
		Vector3f rollAxis = new Vector3f(fwdWorld).mul(tip.rollSign);
		Vector3f sideAxis = new Vector3f(rollAxis.z, 0.0f, -rollAxis.x);

		float curRoll = tip.body.angVel.dot(rollAxis);
		float targetRoll = 5.4f * fade + 1.8f;
		float deltaRoll = Math.max(-1.8f, Math.min(1.8f, (targetRoll - curRoll) * 14.0f * h));
		Matrix3f mat = new Matrix3f();
		float minY = tip.body.pos.y;
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			minY = Math.min(minY, p.pos.y - computeWorldHalfY(p, mat));
		}
		Vector3f pivot = new Vector3f(tip.body.pos.x, minY, tip.body.pos.z).fma(-0.20f, sideAxis);
		Vector3f r = new Vector3f();
		Vector3f tang = new Vector3f();
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			p.angVel.fma(deltaRoll, rollAxis);
			r.set(p.pos).sub(pivot);
			tang.set(rollAxis).mul(deltaRoll).cross(r);
			p.vel.add(tang);
		}
	}

	private void updateGrabForces(float h) {
		GrabConstraint g = this.grabConstraint;
		if (g == null) {
			return;
		}
		g.part.rot.transform(g.grabLocal, g.rWorld);
		g.pWorld.set(g.part.pos).add(g.rWorld);
		g.err.set(g.targetWorld).sub(g.pWorld);

		// Pulling firmly on a wall-pinned corpse rips it free from the arrow
		if (this.wallPin != null && this.wallPin.locked) {
			if (g.err.lengthSquared() > 0.45f * 0.45f) {
				g.pullWallPinElapsed += h;
				if (g.pullWallPinElapsed >= 0.22f) {
					unpinFromWall();
					g.pullWallPinElapsed = 0.0f;
				}
			} else {
				g.pullWallPinElapsed = Math.max(0.0f, g.pullWallPinElapsed - h * 0.5f);
			}
		}

		g.vPoint.set(g.part.angVel).cross(g.rWorld).add(g.part.vel);

		float effMass = g.getEffectiveDraggedMass();
		float gravityMag = Math.abs(this.config.gravity());
		float bodyWeight = effMass * gravityMag;

		// Force ceilings: light bones/small mobs (<45kg) lift cleanly; humanoids/armored knights stay
		// grounded & heavy (vertical lift < body weight); Iron Golems (~700kg) barely budge.
		float maxHorizForce = 2850.0f * g.strengthScale;
		float maxUpForce = 1750.0f * g.strengthScale;
		float maxDownForce = 1400.0f * g.strengthScale;
		if (effMass > 45.0f) {
			maxUpForce = Math.min(maxUpForce, bodyWeight * 0.78f);
		}

		// Heavy sluggish response: light bones feel crisp, heavy bodies lag with authentic dead-weight feel
		float inertiaScale = Math.max(0.24f, Math.min(1.0f, 85.0f / (effMass + 20.0f)));
		float kp = 44.0f * effMass * inertiaScale * g.strengthScale;
		float kd = 9.5f * effMass * Math.max(0.45f, (float) Math.sqrt(inertiaScale));
		// Gravity feed-forward (strictly subject to maxUpForce!) lets light items hover at target height
		// while heavy corpses naturally sag below target because maxUpForce < bodyWeight.
		float gravityFeedForward = Math.min(bodyWeight, maxUpForce * 0.92f);

		g.force.set(
			kp * g.err.x - kd * g.vPoint.x,
			gravityFeedForward + kp * g.err.y - kd * g.vPoint.y,
			kp * g.err.z - kd * g.vPoint.z
		);

		if (g.force.y > maxUpForce) {
			g.force.y = maxUpForce;
		} else if (g.force.y < -maxDownForce) {
			g.force.y = -maxDownForce;
		}
		float horizSq = g.force.x * g.force.x + g.force.z * g.force.z;
		if (horizSq > maxHorizForce * maxHorizForce) {
			float s = maxHorizForce / (float) Math.sqrt(horizSq);
			g.force.x *= s;
			g.force.z *= s;
		}

		// Split horizontal drag load across grabbed limb + connected torso so joints stay tight & natural
		boolean shareWithTorso = !this.joints.isEmpty() && this.rootPart != null && this.rootPart != g.part;
		float limbShareHoriz = shareWithTorso ? 0.58f : 1.0f;
		float torsoShareHoriz = shareWithTorso ? 0.42f : 0.0f;

		Vector3f limbImp = new Vector3f(
			g.force.x * limbShareHoriz * h,
			g.force.y * h,
			g.force.z * limbShareHoriz * h
		);
		// Bound per-substep delta speed on grabbed limb so tiny extremities never snap wildly
		float maxLimbDv = Math.max(0.45f, 180.0f * h);
		float maxLimbImp = maxLimbDv * g.part.mass;
		float limbImpSq = limbImp.lengthSquared();
		if (limbImpSq > maxLimbImp * maxLimbImp) {
			limbImp.mul(maxLimbImp / (float) Math.sqrt(limbImpSq));
		}
		Vector3f dampedLever = new Vector3f(g.rWorld).mul(0.45f);
		g.part.computeWorldInvInertia(g.invI);
		g.part.applyImpulseAtOffset(limbImp, dampedLever, g.invI);

		if (shareWithTorso) {
			Vector3f torsoImp = new Vector3f(
				g.force.x * torsoShareHoriz * h,
				Math.max(0.0f, g.force.y * 0.22f) * h,
				g.force.z * torsoShareHoriz * h
			);
			this.rootPart.vel.fma(this.rootPart.invMass, torsoImp);
		}
	}

	private void updateWallPinFlight(float h) {
		WallPinConstraint pin = this.wallPin;
		if (pin == null) {
			return;
		}
		if (pin.wallBlockBox != null && !containsMatchingBox(this.cachedColliders, pin.wallBlockBox)) {
			this.wallPin = null;
			return;
		}
		if (pin.locked) {
			return;
		}
		pin.flightElapsed += h;
		pin.part.rot.transform(pin.anchorLocal, pin.r);
		pin.pWorld.set(pin.part.pos).add(pin.r);
		pin.diff.set(pin.worldPinPos).sub(pin.pWorld);
		float dist = pin.diff.length();
		if (dist <= 0.26f) {
			pin.locked = true;
			pin.pendingLockEvent = true;
			pin.part.vel.mul(0.20f);
			return;
		}
		if (pin.flightElapsed >= 0.38f) {
			// Blocked by intermediate obstacle before reaching the target wall
			this.wallPin = null;
			return;
		}
		pin.n.set(pin.diff).div(dist);
		float carrySpeed = Math.max(9.0f, Math.min(15.5f, dist / Math.max(0.05f, 0.28f - pin.flightElapsed)));
		float pull = Math.min(1.0f, h * 36.0f);
		pin.part.vel.x += (pin.n.x * carrySpeed - pin.part.vel.x) * pull;
		pin.part.vel.y += (pin.n.y * carrySpeed - pin.part.vel.y) * pull + (-this.config.gravity() * 0.92f * h);
		pin.part.vel.z += (pin.n.z * carrySpeed - pin.part.vel.z) * pull;
		if (this.rootPart != null && this.rootPart != pin.part) {
			// Carry the heavy torso along the bolt trajectory too so extremity pins never stall mid-air
			float rootPull = Math.min(1.0f, h * 24.0f);
			float rootSpeed = carrySpeed * 0.90f;
			this.rootPart.vel.x += (pin.n.x * rootSpeed - this.rootPart.vel.x) * rootPull;
			this.rootPart.vel.y += (pin.n.y * rootSpeed - this.rootPart.vel.y) * rootPull + (-this.config.gravity() * 0.85f * h);
			this.rootPart.vel.z += (pin.n.z * rootSpeed - this.rootPart.vel.z) * rootPull;
		}
	}

	private void solveWallPinConstraint(float dt) {
		WallPinConstraint pin = this.wallPin;
		if (pin == null || !pin.locked) {
			return;
		}
		pin.part.rot.transform(pin.anchorLocal, pin.r);
		pin.pWorld.set(pin.part.pos).add(pin.r);
		pin.diff.set(pin.worldPinPos).sub(pin.pWorld);

		// Allow modest outward slack along +wallNormal so a sideways-turned limb or torso resting
		// against the solid wall face never fights ObbAabbContactSolver and causes wall-pin jitter/spin,
		// while keeping the in-wall-plane anchor (vertical Y & wall tangent) rigidly locked.
		float outFromWall = -pin.diff.dot(pin.wallNormal);
		float maxOutwardSlack = 0.22f;
		if (outFromWall > 0.0f) {
			float removeNormal = Math.min(outFromWall, maxOutwardSlack);
			pin.diff.fma(removeNormal, pin.wallNormal);
		}

		float dist = pin.diff.length();
		if (dist < 1e-6f) {
			return;
		}
		pin.n.set(pin.diff).div(dist);
		pin.part.computeWorldInvInertia(pin.invI);
		pin.c.set(pin.r).cross(pin.n);
		pin.invI.transform(pin.c, pin.tmp);

		float w = pin.part.invMass + pin.c.dot(pin.tmp);
		float alpha = 2.0e-5f / (dt * dt);
		float denom = w + alpha;
		if (denom < 1e-9f) {
			return;
		}
		float lambda = dist / denom;
		pin.part.pos.fma(lambda * pin.part.invMass, pin.n);
		pin.part.applyWorldRotationDelta(lambda * pin.tmp.x, lambda * pin.tmp.y, lambda * pin.tmp.z);
	}

	void solveSubstepLocalConstraints(float h) {
		float muscleTone = getCurrentMuscleTone();
		solveSelfCollisions(h);
		boolean spiderLegCurlActive = this.spiderCurl != null && !this.inWaterThisStep;
		float spiderCurlSmooth = 0.0f;
		if (spiderLegCurlActive) {
			// Delay curl slightly until spider clears the ground on flip so straight legs don't pogo off the floor
			float startT = this.spiderCurl.allowFlipAssist ? 0.14f : 0.05f;
			float ct = Math.max(0.0f, Math.min(1.0f, (this.spiderCurl.elapsed - startT) / 0.55f));
			spiderCurlSmooth = ct * ct * (3.0f - 2.0f * ct);
		}
		for (int j = 0; j < this.joints.size(); j++) {
			RagdollJoint joint = this.joints.get(j);
			boolean isCurlingSpiderLeg = spiderLegCurlActive && joint.child.role == RigidBodyPart.PartRole.LEG;
			float jointResStiff = isCurlingSpiderLeg
				? (1.65f * spiderCurlSmooth)
				: this.config.residualJointStiffness();
			float jointTone = isCurlingSpiderLeg
				? (0.95f * spiderCurlSmooth)
				: muscleTone;
			joint.solvePositionAndAngles(h, jointTone, jointResStiff);
		}
		if (this.wallPin != null && this.wallPin.locked) {
			solveWallPinConstraint(h);
		}
	}

	void solveSubstepBlockContacts(float h, boolean record) {
		if (record) {
			this.stepContacts.clear();
		}
		for (int i = 0; i < this.parts.size(); i++) {
			this.contactSolver.solvePartCollisions(this.parts.get(i), this.cachedColliders, h, this.stepContacts, record);
		}
	}

	void deriveSubstepVelocitiesAndDamping(float h) {
		float muscleTone = getCurrentMuscleTone();
		float invH = 1.0f / h;
		Quaternionf prevConj = new Quaternionf();
		Quaternionf dq = new Quaternionf();
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			p.vel.set(p.pos).sub(p.prevPos).mul(invH);

			// Unilateral XPBD pop suppression: positional depenetration from floors or lower corpses
			// must never inject spurious upward launch velocity beyond the physical restitution cap.
			if (p.substepUpwardPushY > 1e-6f) {
				float floorBounce = (p.substepMaxFloorImpact > this.config.restitutionVelocityThreshold())
					? Math.min(0.85f, p.substepMaxFloorImpact * this.config.restitution())
					: 0.0f;
				float corpseBounce = (p.substepMaxCorpseImpact > 2.4f)
					? Math.min(0.45f, p.substepMaxCorpseImpact * 0.02f)
					: 0.0f;
				float maxAllowedVy = Math.max(p.predictedVelY, Math.max(floorBounce, corpseBounce));
				if (p.vel.y > maxAllowedVy) {
					float maxUndo = p.substepUpwardPushY * invH;
					p.vel.y -= Math.min(p.vel.y - maxAllowedVy, maxUndo);
				}
			}

			p.prevRot.conjugate(prevConj);
			p.rot.mul(prevConj, dq);
			if (dq.w < 0.0f) {
				dq.set(-dq.x, -dq.y, -dq.z, -dq.w);
			}
			float vLen = (float) Math.sqrt(dq.x * dq.x + dq.y * dq.y + dq.z * dq.z);
			if (vLen > 1e-6f) {
				float angle = 2.0f * (float) Math.atan2(vLen, Math.max(dq.w, 1e-6f));
				float scale = (angle * invH) / vLen;
				p.angVel.set(dq.x * scale, dq.y * scale, dq.z * scale);
			} else {
				p.angVel.zero();
			}
		}

		// Velocity-level joint angular damping
		for (int j = 0; j < this.joints.size(); j++) {
			this.joints.get(j).applyAngularDamping(h, muscleTone, this.config.jointAngularDamping());
		}

		// Heavy viscous damping while player drags a corpse so limbs swing heavily rather than flopping wildly
		if (this.grabConstraint != null) {
			float dragAngDamp = (float) Math.exp(-4.2f * h);
			float dragLinDamp = (float) Math.exp(-1.4f * h);
			this.grabConstraint.part.angVel.mul(dragAngDamp);
			this.grabConstraint.part.vel.mul(dragLinDamp);
			if (!this.joints.isEmpty()) {
				float bodyAngDamp = (float) Math.exp(-1.8f * h);
				for (int i = 0; i < this.parts.size(); i++) {
					RigidBodyPart p = this.parts.get(i);
					if (p != this.grabConstraint.part) {
						p.angVel.mul(bodyAngDamp);
					}
				}
			}
		}

		// Heavy wall-pin friction so pinned corpses dangle and settle naturally without propeller-spinning
		if (this.wallPin != null && this.wallPin.locked) {
			RigidBodyPart pp = this.wallPin.part;
			float shaftSpin = pp.angVel.dot(this.wallPin.arrowDirWorld);
			float twistDamp = 1.0f - (float) Math.exp(-14.0f * h);
			pp.angVel.fma(-shaftSpin * twistDamp, this.wallPin.arrowDirWorld);
			float pendDamp = (float) Math.exp(-7.5f * h);
			pp.angVel.mul(pendDamp);
			float pinLinDamp = (float) Math.exp(-14.0f * h);
			pp.vel.mul(pinLinDamp);
			// Gentle wall-drag damping on dangling limbs so the hanging ragdoll swings briefly then settles calmly
			float hangAngDamp = (float) Math.exp(-2.2f * h);
			for (int i = 0; i < this.parts.size(); i++) {
				RigidBodyPart p = this.parts.get(i);
				if (p != pp) {
					p.angVel.mul(hangAngDamp);
				}
			}
		}
	}

	void solveSubstepBlockVelocitiesAndRecordImpacts(float h) {
		this.contactSolver.solveContactVelocities(this.stepContacts, h, this.config);

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			float imp = part.lastImpactSpeed;
			if (imp > this.maxRecentImpactSpeed) {
				this.maxRecentImpactSpeed = imp;
			}
			if (this.collapsedSkeleton && imp > 0.72f) {
				if (this.boneImpactCooldowns.length < this.parts.size()) {
					this.boneImpactCooldowns = new float[this.parts.size()];
				}
				if (this.boneImpactCooldowns[i] <= 0.0f && this.pendingBoneImpacts.size() < 16) {
					this.boneImpactCooldowns[i] = 0.075f;
					this.pendingBoneImpacts.add(new BoneImpactEvent(part.index, part.role, new Vector3f(part.pos), imp));
				}
			}
			if (part == this.rootPart || part.role == RigidBodyPart.PartRole.CORE) {
				if (imp > this.maxCoreImpactSpeed) {
					this.maxCoreImpactSpeed = imp;
				}
			} else if (imp > this.maxLimbImpactSpeed) {
				this.maxLimbImpactSpeed = imp;
				this.maxLimbImpactPos.set(part.pos);
			}
		}
	}

	private void solveSelfCollisions(float dt) {
		int n = this.parts.size();
		Vector3f a0 = new Vector3f(), a1 = new Vector3f(), b0 = new Vector3f(), b1 = new Vector3f();
		Vector3f axisA = new Vector3f(), axisB = new Vector3f();
		Vector3f cA = new Vector3f(), cB = new Vector3f(), diff = new Vector3f();

		for (int i = 0; i < n; i++) {
			RigidBodyPart pa = this.parts.get(i);
			for (int j = i + 1; j < n; j++) {
				RigidBodyPart pb = this.parts.get(j);
				if (this.connectedPairs.contains(pairKey(pa.index, pb.index))) {
					continue;
				}
				// Skip pairs that are far apart
				float maxDist = pa.boundingRadius + pb.boundingRadius;
				if (pa.pos.distanceSquared(pb.pos) > maxDist * maxDist) {
					continue;
				}

				pa.rot.transform(pa.capsuleAxisLocal, axisA);
				pb.rot.transform(pb.capsuleAxisLocal, axisB);
				a0.set(pa.pos).fma(-pa.capsuleHalfLength, axisA);
				a1.set(pa.pos).fma(pa.capsuleHalfLength, axisA);
				b0.set(pb.pos).fma(-pb.capsuleHalfLength, axisB);
				b1.set(pb.pos).fma(pb.capsuleHalfLength, axisB);

				closestPointsOnSegments(a0, a1, b0, b1, cA, cB);
				diff.set(cB).sub(cA);
				float distSq = diff.lengthSquared();
				float minSep = pa.capsuleRadius + pb.capsuleRadius;
				if (distSq >= minSep * minSep || distSq < 1e-10f) {
					continue;
				}

				float dist = (float) Math.sqrt(distSq);
				float pen = (minSep - dist) * 0.5f;
				diff.div(dist);
				float invSum = pa.invMass + pb.invMass;
				if (invSum < 1e-8f) {
					continue;
				}
				float wA = pa.invMass / invSum;
				float wB = pb.invMass / invSum;
				pa.pos.fma(-pen * wA, diff);
				pb.pos.fma(pen * wB, diff);
			}
		}
	}

	void updateSleepState(float dt) {
		float maxLinSq = 0.0f;
		float maxAngSq = 0.0f;
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			maxLinSq = Math.max(maxLinSq, p.vel.lengthSquared());
			maxAngSq = Math.max(maxAngSq, p.angVel.lengthSquared());
		}

		if (this.activeStagger != null || this.grabConstraint != null
			|| (this.wallPin != null && !this.wallPin.locked)
			|| (this.spiderCurl != null && this.spiderCurl.elapsed < 1.55f && !this.inWaterThisStep)) {
			this.sleepTimerSeconds = 0.0f;
			return;
		}
		if (this.inWaterThisStep && this.waterBuoyancyScale > 1.05f) {
			// Keep floating bodies gently bobbing & responsive to arriving currents instead of freezing
			this.sleepTimerSeconds = 0.0f;
			return;
		}
		if (this.inLavaThisStep && maxLinSq > 0.03f * 0.03f) {
			// Keep corpses slowly sinking through thick molten lava until resting solidly on the bottom
			this.sleepTimerSeconds = 0.0f;
			return;
		}
		float linThresh = this.config.sleepLinearThreshold();
		float angThresh = this.config.sleepAngularThreshold();
		if (maxLinSq < linThresh * linThresh && maxAngSq < angThresh * angThresh && this.ageSeconds > 0.6f) {
			this.sleepTimerSeconds += dt;
			if (this.sleepTimerSeconds >= this.config.sleepDelaySeconds()) {
				this.sleeping = true;
				collectSupportingFloorBoxes(this.sleepSupportBoxes);
				this.hadWorldSupportAtSleep = !this.sleepSupportBoxes.isEmpty();
				for (int i = 0; i < this.parts.size(); i++) {
					RigidBodyPart p = this.parts.get(i);
					p.vel.zero();
					p.angVel.zero();
					p.sleeping = true;
				}
			}
		} else {
			this.sleepTimerSeconds = 0.0f;
		}
	}

	private static long pairKey(int a, int b) {
		int lo = Math.min(a, b);
		int hi = Math.max(a, b);
		return (((long) lo) << 32) | (hi & 0xffffffffL);
	}

	private static void closestPointsOnSegments(
		Vector3f p1, Vector3f q1, Vector3f p2, Vector3f q2, Vector3f outC1, Vector3f outC2
	) {
		Vector3f d1 = new Vector3f(q1).sub(p1);
		Vector3f d2 = new Vector3f(q2).sub(p2);
		Vector3f r = new Vector3f(p1).sub(p2);
		float a = d1.dot(d1);
		float e = d2.dot(d2);
		float f = d2.dot(r);

		float s, t;
		if (a <= 1e-6f && e <= 1e-6f) {
			outC1.set(p1);
			outC2.set(p2);
			return;
		}
		if (a <= 1e-6f) {
			s = 0.0f;
			t = Math.max(0.0f, Math.min(1.0f, f / e));
		} else {
			float c = d1.dot(r);
			if (e <= 1e-6f) {
				t = 0.0f;
				s = Math.max(0.0f, Math.min(1.0f, -c / a));
			} else {
				float b = d1.dot(d2);
				float denom = a * e - b * b;
				s = denom != 0.0f ? Math.max(0.0f, Math.min(1.0f, (b * f - c * e) / denom)) : 0.0f;
				t = (b * s + f) / e;
				if (t < 0.0f) {
					t = 0.0f;
					s = Math.max(0.0f, Math.min(1.0f, -c / a));
				} else if (t > 1.0f) {
					t = 1.0f;
					s = Math.max(0.0f, Math.min(1.0f, (b - c) / a));
				}
			}
		}

		outC1.set(p1).fma(s, d1);
		outC2.set(p2).fma(t, d2);
	}
}
