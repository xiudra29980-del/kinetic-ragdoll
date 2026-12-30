package com.kineticragdoll.physics;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Rotation helpers bridging JOML 1.10.5 (MC 1.21.1) and JOML 1.10.8 (MC 1.21.11):
 * - Avoids JOML 1.10.5's upstream getEulerAnglesZYX sign bug (0.5 - x*x + y*y).
 * - Matches JOML 1.10.8's exact fromAxisAngleRad rounding sequence so physics trajectories
 *   remain bit-identical across MC 1.21.1 and MC 1.21.11.
 */
public final class RotationUtils {
	private RotationUtils() {
	}

	/**
	 * Sets {@code dest} from axis-angle using JOML 1.10.8's exact floating-point evaluation order:
	 * {@code s = (1.0f / sqrt(x*x+y*y+z*z)) * sin(angle / 2)}.
	 */
	public static Quaternionf fromAxisAngleRad(
		Quaternionf dest,
		float axisX,
		float axisY,
		float axisZ,
		float angle
	) {
		float hangle = angle / 2.0f;
		float sinAngle = org.joml.Math.sin(hangle);
		float invVLength = 1.0f / org.joml.Math.sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ);
		float s = invVLength * sinAngle;
		return dest.set(
			axisX * s,
			axisY * s,
			axisZ * s,
			org.joml.Math.cosFromSin(sinAngle, hangle)
		);
	}

	/**
	 * Extracts intrinsic Z-Y-X Euler angles (returned as x=X, y=Y, z=Z) such that
	 * {@code new Quaternionf().rotationZYX(dest.z, dest.y, dest.x)} reproduces {@code q}.
	 */
	public static Vector3f toEulerZYX(Quaternionf q, Vector3f dest) {
		float w = q.w;
		float x = q.x;
		float y = q.y;
		float z = q.z;
		float normSq = w * w + x * x + y * y + z * z;
		if (normSq > 1e-12f && Math.abs(normSq - 1.0f) > 1e-6f) {
			float inv = 1.0f / (float) Math.sqrt(normSq);
			w *= inv;
			x *= inv;
			y *= inv;
			z *= inv;
		}

		float sinY = Math.max(-1.0f, Math.min(1.0f, -2.0f * (x * z - w * y)));
		dest.y = (float) Math.asin(sinY);

		if (Math.abs(sinY) < 0.99999f) {
			dest.x = (float) Math.atan2(y * z + w * x, 0.5f - x * x - y * y);
			dest.z = (float) Math.atan2(x * y + w * z, 0.5f - y * y - z * z);
		} else {
			dest.x = (float) Math.atan2(2.0f * (w * x - y * z), 1.0f - 2.0f * (x * x + z * z));
			dest.z = 0.0f;
		}
		return dest;
	}
}
