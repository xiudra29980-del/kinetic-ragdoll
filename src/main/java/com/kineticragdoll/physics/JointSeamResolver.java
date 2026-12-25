package com.kineticragdoll.physics;

import java.util.List;
import org.joml.Vector3f;

/**
 * Purely visual post-solve joint seam resolver.
 * Keeps simulated physics bodies and joints untouched while eliminating:
 * 1) tiny XPBD ball-socket pull gaps between connected limbs, and
 * 2) the Minecraft block-model center-pivot V-crack at bent vertical leg hips.
 */
public final class JointSeamResolver {
	private JointSeamResolver() {
	}

	/**
	 * Computes visual world-space pivot positions (one per RigidBodyPart index)
	 * without mutating the underlying physical simulation.
	 */
	public static Vector3f[] computeVisualPivots(RagdollSimulation simulation) {
		List<RigidBodyPart> parts = simulation.getParts();
		int count = parts.size();
		Vector3f[] physPivots = new Vector3f[count];
		Vector3f[] visualPivots = new Vector3f[count];
		for (int i = 0; i < count; i++) {
			RigidBodyPart p = parts.get(i);
			physPivots[i] = p.getPivotWorldPos(new Vector3f());
			visualPivots[i] = new Vector3f(physPivots[i]);
		}

		List<RagdollJoint> joints = simulation.getJoints();
		Vector3f parentSocket = new Vector3f();
		Vector3f parentDelta = new Vector3f();
		Vector3f legAxisWorld = new Vector3f();
		Vector3f restAxisLocalParent = new Vector3f();
		Vector3f restAxisWorld = new Vector3f();

		for (int i = 0; i < joints.size(); i++) {
			RagdollJoint j = joints.get(i);
			int pIdx = j.parent.index;
			int cIdx = j.child.index;
			if (pIdx < 0 || pIdx >= count || cIdx < 0 || cIdx >= count) {
				continue;
			}

			// 1. Snap visual child pivot directly onto parent's exact world socket (zero XPBD pull gap)
			j.parent.rot.transform(j.anchorLocalParent, parentSocket).add(j.parent.pos);
			parentDelta.set(visualPivots[pIdx]).sub(physPivots[pIdx]);
			Vector3f vPivot = visualPivots[cIdx];
			vPivot.set(parentSocket).add(parentDelta);

			// 2. For vertical blocky legs (bipeds, villagers, golems, creepers, quadrupeds),
			// seal the center-pivot V-crack when the leg bends away from its rest axis:
			// shifting by s = h * tan(theta / 2) along (-restAxis - legAxis) brings the leg's
			// outer-top corner cleanly flush with the torso's outer-bottom corner at every angle.
			RigidBodyPart child = j.child;
			if (child.role == RigidBodyPart.PartRole.LEG
				&& child.halfExtents.y > Math.max(child.halfExtents.x, child.halfExtents.z) * 1.25f) {
				child.rot.transform(j.twistAxisLocal, legAxisWorld);
				float legLenSq = legAxisWorld.lengthSquared();
				j.restRelRot.transform(j.twistAxisLocal, restAxisLocalParent);
				j.parent.rot.transform(restAxisLocalParent, restAxisWorld);
				float restLenSq = restAxisWorld.lengthSquared();
				if (legLenSq > 1e-6f && restLenSq > 1e-6f) {
					legAxisWorld.div((float) Math.sqrt(legLenSq));
					restAxisWorld.div((float) Math.sqrt(restLenSq));
					float cosTheta = Math.max(-0.95f, Math.min(1.0f, restAxisWorld.dot(legAxisWorld)));
					float theta = (float) Math.acos(cosTheta);
					if (theta > 0.03f) {
						float halfThickness = Math.min(child.halfExtents.x, child.halfExtents.z);
						// 0.92 factor seals the V-crack seamlessly while keeping opposite corner inside torso (zero Z-fighting)
						float tuck = Math.min(
							0.92f * halfThickness * (float) Math.tan(theta * 0.5f),
							0.92f * halfThickness
						);
						vPivot.fma(-tuck, restAxisWorld).fma(-tuck, legAxisWorld);
					}
				}
			}
		}

		return visualPivots;
	}
}
