package com.kineticragdoll.physics;

import java.util.ArrayList;
import java.util.List;

/**
 * Clips a circular/square ground blood pool footprint strictly against solid block top surfaces
 * and subtracts overlapping upper boxes (such as stair risers or fences) so puddles never float
 * off ledges or clip inside walls.
 */
public final class BloodPoolClipper {
	public record ClippedPatch(
		float minX,
		float y,
		float minZ,
		float maxX,
		float maxZ,
		float u0,
		float v0,
		float u1,
		float v1
	) {
	}

	private record Rect2D(double minX, double minZ, double maxX, double maxZ) {
	}

	private BloodPoolClipper() {
	}

	public static void clipPoolToColliders(
		double centerX,
		double centerY,
		double centerZ,
		float radius,
		List<WorldCollider.ColliderBox> colliders,
		List<ClippedPatch> out
	) {
		out.clear();
		if (radius <= 0.02f || colliders.isEmpty()) {
			return;
		}

		double poolMinX = centerX - radius;
		double poolMaxX = centerX + radius;
		double poolMinZ = centerZ - radius;
		double poolMaxZ = centerZ + radius;
		double invDiam = 1.0 / (2.0 * radius);

		List<Rect2D> working = new ArrayList<>(8);
		List<Rect2D> next = new ArrayList<>(8);

		for (int i = 0; i < colliders.size(); i++) {
			WorldCollider.ColliderBox box = colliders.get(i);
			double topY = box.maxY();
			if (topY < centerY - 0.36 || topY > centerY + 0.16) {
				continue;
			}

			double cx0 = Math.max(poolMinX, box.minX());
			double cx1 = Math.min(poolMaxX, box.maxX());
			double cz0 = Math.max(poolMinZ, box.minZ());
			double cz1 = Math.min(poolMaxZ, box.maxZ());
			if (cx1 - cx0 < 0.015 || cz1 - cz0 < 0.015) {
				continue;
			}

			working.clear();
			working.add(new Rect2D(cx0, cz0, cx1, cz1));

			// Subtract any higher collider resting directly on or above this top surface (e.g. stair step / wall)
			for (int j = 0; j < colliders.size() && !working.isEmpty(); j++) {
				if (i == j) {
					continue;
				}
				WorldCollider.ColliderBox blocker = colliders.get(j);
				if (blocker.minY() <= topY + 0.02 && blocker.maxY() > topY + 0.04) {
					next.clear();
					for (int k = 0; k < working.size(); k++) {
						subtractRect(working.get(k), blocker.minX(), blocker.minZ(), blocker.maxX(), blocker.maxZ(), next);
					}
					List<Rect2D> tmp = working;
					working = next;
					next = tmp;
				}
			}

			float renderY = (float) topY + 0.0045f;
			for (int k = 0; k < working.size(); k++) {
				Rect2D r = working.get(k);
				if (r.maxX - r.minX < 0.015 || r.maxZ - r.minZ < 0.015) {
					continue;
				}
				float u0 = (float) ((r.minX - poolMinX) * invDiam);
				float u1 = (float) ((r.maxX - poolMinX) * invDiam);
				float v0 = (float) ((r.minZ - poolMinZ) * invDiam);
				float v1 = (float) ((r.maxZ - poolMinZ) * invDiam);
				out.add(new ClippedPatch(
					(float) r.minX,
					renderY,
					(float) r.minZ,
					(float) r.maxX,
					(float) r.maxZ,
					u0,
					v0,
					u1,
					v1
				));
			}
		}
	}

	private static void subtractRect(Rect2D r, double bx0, double bz0, double bx1, double bz1, List<Rect2D> out) {
		double ix0 = Math.max(r.minX, bx0);
		double ix1 = Math.min(r.maxX, bx1);
		double iz0 = Math.max(r.minZ, bz0);
		double iz1 = Math.min(r.maxZ, bz1);
		if (ix1 <= ix0 || iz1 <= iz0) {
			out.add(r);
			return;
		}
		if (ix0 > r.minX + 1e-4) {
			out.add(new Rect2D(r.minX, r.minZ, ix0, r.maxZ));
		}
		if (ix1 < r.maxX - 1e-4) {
			out.add(new Rect2D(ix1, r.minZ, r.maxX, r.maxZ));
		}
		if (iz0 > r.minZ + 1e-4) {
			out.add(new Rect2D(ix0, r.minZ, ix1, iz0));
		}
		if (iz1 < r.maxZ - 1e-4) {
			out.add(new Rect2D(ix0, iz1, ix1, r.maxZ));
		}
	}
}
