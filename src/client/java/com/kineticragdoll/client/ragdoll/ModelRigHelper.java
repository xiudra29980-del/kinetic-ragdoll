package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.mixin.AgeableHierarchicalModelAccessor;
import com.kineticragdoll.client.mixin.AgeableListModelAccessor;
import com.kineticragdoll.client.mixin.ModelPartAccessor;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.AgeableHierarchicalModel;
import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.CamelModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;

/**
 * Unified adapter for Minecraft 1.21.1's split EntityModel hierarchies
 * (HierarchicalModel, AgeableListModel, AgeableHierarchicalModel, ListModel, and custom models),
 * preserving canonical snake_case part names and baby-mob group scaling.
 */
public final class ModelRigHelper {
	public record TopLevelPart(
		String name,
		ModelPart part,
		Vector3f groupOffsetBlocks,
		float groupScale
	) {
	}

	private static final Map<Class<?>, Map<String, Field>> PART_FIELDS_CACHE = new ConcurrentHashMap<>();

	private static final Map<String, String> TOP_LEVEL_OVERLAY_PARENTS = Map.ofEntries(
		Map.entry("hat", "head"),
		Map.entry("beak", "head"),
		Map.entry("red_thing", "head"),
		Map.entry("nose", "head"),
		Map.entry("jacket", "body"),
		Map.entry("left_sleeve", "left_arm"),
		Map.entry("right_sleeve", "right_arm"),
		Map.entry("left_pants", "left_leg"),
		Map.entry("right_pants", "right_leg")
	);

	private ModelRigHelper() {
	}

	public static String overlayParentName(String partNameLower) {
		return TOP_LEVEL_OVERLAY_PARENTS.get(partNameLower);
	}

	public static List<TopLevelPart> getTopLevelParts(Model model, boolean young) {
		List<TopLevelPart> out = new ArrayList<>();
		if (model instanceof CamelModel camel) {
			float scale = young ? 0.45F : 1.0F;
			Vector3f offset = young ? new Vector3f(0.0f, 1.834375F, 0.0f) : new Vector3f();
			out.add(new TopLevelPart("root", camel.root(), offset, scale));
			return out;
		}
		if (model instanceof AgeableHierarchicalModel<?> ahm) {
			AgeableHierarchicalModelAccessor acc = (AgeableHierarchicalModelAccessor) ahm;
			float scale = young ? acc.kineticRagdoll$getYoungScaleFactor() : 1.0F;
			Vector3f offset = young ? new Vector3f(0.0f, acc.kineticRagdoll$getBodyYOffset() / 16.0F, 0.0F) : new Vector3f();
			out.add(new TopLevelPart("root", ahm.root(), offset, scale));
			return out;
		}
		if (model instanceof HierarchicalModel<?> hm) {
			out.add(new TopLevelPart("root", hm.root(), new Vector3f(), 1.0F));
			return out;
		}

		IdentityHashMap<ModelPart, String> names = resolvePartNames(model);
		if (model instanceof AgeableListModel<?> alm) {
			AgeableListModelAccessor acc = (AgeableListModelAccessor) alm;
			float headScale = 1.0F;
			Vector3f headOffset = new Vector3f();
			float bodyScale = 1.0F;
			Vector3f bodyOffset = new Vector3f();
			if (young) {
				if (acc.kineticRagdoll$getScaleHead()) {
					headScale = 1.5F / acc.kineticRagdoll$getBabyHeadScale();
				}
				headOffset.set(0.0F, acc.kineticRagdoll$getBabyYHeadOffset() / 16.0F, acc.kineticRagdoll$getBabyZHeadOffset() / 16.0F);
				bodyScale = 1.0F / acc.kineticRagdoll$getBabyBodyScale();
				bodyOffset.set(0.0F, acc.kineticRagdoll$getBodyYOffset() / 16.0F, 0.0F);
			}
			int idx = 0;
			for (ModelPart mp : acc.kineticRagdoll$invokeHeadParts()) {
				String name = names.getOrDefault(mp, "head_part_" + (idx++));
				out.add(new TopLevelPart(name, mp, headOffset, headScale));
			}
			for (ModelPart mp : acc.kineticRagdoll$invokeBodyParts()) {
				String name = names.getOrDefault(mp, "body_part_" + (idx++));
				out.add(new TopLevelPart(name, mp, bodyOffset, bodyScale));
			}
			return out;
		}
		if (model instanceof ListModel<?> lm) {
			int idx = 0;
			for (ModelPart mp : lm.parts()) {
				String name = names.getOrDefault(mp, "part_" + (idx++));
				out.add(new TopLevelPart(name, mp, new Vector3f(), 1.0F));
			}
			return out;
		}

		// Generic fallback: reflect ModelPart fields (e.g. RabbitModel, LlamaModel, custom mod EntityModels)
		Map<String, Field> fields = getPartFields(model.getClass());
		IdentityHashMap<ModelPart, Boolean> seen = new IdentityHashMap<>();
		for (Map.Entry<String, Field> entry : fields.entrySet()) {
			try {
				Object val = entry.getValue().get(model);
				if (val instanceof ModelPart mp && seen.put(mp, Boolean.TRUE) == null) {
					out.add(new TopLevelPart(toSnakeCase(entry.getKey()), mp, new Vector3f(), 1.0F));
				}
			} catch (IllegalAccessException ignored) {
			}
		}
		return out;
	}

	/**
	 * Returns every unique ModelPart reachable on a Model (sections, recursive children, and fields).
	 */
	public static List<ModelPart> collectAllUniqueParts(Model model) {
		List<ModelPart> result = new ArrayList<>();
		if (model == null) {
			return result;
		}
		Set<ModelPart> visited = Collections.newSetFromMap(new IdentityHashMap<>());
		List<TopLevelPart> sections = getTopLevelParts(model, false);
		for (int i = 0; i < sections.size(); i++) {
			collectPartsRecursive(sections.get(i).part(), visited, result);
		}
		for (Field f : getPartFields(model.getClass()).values()) {
			try {
				Object val = f.get(model);
				if (val instanceof ModelPart mp) {
					collectPartsRecursive(mp, visited, result);
				}
			} catch (IllegalAccessException ignored) {
			}
		}
		return result;
	}

	public static void resetModelPoses(Model model) {
		List<ModelPart> parts = collectAllUniqueParts(model);
		for (int i = 0; i < parts.size(); i++) {
			parts.get(i).resetPose();
		}
	}

	private static void collectPartsRecursive(ModelPart part, Set<ModelPart> visited, List<ModelPart> out) {
		if (part == null || !visited.add(part)) {
			return;
		}
		out.add(part);
		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
		for (ModelPart child : children.values()) {
			collectPartsRecursive(child, visited, out);
		}
	}

	private static IdentityHashMap<ModelPart, String> resolvePartNames(Model model) {
		IdentityHashMap<ModelPart, String> map = new IdentityHashMap<>();
		for (Map.Entry<String, Field> entry : getPartFields(model.getClass()).entrySet()) {
			try {
				Object val = entry.getValue().get(model);
				if (val instanceof ModelPart mp) {
					map.putIfAbsent(mp, toSnakeCase(entry.getKey()));
				}
			} catch (IllegalAccessException ignored) {
			}
		}
		return map;
	}

	private static Map<String, Field> getPartFields(Class<?> cls) {
		return PART_FIELDS_CACHE.computeIfAbsent(cls, c -> {
			Map<String, Field> fields = new java.util.LinkedHashMap<>();
			for (Class<?> cur = c; cur != null && cur != Object.class && cur != Model.class; cur = cur.getSuperclass()) {
				for (Field f : cur.getDeclaredFields()) {
					if (ModelPart.class.isAssignableFrom(f.getType())) {
						f.setAccessible(true);
						fields.putIfAbsent(f.getName(), f);
					}
				}
			}
			return fields;
		});
	}

	public static String toSnakeCase(String camel) {
		if (camel == null || camel.isEmpty()) {
			return "part";
		}
		StringBuilder sb = new StringBuilder(camel.length() + 4);
		for (int i = 0; i < camel.length(); i++) {
			char ch = camel.charAt(i);
			if (Character.isUpperCase(ch)) {
				if (i > 0 && sb.charAt(sb.length() - 1) != '_') {
					sb.append('_');
				}
				sb.append(Character.toLowerCase(ch));
			} else {
				sb.append(ch);
			}
		}
		return sb.toString().toLowerCase(Locale.ROOT);
	}
}
