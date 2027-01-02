package com.kineticragdoll.physics;

import org.joml.Vector3f;

/**
 * Pure-math exterior cube-face decal projector for limb wounds (slashes, arrow punctures,
 * bone cracks, and metallic gouges). Guarantees every wound quad sits flush outside a limb's
 * struck face with zero Z-fighting and zero overhang beyond thin arms or legs.
 */
public final class WoundSurfaceProjector {
	public record ProjectedQuad(
		Vector3f centerLocal,
		Vector3f normalLocal,
		Vector3f uAxisLocal,
		Vector3f vAxisLocal,
		float halfU,
		float halfV,
		boolean flipU,
		boolean flipV,
		boolean swapUV
	) {
		/** Computes the 4 counter-clockwise corner positions (facing outward along +normalLocal). */
		public void writeCorners(Vector3f c0, Vector3f c1, Vector3f c2, Vector3f c3) {
			c0.set(this.centerLocal).fma(-this.halfU, this.uAxisLocal).fma(-this.halfV, this.vAxisLocal);
			c1.set(this.centerLocal).fma(this.halfU, this.uAxisLocal).fma(-this.halfV, this.vAxisLocal);
			c2.set(this.centerLocal).fma(this.halfU, this.uAxisLocal).fma(this.halfV, this.vAxisLocal);
			c3.set(this.centerLocal).fma(-this.halfU, this.uAxisLocal).fma(this.halfV, this.vAxisLocal);
		}
	}

	private WoundSurfaceProjector() {
	}

	public static ProjectedQuad projectOntoSymmetricBox(
		Vector3f halfExtents,
		Vector3f localHitPos,
		Vector3f localInwardDir,
		float targetHalfU,
		float targetHalfV,
		float surfaceOffset,
		int orientationSeed
	) {
		return projectOntoBox(
			-halfExtents.x, -halfExtents.y, -halfExtents.z,
			halfExtents.x, halfExtents.y, halfExtents.z,
			localHitPos,
			localInwardDir,
			targetHalfU,
			targetHalfV,
			surfaceOffset,
			orientationSeed
		);
	}

	public static ProjectedQuad projectOntoBox(
		float minX, float minY, float minZ,
		float maxX, float maxY, float maxZ,
		Vector3f localHitPos,
		Vector3f localInwardDir,
		float targetHalfU,
		float targetHalfV,
		float surfaceOffset,
		int orientationSeed
	) {
		float sx = Math.max(0.02f, maxX - minX);
		float sy = Math.max(0.02f, maxY - minY);
		float sz = Math.max(0.02f, maxZ - minZ);

		float px = clamp(localHitPos.x, minX, maxX);
		float py = clamp(localHitPos.y, minY, maxY);
		float pz = clamp(localHitPos.z, minZ, maxZ);

		// Outward attack direction (-localInwardDir) points toward the face that actually took the hit
		Vector3f outPref = new Vector3f();
		if (localInwardDir != null && localInwardDir.lengthSquared() > 1e-5f) {
			outPref.set(localInwardDir).negate().normalize();
		}

		// Score all 6 faces (+X, -X, +Y, -Y, +Z, -Z): lower score wins
		float[] distNorm = {
			(maxX - px) / sx,
			(px - minX) / sx,
			(maxY - py) / sy,
			(py - minY) / sy,
			(maxZ - pz) / sz,
			(pz - minZ) / sz
		};
		float[] faceDot = {
			outPref.x, -outPref.x,
			outPref.y, -outPref.y,
			outPref.z, -outPref.z
		};

		int bestFace = 0;
		float bestScore = Float.POSITIVE_INFINITY;
		for (int f = 0; f < 6; f++) {
			// Strongly prefer faces that face the incoming weapon/arrow while staying near the hit point
			float alignmentPenalty = (1.0f - faceDot[f]) * 0.42f;
			float score = distNorm[f] + alignmentPenalty;
			if (score < bestScore) {
				bestScore = score;
				bestFace = f;
			}
		}

		Vector3f normal = new Vector3f();
		Vector3f uAxis = new Vector3f();
		Vector3f vAxis = new Vector3f();
		float uMin, uMax, vMin, vMax;
		float uHit, vHit;
		float faceCoord;

		// Choose (uAxis, vAxis) strictly right-handed so uAxis x vAxis == +normal
		switch (bestFace) {
			case 0 -> { // +X
				normal.set(1.0f, 0.0f, 0.0f);
				uAxis.set(0.0f, 0.0f, -1.0f);
				vAxis.set(0.0f, 1.0f, 0.0f);
				// Note: (-Z) x (+Y) = +X
				uMin = -maxZ; uMax = -minZ; uHit = -pz;
				vMin = minY; vMax = maxY; vHit = py;
				faceCoord = maxX + surfaceOffset;
			}
			case 1 -> { // -X
				normal.set(-1.0f, 0.0f, 0.0f);
				uAxis.set(0.0f, 0.0f, 1.0f);
				vAxis.set(0.0f, 1.0f, 0.0f);
				// (+Z) x (+Y) = -X
				uMin = minZ; uMax = maxZ; uHit = pz;
				vMin = minY; vMax = maxY; vHit = py;
				faceCoord = minX - surfaceOffset;
			}
			case 2 -> { // +Y
				normal.set(0.0f, 1.0f, 0.0f);
				uAxis.set(1.0f, 0.0f, 0.0f);
				vAxis.set(0.0f, 0.0f, -1.0f);
				// (+X) x (-Z) = +Y
				uMin = minX; uMax = maxX; uHit = px;
				vMin = -maxZ; vMax = -minZ; vHit = -pz;
				faceCoord = maxY + surfaceOffset;
			}
			case 3 -> { // -Y
				normal.set(0.0f, -1.0f, 0.0f);
				uAxis.set(1.0f, 0.0f, 0.0f);
				vAxis.set(0.0f, 0.0f, 1.0f);
				// (+X) x (+Z) = -Y
				uMin = minX; uMax = maxX; uHit = px;
				vMin = minZ; vMax = maxZ; vHit = pz;
				faceCoord = minY - surfaceOffset;
			}
			case 4 -> { // +Z
				normal.set(0.0f, 0.0f, 1.0f);
				uAxis.set(1.0f, 0.0f, 0.0f);
				vAxis.set(0.0f, 1.0f, 0.0f);
				// (+X) x (+Y) = +Z
				uMin = minX; uMax = maxX; uHit = px;
				vMin = minY; vMax = maxY; vHit = py;
				faceCoord = maxZ + surfaceOffset;
			}
			default -> { // -Z
				normal.set(0.0f, 0.0f, -1.0f);
				uAxis.set(-1.0f, 0.0f, 0.0f);
				vAxis.set(0.0f, 1.0f, 0.0f);
				// (-X) x (+Y) = -Z
				uMin = -maxX; uMax = -minX; uHit = -px;
				vMin = minY; vMax = maxY; vHit = py;
				faceCoord = minZ - surfaceOffset;
			}
		}

		float uSpan = Math.max(0.02f, uMax - uMin);
		float vSpan = Math.max(0.02f, vMax - vMin);
		// Strictly clamp decal half-extents inside the struck face so wounds NEVER overhang thin limbs
		float halfU = Math.min(Math.max(0.02f, targetHalfU), uSpan * 0.47f);
		float halfV = Math.min(Math.max(0.02f, targetHalfV), vSpan * 0.47f);

		float uCenter = clamp(uHit, uMin + halfU, uMax - halfU);
		float vCenter = clamp(vHit, vMin + halfV, vMax - halfV);

		Vector3f center = new Vector3f();
		switch (bestFace) {
			case 0 -> center.set(faceCoord, vCenter, -uCenter);
			case 1 -> center.set(faceCoord, vCenter, uCenter);
			case 2 -> center.set(uCenter, faceCoord, -vCenter);
			case 3 -> center.set(uCenter, faceCoord, vCenter);
			case 4 -> center.set(uCenter, vCenter, faceCoord);
			default -> center.set(-uCenter, vCenter, faceCoord);
		}

		boolean flipU = (orientationSeed & 1) != 0;
		boolean flipV = (orientationSeed & 2) != 0;
		boolean swapUV = (orientationSeed & 4) != 0;

		return new ProjectedQuad(center, normal, uAxis, vAxis, halfU, halfV, flipU, flipV, swapUV);
	}

	private static float clamp(float v, float lo, float hi) {
		if (lo > hi) {
			return 0.5f * (lo + hi);
		}
		return Math.max(lo, Math.min(hi, v));
	}
}
