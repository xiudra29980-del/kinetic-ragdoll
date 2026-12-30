package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.mixin.ModelPartAccessor;
import com.kineticragdoll.physics.RotationUtils;
//? if legacy_render {
/*import java.util.List;
import net.minecraft.client.model.EntityModel;*/
//?}
import java.util.Map;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Applies a simulated RagdollPoseSnapshot back onto any EntityModel or RenderLayer Model
 * (including armor models, profession layers, sheep wool, and eyes) by matching ModelPart names.
 */
public final class ModelPoseApplier {
	private ModelPoseApplier() {
	}

	//? if modern_render {
	public static void apply(Model<?> model, RagdollPoseSnapshot snapshot) {
		if (model == null || snapshot == null) {
			return;
		}
		ModelPart root = model.root();
		applyRecursive(
			"root",
			null,
			root,
			snapshot.targets(),
			new Vector3f(0.0f, 0.0f, 0.0f),
			new Quaternionf(),
			new Vector3f(1.0f, 1.0f, 1.0f),
			1.0f
		);
	}
	//?} else {
	/*public static void apply(Model model, RagdollPoseSnapshot snapshot) {
		if (model == null || snapshot == null) {
			return;
		}
		RagdollRenderContext.ActiveRender active = RagdollRenderContext.current();
		if (active != null) {
			active.trackSecondaryModelForReset(model);
		}
		boolean young = model instanceof EntityModel<?> em && em.young;
		List<ModelRigHelper.TopLevelPart> sections = ModelRigHelper.getTopLevelParts(model, young);
		for (int i = 0; i < sections.size(); i++) {
			ModelRigHelper.TopLevelPart sec = sections.get(i);
			applyRecursive(
				sec.name(),
				null,
				sec.part(),
				snapshot.targets(),
				new Vector3f(0.0f, 0.0f, 0.0f),
				new Quaternionf(),
				new Vector3f(1.0f, 1.0f, 1.0f),
				sec.groupScale()
			);
		}
	}*/
	//?}

	private static void applyRecursive(
		String name,
		String parentName,
		ModelPart part,
		Map<String, RagdollPoseSnapshot.PartTarget> targets,
		Vector3f parentPosPx,
		Quaternionf parentRot,
		Vector3f parentScale,
		float extraGroupScale
	) {
		RagdollPoseSnapshot.PartTarget target = parentName != null ? targets.get(parentName + "/" + name) : null;
		if (target == null) {
			target = targets.get(name);
		}
		Vector3f currPosPx;
		Quaternionf currRot;

		if (target != null) {
			Vector3f relPosPx = new Vector3f(target.modelPivotPx()).sub(parentPosPx);
			parentRot.transformInverse(relPosPx);
			float sx = Math.abs(parentScale.x) > 1e-4f ? parentScale.x : 1.0f;
			float sy = Math.abs(parentScale.y) > 1e-4f ? parentScale.y : 1.0f;
			float sz = Math.abs(parentScale.z) > 1e-4f ? parentScale.z : 1.0f;
			relPosPx.div(sx, sy, sz);

			Quaternionf localRot = new Quaternionf(parentRot).conjugate().mul(target.modelRot()).normalize();
			Vector3f euler = RotationUtils.toEulerZYX(localRot, new Vector3f());

			part.x = relPosPx.x;
			part.y = relPosPx.y;
			part.z = relPosPx.z;
			part.xRot = euler.x;
			part.yRot = euler.y;
			part.zRot = euler.z;

			currPosPx = target.modelPivotPx();
			currRot = target.modelRot();
		} else {
			Vector3f scaledOffset = new Vector3f(
				part.x * parentScale.x,
				part.y * parentScale.y,
				part.z * parentScale.z
			);
			parentRot.transform(scaledOffset);
			currPosPx = new Vector3f(parentPosPx).add(scaledOffset);

			Quaternionf localRot = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
			currRot = new Quaternionf(parentRot).mul(localRot).normalize();
		}

		Vector3f currScale = new Vector3f(
			parentScale.x * part.xScale * extraGroupScale,
			parentScale.y * part.yScale * extraGroupScale,
			parentScale.z * part.zScale * extraGroupScale
		);

		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
		for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
			applyRecursive(entry.getKey(), name, entry.getValue(), targets, currPosPx, currRot, currScale, 1.0f);
		}
	}
}
