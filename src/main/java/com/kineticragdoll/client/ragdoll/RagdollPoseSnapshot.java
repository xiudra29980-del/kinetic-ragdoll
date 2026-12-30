package com.kineticragdoll.client.ragdoll;

import java.util.Map;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Immutable per-frame snapshot of every simulated part's target transform in Entity Model Root Space,
 * safe to attach to LivingEntityRenderState across the extraction -> feature render pipeline.
 */
public record RagdollPoseSnapshot(
	Map<String, PartTarget> targets,
	float sinkOffsetY
) {
	public record PartTarget(Vector3f modelPivotPx, Quaternionf modelRot) {
	}

	public static PartTarget computeTarget(
		Matrix4f renderBaseInv,
		Vector3f pivotWorld,
		Vector3f stateOriginWorld,
		Quaternionf partRotWorld
	) {
		float rx = pivotWorld.x - stateOriginWorld.x;
		float ry = pivotWorld.y - stateOriginWorld.y;
		float rz = pivotWorld.z - stateOriginWorld.z;

		Vector3f modelPosBlocks = renderBaseInv.transformPosition(rx, ry, rz, new Vector3f());
		Vector3f modelPosPx = modelPosBlocks.mul(16.0f);

		// renderBase rotation is Scale(-1,-1,1) == RotZ(180 deg), whose inverse is RotZ(180 deg)
		Quaternionf rotZ180 = new Quaternionf(0.0f, 0.0f, 1.0f, 0.0f);
		Quaternionf modelRot = rotZ180.mul(partRotWorld, new Quaternionf()).normalize();
		return new PartTarget(modelPosPx, modelRot);
	}
}
