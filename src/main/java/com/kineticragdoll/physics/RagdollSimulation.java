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
	/**
	 * Direct pelvic/limb pair spread limiter preventing ugly lateral or scissor splits
	 * while leaving natural open stances and symmetric hip flexion completely free.
	 */
	public static final class LimbSpreadConstraint {
		public final RigidBodyPart partA;
		public final RigidBodyPart partB;
		public final RigidBodyPart parentBody;
		public final Vector3f axisLocalA = new Vector3f();
		public final Vector3f axisLocalB = new Vector3f();
		public final Vector3f fallbackAxisLocalParent = new Vector3f(1.0f, 0.0f, 0.0f);
		public final float maxAngleRad;

		private final Vector3f dA = new Vector3f();
		private final Vector3f dB = new Vector3f();
		private final Vector3f n = new Vector3f();
		private final Vector3f tmpA = new Vector3f();
		private final Vector3f tmpB = new Vector3f();
		private final Matrix3f invIA = new Matrix3f();
		private final Matrix3f invIB = new Matrix3f();

		public LimbSpreadConstraint(
			RigidBodyPart partA,
			RigidBodyPart partB,
			RigidBodyPart parentBody,
			Quaternionf neutralRotA,
			Quaternionf neutralRotB,
			Quaternionf neutralParentRot,
			Vector3f neutralAxisWorld,
			float maxAngleRad
		) {
			this.partA = partA;
			this.partB = partB;
			this.parentBody = parentBody;
			Vector3f axisW = new Vector3f(neutralAxisWorld);
			if (axisW.lengthSquared() < 1e-6f) {
				axisW.set(0.0f, -1.0f, 0.0f);
			} else {
				axisW.normalize();
			}
			(neutralRotA != null ? neutralRotA : partA.rot).transformInverse(axisW, this.axisLocalA).normalize();
			(neutralRotB != null ? neutralRotB : partB.rot).transformInverse(axisW, this.axisLocalB).normalize();
			(neutralParentRot != null ? neutralParentRot : parentBody.rot).transformInverse(new Vector3f(1.0f, 0.0f, 0.0f), this.fallbackAxisLocalParent).normalize();
			this.maxAngleRad = Math.max(0.15f, maxAngleRad);
		}

		public void solve(float dt) {
			this.partA.rot.transform(this.axisLocalA, this.dA).normalize();
			this.partB.rot.transform(this.axisLocalB, this.dB).normalize();
			float dot = Math.max(-1.0f, Math.min(1.0f, this.dA.dot(this.dB)));
			float angle = (float) Math.acos(dot);
			float excess = angle - this.maxAngleRad;
			if (excess <= 1e-4f) {
				return;
			}

			this.n.set(this.dA).cross(this.dB);
			float nLenSq = this.n.lengthSquared();
			if (nLenSq < 1e-7f) {
				this.parentBody.rot.transform(this.fallbackAxisLocalParent, this.n);
				nLenSq = this.n.lengthSquared();
			}
			if (nLenSq < 1e-7f) {
				return;
			}
			this.n.div((float) Math.sqrt(nLenSq));

			this.partA.computeWorldInvInertia(this.invIA);
			this.partB.computeWorldInvInertia(this.invIB);
			this.invIA.transform(this.n, this.tmpA);
			this.invIB.transform(this.n, this.tmpB);

			float wA = this.n.dot(this.tmpA);
			float wB = this.n.dot(this.tmpB);
			// Gentler than floor contact compliance (~1.0e-6) so spread limiting never rams legs through blocks
			float alpha = 2.2e-6f / (dt * dt);
			float denom = wA + wB + alpha;
			if (denom < 1e-9f) {
				return;
			}

			float lambda = Math.min(excess / denom, (excess * 0.60f) / Math.max(wA + wB, 1e-6f));
			this.partA.applyWorldRotationDelta(lambda * this.tmpA.x, lambda * this.tmpA.y, lambda * this.tmpA.z);
			this.partB.applyWorldRotationDelta(-lambda * this.tmpB.x, -lambda * this.tmpB.y, -lambda * this.tmpB.z);
		}
	}

	private final List<RigidBodyPart> parts = new ArrayList<>();
	private final List<RagdollJoint> joints = new ArrayList<>();
	private final List<LimbSpreadConstraint> spreadConstraints = new ArrayList<>();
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
	private float waterBuoyancyScale = 1.85f;
	private boolean inWaterThisStep;
	private float maxWaterSplashSpeed;
	private final Vector3f maxWaterSplashPos = new Vector3f();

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

	public void addLimbSpreadConstraint(LimbSpreadConstraint constraint) {
		this.spreadConstraints.add(constraint);
		// Coupled limbs (e.g. left_leg & right_leg) must not fight self-collision when dying mid-stride
		this.connectedPairs.add(pairKey(constraint.partA.index, constraint.partB.index));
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

	/**
	 * Applies a Source-style localized impact impulse with real lever-arm torque (r x J).
	 * Hitting the head snaps the head & upper torso back; hitting legs sweeps legs out.
	 * {@code maxAngSpeedDelta} caps per-part angular velocity jump to prevent cartoon backflips
	 * on heavy melee/arrow kills while keeping explosions unrestricted.
	 */
	public void applyImpulseAtPoint(Vector3f worldPoint, Vector3f impulse, float spreadRadius, float maxAngSpeedDelta) {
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
				w += 0.16f; // Torso baseline transfer; backflips prevented by maxAngSpeedDelta & grounded velocity caps
			}
			weights[i] = w;
			weightSum += w;
		}
		if (weightSum < 1e-5f) {
			weightSum = 1.0f;
		}

		float maxLever = Float.isFinite(maxAngSpeedDelta) ? 0.48f : 0.65f;
		Vector3f prevAng = new Vector3f();
		Vector3f deltaAng = new Vector3f();

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			float share = weights[i] / weightSum;
			if (share < 0.01f) {
				continue;
			}
			Vector3f localImp = new Vector3f(impulse).mul(share);
			Vector3f r = new Vector3f(worldPoint).sub(part.pos);
			float rLen = r.length();
			if (rLen > maxLever) {
				r.mul(maxLever / rLen);
			}
			part.computeWorldInvInertia(this.tmpInvI);
			prevAng.set(part.angVel);
			part.applyImpulseAtOffset(localImp, r, this.tmpInvI);
			if (Float.isFinite(maxAngSpeedDelta)) {
				deltaAng.set(part.angVel).sub(prevAng);
				float dLenSq = deltaAng.lengthSquared();
				if (dLenSq > maxAngSpeedDelta * maxAngSpeedDelta) {
					deltaAng.mul(maxAngSpeedDelta / (float) Math.sqrt(dLenSq));
					part.angVel.set(prevAng).add(deltaAng);
				}
			}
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
					float flare = (joint.child.name.contains("left") ? -1.0f : 1.0f) * (0.35f + 0.20f * rng.nextFloat());
					joint.reflexBias.rotateXYZ(-0.35f, 0.0f, flare);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					joint.reflexBias.rotateXYZ(-0.26f, 0.0f, (rng.nextFloat() - 0.5f) * 0.04f);
				}
				continue;
			}

			if (hitHeightRatio > 0.72f) {
				// Headshot: head snaps away from blow, arms flare defensively, knees/hips buckle asymmetrically
				if (role == RigidBodyPart.PartRole.HEAD) {
					float pitch = forwardDot >= 0.0f ? -0.42f : 0.42f;
					joint.reflexBias.rotateXYZ(pitch, sideSign * 0.18f, sideSign * 0.14f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.45f, 0.0f, sign * 0.34f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					boolean isLeft = joint.child.name.contains("left");
					boolean leadLeg = (sideSign > 0.0f) == isLeft;
					float legPitch = leadLeg ? (-0.32f - 0.10f * rng.nextFloat()) : (-0.16f - 0.08f * rng.nextFloat());
					joint.reflexBias.rotateXYZ(legPitch, 0.0f, sideSign * 0.03f);
				}
			} else if (hitHeightRatio >= 0.38f) {
				// Body / chest shot: hunch forward toward impact, arms curl inward slightly, asymmetric leg give
				if (role == RigidBodyPart.PartRole.HEAD) {
					joint.reflexBias.rotateXYZ(0.35f, sideSign * 0.15f, 0.0f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.55f, sign * 0.28f, -sign * 0.15f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					boolean isLeft = joint.child.name.contains("left");
					boolean leadLeg = (sideSign > 0.0f) == isLeft;
					float legPitch = leadLeg ? (-0.34f - 0.10f * rng.nextFloat()) : (-0.14f - 0.08f * rng.nextFloat());
					joint.reflexBias.rotateXYZ(legPitch, 0.0f, 0.03f * (rng.nextFloat() - 0.5f));
				}
			} else {
				// Low hit / slump: head droops, legs buckle asymmetrically
				if (role == RigidBodyPart.PartRole.HEAD) {
					joint.reflexBias.rotateXYZ(0.42f, 0.0f, sideSign * 0.20f);
				} else if (role == RigidBodyPart.PartRole.LEG) {
					boolean isLeft = joint.child.name.contains("left");
					boolean leadLeg = (sideSign > 0.0f) == isLeft;
					float legPitch = leadLeg ? (-0.42f - 0.10f * rng.nextFloat()) : (-0.22f - 0.08f * rng.nextFloat());
					joint.reflexBias.rotateXYZ(legPitch, 0.0f, sideSign * 0.03f);
				} else if (role == RigidBodyPart.PartRole.ARM) {
					float sign = joint.child.name.contains("left") ? -1.0f : 1.0f;
					joint.reflexBias.rotateXYZ(-0.20f, 0.0f, sign * 0.18f);
				}
			}
		}
	}

	public float getCurrentMuscleTone() {
		if (this.config.euphoriaDuration() <= 1e-4f || this.ageSeconds >= this.config.euphoriaDuration() * 2.5f) {
			return 0.0f;
		}
		float tau = this.config.euphoriaDuration() * 0.5f;
		return this.config.initialMuscleTone() * (float) Math.exp(-this.ageSeconds / Math.max(tau, 0.05f));
	}

	void advanceAge(float dt) {
		this.ageSeconds += dt;
	}

	void collectNearbyBlockColliders(WorldCollider collider, float dt) {
		if (this.parts.isEmpty()) {
			return;
		}
		float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			if (!Float.isFinite(p.pos.x) || !Float.isFinite(p.pos.y) || !Float.isFinite(p.pos.z)) {
				continue;
			}
			float speed = p.vel.length();
			float stepTravel = Float.isFinite(speed) ? Math.min(8.0f, speed * dt) : 0.0f;
			float pad = p.boundingRadius + 0.35f + stepTravel;
			minX = Math.min(minX, p.pos.x - pad);
			minY = Math.min(minY, p.pos.y - pad - 0.15f);
			minZ = Math.min(minZ, p.pos.z - pad);
			maxX = Math.max(maxX, p.pos.x + pad);
			maxY = Math.max(maxY, p.pos.y + pad);
			maxZ = Math.max(maxZ, p.pos.z + pad);
		}
		this.cachedColliders.clear();
		if (Float.isFinite(minX) && Float.isFinite(maxX) && minX <= maxX) {
			collider.collectBlockColliders(minX, minY, minZ, maxX, maxY, maxZ, this.cachedColliders);
		}
	}

	boolean isSupportedByWorld(WorldCollider collider) {
		return isStillSupported(collider);
	}

	boolean hadWorldSupportAtSleep() {
		return this.hadWorldSupportAtSleep;
	}

	boolean hasWorldSupportVanished(WorldCollider collider) {
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			WorldCollider.FluidSample fluid = collider.sampleFluid(p.pos.x, p.pos.y, p.pos.z);
			if (fluid.submergedFactor() > 0.15f) {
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

	public void step(float frameDtSeconds, WorldCollider collider) {
		if (this.parts.isEmpty() || frameDtSeconds <= 0.0f) {
			return;
		}

		float clampedDt = Math.min(frameDtSeconds, 0.05f);
		advanceAge(clampedDt);
		collectNearbyBlockColliders(collider, clampedDt);

		// Wake sleeping ragdoll if any supporting block vanished or fluid arrived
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

	private boolean isStillSupported(WorldCollider collider) {
		if (hasWorldSupportVanished(collider)) {
			return false;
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

		// 1. Integrate forces & predict positions/orientations
		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart p = this.parts.get(i);
			p.lastImpactSpeed = 0.0f;
			p.prevPos.set(p.pos);
			p.prevRot.set(p.rot);

			p.vel.y += this.config.gravity() * h;

			float subHalf = Math.max(0.16f, p.boundingRadius * 0.55f);
			WorldCollider.FluidSample fluid = collider.sampleFluid(p.pos.x, p.pos.y, p.pos.z, subHalf);
			boolean nowInWater = fluid.submergedFactor() > 0.12f && !fluid.isLava();
			if (!p.wasInWater && nowInWater) {
				float entrySpeed = Math.abs(p.vel.y) + p.vel.length() * 0.25f;
				if (entrySpeed > this.maxWaterSplashSpeed) {
					this.maxWaterSplashSpeed = entrySpeed;
					this.maxWaterSplashPos.set(p.pos);
				}
			}
			p.wasInWater = nowInWater;
			p.inWater = fluid.submergedFactor() > 0.05f;

			if (fluid.submergedFactor() > 0.0f) {
				this.inWaterThisStep = true;
				float sub = fluid.submergedFactor();
				boolean lava = fluid.isLava();
				float buoy = lava ? 0.85f : this.waterBuoyancyScale;
				// Archimedian buoyancy: equilibrium sits cleanly at ~54% submerged right at the waterline
				p.vel.y += (-this.config.gravity() * buoy) * sub * h;

				// Surface wave bobbing and gentle rolling motion for buoyant bodies in water
				if (!lava && this.waterBuoyancyScale > 1.05f && sub > 0.10f && sub < 0.96f) {
					float wave = (float) Math.sin(this.ageSeconds * 2.8f + p.index * 1.35f);
					p.vel.y += wave * 1.75f * h;
					p.angVel.x += (float) Math.cos(this.ageSeconds * 2.1f + p.index) * 0.30f * h;
					p.angVel.z += (float) Math.sin(this.ageSeconds * 1.7f + p.index * 0.9f) * 0.30f * h;
				}

				// Water current advection & vertical damping (prevents surface bouncing while letting currents carry bodies)
				p.vel.x += (fluid.flowX() * 14.0f) * sub * h;
				p.vel.y += (fluid.flowY() * 14.0f) * sub * h;
				p.vel.z += (fluid.flowZ() * 14.0f) * sub * h;
				float horizDamp = (float) Math.exp(-(lava ? 8.0f : 2.8f) * sub * h);
				float vertDamp = (float) Math.exp(-(lava ? 8.5f : 5.4f) * sub * h);
				float angFluidDamp = (float) Math.exp(-(lava ? 8.5f : 4.6f) * sub * h);
				p.vel.x *= horizDamp;
				p.vel.y *= vertDamp;
				p.vel.z *= horizDamp;
				p.angVel.mul(angFluidDamp);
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

			p.pos.fma(h, p.vel);
			p.applyWorldRotationDelta(p.angVel.x * h, p.angVel.y * h, p.angVel.z * h);
		}
	}

	void solveSubstepLocalConstraints(float h) {
		float muscleTone = getCurrentMuscleTone();
		solveSelfCollisions(h);
		for (int s = 0; s < this.spreadConstraints.size(); s++) {
			this.spreadConstraints.get(s).solve(h);
		}
		for (int j = 0; j < this.joints.size(); j++) {
			this.joints.get(j).solvePositionAndAngles(h, muscleTone, this.config.residualJointStiffness());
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
	}

	void solveSubstepBlockVelocitiesAndRecordImpacts(float h) {
		this.contactSolver.solveContactVelocities(this.stepContacts, h, this.config);

		for (int i = 0; i < this.parts.size(); i++) {
			RigidBodyPart part = this.parts.get(i);
			float imp = part.lastImpactSpeed;
			if (imp > this.maxRecentImpactSpeed) {
				this.maxRecentImpactSpeed = imp;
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

		if (this.inWaterThisStep && this.waterBuoyancyScale > 1.05f) {
			// Keep floating bodies gently bobbing & responsive to arriving currents instead of freezing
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
