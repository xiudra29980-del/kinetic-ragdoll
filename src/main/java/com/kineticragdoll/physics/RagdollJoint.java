package com.kineticragdoll.physics;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Articulated ball-and-socket joint with asymmetric anatomical swing-twist limits,
 * decaying GTA IV Euphoria muscle tone, and Source-style viscous/Coulomb joint damping.
 */
public final class RagdollJoint {
	public final RigidBodyPart parent;
	public final RigidBodyPart child;

	public final Vector3f anchorLocalParent = new Vector3f();
	public final Vector3f anchorLocalChild = new Vector3f();
	public final Quaternionf restRelRot = new Quaternionf();

	/** Orthonormal basis in child's goal frame: twistAxis, swingAxisX (pitch), swingAxisZ (roll). */
	public final Vector3f twistAxisLocal = new Vector3f(0.0f, 1.0f, 0.0f);
	public final Vector3f swingAxisXLocal = new Vector3f(1.0f, 0.0f, 0.0f);
	public final Vector3f swingAxisZLocal = new Vector3f(0.0f, 0.0f, 1.0f);

	public final float minSwingX;
	public final float maxSwingX;
	public final float minSwingZ;
	public final float maxSwingZ;
	public final float minTwist;
	public final float maxTwist;

	public final float stiffness;
	public final float damping;

	/** Optional Euphoria dying neuromuscular bias applied smoothly during Phase 1. */
	public final Quaternionf reflexBias = new Quaternionf();

	private final Vector3f pA = new Vector3f();
	private final Vector3f pB = new Vector3f();
	private final Vector3f rA = new Vector3f();
	private final Vector3f rB = new Vector3f();
	private final Vector3f diff = new Vector3f();
	private final Vector3f n = new Vector3f();
	private final Vector3f cA = new Vector3f();
	private final Vector3f cB = new Vector3f();
	private final Vector3f tmpA = new Vector3f();
	private final Vector3f tmpB = new Vector3f();
	private final Matrix3f invIA = new Matrix3f();
	private final Matrix3f invIB = new Matrix3f();

	private final Quaternionf qGoal = new Quaternionf();
	private final Quaternionf qRel = new Quaternionf();
	private final Quaternionf qErr = new Quaternionf();
	private final Quaternionf qTwist = new Quaternionf();
	private final Quaternionf qSwing = new Quaternionf();
	private final Quaternionf qTargetWorld = new Quaternionf();
	private final Quaternionf qCorr = new Quaternionf();
	private final float[] ellipseOut = new float[2];

	public RagdollJoint(
		RigidBodyPart parent,
		RigidBodyPart child,
		Vector3f anchorWorld,
		Vector3f twistAxisWorld,
		float minSwingX,
		float maxSwingX,
		float minSwingZ,
		float maxSwingZ,
		float minTwist,
		float maxTwist,
		float stiffness,
		float damping
	) {
		this(
			parent,
			child,
			anchorWorld,
			twistAxisWorld,
			parent.rot,
			child.rot,
			twistAxisWorld,
			minSwingX,
			maxSwingX,
			minSwingZ,
			maxSwingZ,
			minTwist,
			maxTwist,
			stiffness,
			damping
		);
	}

	/**
	 * Specialized constructor allowing a specific joint (e.g. Pillager crossbow-aiming arm)
	 * to evaluate swing-twist limits against an anatomical neutral reference pose without
	 * changing live-pose joint behavior for any other mob or limb.
	 */
	public RagdollJoint(
		RigidBodyPart parent,
		RigidBodyPart child,
		Vector3f anchorWorld,
		Vector3f twistAxisWorld,
		Quaternionf neutralParentRot,
		Quaternionf neutralChildRot,
		Vector3f neutralTwistAxisWorld,
		float minSwingX,
		float maxSwingX,
		float minSwingZ,
		float maxSwingZ,
		float minTwist,
		float maxTwist,
		float stiffness,
		float damping
	) {
		this.parent = parent;
		this.child = child;
		this.minSwingX = minSwingX;
		this.maxSwingX = maxSwingX;
		this.minSwingZ = minSwingZ;
		this.maxSwingZ = maxSwingZ;
		this.minTwist = minTwist;
		this.maxTwist = maxTwist;
		this.stiffness = stiffness;
		this.damping = damping;

		// Anchor local offsets
		Vector3f relP = new Vector3f(anchorWorld).sub(parent.pos);
		parent.rot.transformInverse(relP, this.anchorLocalParent);
		Vector3f relC = new Vector3f(anchorWorld).sub(child.pos);
		child.rot.transformInverse(relC, this.anchorLocalChild);

		Quaternionf refParentRot = neutralParentRot != null ? neutralParentRot : parent.rot;
		Quaternionf refChildRot = neutralChildRot != null ? neutralChildRot : child.rot;
		Vector3f refTwistWorld = neutralTwistAxisWorld != null ? neutralTwistAxisWorld : twistAxisWorld;

		// Rest relative orientation: refParentRot^-1 * refChildRot
		refParentRot.conjugate(this.restRelRot).mul(refChildRot).normalize();

		// Convert world bone twist axis into child's local frame and build orthonormal swing axes
		Vector3f tLocal = new Vector3f(refTwistWorld);
		if (tLocal.lengthSquared() < 1e-6f) {
			tLocal.set(0.0f, 1.0f, 0.0f);
		} else {
			tLocal.normalize();
		}
		refChildRot.transformInverse(tLocal, this.twistAxisLocal).normalize();

		// Choose swingAxisX perpendicular to twistAxis (preferring child's local X)
		Vector3f refX = new Vector3f(1.0f, 0.0f, 0.0f);
		if (Math.abs(refX.dot(this.twistAxisLocal)) > 0.9f) {
			refX.set(0.0f, 0.0f, 1.0f);
		}
		this.swingAxisZLocal.set(refX).cross(this.twistAxisLocal).normalize();
		this.swingAxisXLocal.set(this.twistAxisLocal).cross(this.swingAxisZLocal).normalize();
	}

	public void solvePositionAndAngles(float dt, float muscleTone, float residualStiffness) {
		solveBallSocket(dt);
		solveAngularLimitsAndTone(dt, muscleTone, residualStiffness);
	}

	private void solveBallSocket(float dt) {
		this.parent.rot.transform(this.anchorLocalParent, this.rA);
		this.child.rot.transform(this.anchorLocalChild, this.rB);
		this.pA.set(this.parent.pos).add(this.rA);
		this.pB.set(this.child.pos).add(this.rB);

		this.diff.set(this.pB).sub(this.pA);
		float dist = this.diff.length();
		if (dist < 1e-6f) {
			return;
		}
		this.n.set(this.diff).div(dist);

		this.parent.computeWorldInvInertia(this.invIA);
		this.child.computeWorldInvInertia(this.invIB);

		this.cA.set(this.rA).cross(this.n);
		this.cB.set(this.rB).cross(this.n);
		this.invIA.transform(this.cA, this.tmpA);
		this.invIB.transform(this.cB, this.tmpB);

		float wA = this.parent.invMass + this.cA.dot(this.tmpA);
		float wB = this.child.invMass + this.cB.dot(this.tmpB);
		// Near-zero compliance keeps joints tightly locked with zero rubbery stretching
		float alpha = 1.5e-6f / (dt * dt);
		float denom = wA + wB + alpha;
		if (denom < 1e-9f) {
			return;
		}

		float lambda = dist / denom;

		this.parent.pos.fma(lambda * this.parent.invMass, this.n);
		this.parent.applyWorldRotationDelta(lambda * this.tmpA.x, lambda * this.tmpA.y, lambda * this.tmpA.z);

		this.child.pos.fma(-lambda * this.child.invMass, this.n);
		this.child.applyWorldRotationDelta(-lambda * this.tmpB.x, -lambda * this.tmpB.y, -lambda * this.tmpB.z);
	}

	private void solveAngularLimitsAndTone(float dt, float muscleTone, float residualStiffness) {
		// Goal relative rotation blends Euphoria reflex bias in early collapse, then settles to restRelRot
		float reflexWeight = Math.min(1.0f, muscleTone * 1.4f);
		this.qGoal.set(this.restRelRot);
		if (reflexWeight > 0.01f) {
			Quaternionf target = new Quaternionf(this.restRelRot).mul(this.reflexBias);
			this.qGoal.slerp(target, reflexWeight).normalize();
		}

		// qRel = qParent^-1 * qChild
		this.parent.rot.conjugate(this.qRel).mul(this.child.rot);
		// qErr = qGoal^-1 * qRel (rotation deviation in child's goal frame)
		this.qGoal.conjugate(this.qErr).mul(this.qRel);
		if (this.qErr.w < 0.0f) {
			this.qErr.set(-this.qErr.x, -this.qErr.y, -this.qErr.z, -this.qErr.w);
		}

		// Swing-Twist decomposition: qErr = qSwing * qTwist
		float dotT = this.qErr.x * this.twistAxisLocal.x
			+ this.qErr.y * this.twistAxisLocal.y
			+ this.qErr.z * this.twistAxisLocal.z;
		float px = this.twistAxisLocal.x * dotT;
		float py = this.twistAxisLocal.y * dotT;
		float pz = this.twistAxisLocal.z * dotT;
		float normSq = px * px + py * py + pz * pz + this.qErr.w * this.qErr.w;
		if (normSq > 1e-8f) {
			float invN = 1.0f / (float) Math.sqrt(normSq);
			this.qTwist.set(px * invN, py * invN, pz * invN, this.qErr.w * invN);
		} else {
			this.qTwist.identity();
		}
		// qSwing = qErr * qTwist^-1
		this.qTwist.conjugate(this.qSwing);
		this.qErr.mul(this.qSwing, this.qSwing).normalize();

		// 1. Clamp twist angle
		float twistVecDot = this.qTwist.x * this.twistAxisLocal.x
			+ this.qTwist.y * this.twistAxisLocal.y
			+ this.qTwist.z * this.twistAxisLocal.z;
		float twistAngle = 2.0f * (float) Math.atan2(twistVecDot, this.qTwist.w);
		float clampedTwist = clamp(twistAngle, this.minTwist, this.maxTwist);
		boolean twistViolated = Math.abs(clampedTwist - twistAngle) > 1e-4f;

		// 2. Clamp swing angle against asymmetric elliptical cone
		if (this.qSwing.w < 0.0f) {
			this.qSwing.set(-this.qSwing.x, -this.qSwing.y, -this.qSwing.z, -this.qSwing.w);
		}
		float swingVecLen = (float) Math.sqrt(
			this.qSwing.x * this.qSwing.x + this.qSwing.y * this.qSwing.y + this.qSwing.z * this.qSwing.z
		);
		float swingAngle = 2.0f * (float) Math.atan2(swingVecLen, Math.max(this.qSwing.w, 1e-6f));
		boolean swingViolated = false;
		float sx = 0.0f;
		float sz = 0.0f;
		if (swingVecLen > 1e-5f) {
			float invLen = 1.0f / swingVecLen;
			float ax = this.qSwing.x * invLen;
			float ay = this.qSwing.y * invLen;
			float az = this.qSwing.z * invLen;
			sx = swingAngle * (ax * this.swingAxisXLocal.x + ay * this.swingAxisXLocal.y + az * this.swingAxisXLocal.z);
			sz = swingAngle * (ax * this.swingAxisZLocal.x + ay * this.swingAxisZLocal.y + az * this.swingAxisZLocal.z);

			float limX = sx >= 0.0f ? Math.max(this.maxSwingX, 0.02f) : Math.max(-this.minSwingX, 0.02f);
			float limZ = sz >= 0.0f ? Math.max(this.maxSwingZ, 0.02f) : Math.max(-this.minSwingZ, 0.02f);
			float ellip = (sx / limX) * (sx / limX) + (sz / limZ) * (sz / limZ);
			if (ellip > 1.0f) {
				swingViolated = true;
				projectOntoEllipse(sx, sz, limX, limZ, this.ellipseOut);
				sx = this.ellipseOut[0];
				sz = this.ellipseOut[1];
			}
		}

		// Apply hard anatomical cone/twist limit correction
		if (twistViolated || swingViolated) {
			Quaternionf clampedSwingQ = new Quaternionf();
			if (swingViolated) {
				float rx = sx * this.swingAxisXLocal.x + sz * this.swingAxisZLocal.x;
				float ry = sx * this.swingAxisXLocal.y + sz * this.swingAxisZLocal.y;
				float rz = sx * this.swingAxisXLocal.z + sz * this.swingAxisZLocal.z;
				float ang = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
				if (ang > 1e-5f) {
					RotationUtils.fromAxisAngleRad(clampedSwingQ, rx / ang, ry / ang, rz / ang, ang);
				}
			} else {
				clampedSwingQ.set(this.qSwing);
			}

			Quaternionf clampedTwistQ = RotationUtils.fromAxisAngleRad(
				new Quaternionf(),
				this.twistAxisLocal.x,
				this.twistAxisLocal.y,
				this.twistAxisLocal.z,
				clampedTwist
			);

			// Target world orientation of child: qParent * qGoal * clampedSwing * clampedTwist
			this.qTargetWorld.set(this.parent.rot).mul(this.qGoal).mul(clampedSwingQ).mul(clampedTwistQ).normalize();
			applyAngularAlignment(this.qTargetWorld, 1.2e-5f / (dt * dt), 1.0f);
		}

		// Apply soft Euphoria muscle tone + residual ligament stiffness toward qGoal
		float toneStrength = (residualStiffness + muscleTone) * this.stiffness;
		if (toneStrength > 0.01f) {
			this.qTargetWorld.set(this.parent.rot).mul(this.qGoal).normalize();
			// Higher compliance = softer muscle spring that yields heavily under gravity & impacts
			float compliance = 0.0085f / (Math.max(toneStrength, 0.02f) * dt * dt);
			applyAngularAlignment(this.qTargetWorld, compliance, 0.35f);
		}
	}

	private void applyAngularAlignment(Quaternionf targetChildWorldRot, float complianceTilde, float maxFraction) {
		this.child.rot.conjugate(this.qCorr);
		targetChildWorldRot.mul(this.qCorr, this.qCorr);
		if (this.qCorr.w < 0.0f) {
			this.qCorr.set(-this.qCorr.x, -this.qCorr.y, -this.qCorr.z, -this.qCorr.w);
		}

		float vLen = (float) Math.sqrt(this.qCorr.x * this.qCorr.x + this.qCorr.y * this.qCorr.y + this.qCorr.z * this.qCorr.z);
		if (vLen < 1e-5f) {
			return;
		}
		float angle = 2.0f * (float) Math.atan2(vLen, Math.max(this.qCorr.w, 1e-6f));
		if (angle < 1e-4f) {
			return;
		}

		float invL = 1.0f / vLen;
		this.n.set(this.qCorr.x * invL, this.qCorr.y * invL, this.qCorr.z * invL);

		this.parent.computeWorldInvInertia(this.invIA);
		this.child.computeWorldInvInertia(this.invIB);
		this.invIA.transform(this.n, this.tmpA);
		this.invIB.transform(this.n, this.tmpB);

		float wA = this.n.dot(this.tmpA);
		float wB = this.n.dot(this.tmpB);
		float denom = wA + wB + complianceTilde;
		if (denom < 1e-9f) {
			return;
		}

		float lambda = Math.min(angle / denom, (angle * maxFraction) / Math.max(wA + wB, 1e-6f));
		this.parent.applyWorldRotationDelta(-lambda * this.tmpA.x, -lambda * this.tmpA.y, -lambda * this.tmpA.z);
		this.child.applyWorldRotationDelta(lambda * this.tmpB.x, lambda * this.tmpB.y, lambda * this.tmpB.z);
	}

	/**
	 * Applies viscous + dry joint friction to relative angular velocity so limbs carry heavy momentum
	 * instead of fluttering like light strings.
	 */
	public void applyAngularDamping(float dt, float muscleTone, float globalJointDamping) {
		float relX = this.child.angVel.x - this.parent.angVel.x;
		float relY = this.child.angVel.y - this.parent.angVel.y;
		float relZ = this.child.angVel.z - this.parent.angVel.z;
		float relSq = relX * relX + relY * relY + relZ * relZ;
		if (relSq < 1e-8f) {
			return;
		}

		float rate = (5.5f + 14.0f * muscleTone) * this.damping * globalJointDamping;
		float dampFraction = 1.0f - (float) Math.exp(-rate * dt);

		// Extra dry friction when relative spin is slow so resting limbs settle cleanly
		float relLen = (float) Math.sqrt(relSq);
		if (relLen < 1.2f) {
			dampFraction = Math.min(0.95f, dampFraction + 0.14f * (1.0f - relLen / 1.2f));
		}

		this.parent.computeWorldInvInertia(this.invIA);
		this.child.computeWorldInvInertia(this.invIB);
		float totalInvM = this.parent.invMass + this.child.invMass;
		float wChildShare = this.child.invMass / Math.max(totalInvM, 1e-5f);
		float wParentShare = 1.0f - wChildShare;

		this.child.angVel.x -= relX * dampFraction * wChildShare;
		this.child.angVel.y -= relY * dampFraction * wChildShare;
		this.child.angVel.z -= relZ * dampFraction * wChildShare;

		this.parent.angVel.x += relX * dampFraction * wParentShare;
		this.parent.angVel.y += relY * dampFraction * wParentShare;
		this.parent.angVel.z += relZ * dampFraction * wParentShare;
	}

	/**
	 * Projects an exterior swing pair (sx, sz) onto the nearest point on the asymmetric ellipse
	 * (x / limX)^2 + (z / limZ)^2 = 1 via monotone Newton iteration on the Lagrange multiplier.
	 * Unlike radial scaling toward the origin, nearest-point projection on elongated anatomical
	 * cones (e.g. hip flexion vs adduction) corrects only the violated axis without snapping
	 * the orthogonal axis and injecting explosive angular velocity.
	 */
	private static void projectOntoEllipse(float sx, float sz, float limX, float limZ, float[] out) {
		float signX = sx >= 0.0f ? 1.0f : -1.0f;
		float signZ = sz >= 0.0f ? 1.0f : -1.0f;
		float px = Math.abs(sx);
		float pz = Math.abs(sz);
		float a = Math.max(limX, 0.02f);
		float b = Math.max(limZ, 0.02f);

		if (px < 1e-6f) {
			out[0] = 0.0f;
			out[1] = signZ * Math.min(pz, b);
			return;
		}
		if (pz < 1e-6f) {
			out[0] = signX * Math.min(px, a);
			out[1] = 0.0f;
			return;
		}

		float a2 = a * a;
		float b2 = b * b;
		float t = Math.max(0.0f, Math.max(a * px - a2, b * pz - b2));
		for (int iter = 0; iter < 6; iter++) {
			float da = t + a2;
			float db = t + b2;
			float rx = (a * px) / da;
			float rz = (b * pz) / db;
			float g = rx * rx + rz * rz - 1.0f;
			if (Math.abs(g) < 1e-6f) {
				break;
			}
			float dg = -2.0f * ((rx * rx) / da + (rz * rz) / db);
			if (dg > -1e-12f) {
				break;
			}
			t = Math.max(0.0f, t - g / dg);
		}
		float cx = (a2 * px) / (t + a2);
		float cz = (b2 * pz) / (t + b2);
		float check = (cx / a) * (cx / a) + (cz / b) * (cz / b);
		if (check > 1.0001f) {
			float s = 1.0f / (float) Math.sqrt(check);
			cx *= s;
			cz *= s;
		}
		out[0] = signX * cx;
		out[1] = signZ * cz;
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(max, v));
	}
}
