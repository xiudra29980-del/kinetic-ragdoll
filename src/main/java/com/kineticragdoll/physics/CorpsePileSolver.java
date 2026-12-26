package com.kineticragdoll.physics;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Resolves inter-corpse OBB-vs-OBB stacking collisions and lockstep XPBD substeps
 * across active ragdoll simulations so corpses pile naturally instead of clipping through each other.
 */
public final class CorpsePileSolver {
	private record Aabb(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		boolean intersects(Aabb o, float pad) {
			return this.maxX + pad > o.minX && this.minX - pad < o.maxX
				&& this.maxY + pad > o.minY && this.minY - pad < o.maxY
				&& this.maxZ + pad > o.minZ && this.minZ - pad < o.maxZ;
		}
	}

	private record ActivePair(RagdollSimulation simA, RagdollSimulation simB) {
	}

	private record CorpseContact(
		RigidBodyPart partA,
		RigidBodyPart partB,
		Vector3f pointWorld,
		Vector3f normalAB,
		float preNormalSpeedA,
		float preNormalSpeedB,
		float normalLambda,
		boolean sleepingA,
		boolean sleepingB
	) {
	}

	private static final class SatResult {
		final Vector3f normalAB = new Vector3f();
		float depth;
		boolean edgeAxis;
		int axisIndex;
	}

	private static final int[][] BOX_CORNER_SIGNS = {
		{-1, -1, -1}, {1, -1, -1}, {-1, 1, -1}, {1, 1, -1},
		{-1, -1, 1}, {1, -1, 1}, {-1, 1, 1}, {1, 1, 1}
	};

	private final List<Aabb> simBounds = new ArrayList<>();
	private final List<ActivePair> activePairs = new ArrayList<>();
	private final List<CorpseContact> stepContacts = new ArrayList<>(64);
	private final List<Vector3f> contactPoints = new ArrayList<>(12);
	private final List<Float> contactDepths = new ArrayList<>(12);
	private final SatResult sat = new SatResult();

	private final Matrix3f matA = new Matrix3f();
	private final Matrix3f matB = new Matrix3f();
	private final Matrix3f invIA = new Matrix3f();
	private final Matrix3f invIB = new Matrix3f();
	private final Vector3f[] axesA = { new Vector3f(), new Vector3f(), new Vector3f() };
	private final Vector3f[] axesB = { new Vector3f(), new Vector3f(), new Vector3f() };
	private final Vector3f tmpVec = new Vector3f();
	private final Vector3f rA = new Vector3f();
	private final Vector3f rB = new Vector3f();
	private final Vector3f cA = new Vector3f();
	private final Vector3f cB = new Vector3f();
	private final Vector3f tA = new Vector3f();
	private final Vector3f tB = new Vector3f();
	private final Vector3f localPtA = new Vector3f();
	private final Vector3f localPtB = new Vector3f();
	private final Vector3f startPosA = new Vector3f();
	private final Vector3f startPosB = new Vector3f();
	private final Quaternionf startRotInvA = new Quaternionf();
	private final Quaternionf startRotInvB = new Quaternionf();

	private float accumulator;

	public void clear() {
		this.accumulator = 0.0f;
	}

	/**
	 * Advances all active ragdoll simulations together in lockstep fixed substeps,
	 * resolving OBB-OBB corpse stacking alongside block world collisions.
	 */
	public void stepWorld(List<RagdollSimulation> sims, float frameDtSeconds, WorldCollider collider) {
		if (sims.isEmpty() || frameDtSeconds <= 0.0f) {
			return;
		}
		if (sims.size() == 1) {
			sims.get(0).step(frameDtSeconds, collider);
			this.accumulator = 0.0f;
			return;
		}

		float clampedDt = Math.min(frameDtSeconds, 0.05f);
		PhysicsConfig refCfg = sims.get(0).getConfig();
		float h = refCfg.substepDt();
		int n = sims.size();

		this.simBounds.clear();
		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			sim.advanceAge(clampedDt);
			sim.collectNearbyBlockColliders(collider, clampedDt);
			this.simBounds.add(computeBounds(sim));
		}

		// Wake any sleeping corpse whose partial floor support vanished OR whose corpse-pile support vanished
		boolean[] wokeFromSupportLoss = new boolean[n];
		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				continue;
			}
			if (sim.hasWorldSupportVanished(collider)
				|| (!sim.isSupportedByWorld(collider) && !isSupportedBySleepingCorpse(i, sims, this.simBounds))) {
				sim.wakeUp();
				wokeFromSupportLoss[i] = true;
			}
		}
		// Propagate support-loss wakeups strictly upward so resting bottom corpses are never woken by upper ones
		for (int pass = 0; pass < 3; pass++) {
			boolean anyWoken = false;
			for (int i = 0; i < n; i++) {
				RagdollSimulation upper = sims.get(i);
				if (!upper.isSleeping()) {
					continue;
				}
				Aabb bu = this.simBounds.get(i);
				for (int j = 0; j < n; j++) {
					if (i == j || !wokeFromSupportLoss[j]) {
						continue;
					}
					Aabb bl = this.simBounds.get(j);
					boolean xzOverlap = bu.maxX + 0.06f > bl.minX && bu.minX - 0.06f < bl.maxX
						&& bu.maxZ + 0.06f > bl.minZ && bu.minZ - 0.06f < bl.maxZ;
					if (xzOverlap && bu.minY >= bl.minY + 0.04f && bu.minY <= bl.maxY + 0.14f) {
						upper.wakeUp();
						wokeFromSupportLoss[i] = true;
						anyWoken = true;
						break;
					}
				}
			}
			if (!anyWoken) {
				break;
			}
		}

		// Build broadphase list of potentially interacting corpse pairs where at least one is awake
		this.activePairs.clear();
		for (int i = 0; i < n; i++) {
			RagdollSimulation simA = sims.get(i);
			Aabb bA = this.simBounds.get(i);
			for (int j = i + 1; j < n; j++) {
				RagdollSimulation simB = sims.get(j);
				if (simA.isSleeping() && simB.isSleeping()) {
					continue;
				}
				if (bA.intersects(this.simBounds.get(j), 0.14f)) {
					this.activePairs.add(new ActivePair(simA, simB));
				}
			}
		}

		this.accumulator += clampedDt;
		int maxSubsteps = Math.max(1, refCfg.maxSubstepsPerFrame());
		int substeps = 0;
		while (this.accumulator >= h && substeps < maxSubsteps) {
			this.accumulator -= h;
			stepLockstepSubstep(sims, h, collider, refCfg.solverIterations());
			substeps++;
		}
		if (this.accumulator > h * 2.0f) {
			this.accumulator = 0.0f;
		}

		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				sim.updateSleepState(clampedDt);
			}
		}
	}

	private void stepLockstepSubstep(List<RagdollSimulation> sims, float h, WorldCollider collider, int iters) {
		int n = sims.size();
		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				sim.prepareSubstepPredict(h, collider);
			} else {
				sim.clearSubstepImpactFlags();
			}
		}

		this.stepContacts.clear();
		for (int iter = 0; iter < iters; iter++) {
			boolean record = (iter == 0);
			for (int i = 0; i < n; i++) {
				RagdollSimulation sim = sims.get(i);
				if (!sim.isSleeping()) {
					sim.solveSubstepLocalConstraints(h);
				}
			}
			for (int i = 0; i < n; i++) {
				RagdollSimulation sim = sims.get(i);
				if (!sim.isSleeping()) {
					sim.solveSubstepBlockContacts(h, record);
				}
			}
			for (int p = 0; p < this.activePairs.size(); p++) {
				ActivePair pair = this.activePairs.get(p);
				if (pair.simA.isSleeping() && pair.simB.isSleeping()) {
					continue;
				}
				solveCorpsePair(pair.simA, pair.simB, h, record);
			}
		}
		// Final world floor projection prevents lower stacked corpses from ever dipping below solid blocks
		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				sim.solveSubstepBlockContacts(h, false);
			}
		}

		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				sim.deriveSubstepVelocitiesAndDamping(h);
			}
		}
		solveCorpseContactVelocities(h);
		for (int i = 0; i < n; i++) {
			RagdollSimulation sim = sims.get(i);
			if (!sim.isSleeping()) {
				sim.solveSubstepBlockVelocitiesAndRecordImpacts(h);
			}
		}
	}

	private void solveCorpsePair(RagdollSimulation simA, RagdollSimulation simB, float dt, boolean record) {
		List<RigidBodyPart> partsA = simA.getParts();
		List<RigidBodyPart> partsB = simB.getParts();
		boolean sleepA = simA.isSleeping();
		boolean sleepB = simB.isSleeping();

		for (int i = 0; i < partsA.size(); i++) {
			RigidBodyPart a = partsA.get(i);
			for (int j = 0; j < partsB.size(); j++) {
				RigidBodyPart b = partsB.get(j);
				float maxDist = a.boundingRadius + b.boundingRadius + 0.03f;
				if (a.pos.distanceSquared(b.pos) > maxDist * maxDist) {
					continue;
				}
				if (!testSatObbObb(a, b, this.sat)) {
					continue;
				}

				buildContactManifold(a, b, this.sat);
				if (this.contactPoints.isEmpty()) {
					continue;
				}

				// Wake sleeping partner only on meaningful impact or deep overlap so resting piles stay calm
				if (sleepA && !sleepB && shouldWakePartner(b, a, this.sat.normalAB, this.sat.depth)) {
					simA.wakeUp();
					sleepA = false;
				} else if (sleepB && !sleepA && shouldWakePartner(a, b, this.sat.normalAB, this.sat.depth)) {
					simB.wakeUp();
					sleepB = false;
				}

				float invMassScaleA = sleepA ? 0.0f : 1.0f;
				float invMassScaleB = sleepB ? 0.0f : 1.0f;
				// Shock propagation: lower supporting body resists vertical push so stacked piles settle without floor-bounce pumping
				if (!sleepA && !sleepB) {
					if (this.sat.normalAB.y > 0.35f) {
						invMassScaleA = 0.12f;
					} else if (this.sat.normalAB.y < -0.35f) {
						invMassScaleB = 0.12f;
					}
				}
				if (invMassScaleA == 0.0f && invMassScaleB == 0.0f) {
					continue;
				}

				this.startPosA.set(a.pos);
				this.startPosB.set(b.pos);
				this.startRotInvA.set(a.rot).conjugate();
				this.startRotInvB.set(b.rot).conjugate();

				int count = Math.min(4, this.contactPoints.size());
				for (int c = 0; c < count; c++) {
					Vector3f pt = this.contactPoints.get(c);
					float depth0 = this.contactDepths.get(c);

					// Recompute remaining penetration from prior corner resolutions in this cluster
					this.tmpVec.set(pt).sub(this.startPosA);
					this.startRotInvA.transform(this.tmpVec, this.localPtA);
					this.tmpVec.set(pt).sub(this.startPosB);
					this.startRotInvB.transform(this.tmpVec, this.localPtB);

					Vector3f curA = a.rot.transform(this.localPtA, new Vector3f()).add(a.pos);
					Vector3f curB = b.rot.transform(this.localPtB, new Vector3f()).add(b.pos);
					float movedApart = (curB.x - curA.x) * this.sat.normalAB.x
						+ (curB.y - curA.y) * this.sat.normalAB.y
						+ (curB.z - curA.z) * this.sat.normalAB.z;
					float depth = depth0 - movedApart;
					if (depth <= 1e-5f) {
						continue;
					}

					this.rA.set(curA).sub(a.pos);
					this.rB.set(curB).sub(b.pos);

					float preA = 0.0f;
					float preB = 0.0f;
					if (record || Math.abs(this.sat.normalAB.y) > 0.35f) {
						this.tmpVec.set(a.angVel).cross(this.rA).add(a.vel);
						preA = this.tmpVec.dot(this.sat.normalAB);
						this.tmpVec.set(b.angVel).cross(this.rB).add(b.vel);
						preB = this.tmpVec.dot(this.sat.normalAB);
					}

					float wA = 0.0f;
					if (invMassScaleA > 0.0f) {
						a.computeWorldInvInertia(this.invIA);
						this.cA.set(this.rA).cross(this.sat.normalAB);
						this.invIA.transform(this.cA, this.tA);
						wA = (a.invMass + this.cA.dot(this.tA)) * invMassScaleA;
					}
					float wB = 0.0f;
					if (invMassScaleB > 0.0f) {
						b.computeWorldInvInertia(this.invIB);
						this.cB.set(this.rB).cross(this.sat.normalAB);
						this.invIB.transform(this.cB, this.tB);
						wB = (b.invMass + this.cB.dot(this.tB)) * invMassScaleB;
					}

					float alpha = 1.5e-6f / (dt * dt);
					float denom = wA + wB + alpha;
					if (denom < 1e-9f) {
						continue;
					}
					float lambda = Math.min(depth, 0.06f) / denom;
					float relImpact = -(preB - preA);

					if (invMassScaleA > 0.0f) {
						float lA = lambda * invMassScaleA;
						a.pos.fma(-lA * a.invMass, this.sat.normalAB);
						a.applyWorldRotationDelta(-lA * this.tA.x, -lA * this.tA.y, -lA * this.tA.z);
						if (this.sat.normalAB.y < -0.35f) {
							float pushY = -lA * a.invMass * this.sat.normalAB.y;
							if (pushY > 0.0f) {
								a.substepUpwardPushY += pushY;
							}
							if (relImpact > a.substepMaxCorpseImpact) {
								a.substepMaxCorpseImpact = relImpact;
							}
						}
					}
					if (invMassScaleB > 0.0f) {
						float lB = lambda * invMassScaleB;
						b.pos.fma(lB * b.invMass, this.sat.normalAB);
						b.applyWorldRotationDelta(lB * this.tB.x, lB * this.tB.y, lB * this.tB.z);
						if (this.sat.normalAB.y > 0.35f) {
							float pushY = lB * b.invMass * this.sat.normalAB.y;
							if (pushY > 0.0f) {
								b.substepUpwardPushY += pushY;
							}
							if (relImpact > b.substepMaxCorpseImpact) {
								b.substepMaxCorpseImpact = relImpact;
							}
						}
					}

					if (record) {
						this.stepContacts.add(new CorpseContact(
							a, b, new Vector3f(pt), new Vector3f(this.sat.normalAB),
							preA, preB, lambda, sleepA, sleepB
						));
					}
				}
			}
		}
	}

	private void solveCorpseContactVelocities(float dt) {
		for (int i = 0; i < this.stepContacts.size(); i++) {
			CorpseContact cp = this.stepContacts.get(i);
			RigidBodyPart a = cp.partA;
			RigidBodyPart b = cp.partB;
			boolean mobA = !cp.sleepingA;
			boolean mobB = !cp.sleepingB;
			if (!mobA && !mobB) {
				continue;
			}

			this.rA.set(cp.pointWorld).sub(a.pos);
			this.rB.set(cp.pointWorld).sub(b.pos);
			Vector3f vA = mobA ? new Vector3f(a.angVel).cross(this.rA).add(a.vel) : new Vector3f();
			Vector3f vB = mobB ? new Vector3f(b.angVel).cross(this.rB).add(b.vel) : new Vector3f();
			Vector3f relVel = vB.sub(vA);

			float impactSpeed = -(cp.preNormalSpeedB - cp.preNormalSpeedA);
			if (impactSpeed > 0.0f) {
				if (mobA && impactSpeed > a.lastImpactSpeed) {
					a.lastImpactSpeed = impactSpeed;
				}
				if (mobB && impactSpeed > b.lastImpactSpeed) {
					b.lastImpactSpeed = impactSpeed;
				}
			}

			if (mobA) {
				a.computeWorldInvInertia(this.invIA);
			}
			if (mobB) {
				b.computeWorldInvInertia(this.invIB);
			}

			// 1. Inelastic normal contact damping: cancel downward approach at rest and heavy bounce only above threshold
			float vn = relVel.dot(cp.normalAB);
			if (vn < 0.0f) {
				float desiredVn = impactSpeed > 2.4f ? Math.min(0.45f, impactSpeed * 0.02f) : 0.0f;
				float deltaVn = desiredVn - vn;
				if (deltaVn > 0.0f) {
					float w = generalizedInvMass(a, this.rA, cp.normalAB, mobA, this.invIA, this.cA, this.tA)
						+ generalizedInvMass(b, this.rB, cp.normalAB, mobB, this.invIB, this.cB, this.tB);
					if (w > 1e-8f) {
						Vector3f jn = new Vector3f(cp.normalAB).mul(deltaVn / w);
						if (mobA) {
							a.applyImpulseAtOffset(new Vector3f(jn).negate(), this.rA, this.invIA);
						}
						if (mobB) {
							b.applyImpulseAtOffset(jn, this.rB, this.invIB);
						}
					}
				}
			}

			// 2. High cloth/armor inter-corpse Coulomb friction + static stiction
			if (mobA) {
				vA.set(a.angVel).cross(this.rA).add(a.vel);
			} else {
				vA.zero();
			}
			if (mobB) {
				vB.set(b.angVel).cross(this.rB).add(b.vel);
			} else {
				vB.zero();
			}
			relVel.set(vB).sub(vA);
			vn = relVel.dot(cp.normalAB);
			Vector3f vt = new Vector3f(relVel).fma(-vn, cp.normalAB);
			float vtLen = vt.length();
			if (vtLen > 1e-5f) {
				Vector3f tDir = new Vector3f(vt).div(vtLen);
				float wt = generalizedInvMass(a, this.rA, tDir, mobA, this.invIA, this.cA, this.tA)
					+ generalizedInvMass(b, this.rB, tDir, mobB, this.invIB, this.cB, this.tB);
				if (wt > 1e-8f) {
					float minMass = Math.min(a.mass, b.mass);
					float normalImp = Math.max(cp.normalLambda / dt, minMass * 12.0f * dt);
					float mu = vtLen < 0.35f ? 1.25f : 0.92f;
					float jFriction = Math.min(vtLen / wt, mu * normalImp);
					Vector3f imp = new Vector3f(tDir).mul(jFriction);
					if (mobB) {
						b.applyImpulseAtOffset(new Vector3f(imp).negate(), this.rB, this.invIB);
					}
					if (mobA) {
						a.applyImpulseAtOffset(imp, this.rA, this.invIA);
					}
				}
			}

			float angDamp = 1.0f - Math.min(0.55f, 16.0f * dt);
			if (mobA) {
				a.angVel.mul(angDamp);
			}
			if (mobB) {
				b.angVel.mul(angDamp);
			}
		}
	}

	private static float generalizedInvMass(
		RigidBodyPart part,
		Vector3f r,
		Vector3f dir,
		boolean mobile,
		Matrix3f invI,
		Vector3f c,
		Vector3f tmp
	) {
		if (!mobile) {
			return 0.0f;
		}
		c.set(r).cross(dir);
		invI.transform(c, tmp);
		return part.invMass + c.dot(tmp);
	}

	private static boolean shouldWakePartner(RigidBodyPart activePart, RigidBodyPart sleepingPart, Vector3f normalAB, float depth) {
		float speedAlongNormal = Math.abs(activePart.vel.dot(normalAB));
		return speedAlongNormal > 0.90f || depth > 0.032f;
	}

	private boolean testSatObbObb(RigidBodyPart a, RigidBodyPart b, SatResult out) {
		this.matA.set(a.rot);
		this.axesA[0].set(this.matA.m00, this.matA.m01, this.matA.m02);
		this.axesA[1].set(this.matA.m10, this.matA.m11, this.matA.m12);
		this.axesA[2].set(this.matA.m20, this.matA.m21, this.matA.m22);

		this.matB.set(b.rot);
		this.axesB[0].set(this.matB.m00, this.matB.m01, this.matB.m02);
		this.axesB[1].set(this.matB.m10, this.matB.m11, this.matB.m12);
		this.axesB[2].set(this.matB.m20, this.matB.m21, this.matB.m22);

		float dx = b.pos.x - a.pos.x;
		float dy = b.pos.y - a.pos.y;
		float dz = b.pos.z - a.pos.z;

		float ea0 = a.halfExtents.x, ea1 = a.halfExtents.y, ea2 = a.halfExtents.z;
		float eb0 = b.halfExtents.x, eb1 = b.halfExtents.y, eb2 = b.halfExtents.z;

		float minPen = Float.POSITIVE_INFINITY;
		int bestIdx = -1;
		float bestNx = 0.0f, bestNy = 1.0f, bestNz = 0.0f;

		// Test 6 face axes (prefer face axes slightly to keep stacked contacts rock-steady)
		for (int i = 0; i < 6; i++) {
			Vector3f axis = i < 3 ? this.axesA[i] : this.axesB[i - 3];
			float ax = axis.x, ay = axis.y, az = axis.z;
			float dist = Math.abs(dx * ax + dy * ay + dz * az);
			float rA = ea0 * Math.abs(this.axesA[0].dot(axis))
				+ ea1 * Math.abs(this.axesA[1].dot(axis))
				+ ea2 * Math.abs(this.axesA[2].dot(axis));
			float rB = eb0 * Math.abs(this.axesB[0].dot(axis))
				+ eb1 * Math.abs(this.axesB[1].dot(axis))
				+ eb2 * Math.abs(this.axesB[2].dot(axis));
			float pen = rA + rB - dist;
			if (pen <= 1e-5f) {
				return false;
			}
			if (pen < minPen) {
				minPen = pen;
				bestIdx = i;
				float sign = (dx * ax + dy * ay + dz * az) >= 0.0f ? 1.0f : -1.0f;
				bestNx = ax * sign;
				bestNy = ay * sign;
				bestNz = az * sign;
			}
		}

		// Test 9 edge cross-product axes
		Vector3f cross = new Vector3f();
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j < 3; j++) {
				this.axesA[i].cross(this.axesB[j], cross);
				float lenSq = cross.lengthSquared();
				if (lenSq < 1e-5f) {
					continue;
				}
				cross.div((float) Math.sqrt(lenSq));
				float ax = cross.x, ay = cross.y, az = cross.z;
				float dist = Math.abs(dx * ax + dy * ay + dz * az);
				float rA = ea0 * Math.abs(this.axesA[0].dot(cross))
					+ ea1 * Math.abs(this.axesA[1].dot(cross))
					+ ea2 * Math.abs(this.axesA[2].dot(cross));
				float rB = eb0 * Math.abs(this.axesB[0].dot(cross))
					+ eb1 * Math.abs(this.axesB[1].dot(cross))
					+ eb2 * Math.abs(this.axesB[2].dot(cross));
				float pen = rA + rB - dist;
				if (pen <= 1e-5f) {
					return false;
				}
				// Slight bias toward face axes prevents unnecessary switching to cross edges on flat stacks
				if (pen < minPen * 0.96f) {
					minPen = pen;
					bestIdx = 6 + i * 3 + j;
					float sign = (dx * ax + dy * ay + dz * az) >= 0.0f ? 1.0f : -1.0f;
					bestNx = ax * sign;
					bestNy = ay * sign;
					bestNz = az * sign;
				}
			}
		}

		out.normalAB.set(bestNx, bestNy, bestNz).normalize();
		out.depth = minPen;
		out.edgeAxis = bestIdx >= 6;
		out.axisIndex = bestIdx;
		return true;
	}

	private void buildContactManifold(RigidBodyPart a, RigidBodyPart b, SatResult satRes) {
		this.contactPoints.clear();
		this.contactDepths.clear();

		// Collect corners of B penetrating into A (pushed along +normalAB)
		float[] ea = { a.halfExtents.x, a.halfExtents.y, a.halfExtents.z };
		float[] eb = { b.halfExtents.x, b.halfExtents.y, b.halfExtents.z };

		for (int i = 0; i < BOX_CORNER_SIGNS.length; i++) {
			int[] s = BOX_CORNER_SIGNS[i];
			float wx = b.pos.x + this.axesB[0].x * (s[0] * eb[0]) + this.axesB[1].x * (s[1] * eb[1]) + this.axesB[2].x * (s[2] * eb[2]);
			float wy = b.pos.y + this.axesB[0].y * (s[0] * eb[0]) + this.axesB[1].y * (s[1] * eb[1]) + this.axesB[2].y * (s[2] * eb[2]);
			float wz = b.pos.z + this.axesB[0].z * (s[0] * eb[0]) + this.axesB[1].z * (s[1] * eb[1]) + this.axesB[2].z * (s[2] * eb[2]);
			if (isPointInsideBox(wx, wy, wz, a.pos, this.axesA, ea)) {
				float pen = pointDepthAlongNormal(wx, wy, wz, a.pos, this.axesA, ea, satRes.normalAB, 1.0f);
				if (pen > 1e-5f) {
					addContactSorted(new Vector3f(wx, wy, wz), Math.min(pen, satRes.depth * 1.45f));
				}
			}
		}

		// Collect corners of A penetrating into B (pushed along -normalAB)
		for (int i = 0; i < BOX_CORNER_SIGNS.length; i++) {
			int[] s = BOX_CORNER_SIGNS[i];
			float wx = a.pos.x + this.axesA[0].x * (s[0] * ea[0]) + this.axesA[1].x * (s[1] * ea[1]) + this.axesA[2].x * (s[2] * ea[2]);
			float wy = a.pos.y + this.axesA[0].y * (s[0] * ea[0]) + this.axesA[1].y * (s[1] * ea[1]) + this.axesA[2].y * (s[2] * ea[2]);
			float wz = a.pos.z + this.axesA[0].z * (s[0] * ea[0]) + this.axesA[1].z * (s[1] * ea[1]) + this.axesA[2].z * (s[2] * ea[2]);
			if (isPointInsideBox(wx, wy, wz, b.pos, this.axesB, eb)) {
				float pen = pointDepthAlongNormal(wx, wy, wz, b.pos, this.axesB, eb, satRes.normalAB, -1.0f);
				if (pen > 1e-5f) {
					addContactSorted(new Vector3f(wx, wy, wz), Math.min(pen, satRes.depth * 1.45f));
				}
			}
		}

		// Fallback for centered cross-overhangs / edge-edge contacts where no box vertex is strictly inside the other
		if (this.contactPoints.isEmpty()) {
			Vector3f contactMid = computeApproximateContactCenter(a, b, satRes.normalAB, ea, eb);
			this.contactPoints.add(contactMid);
			this.contactDepths.add(satRes.depth);
		}
	}

	private static boolean isPointInsideBox(float wx, float wy, float wz, Vector3f boxPos, Vector3f[] axes, float[] half) {
		float rx = wx - boxPos.x;
		float ry = wy - boxPos.y;
		float rz = wz - boxPos.z;
		float px = Math.abs(rx * axes[0].x + ry * axes[0].y + rz * axes[0].z);
		float py = Math.abs(rx * axes[1].x + ry * axes[1].y + rz * axes[1].z);
		float pz = Math.abs(rx * axes[2].x + ry * axes[2].y + rz * axes[2].z);
		return px <= half[0] + 0.001f && py <= half[1] + 0.001f && pz <= half[2] + 0.001f;
	}

	private static float pointDepthAlongNormal(
		float wx, float wy, float wz,
		Vector3f refPos, Vector3f[] refAxes, float[] refHalf,
		Vector3f normalAB, float dirSign
	) {
		float nx = normalAB.x * dirSign;
		float ny = normalAB.y * dirSign;
		float nz = normalAB.z * dirSign;
		float rProj = refHalf[0] * Math.abs(refAxes[0].x * nx + refAxes[0].y * ny + refAxes[0].z * nz)
			+ refHalf[1] * Math.abs(refAxes[1].x * nx + refAxes[1].y * ny + refAxes[1].z * nz)
			+ refHalf[2] * Math.abs(refAxes[2].x * nx + refAxes[2].y * ny + refAxes[2].z * nz);
		float pProj = (wx - refPos.x) * nx + (wy - refPos.y) * ny + (wz - refPos.z) * nz;
		return rProj - pProj;
	}

	private Vector3f computeApproximateContactCenter(
		RigidBodyPart a,
		RigidBodyPart b,
		Vector3f normalAB,
		float[] ea,
		float[] eb
	) {
		// Support point on +normal face of A clamped into overlapping zone with -normal face of B
		Vector3f supA = new Vector3f(a.pos);
		for (int i = 0; i < 3; i++) {
			float d = this.axesA[i].dot(normalAB);
			if (Math.abs(d) > 0.25f) {
				supA.fma((d >= 0.0f ? ea[i] : -ea[i]), this.axesA[i]);
			}
		}
		Vector3f supB = new Vector3f(b.pos);
		for (int i = 0; i < 3; i++) {
			float d = this.axesB[i].dot(normalAB);
			if (Math.abs(d) > 0.25f) {
				supB.fma((d >= 0.0f ? -eb[i] : eb[i]), this.axesB[i]);
			}
		}
		return supA.add(supB).mul(0.5f);
	}

	private void addContactSorted(Vector3f pt, float depth) {
		int idx = this.contactDepths.size();
		for (int i = 0; i < this.contactDepths.size(); i++) {
			if (depth > this.contactDepths.get(i)) {
				idx = i;
				break;
			}
		}
		this.contactPoints.add(idx, pt);
		this.contactDepths.add(idx, depth);
		if (this.contactPoints.size() > 4) {
			this.contactPoints.remove(4);
			this.contactDepths.remove(4);
		}
	}

	private static Aabb computeBounds(RagdollSimulation sim) {
		List<RigidBodyPart> parts = sim.getParts();
		float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
		float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
		for (int i = 0; i < parts.size(); i++) {
			RigidBodyPart p = parts.get(i);
			float r = p.boundingRadius;
			minX = Math.min(minX, p.pos.x - r);
			minY = Math.min(minY, p.pos.y - r);
			minZ = Math.min(minZ, p.pos.z - r);
			maxX = Math.max(maxX, p.pos.x + r);
			maxY = Math.max(maxY, p.pos.y + r);
			maxZ = Math.max(maxZ, p.pos.z + r);
		}
		return new Aabb(minX, minY, minZ, maxX, maxY, maxZ);
	}

	private static boolean isSupportedBySleepingCorpse(int targetIdx, List<RagdollSimulation> sims, List<Aabb> bounds) {
		RagdollSimulation target = sims.get(targetIdx);
		Aabb tb = bounds.get(targetIdx);
		List<RigidBodyPart> tParts = target.getParts();
		Matrix3f mat = new Matrix3f();

		for (int j = 0; j < sims.size(); j++) {
			if (j == targetIdx) {
				continue;
			}
			RagdollSimulation other = sims.get(j);
			if (!other.isSleeping() || !tb.intersects(bounds.get(j), 0.14f)) {
				continue;
			}
			List<RigidBodyPart> oParts = other.getParts();
			for (int a = 0; a < tParts.size(); a++) {
				RigidBodyPart pa = tParts.get(a);
				float whyA = RagdollSimulation.computeWorldHalfY(pa, mat);
				float probeMinY = pa.pos.y - whyA - 0.10f;
				float probeMaxY = pa.pos.y + whyA;
				for (int b = 0; b < oParts.size(); b++) {
					RigidBodyPart pb = oParts.get(b);
					float whyB = RagdollSimulation.computeWorldHalfY(pb, mat);
					if (pb.pos.y - whyB > probeMaxY) {
						continue;
					}
					float dx = pa.pos.x - pb.pos.x;
					float dz = pa.pos.z - pb.pos.z;
					float horizSum = pa.boundingRadius + pb.boundingRadius + 0.08f;
					if (dx * dx + dz * dz <= horizSum * horizSum && pb.pos.y + whyB >= probeMinY) {
						return true;
					}
				}
			}
		}
		return false;
	}
}
