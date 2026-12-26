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

	/** Small probe offset just outside a block face to detect flush neighboring VoxelShape boxes. */
	private static final double SEAM_EPS = 0.002;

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

			// 1. Test OBB corners + face centers against block AABB, skipping internal occluded faces
			for (int i = 0; i < OBB_CORNER_SIGNS.length; i++) {
				int[] s = OBB_CORNER_SIGNS[i];
				testObbPointAgainstBox(
					part.pos.x + this.axisX.x * (s[0] * hx) + this.axisY.x * (s[1] * hy) + this.axisZ.x * (s[2] * hz),
					part.pos.y + this.axisX.y * (s[0] * hx) + this.axisY.y * (s[1] * hy) + this.axisZ.y * (s[2] * hz),
					part.pos.z + this.axisX.z * (s[0] * hx) + this.axisY.z * (s[1] * hy) + this.axisZ.z * (s[2] * hz),
					box,
					colliders
				);
			}
			for (int i = 0; i < OBB_FACE_CENTERS.length; i++) {
				int[] s = OBB_FACE_CENTERS[i];
				testObbPointAgainstBox(
					part.pos.x + this.axisX.x * (s[0] * hx) + this.axisY.x * (s[1] * hy) + this.axisZ.x * (s[2] * hz),
					part.pos.y + this.axisX.y * (s[0] * hx) + this.axisY.y * (s[1] * hy) + this.axisZ.y * (s[2] * hz),
					part.pos.z + this.axisX.z * (s[0] * hx) + this.axisY.z * (s[1] * hy) + this.axisZ.z * (s[2] * hz),
					box,
					colliders
				);
			}

			// 2. Test only exposed convex block corners & ledge edges against OBB (catches stairs/slabs/ledges without snagging flat floor seams)
			testBoxVerticesAgainstObb(part, box, colliders);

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
				if (recordContacts || cand.normal.y > 0.35f) {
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

				if (cand.normal.y > 0.35f) {
					float pushY = lambda * part.invMass * cand.normal.y;
					if (pushY > 0.0f) {
						part.substepUpwardPushY += pushY;
					}
					float impactSpeed = -preNormalSpeed;
					if (impactSpeed > part.substepMaxFloorImpact) {
						part.substepMaxFloorImpact = impactSpeed;
					}
				}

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

	private static boolean isPointInsideOtherBox(
		double px,
		double py,
		double pz,
		WorldCollider.ColliderBox self,
		List<WorldCollider.ColliderBox> colliders
	) {
		for (int i = 0; i < colliders.size(); i++) {
			WorldCollider.ColliderBox other = colliders.get(i);
			if (other == self) {
				continue;
			}
			if (px > other.minX() && px < other.maxX()
				&& py > other.minY() && py < other.maxY()
				&& pz > other.minZ() && pz < other.maxZ()) {
				return true;
			}
		}
		return false;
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

	private void testObbPointAgainstBox(
		float wx,
		float wy,
		float wz,
		WorldCollider.ColliderBox box,
		List<WorldCollider.ColliderBox> colliders
	) {
		if (wx <= box.minX() || wx >= box.maxX() || wy <= box.minY() || wy >= box.maxY() || wz <= box.minZ() || wz >= box.maxZ()) {
			return;
		}
		float dx0 = (float) (wx - box.minX());
		float dx1 = (float) (box.maxX() - wx);
		float dy0 = (float) (wy - box.minY());
		float dy1 = (float) (box.maxY() - wy);
		float dz0 = (float) (wz - box.minZ());
		float dz1 = (float) (box.maxZ() - wz);

		// Prefer exposed (non-occluded) faces so flush 1x1x1 floor seams never fire phantom horizontal wall normals
		float openPen = Float.POSITIVE_INFINITY;
		float openNx = 0.0f, openNy = 1.0f, openNz = 0.0f;

		float anyPen = dy1;
		float anyNx = 0.0f, anyNy = 1.0f, anyNz = 0.0f;

		if (!isPointInsideOtherBox(wx, box.maxY() + SEAM_EPS, wz, box, colliders)) {
			openPen = dy1; openNx = 0.0f; openNy = 1.0f; openNz = 0.0f;
		}
		if (dy0 < anyPen) {
			anyPen = dy0; anyNx = 0.0f; anyNy = -1.0f; anyNz = 0.0f;
		}
		if (dy0 < openPen && !isPointInsideOtherBox(wx, box.minY() - SEAM_EPS, wz, box, colliders)) {
			openPen = dy0; openNx = 0.0f; openNy = -1.0f; openNz = 0.0f;
		}
		if (dx0 < anyPen) {
			anyPen = dx0; anyNx = -1.0f; anyNy = 0.0f; anyNz = 0.0f;
		}
		if (dx0 < openPen && !isPointInsideOtherBox(box.minX() - SEAM_EPS, wy, wz, box, colliders)) {
			openPen = dx0; openNx = -1.0f; openNy = 0.0f; openNz = 0.0f;
		}
		if (dx1 < anyPen) {
			anyPen = dx1; anyNx = 1.0f; anyNy = 0.0f; anyNz = 0.0f;
		}
		if (dx1 < openPen && !isPointInsideOtherBox(box.maxX() + SEAM_EPS, wy, wz, box, colliders)) {
			openPen = dx1; openNx = 1.0f; openNy = 0.0f; openNz = 0.0f;
		}
		if (dz0 < anyPen) {
			anyPen = dz0; anyNx = 0.0f; anyNy = 0.0f; anyNz = -1.0f;
		}
		if (dz0 < openPen && !isPointInsideOtherBox(wx, wy, box.minZ() - SEAM_EPS, box, colliders)) {
			openPen = dz0; openNx = 0.0f; openNy = 0.0f; openNz = -1.0f;
		}
		if (dz1 < anyPen) {
			anyPen = dz1; anyNx = 0.0f; anyNy = 0.0f; anyNz = 1.0f;
		}
		if (dz1 < openPen && !isPointInsideOtherBox(wx, wy, box.maxZ() + SEAM_EPS, box, colliders)) {
			openPen = dz1; openNx = 0.0f; openNy = 0.0f; openNz = 1.0f;
		}

		ContactCandidate cand = new ContactCandidate();
		cand.point.set(wx, wy, wz);
		if (openPen < Float.POSITIVE_INFINITY) {
			cand.normal.set(openNx, openNy, openNz);
			cand.depth = openPen;
		} else {
			cand.normal.set(anyNx, anyNy, anyNz);
			cand.depth = anyPen;
		}
		cand.friction = mapBlockFriction(box.friction());
		this.candidates.add(cand);
	}

	private void testBoxVerticesAgainstObb(
		RigidBodyPart part,
		WorldCollider.ColliderBox box,
		List<WorldCollider.ColliderBox> colliders
	) {
		double cx = (box.minX() + box.maxX()) * 0.5;
		double cz = (box.minZ() + box.maxZ()) * 0.5;

		// Test only convex exposed box corners (at least 2 adjacent faces open, never flat-floor/flat-wall interior grid points)
		double[] xs = {box.minX(), box.maxX()};
		double[] ys = {box.minY(), box.maxY()};
		double[] zs = {box.minZ(), box.maxZ()};
		for (int ix = 0; ix < 2; ix++) {
			double bx = xs[ix];
			double sx = ix == 0 ? -1.0 : 1.0;
			for (int iy = 0; iy < 2; iy++) {
				double by = ys[iy];
				double sy = iy == 0 ? -1.0 : 1.0;
				for (int iz = 0; iz < 2; iz++) {
					double bz = zs[iz];
					double sz = iz == 0 ? -1.0 : 1.0;
					boolean openX = !isPointInsideOtherBox(bx + sx * SEAM_EPS, by - sy * SEAM_EPS, bz - sz * SEAM_EPS, box, colliders);
					boolean openY = !isPointInsideOtherBox(bx - sx * SEAM_EPS, by + sy * SEAM_EPS, bz - sz * SEAM_EPS, box, colliders);
					boolean openZ = !isPointInsideOtherBox(bx - sx * SEAM_EPS, by - sy * SEAM_EPS, bz + sz * SEAM_EPS, box, colliders);
					int openCount = (openX ? 1 : 0) + (openY ? 1 : 0) + (openZ ? 1 : 0);
					if (openCount < 2) {
						continue;
					}
					testWorldPointAgainstObb(
						part,
						(float) bx, (float) by, (float) bz,
						box.friction(),
						openX ? (float) sx : 0.0f,
						openY ? (float) sy : 0.0f,
						openZ ? (float) sz : 0.0f
					);
				}
			}
		}

		// Test only exposed top-face ledge edge midpoints (stairs/slabs/cliffs; skip flush flat-floor seams)
		double topY = box.maxY();
		if (!isPointInsideOtherBox(cx, topY + SEAM_EPS, box.minZ() + SEAM_EPS, box, colliders)
			&& !isPointInsideOtherBox(cx, topY - SEAM_EPS, box.minZ() - SEAM_EPS, box, colliders)) {
			testWorldPointAgainstObb(part, (float) cx, (float) topY, (float) box.minZ(), box.friction(), 0.0f, 1.0f, -1.0f);
		}
		if (!isPointInsideOtherBox(cx, topY + SEAM_EPS, box.maxZ() - SEAM_EPS, box, colliders)
			&& !isPointInsideOtherBox(cx, topY - SEAM_EPS, box.maxZ() + SEAM_EPS, box, colliders)) {
			testWorldPointAgainstObb(part, (float) cx, (float) topY, (float) box.maxZ(), box.friction(), 0.0f, 1.0f, 1.0f);
		}
		if (!isPointInsideOtherBox(box.minX() + SEAM_EPS, topY + SEAM_EPS, cz, box, colliders)
			&& !isPointInsideOtherBox(box.minX() - SEAM_EPS, topY - SEAM_EPS, cz, box, colliders)) {
			testWorldPointAgainstObb(part, (float) box.minX(), (float) topY, (float) cz, box.friction(), -1.0f, 1.0f, 0.0f);
		}
		if (!isPointInsideOtherBox(box.maxX() - SEAM_EPS, topY + SEAM_EPS, cz, box, colliders)
			&& !isPointInsideOtherBox(box.maxX() + SEAM_EPS, topY - SEAM_EPS, cz, box, colliders)) {
			testWorldPointAgainstObb(part, (float) box.maxX(), (float) topY, (float) cz, box.friction(), 1.0f, 1.0f, 0.0f);
		}
	}

	private void testWorldPointAgainstObb(
		RigidBodyPart part,
		float bx,
		float by,
		float bz,
		float blockFriction,
		float openDirX,
		float openDirY,
		float openDirZ
	) {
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
		// Reject inverted or flush-axis normals that push into solid geometry instead of open air
		if (cand.normal.x * openDirX + cand.normal.y * openDirY + cand.normal.z * openDirZ <= 0.1f) {
			return;
		}
		cand.depth = minPen;
		cand.friction = mapBlockFriction(blockFriction);
		this.candidates.add(cand);
	}

	/**
	 * Applies velocity-level Coulomb surface friction, heavy low-bounce restitution,
	 * and unilateral XPBD normal-velocity clamping to prevent spurious positional-projection bounces.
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
