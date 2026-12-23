package com.kineticragdoll.physics;

import java.util.List;

/**
 * Abstraction over world block geometry and fluid volumes so the rigid-body
 * physics solver can run against both live Minecraft worlds and deterministic tests.
 */
public interface WorldCollider {
	record ColliderBox(
		double minX,
		double minY,
		double minZ,
		double maxX,
		double maxY,
		double maxZ,
		float friction
	) {
		public boolean intersects(double ax0, double ay0, double az0, double ax1, double ay1, double az1) {
			return ax1 > this.minX && ax0 < this.maxX
				&& ay1 > this.minY && ay0 < this.maxY
				&& az1 > this.minZ && az0 < this.maxZ;
		}
	}

	record FluidSample(float submergedFactor, float flowX, float flowY, float flowZ, boolean isLava) {
		public static final FluidSample DRY = new FluidSample(0.0f, 0.0f, 0.0f, 0.0f, false);
	}

	void collectBlockColliders(
		double minX,
		double minY,
		double minZ,
		double maxX,
		double maxY,
		double maxZ,
		List<ColliderBox> out
	);

	default FluidSample sampleFluid(double x, double y, double z) {
		return FluidSample.DRY;
	}

	default FluidSample sampleFluid(double x, double y, double z, float halfHeight) {
		return sampleFluid(x, y, z);
	}
}
