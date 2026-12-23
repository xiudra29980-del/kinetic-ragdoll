package com.kineticragdoll.physics;

import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Resolves collisions between oriented bounding boxes (ragdoll body segments) and
 * axis-aligned Minecraft block VoxelShape AABBs using XPBD positional impulses plus
 * material-aware Coulomb friction and heavy low-bounce restitution.
 */
public final class ObbAabbContactSolver {
	public record ContactPoint(
		RigidBodyPart part,
		Vector3f worldPoint,
		Vector3f normal,
		float penetration,
		float friction,
		float preImpactNormalSpeed,
		float normalLambda
	) {
	}

	private static final int[][] OBB_CORNER_SIGNS = {
		{-1, -1, -1}, {1, -1, -1}, {-1, 1, -1}, {1, 1, -1},
		{-1, -1, 1}, {1, -1, 1}, {-1, 1, 1}, {1, 1, 1}
	};

	private static final int[][] OBB_FACE_CENTERS = {
		{-1, 0, 0}, {1, 0, 0}, {0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}
	};

	private final Matrix3f rotMat = new Matrix3f();
	private final Matrix3f invI = new Matrix3f();
	private final Vector3f axisX = new Vector3f();
	private final Vector3f axisY = new Vector3f();
	private final Vector3f axisZ = new Vector3f();
	private final Vector3f r = new Vector3f();
	private final Vector3f c = new Vector3f();
	private final Vector3f tmp = new Vector3f();
	private final Vector3f localP = new Vector3f();
	private final List<ContactCandidate> candidates = new ArrayList<>(24);

	private static final class ContactCandidate {
		final Vector3f point = new Vector3f();
		final Vector3f normal = new Vector3f();
		float depth;
		float friction;
	}

	/**
	 * Performs XPBD positional penetration resolution against nearby world colliders and
	 * records active contacts for velocity-level friction and impact audio.
	 */
	public void solvePartCollisions(
		RigidBodyPart part,
		List<WorldCollider.ColliderBox> colliders,
		float dt,
		List<ContactPoint> outContacts,
		boolean recordContacts
	) {
		float rad = part.boundingRadius + 0.03f;
		double pMinX = part.pos.x - rad;
		double pMinY = part.pos.y - rad;
		double pMinZ = part.pos.z - rad;
		double pMaxX = part.pos.x + rad;
		double pMaxY = part.pos.y + rad;
		double pMaxZ = part.pos.z + rad;

		this.rotMat.set(part.rot);
		this.axisX.set(this.rotMat.m00, this.rotMat.m01, this.rotMat.m02);
		this.axisY.set(this.rotMat.m10, this.rotMat.m11, this.rotMat.m12);
		this.axisZ.set(this.rotMat.m20, this.rotMat.m21, this.rotMat.m22);

		float hx = part.halfExtents.x;
		float hy = part.halfExtents.y;
		float hz = part.halfExtents.z;

		for (int b = 0; b < colliders.size(); b++) {
			WorldCollider.ColliderBox box = colliders.get(b);
			if (!box.intersects(pMinX, pMinY, pMinZ, pMaxX, pMaxY, pMaxZ)) {
				continue;
			}

			this.candidates.clear();

			// 1. Test OBB corners + face centers + center against block AABB
			for (int i = 0; i < OBB_CORNER_SIGNS.length; i++) {
				int[] s = OBB_CORNER_SIGNS[i];
				testObbPointAgainstBox(
					part.pos.x + this.axisX.x * (s[0] * hx) + this.axisY.x * (s[1] * hy) + this.axisZ.x * (s[2] * hz),
					part.pos.y + this.axisX.y * (s[0] * hx) + this.axisY.y * (s[1] * hy) + this.axisZ.y * (s[2] * hz),
					part.pos.z + this.axisX.z * (s[0] * hx) + this.axisY.z * (s[1] * hy) + this.axisZ.z * (s[2] * hz),
					box
				);
			}
			for (int i = 0; i < OBB_FACE_CENTERS.length; i++) {
				int[] s = OBB_FACE_CENTERS[i];
				testObbPointAgainstBox(
					part.pos.x + this.axisX.x * (s[0] * hx) + this.axisY.x * (s[1] * hy) + this.axisZ.x * (s[2] * hz),
					part.pos.y + this.axisX.y * (s[0] * hx) + this.axisY.y * (s[1] * hy) + this.axisZ.y * (s[2] * hz),
					part.pos.z + this.axisX.z * (s[0] * hx) + this.axisY.z * (s[1] * hy) + this.axisZ.z * (s[2] * hz),
					box
				);
			}

			// 2. Test block AABB corners & edge midpoints against OBB (catches stairs/slabs/ledges cleanly)
			testBoxVerticesAgainstObb(part, box);

			if (this.candidates.isEmpty()) {
				continue;
			}

			// Sort deepest-first and resolve up to 4 contacts per (part, box) to stay crisp & rock-steady
			this.candidates.sort((a, c2) -> Float.compare(c2.depth, a.depth));
			int limit = Math.min(4, this.candidates.size());
			Vector3f startPos = new Vector3f(part.pos);
			org.joml.Quaternionf startRotInv = new org.joml.Quaternionf(part.rot).conjugate();
			for (int i = 0; i < limit; i++) {
				ContactCandidate cand = this.candidates.get(i);
				float correctedDepth = recomputePenetration(part, cand, startPos, startRotInv);
				if (correctedDepth <= 1e-5f) {
					continue;
				}

				float preNormalSpeed = 0.0f;
				if (recordContacts) {
					this.r.set(cand.point).sub(part.pos);
					this.c.set(part.angVel).cross(this.r).add(part.vel);
					preNormalSpeed = this.c.dot(cand.normal);
				}

				part.computeWorldInvInertia(this.invI);
				this.r.set(cand.point).sub(part.pos);
				this.c.set(this.r).cross(cand.normal);
				this.invI.transform(this.c, this.tmp);

				float w = part.invMass + this.c.dot(this.tmp);
				float alpha = 1.0e-6f / (dt * dt);
				float denom = w + alpha;
				if (denom < 1e-9f) {
					continue;
				}

				float lambda = correctedDepth / denom;
				part.pos.fma(lambda * part.invMass, cand.normal);
				part.applyWorldRotationDelta(lambda * this.tmp.x, lambda * this.tmp.y, lambda * this.tmp.z);

				if (recordContacts) {
					outContacts.add(new ContactPoint(
						part,
						new Vector3f(cand.point),
						new Vector3f(cand.normal),
						correctedDepth,
						cand.friction,
						preNormalSpeed,
						lambda
					));
				}
			}
		}
	}

	private float recomputePenetration(
		RigidBodyPart part,
		ContactCandidate cand,
		Vector3f startPos,
		org.joml.Quaternionf startRotInv
	) {
		// Map initial contact offset into local space and transform back to updated world frame
		this.r.set(cand.point).sub(startPos);
		startRotInv.transform(this.r, this.localP);
		part.rot.transform(this.localP, this.tmp).add(part.pos);
		float movedAlongNormal = this.tmp.sub(cand.point).dot(cand.normal);
		return cand.depth - movedAlongNormal;
	}

	private void testObbPointAgainstBox(float wx, float wy, float wz, WorldCollider.ColliderBox box) {
		if (wx <= box.minX() || wx >= box.maxX() || wy <= box.minY() || wy >= box.maxY() || wz <= box.minZ() || wz >= box.maxZ()) {
			return;
		}
		float dx0 = (float) (wx - box.minX());
		float dx1 = (float) (box.maxX() - wx);
		float dy0 = (float) (wy - box.minY());
		float dy1 = (float) (box.maxY() - wy);
		float dz0 = (float) (wz - box.minZ());
		float dz1 = (float) (box.maxZ() - wz);

		float minPen = dy1;
		float nx = 0.0f;
		float ny = 1.0f;
		float nz = 0.0f;

		if (dy0 < minPen) {
			minPen = dy0;
			nx = 0.0f; ny = -1.0f; nz = 0.0f;
		}
		if (dx0 < minPen) {
			minPen = dx0;
			nx = -1.0f; ny = 0.0f; nz = 0.0f;
		}
		if (dx1 < minPen) {
			minPen = dx1;
			nx = 1.0f; ny = 0.0f; nz = 0.0f;
		}
		if (dz0 < minPen) {
			minPen = dz0;
			nx = 0.0f; ny = 0.0f; nz = -1.0f;
		}
		if (dz1 < minPen) {
			minPen = dz1;
			nx = 0.0f; ny = 0.0f; nz = 1.0f;
		}

		ContactCandidate cand = new ContactCandidate();
		cand.point.set(wx, wy, wz);
		cand.normal.set(nx, ny, nz);
		cand.depth = minPen;
		cand.friction = mapBlockFriction(box.friction());
		this.candidates.add(cand);
	}

	private void testBoxVerticesAgainstObb(RigidBodyPart part, WorldCollider.ColliderBox box) {
		double cx = (box.minX() + box.maxX()) * 0.5;
		double cy = (box.minY() + box.maxY()) * 0.5;
		double cz = (box.minZ() + box.maxZ()) * 0.5;

		// Test 8 box corners + top edge midpoints (stairs/slabs)
		double[] xs = {box.minX(), box.maxX()};
		double[] ys = {box.minY(), box.maxY()};
		double[] zs = {box.minZ(), box.maxZ()};
		for (double bx : xs) {
			for (double by : ys) {
				for (double bz : zs) {
					testWorldPointAgainstObb(part, (float) bx, (float) by, (float) bz, box.friction());
				}
			}
		}
		// Top-face edge midpoints catch overhanging torsos/legs cleanly
		testWorldPointAgainstObb(part, (float) cx, (float) box.maxY(), (float) box.minZ(), box.friction());
		testWorldPointAgainstObb(part, (float) cx, (float) box.maxY(), (float) box.maxZ(), box.friction());
		testWorldPointAgainstObb(part, (float) box.minX(), (float) box.maxY(), (float) cz, box.friction());
		testWorldPointAgainstObb(part, (float) box.maxX(), (float) box.maxY(), (float) cz, box.friction());
	}

	private void testWorldPointAgainstObb(RigidBodyPart part, float bx, float by, float bz, float blockFriction) {
		float rx = bx - part.pos.x;
		float ry = by - part.pos.y;
		float rz = bz - part.pos.z;
		float lx = rx * this.axisX.x + ry * this.axisX.y + rz * this.axisX.z;
		float ly = rx * this.axisY.x + ry * this.axisY.y + rz * this.axisY.z;
		float lz = rx * this.axisZ.x + ry * this.axisZ.y + rz * this.axisZ.z;

		float hx = part.halfExtents.x;
		float hy = part.halfExtents.y;
		float hz = part.halfExtents.z;
		if (Math.abs(lx) >= hx || Math.abs(ly) >= hy || Math.abs(lz) >= hz) {
			return;
		}

		float px = hx - Math.abs(lx);
		float py = hy - Math.abs(ly);
		float pz = hz - Math.abs(lz);

		// Normal pushes OBB AWAY from box point bx
		float minPen = py;
		this.localP.set(0.0f, ly >= 0.0f ? -1.0f : 1.0f, 0.0f);
		if (px < minPen) {
			minPen = px;
			this.localP.set(lx >= 0.0f ? -1.0f : 1.0f, 0.0f, 0.0f);
		}
		if (pz < minPen) {
			minPen = pz;
			this.localP.set(0.0f, 0.0f, lz >= 0.0f ? -1.0f : 1.0f);
		}

		ContactCandidate cand = new ContactCandidate();
		cand.point.set(bx, by, bz);
		part.rot.transform(this.localP, cand.normal).normalize();
		cand.depth = minPen;
		cand.friction = mapBlockFriction(blockFriction);
		this.candidates.add(cand);
	}

	/**
	 * Applies velocity-level Coulomb surface friction and heavy low-bounce restitution.
	 */
	public void solveContactVelocities(
		List<ContactPoint> contacts,
		float dt,
		PhysicsConfig config
	) {
		for (int i = 0; i < contacts.size(); i++) {
			ContactPoint cp = contacts.get(i);
			RigidBodyPart part = cp.part();
			part.computeWorldInvInertia(this.invI);

			this.r.set(cp.worldPoint()).sub(part.pos);
			Vector3f velAtPoint = new Vector3f(part.angVel).cross(this.r).add(part.vel);

			// 1. Heavy low-bounce restitution only above threshold
			float vn = velAtPoint.dot(cp.normal());
			float impactSpeed = -cp.preImpactNormalSpeed();
			if (impactSpeed > part.lastImpactSpeed) {
				part.lastImpactSpeed = impactSpeed;
			}

			if (impactSpeed > config.restitutionVelocityThreshold() && vn < 0.0f) {
				float desiredVn = Math.min(2.5f, impactSpeed * config.restitution());
				float deltaVn = desiredVn - vn;
				if (deltaVn > 0.0f) {
					this.c.set(this.r).cross(cp.normal());
					this.invI.transform(this.c, this.tmp);
					float w = part.invMass + this.c.dot(this.tmp);
					if (w > 1e-8f) {
						Vector3f imp = new Vector3f(cp.normal()).mul(deltaVn / w);
						part.applyImpulseAtOffset(imp, this.r, this.invI);
					}
				}
			}

			// Re-evaluate contact velocity after normal bounce
			velAtPoint.set(part.angVel).cross(this.r).add(part.vel);
			vn = velAtPoint.dot(cp.normal());
			Vector3f vt = new Vector3f(velAtPoint).fma(-vn, cp.normal());
			float vtLen = vt.length();
			if (vtLen < 1e-5f) {
				continue;
			}
			Vector3f tDir = new Vector3f(vt).div(vtLen);

			this.c.set(this.r).cross(tDir);
			this.invI.transform(this.c, this.tmp);
			float wt = part.invMass + this.c.dot(this.tmp);
			if (wt < 1e-8f) {
				continue;
			}

			// Coulomb friction: impulse bounded by mu * normalImpulse
			float normalImpulse = Math.max(cp.normalLambda() / dt, part.mass * 9.8f * dt);
			float maxFrictionImpulse = cp.friction() * config.groundFrictionScale() * normalImpulse;
			float stopImpulse = vtLen / wt;
			float jFriction = Math.min(stopImpulse, maxFrictionImpulse);

			// Extra static stiction at low tangential sliding speed so limbs don't creep on slabs/stairs
			if (vtLen < 0.35f) {
				jFriction = Math.min(stopImpulse, maxFrictionImpulse * 1.35f);
			}

			Vector3f frictionImp = new Vector3f(tDir).mul(-jFriction);
			part.applyImpulseAtOffset(frictionImp, this.r, this.invI);

			// Gentle rolling angular resistance when resting flat on ground
			part.angVel.mul(1.0f - Math.min(0.45f, 8.0f * dt * cp.friction()));
		}
	}

	/**
	 * Converts Minecraft Block.getFriction() (0.6 default, 0.98 ice, 0.8 slime) into Coulomb mu.
	 */
	public static float mapBlockFriction(float mcSlipperiness) {
		if (mcSlipperiness >= 0.95f) {
			return 0.08f; // Ice / Packed Ice / Blue Ice
		}
		if (mcSlipperiness >= 0.75f) {
			return 0.85f; // Slime / sticky surfaces
		}
		// Standard Minecraft block slipperiness 0.6 -> solid high ground friction mu ~ 0.80
		return Math.max(0.15f, (1.0f - mcSlipperiness) * 2.0f);
	}
}
