package com.kineticragdoll.physics;

import java.util.ArrayList;
import java.util.List;

/**
 * Computes vertical wall-drip blood rivulet patches where a ground blood pool overflows an
 * exposed ledge or stair edge. Pure geometry helper so cliff/step clipping stays unit-testable.
 */
public final class BloodWallDripClipper {
	public record WallDripPatch(
		float x0,
		float yTop,
		float z0,
		float x1,
		float yBottom,
		float z1,
		float nx,
		float ny,
		float nz,
		float u0,
		float vTop,
		float u1,
		float vBottom,
		int variantSeed,
		boolean reachedAirBottom
	) {
	}

	private record Interval1D(double min, double max) {
	}

	private static final float WALL_OFFSET = 0.0048f;
	private static final double MIN_OVERFLOW = 0.03;
	private static final double MIN_SPAN = 0.05;
	private static final float DRIP_DELAY_SECONDS = 0.35f;
	private static final float DRIP_GROW_SECONDS = 6.5f;

	private BloodWallDripClipper() {
	}

	public static void clipWallDrips(
		double centerX,
		double centerY,
		double centerZ,
		float currentRadius,
		float maxRadius,
		float ageSeconds,
		List<WorldCollider.ColliderBox> colliders,
		List<WallDripPatch> out
	) {
		out.clear();
		if (currentRadius <= 0.08f || ageSeconds < DRIP_DELAY_SECONDS || colliders.isEmpty()) {
			return;
		}

		// Match the visible circular metaball footprint so transparent quad corners never trigger phantom drips
		double visR = currentRadius * 0.86;
		float t = clamp((ageSeconds - DRIP_DELAY_SECONDS) / DRIP_GROW_SECONDS, 0.0f, 1.0f);
		float eased = 1.0f - (float) Math.pow(1.0f - t, 1.85f);
		if (eased <= 0.01f) {
			return;
		}

		List<Interval1D> spans = new ArrayList<>(4);
		List<Interval1D> nextSpans = new ArrayList<>(4);

		for (int i = 0; i < colliders.size(); i++) {
			WorldCollider.ColliderBox box = colliders.get(i);
			double topY = box.maxY();
			if (topY < centerY - 0.36 || topY > centerY + 0.16) {
				continue;
			}
			// Check each cardinal cliff edge: 0=+X, 1=-X, 2=+Z, 3=-Z
			processEdge(box, i, 1, 0, topY, centerX, centerZ, visR, maxRadius, eased, colliders, spans, nextSpans, out);
			processEdge(box, i, -1, 0, topY, centerX, centerZ, visR, maxRadius, eased, colliders, spans, nextSpans, out);
			processEdge(box, i, 0, 1, topY, centerX, centerZ, visR, maxRadius, eased, colliders, spans, nextSpans, out);
			processEdge(box, i, 0, -1, topY, centerX, centerZ, visR, maxRadius, eased, colliders, spans, nextSpans, out);
		}
	}

	private static void processEdge(
		WorldCollider.ColliderBox box,
		int boxIdx,
		int nx,
		int nz,
		double topY,
		double centerX,
		double centerZ,
		double visR,
		float maxRadius,
		float eased,
		List<WorldCollider.ColliderBox> colliders,
		List<Interval1D> spans,
		List<Interval1D> nextSpans,
		List<WallDripPatch> out
	) {
		double edgePlane = nx != 0 ? (nx > 0 ? box.maxX() : box.minX()) : (nz > 0 ? box.maxZ() : box.minZ());
		double centerPerp = nx != 0 ? centerX : centerZ;
		double centerAlong = nx != 0 ? centerZ : centerX;
		double boxAlongMin = nx != 0 ? box.minZ() : box.minX();
		double boxAlongMax = nx != 0 ? box.maxZ() : box.maxX();

		double signedOutward = nx != 0 ? nx * (centerPerp - edgePlane) : nz * (centerPerp - edgePlane);
		// Distance blood circle extends beyond this face
		double overflow = visR + signedOutward;
		if (overflow <= MIN_OVERFLOW) {
			return;
		}
		// Require the circle to actually overlap the box top side of this edge (not completely past it)
		double perpDist = Math.abs(edgePlane - centerPerp);
		if (perpDist >= visR) {
			// If circle center is already completely past the edge, only drip if center isn't too far away
			if (signedOutward > 0.0 || perpDist > visR) {
				return;
			}
		}

		double halfChord = Math.sqrt(Math.max(0.0, visR * visR - perpDist * perpDist));
		double sMin = Math.max(boxAlongMin, centerAlong - halfChord);
		double sMax = Math.min(boxAlongMax, centerAlong + halfChord);
		if (sMax - sMin < MIN_SPAN) {
			return;
		}

		// Ensure the pool center/footprint overlaps the top face of this box (not an unrelated distant wall)
		double topOverlapMinX = Math.max(centerX - visR, box.minX());
		double topOverlapMaxX = Math.min(centerX + visR, box.maxX());
		double topOverlapMinZ = Math.max(centerZ - visR, box.minZ());
		double topOverlapMaxZ = Math.min(centerZ + visR, box.maxZ());
		if (topOverlapMaxX - topOverlapMinX < 0.02 || topOverlapMaxZ - topOverlapMinZ < 0.02) {
			return;
		}

		spans.clear();
		spans.add(new Interval1D(sMin, sMax));

		double dirSign = nx != 0 ? nx : nz;
		double outerA = dirSign > 0 ? edgePlane + 0.002 : edgePlane - 0.028;
		double outerB = dirSign > 0 ? edgePlane + 0.028 : edgePlane - 0.002;
		double innerA = dirSign > 0 ? edgePlane - 0.030 : edgePlane + 0.002;
		double innerB = dirSign > 0 ? edgePlane - 0.002 : edgePlane + 0.030;

		for (int j = 0; j < colliders.size() && !spans.isEmpty(); j++) {
			if (j == boxIdx) {
				continue;
			}
			WorldCollider.ColliderBox other = colliders.get(j);
			boolean blocksNeighbor = other.maxY() >= topY - 0.04 && other.minY() <= topY + 0.04
				&& overlapsPerp(other, nx != 0, outerA, outerB);
			boolean blocksRim = other.minY() <= topY + 0.02 && other.maxY() > topY + 0.04
				&& overlapsPerp(other, nx != 0, innerA, innerB);

			if (!blocksNeighbor && !blocksRim) {
				continue;
			}

			double oMin = nx != 0 ? other.minZ() : other.minX();
			double oMax = nx != 0 ? other.maxZ() : other.maxX();
			nextSpans.clear();
			for (int k = 0; k < spans.size(); k++) {
				subtractInterval(spans.get(k), oMin, oMax, nextSpans);
			}
			List<Interval1D> tmp = spans;
			spans = nextSpans;
			nextSpans = tmp;
		}

		if (spans.isEmpty()) {
			return;
		}

		float maxDrip = Math.min(1.35f, Math.max(0.18f, (float) overflow * 1.65f + maxRadius * 0.45f));
		float targetLen = maxDrip * eased;
		if (targetLen < 0.025f) {
			return;
		}

		for (int k = 0; k < spans.size(); k++) {
			Interval1D seg = spans.get(k);
			double len = seg.max() - seg.min();
			if (len < MIN_SPAN) {
				continue;
			}

			// Trace continuous vertical wall downward up to 3 stacked blocks
			double wallBottom = box.minY();
			for (int step = 0; step < 3; step++) {
				double bestLower = wallBottom;
				for (int j = 0; j < colliders.size(); j++) {
					WorldCollider.ColliderBox lower = colliders.get(j);
					if (lower.maxY() < wallBottom - 0.02 || lower.minY() >= wallBottom - 0.02) {
						continue;
					}
					double lowerPlane = nx != 0 ? (nx > 0 ? lower.maxX() : lower.minX()) : (nz > 0 ? lower.maxZ() : lower.minZ());
					if (Math.abs(lowerPlane - edgePlane) > 0.025) {
						continue;
					}
					double lMin = nx != 0 ? lower.minZ() : lower.minX();
					double lMax = nx != 0 ? lower.maxZ() : lower.maxX();
					double mid = (seg.min() + seg.max()) * 0.5;
					if (lMin <= mid && lMax >= mid && lower.minY() < bestLower) {
						bestLower = lower.minY();
					}
				}
				if (bestLower < wallBottom - 1e-4) {
					wallBottom = bestLower;
				} else {
					break;
				}
			}

			double desiredBottom = topY - targetLen;
			double yBot = Math.max(desiredBottom, wallBottom);
			boolean blockedByShelf = false;

			// Stop drip at any protruding lower ledge or stair tread directly in front of the wall face
			for (int j = 0; j < colliders.size(); j++) {
				if (j == boxIdx) {
					continue;
				}
				WorldCollider.ColliderBox shelf = colliders.get(j);
				if (shelf.maxY() >= topY - 0.03 || shelf.maxY() <= yBot) {
					continue;
				}
				if (!overlapsPerp(shelf, nx != 0, outerA, outerB)) {
					continue;
				}
				double shMin = nx != 0 ? shelf.minZ() : shelf.minX();
				double shMax = nx != 0 ? shelf.maxZ() : shelf.maxX();
				if (shMax > seg.min() + 0.01 && shMin < seg.max() - 0.01) {
					yBot = shelf.maxY() + 0.004;
					blockedByShelf = true;
				}
			}

			double actualDrop = topY - yBot;
			if (actualDrop < 0.025) {
				continue;
			}
			boolean reachedAirBottom = !blockedByShelf && desiredBottom < wallBottom + 0.015 && actualDrop >= 0.08;

			float planeOffset = (float) (edgePlane + dirSign * WALL_OFFSET);
			float x0, x1, z0, z1;
			if (nx != 0) {
				x0 = planeOffset;
				x1 = planeOffset;
				z0 = (float) seg.min();
				z1 = (float) seg.max();
			} else {
				x0 = (float) seg.min();
				x1 = (float) seg.max();
				z0 = planeOffset;
				z1 = planeOffset;
			}

			float u0 = 0.0f;
			float u1 = clamp((float) (len / 0.72), 0.25f, 1.0f);
			float vFrac = clamp((float) (actualDrop / 0.85), 0.14f, 1.0f);
			float vTop = 1.0f - vFrac;
			float vBottom = 1.0f;
			int variantSeed = Math.abs(boxIdx * 31 + nx * 7 + nz * 13 + k * 5);

			out.add(new WallDripPatch(
				x0, (float) topY + 0.004f, z0,
				x1, (float) yBot, z1,
				nx, 0.0f, nz,
				u0, vTop, u1, vBottom,
				variantSeed,
				reachedAirBottom
			));
		}
	}

	private static boolean overlapsPerp(WorldCollider.ColliderBox box, boolean alongZ, double pMin, double pMax) {
		if (alongZ) {
			return box.maxX() > pMin && box.minX() < pMax;
		}
		return box.maxZ() > pMin && box.minZ() < pMax;
	}

	private static void subtractInterval(Interval1D seg, double bMin, double bMax, List<Interval1D> out) {
		double ix0 = Math.max(seg.min(), bMin);
		double ix1 = Math.min(seg.max(), bMax);
		if (ix1 <= ix0) {
			out.add(seg);
			return;
		}
		if (ix0 > seg.min() + 1e-4) {
			out.add(new Interval1D(seg.min(), ix0));
		}
		if (ix1 < seg.max() - 1e-4) {
			out.add(new Interval1D(ix1, seg.max()));
		}
	}

	private static float clamp(float v, float min, float max) {
		return Math.max(min, Math.min(max, v));
	}
}
