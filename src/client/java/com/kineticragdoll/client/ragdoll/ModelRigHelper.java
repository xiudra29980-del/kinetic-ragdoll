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
import net.minecraft.client.model.ArmorStandModel;
import net.minecraft.client.model.AxolotlModel;
import net.minecraft.client.model.BeeModel;
import net.minecraft.client.model.CamelModel;
import net.minecraft.client.model.ChickenModel;
import net.minecraft.client.model.ElytraModel;
import net.minecraft.client.model.FoxModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HoglinModel;
import net.minecraft.client.model.HorseModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.LlamaModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.OcelotModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.RabbitModel;
import net.minecraft.client.model.ShulkerModel;
import net.minecraft.client.model.TadpoleModel;
import net.minecraft.client.model.TurtleModel;
import net.minecraft.client.model.WolfModel;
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

	// Canonical part names by section iteration order for obfuscation-proof production lookup.
	private static final String[] QUADRUPED_HEAD_PARTS = { "head" };
	private static final String[] QUADRUPED_BODY_PARTS = {
		"body", "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg"
	};
	private static final String[] TURTLE_BODY_PARTS = {
		"body", "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg", "egg_belly"
	};
	private static final String[] CHICKEN_HEAD_PARTS = { "head", "beak", "red_thing" };
	private static final String[] CHICKEN_BODY_PARTS = { "body", "right_leg", "left_leg", "right_wing", "left_wing" };
	private static final String[] WOLF_BODY_PARTS = {
		"body", "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg", "tail", "upper_body"
	};
	private static final String[] OCELOT_BODY_PARTS = {
		"body", "left_hind_leg", "right_hind_leg", "left_front_leg", "right_front_leg", "tail1", "tail2"
	};
	private static final String[] HOGLIN_BODY_PARTS = {
		"body", "right_front_leg", "left_front_leg", "right_hind_leg", "left_hind_leg"
	};
	private static final String[] HORSE_HEAD_PARTS = { "head_parts" };
	private static final String[] HORSE_BODY_PARTS = {
		"body", "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg",
		"right_hind_baby_leg", "left_hind_baby_leg", "right_front_baby_leg", "left_front_baby_leg"
	};
	private static final String[] AXOLOTL_BODY_PARTS = { "body" };
	private static final String[] BEE_BODY_PARTS = { "bone" };
	private static final String[] TADPOLE_HEAD_PARTS = { "root" };
	private static final String[] TADPOLE_BODY_PARTS = { "tail" };
	private static final String[] ELYTRA_BODY_PARTS = { "left_wing", "right_wing" };
	private static final String[] SHULKER_PARTS = { "base", "lid" };
	private static final String[] ARMOR_STAND_EXTRA_BODY_PARTS = {
		"right_body_stick", "left_body_stick", "shoulder_stick", "base_plate"
	};
	private static final String[] LLAMA_FIELD_NAMES = {
		"head", "body", "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg",
		"right_chest", "left_chest"
	};
	private static final String[] RABBIT_FIELD_NAMES = {
		"left_rear_foot", "right_rear_foot", "left_haunch", "right_haunch", "body",
		"left_front_leg", "right_front_leg", "head", "right_ear", "left_ear", "tail", "nose"
	};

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
			int headIdx = 0;
			for (ModelPart mp : acc.kineticRagdoll$invokeHeadParts()) {
				String name = resolveAgeableListPartName(alm, true, headIdx, mp, names);
				headIdx++;
				out.add(new TopLevelPart(name, mp, headOffset, headScale));
			}
			int bodyIdx = 0;
			for (ModelPart mp : acc.kineticRagdoll$invokeBodyParts()) {
				String name = resolveAgeableListPartName(alm, false, bodyIdx, mp, names);
				bodyIdx++;
				out.add(new TopLevelPart(name, mp, bodyOffset, bodyScale));
			}
			return out;
		}
		if (model instanceof ListModel<?> lm) {
			int idx = 0;
			for (ModelPart mp : lm.parts()) {
				String name = resolveListPartName(lm, idx, mp, names);
				idx++;
				out.add(new TopLevelPart(name, mp, new Vector3f(), 1.0F));
			}
			return out;
		}

		// Generic fallback: reflect ModelPart fields (e.g. RabbitModel, LlamaModel, custom mod EntityModels)
		Map<String, Field> fields = getPartFields(model.getClass());
		IdentityHashMap<ModelPart, Boolean> seen = new IdentityHashMap<>();
		int fieldIdx = 0;
		for (Map.Entry<String, Field> entry : fields.entrySet()) {
			try {
				Object val = entry.getValue().get(model);
				if (val instanceof ModelPart mp && seen.put(mp, Boolean.TRUE) == null) {
					String name = resolveEntityModelFieldName(model, fieldIdx, entry.getKey());
					fieldIdx++;
					out.add(new TopLevelPart(name, mp, new Vector3f(), 1.0F));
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

	private static String resolveAgeableListPartName(
		AgeableListModel<?> model,
		boolean headSection,
		int idx,
		ModelPart part,
		IdentityHashMap<ModelPart, String> devNames
	) {
		if (model instanceof HumanoidModel<?> h) {
			String humanoidName = resolveHumanoidPartName(h, part, headSection, idx);
			if (humanoidName != null) {
				return humanoidName;
			}
		} else {
			String[] knownNames = getKnownAgeablePartNames(model, headSection);
			if (knownNames != null && idx >= 0 && idx < knownNames.length) {
				return knownNames[idx];
			}
		}
		String reflected = devNames.get(part);
		if (reflected != null && !isObfuscatedFieldName(reflected)) {
			return reflected;
		}
		if (headSection) {
			return idx == 0 ? "head" : "head_part_" + idx;
		}
		return idx == 0 ? "body" : "body_part_" + idx;
	}

	private static String resolveListPartName(
		ListModel<?> model,
		int idx,
		ModelPart part,
		IdentityHashMap<ModelPart, String> devNames
	) {
		if (model instanceof ShulkerModel<?> && idx >= 0 && idx < SHULKER_PARTS.length) {
			return SHULKER_PARTS[idx];
		}
		String reflected = devNames.get(part);
		if (reflected != null && !isObfuscatedFieldName(reflected)) {
			return reflected;
		}
		return idx == 0 ? "body" : "part_" + idx;
	}

	private static String resolveEntityModelFieldName(Model model, int idx, String rawFieldName) {
		if (rawFieldName != null && !isObfuscatedFieldName(rawFieldName)) {
			return toSnakeCase(rawFieldName);
		}
		if (model instanceof LlamaModel<?> && idx >= 0 && idx < LLAMA_FIELD_NAMES.length) {
			return LLAMA_FIELD_NAMES[idx];
		}
		if (model instanceof RabbitModel<?> && idx >= 0 && idx < RABBIT_FIELD_NAMES.length) {
			return RABBIT_FIELD_NAMES[idx];
		}
		return idx == 0 ? "body" : "part_" + idx;
	}

	private static String resolveHumanoidPartName(HumanoidModel<?> h, ModelPart part, boolean headSection, int idx) {
		if (part == h.head) {
			return "head";
		}
		if (part == h.hat) {
			return "hat";
		}
		if (part == h.body) {
			return "body";
		}
		if (part == h.rightArm) {
			return "right_arm";
		}
		if (part == h.leftArm) {
			return "left_arm";
		}
		if (part == h.rightLeg) {
			return "right_leg";
		}
		if (part == h.leftLeg) {
			return "left_leg";
		}
		if (h instanceof PlayerModel<?> p) {
			if (part == p.leftSleeve) {
				return "left_sleeve";
			}
			if (part == p.rightSleeve) {
				return "right_sleeve";
			}
			if (part == p.leftPants) {
				return "left_pants";
			}
			if (part == p.rightPants) {
				return "right_pants";
			}
			if (part == p.jacket) {
				return "jacket";
			}
		}
		if (!headSection && h instanceof ArmorStandModel) {
			int extraIdx = idx - 6;
			if (extraIdx >= 0 && extraIdx < ARMOR_STAND_EXTRA_BODY_PARTS.length) {
				return ARMOR_STAND_EXTRA_BODY_PARTS[extraIdx];
			}
		}
		return null;
	}

	private static String[] getKnownAgeablePartNames(AgeableListModel<?> model, boolean headSection) {
		if (model instanceof TurtleModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : TURTLE_BODY_PARTS;
		}
		if (model instanceof QuadrupedModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : QUADRUPED_BODY_PARTS;
		}
		if (model instanceof ChickenModel<?>) {
			return headSection ? CHICKEN_HEAD_PARTS : CHICKEN_BODY_PARTS;
		}
		if (model instanceof WolfModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : WOLF_BODY_PARTS;
		}
		if (model instanceof OcelotModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : OCELOT_BODY_PARTS;
		}
		if (model instanceof FoxModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : QUADRUPED_BODY_PARTS;
		}
		if (model instanceof HoglinModel<?>) {
			return headSection ? QUADRUPED_HEAD_PARTS : HOGLIN_BODY_PARTS;
		}
		if (model instanceof HorseModel<?>) {
			return headSection ? HORSE_HEAD_PARTS : HORSE_BODY_PARTS;
		}
		if (model instanceof AxolotlModel<?>) {
			return headSection ? null : AXOLOTL_BODY_PARTS;
		}
		if (model instanceof BeeModel<?>) {
			return headSection ? null : BEE_BODY_PARTS;
		}
		if (model instanceof TadpoleModel<?>) {
			return headSection ? TADPOLE_HEAD_PARTS : TADPOLE_BODY_PARTS;
		}
		if (model instanceof ElytraModel<?>) {
			return headSection ? null : ELYTRA_BODY_PARTS;
		}
		return null;
	}

	private static boolean isObfuscatedFieldName(String name) {
		return name.startsWith("field_");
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
