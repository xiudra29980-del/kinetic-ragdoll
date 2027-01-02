package com.kineticragdoll.physics;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * A 6-DOF rigid body segment representing an anatomical part (torso, head, limb, etc.)
 * with full 3D oriented box inertia tensor and center-of-mass tracking.
 */
public final class RigidBodyPart {
	public enum PartRole {
		CORE,
		HEAD,
		ARM,
		LEG,
		WING,
		TAIL,
		APPENDAGE
	}

	public final int index;
	public final String name;
	public final PartRole role;

	public final Vector3f pos = new Vector3f();
	public final Vector3f prevPos = new Vector3f();
	public final Quaternionf rot = new Quaternionf();
	public final Quaternionf prevRot = new Quaternionf();

	public final Vector3f vel = new Vector3f();
	public final Vector3f angVel = new Vector3f();

	/** Half-extents of the oriented collision box in meters/blocks along local X, Y, Z. */
	public final Vector3f halfExtents = new Vector3f();
	/** Offset from this body's COM to the visual ModelPart pivot in local part coordinates. */
	public final Vector3f pivotOffsetLocal = new Vector3f();
	/** Longest local axis index (0=X, 1=Y, 2=Z) and capsule half-length / radius for self-collision. */
	public final Vector3f capsuleAxisLocal = new Vector3f(0.0f, 1.0f, 0.0f);
	public final float capsuleHalfLength;
	public final float capsuleRadius;

	public final float mass;
	public final float invMass;
	public final Vector3f invInertiaLocal = new Vector3f();
	public final float boundingRadius;

	public boolean sleeping;
	public boolean inWater;
	public boolean wasInWater;
	public boolean inLava;
	public boolean wasInLava;
	public float lastImpactSpeed;

	// Per-substep bookkeeping for unilateral XPBD positional-projection pop suppression
	float predictedVelY;
	float substepUpwardPushY;
	float substepMaxFloorImpact;
	float substepMaxCorpseImpact;

	// Scratch matrices reused on physics thread to avoid per-substep allocations
	private final Matrix3f scratchRot = new Matrix3f();
	private final Matrix3f scratchRotT = new Matrix3f();
	private final Matrix3f scratchScaled = new Matrix3f();

	public RigidBodyPart(
		int index,
		String name,
		PartRole role,
		Vector3f initialComPos,
		Quaternionf initialRot,
		Vector3f halfExtents,
		Vector3f pivotOffsetLocal,
		float mass
	) {
		this.index = index;
		this.name = name;
		this.role = role;
		this.pos.set(initialComPos);
		this.prevPos.set(initialComPos);
		this.rot.set(initialRot).normalize();
		this.prevRot.set(this.rot);

		float hx = Math.max(halfExtents.x, 0.045f);
		float hy = Math.max(halfExtents.y, 0.045f);
		float hz = Math.max(halfExtents.z, 0.045f);
		this.halfExtents.set(hx, hy, hz);
		this.pivotOffsetLocal.set(pivotOffsetLocal);

		this.mass = Math.max(mass, 1.0f);
		this.invMass = 1.0f / this.mass;

		float w = 2.0f * hx;
		float h = 2.0f * hy;
		float d = 2.0f * hz;
		float ix = (this.mass / 12.0f) * (h * h + d * d);
		float iy = (this.mass / 12.0f) * (w * w + d * d);
		float iz = (this.mass / 12.0f) * (w * w + h * h);
		this.invInertiaLocal.set(1.0f / Math.max(ix, 1e-4f), 1.0f / Math.max(iy, 1e-4f), 1.0f / Math.max(iz, 1e-4f));
		this.boundingRadius = (float) Math.sqrt(hx * hx + hy * hy + hz * hz);

		// Determine capsule axis for clean self-collision between non-adjacent limbs
		if (hy >= hx && hy >= hz) {
			this.capsuleAxisLocal.set(0.0f, 1.0f, 0.0f);
			this.capsuleRadius = Math.min(hx, hz) * 0.85f;
			this.capsuleHalfLength = Math.max(0.0f, hy - this.capsuleRadius);
		} else if (hx >= hy && hx >= hz) {
			this.capsuleAxisLocal.set(1.0f, 0.0f, 0.0f);
			this.capsuleRadius = Math.min(hy, hz) * 0.85f;
			this.capsuleHalfLength = Math.max(0.0f, hx - this.capsuleRadius);
		} else {
			this.capsuleAxisLocal.set(0.0f, 0.0f, 1.0f);
			this.capsuleRadius = Math.min(hx, hy) * 0.85f;
			this.capsuleHalfLength = Math.max(0.0f, hz - this.capsuleRadius);
		}
	}

	public void computeWorldInvInertia(Matrix3f out) {
		this.scratchRot.set(this.rot);
		this.scratchRotT.set(this.scratchRot).transpose();
		this.scratchScaled.set(this.scratchRot);
		this.scratchScaled.m00 *= this.invInertiaLocal.x;
		this.scratchScaled.m01 *= this.invInertiaLocal.x;
		this.scratchScaled.m02 *= this.invInertiaLocal.x;
		this.scratchScaled.m10 *= this.invInertiaLocal.y;
		this.scratchScaled.m11 *= this.invInertiaLocal.y;
		this.scratchScaled.m12 *= this.invInertiaLocal.y;
		this.scratchScaled.m20 *= this.invInertiaLocal.z;
		this.scratchScaled.m21 *= this.invInertiaLocal.z;
		this.scratchScaled.m22 *= this.invInertiaLocal.z;
		this.scratchScaled.mul(this.scratchRotT, out);
	}

	public void applyWorldRotationDelta(float dx, float dy, float dz) {
		float lenSq = dx * dx + dy * dy + dz * dz;
		if (lenSq < 1e-14f) {
			return;
		}
		// Clamp single-substep angular correction to avoid numerical flip
		if (lenSq > 0.5f * 0.5f) {
			float scale = 0.5f / (float) Math.sqrt(lenSq);
			dx *= scale;
			dy *= scale;
			dz *= scale;
		}
		float qx = this.rot.x;
		float qy = this.rot.y;
		float qz = this.rot.z;
		float qw = this.rot.w;
		// dq = 0.5 * (0, dx, dy, dz) * q
		float rx = 0.5f * (dx * qw + dy * qz - dz * qy);
		float ry = 0.5f * (dy * qw + dz * qx - dx * qz);
		float rz = 0.5f * (dz * qw + dx * qy - dy * qx);
		float rw = 0.5f * (-dx * qx - dy * qy - dz * qz);
		this.rot.set(qx + rx, qy + ry, qz + rz, qw + rw).normalize();
	}

	public void applyImpulseAtOffset(Vector3f impulse, Vector3f rWorld, Matrix3f worldInvI) {
		this.vel.fma(this.invMass, impulse);
		Vector3f torque = new Vector3f(rWorld).cross(impulse);
		worldInvI.transform(torque);
		this.angVel.add(torque);
		this.sleeping = false;
	}

	public Vector3f getPivotWorldPos(Vector3f out) {
		this.rot.transform(this.pivotOffsetLocal, out);
		return out.add(this.pos);
	}
}
