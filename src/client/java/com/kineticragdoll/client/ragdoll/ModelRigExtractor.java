package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.mixin.AgeableMobRendererAccessor;
import com.kineticragdoll.client.mixin.LivingEntityRendererAccessor;
import com.kineticragdoll.client.mixin.ModelPartAccessor;
import com.kineticragdoll.physics.PhysicsConfig;
import com.kineticragdoll.physics.RagdollJoint;
import com.kineticragdoll.physics.RagdollSimulation;
import com.kineticragdoll.physics.RigidBodyPart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.AgeableMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.monster.Giant;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * Inspects any vanilla or modded EntityModel's ModelPart tree on the frame of death,
 * builds a frame-continuous 6-DOF articulated RagdollSimulation, and preserves exact
 * model proportions, baby transforms, and decorative attachments.
 */
public final class ModelRigExtractor {
	private static final Set<String> RIGID_ATTACHMENT_NAMES = Set.of(
		"hat", "hat_rim", "nose", "jacket", "left_sleeve", "right_sleeve",
		"left_pants", "right_pants", "left_ear", "right_ear", "ear", "ears",
		"left_horn", "right_horn", "horn", "mouth", "upper_mouth", "jaw", "snout",
		"tusk", "beak", "comb", "wattle", "mane", "saddle", "collar", "udder",
		"left_shoulder", "right_shoulder", "left_ribcage", "right_ribcage",
		"left_tendril", "right_tendril", "tendril", "tongue", "crest", "eyebrow",
		"left_eyebrow", "right_eyebrow", "mustache", "glasses",
		"right_eye", "left_eye", "eye", "eyes", "pupil", "inside_cube"
	);

	public enum RigArchetype {
		HUMANOID,
		VILLAGER,
		QUADRUPED,
		SPIDER,
		CREEPER,
		IRON_GOLEM,
		GENERIC
	}

	public record ExtractedRig(
		RagdollSimulation simulation,
		Matrix4f renderBaseInv,
		List<String> partOrder,
		Map<String, ModelPart> modelPartsByName,
		Map<String, Float> partScaleByName,
		Map<String, Vector3f> syncedSiblingOffsets,
		@Nullable RenderType baseRenderType,
		int modelTint
	) {
	}

	private static final class PartNode {
		final String name;
		final ModelPart modelPart;
		final PartNode parentNode;
		final RigidBodyPart.PartRole role;
		final Matrix4f modelPivotMat;
		final Vector3f totalScale;
		final Vector3f minLocal = new Vector3f(Float.POSITIVE_INFINITY);
		final Vector3f maxLocal = new Vector3f(Float.NEGATIVE_INFINITY);
		final Vector3f comLocal = new Vector3f();
		Quaternionf neutralWorldRot;
		boolean hasGeometry;
		RigidBodyPart rigidBody;

		PartNode(String name, ModelPart modelPart, PartNode parentNode, RigidBodyPart.PartRole role, Matrix4f modelPivotMat, Vector3f totalScale) {
			this.name = name;
			this.modelPart = modelPart;
			this.parentNode = parentNode;
			this.role = role;
			this.modelPivotMat = modelPivotMat;
			this.totalScale = totalScale;
		}

		void expandBox(float x0, float y0, float z0, float x1, float y1, float z1) {
			this.hasGeometry = true;
			this.minLocal.x = Math.min(this.minLocal.x, Math.min(x0, x1));
			this.minLocal.y = Math.min(this.minLocal.y, Math.min(y0, y1));
			this.minLocal.z = Math.min(this.minLocal.z, Math.min(z0, z1));
			this.maxLocal.x = Math.max(this.maxLocal.x, Math.max(x0, x1));
			this.maxLocal.y = Math.max(this.maxLocal.y, Math.max(y0, y1));
			this.maxLocal.z = Math.max(this.maxLocal.z, Math.max(z0, z1));
		}

		float volume() {
			if (!this.hasGeometry) {
				return 0.0f;
			}
			float dx = Math.max(0.05f, this.maxLocal.x - this.minLocal.x);
			float dy = Math.max(0.05f, this.maxLocal.y - this.minLocal.y);
			float dz = Math.max(0.05f, this.maxLocal.z - this.minLocal.z);
			return dx * dy * dz;
		}
	}

	private ModelRigExtractor() {
	}

	@SuppressWarnings("unchecked")
	public static <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> ExtractedRig extract(
		T entity,
		LivingEntityRenderer<T, S, M> renderer,
		S state,
		PhysicsConfig physicsConfig
	) {
		M model = resolveModel(renderer, state);
		boolean isPillager = entity instanceof Pillager;
		Map<String, Matrix4f> pillagerNeutralMats = isPillager ? collectNeutralModelMats(model) : null;
		model.setupAnim(state);

		// Build M_renderBase (without bodyRot / deathTime / isUpsideDown)
		PoseStack baseStack = new PoseStack();
		float g = state.scale;
		baseStack.scale(g, g, g);
		baseStack.scale(-1.0F, -1.0F, 1.0F);
		((LivingEntityRendererAccessor<T, S, M>) renderer).kineticRagdoll$invokeScale(state, baseStack);
		baseStack.translate(0.0F, -1.501F, 0.0F);
		Matrix4f renderBaseMat = new Matrix4f(baseStack.last().pose());
		Matrix4f renderBaseInv = new Matrix4f(renderBaseMat).invert();

		// Build M_spawn (exact initial entity facing + upsideDown state)
		PoseStack spawnStack = new PoseStack();
		spawnStack.scale(g, g, g);
		spawnStack.mulPose(Axis.YP.rotationDegrees(180.0F - state.bodyRot));
		if (state.isUpsideDown) {
			spawnStack.translate(0.0F, (state.boundingBoxHeight + 0.1F) / Math.max(g, 0.01f), 0.0F);
			spawnStack.mulPose(Axis.ZP.rotationDegrees(180.0F));
		}
		spawnStack.scale(-1.0F, -1.0F, 1.0F);
		((LivingEntityRendererAccessor<T, S, M>) renderer).kineticRagdoll$invokeScale(state, spawnStack);
		spawnStack.translate(0.0F, -1.501F, 0.0F);
		Matrix4f spawnMat = new Matrix4f(spawnStack.last().pose());

		// Extract total uniform renderer scale for OBB box sizing
		Vector3f colX = spawnMat.getColumn(0, new Vector3f());
		Vector3f colY = spawnMat.getColumn(1, new Vector3f());
		Vector3f colZ = spawnMat.getColumn(2, new Vector3f());
		Vector3f rendererScale = new Vector3f(colX.length(), colY.length(), colZ.length());

		// Collect all visible ModelParts
		Map<String, PartNode> allNodes = new LinkedHashMap<>();
		collectNodesRecursive(
			"root",
			model.root(),
			null,
			new Matrix4f(),
			new Vector3f(1.0f, 1.0f, 1.0f),
			rendererScale,
			allNodes
		);

		List<PartNode> rigidNodes = new ArrayList<>();
		for (PartNode node : allNodes.values()) {
			if (node.hasGeometry && !"root".equals(node.name)) {
				rigidNodes.add(node);
			}
		}

		// Fallback single box if a custom model puts cubes directly on root
		if (rigidNodes.isEmpty()) {
			PartNode rootNode = allNodes.get("root");
			if (rootNode != null) {
				if (!rootNode.hasGeometry) {
					float hw = Math.max(0.15f, entity.getBbWidth() * 0.45f);
					float hh = Math.max(0.20f, entity.getBbHeight() * 0.50f);
					rootNode.expandBox(-hw, -hh, -hw, hw, hh, hw);
				}
				rigidNodes.add(rootNode);
			}
		}

		RigArchetype archetype = detectArchetype(entity, allNodes);
		float weightScale = computeMobMassMultiplier(entity, archetype);
		Vector3f entityOrigin = new Vector3f((float) state.x, (float) state.y, (float) state.z);

		// Choose root rigid body (CORE torso preferred, else largest volume)
		PartNode coreNode = chooseCoreNode(rigidNodes);

		// Slime & MagmaCube have facial/slice siblings (right_eye, left_eye, mouth, cube0..7) sharing PartPose.ZERO:
		// fold all siblings cleanly into the single rigid jelly/magma core so black eye/mouth boxes never detach and jitter.
		Map<String, Vector3f> syncedSiblingOffsets = new LinkedHashMap<>();
		if (entity instanceof Slime && rigidNodes.size() > 1 && coreNode != null) {
			Matrix4f coreInv = new Matrix4f(coreNode.modelPivotMat).invert();
			Vector3f tmpCorner = new Vector3f();
			for (PartNode other : rigidNodes) {
				if (other == coreNode) {
					continue;
				}
				Matrix4f relMat = new Matrix4f(coreInv).mul(other.modelPivotMat);
				Vector3f relOffsetScaled = relMat.getTranslation(new Vector3f()).mul(rendererScale);
				syncedSiblingOffsets.put(other.name, relOffsetScaled);

				float[] xs = {other.minLocal.x, other.maxLocal.x};
				float[] ys = {other.minLocal.y, other.maxLocal.y};
				float[] zs = {other.minLocal.z, other.maxLocal.z};
				for (float x : xs) {
					for (float y : ys) {
						for (float z : zs) {
							relMat.transformDirection(tmpCorner.set(x, y, z));
							coreNode.expandBox(
								tmpCorner.x + relOffsetScaled.x, tmpCorner.y + relOffsetScaled.y, tmpCorner.z + relOffsetScaled.z,
								tmpCorner.x + relOffsetScaled.x, tmpCorner.y + relOffsetScaled.y, tmpCorner.z + relOffsetScaled.z
							);
						}
					}
				}
			}
			// Expand regular Slime slightly by 1px to account for SlimeOuterLayer translucent gel shell
			if (!(entity instanceof MagmaCube)) {
				coreNode.expandBox(
					coreNode.minLocal.x - 0.0625f * rendererScale.x,
					coreNode.minLocal.y - 0.0625f * rendererScale.y,
					coreNode.minLocal.z - 0.0625f * rendererScale.z,
					coreNode.maxLocal.x + 0.0625f * rendererScale.x,
					coreNode.maxLocal.y + 0.0625f * rendererScale.y,
					coreNode.maxLocal.z + 0.0625f * rendererScale.z
				);
			}
			rigidNodes.clear();
			rigidNodes.add(coreNode);
		}

		RagdollSimulation sim = new RagdollSimulation(physicsConfig);
		List<String> partOrder = new ArrayList<>(rigidNodes.size());
		Map<String, ModelPart> modelPartsByName = new LinkedHashMap<>(rigidNodes.size());
		Map<String, Float> partScaleByName = new LinkedHashMap<>(rigidNodes.size());
		int nextIdx = 0;

		for (PartNode node : rigidNodes) {
			Vector3f comLocal = new Vector3f(node.minLocal).add(node.maxLocal).mul(0.5f);
			node.comLocal.set(comLocal);
			Vector3f halfExtents = new Vector3f(node.maxLocal).sub(node.minLocal).mul(0.5f);
			Vector3f pivotOffsetLocal = new Vector3f(comLocal).negate();

			Matrix4f worldMat = new Matrix4f(spawnMat).mul(node.modelPivotMat);
			Vector3f pivotWorld = worldMat.getTranslation(new Vector3f()).add(entityOrigin);
			Quaternionf rotWorld = extractRotation(worldMat);
			if (pillagerNeutralMats != null) {
				Matrix4f neutralMat = pillagerNeutralMats.get(node.name);
				node.neutralWorldRot = neutralMat != null
					? extractRotation(new Matrix4f(spawnMat).mul(neutralMat))
					: new Quaternionf(rotWorld);
			}
			Vector3f comWorld = rotWorld.transform(comLocal, new Vector3f()).add(pivotWorld);

			float roleDensity = switch (node.role) {
				case CORE -> (archetype == RigArchetype.SPIDER ? 2.45f : 1.45f);
				case HEAD -> 1.15f;
				case LEG -> (archetype == RigArchetype.SPIDER ? 0.65f : 1.05f);
				default -> (archetype == RigArchetype.SPIDER && node.name.equals("body1") ? 0.78f : 0.90f);
			};
			float mass = Math.max(1.5f, node.volume() * 210.0f * roleDensity * weightScale);

			RigidBodyPart bodyPart = new RigidBodyPart(
				nextIdx++,
				node.name,
				node.role,
				comWorld,
				rotWorld,
				halfExtents,
				pivotOffsetLocal,
				mass
			);
			node.rigidBody = bodyPart;
			sim.addPart(bodyPart, node == coreNode);
			partOrder.add(node.name);
			modelPartsByName.put(node.name, node.modelPart);
			float limbScale = Math.abs(node.modelPart.xScale) > 1e-4f
				? (node.totalScale.x / node.modelPart.xScale) * rendererScale.x
				: rendererScale.x;
			partScaleByName.put(node.name, limbScale);
		}

		// Connect every non-core rigid body via anatomical joint
		for (PartNode node : rigidNodes) {
			if (node == coreNode || node.rigidBody == null) {
				continue;
			}
			PartNode parentRig = findClosestRigidParent(node.parentNode, coreNode);
			if (parentRig == null || parentRig.rigidBody == null || parentRig == node) {
				continue;
			}

			Vector3f anchorWorld = node.rigidBody.getPivotWorldPos(new Vector3f());
			Vector3f twistAxisWorld = new Vector3f(node.rigidBody.pos).sub(anchorWorld);
			if (twistAxisWorld.lengthSquared() < 1e-5f) {
				twistAxisWorld.set(0.0f, -1.0f, 0.0f);
			} else {
				twistAxisWorld.normalize();
			}

			RagdollJoint joint;
			if (isPillager && node.role == RigidBodyPart.PartRole.ARM
				&& parentRig.neutralWorldRot != null && node.neutralWorldRot != null) {
				// Pillager-only crossbow-aim fix: keep arm limits anchored to neutral shoulder pose so aiming arms never clip into chest
				Vector3f twistLocal = new Vector3f(node.comLocal);
				if (twistLocal.lengthSquared() < 1e-5f) {
					twistLocal.set(0.0f, 1.0f, 0.0f);
				} else {
					twistLocal.normalize();
				}
				Vector3f neutralTwistAxisWorld = node.neutralWorldRot.transform(twistLocal, new Vector3f()).normalize();
				boolean isLeft = node.name.toLowerCase(Locale.ROOT).contains("left");
				joint = new RagdollJoint(
					parentRig.rigidBody,
					node.rigidBody,
					anchorWorld,
					twistAxisWorld,
					parentRig.neutralWorldRot,
					node.neutralWorldRot,
					neutralTwistAxisWorld,
					-2.05f, 0.72f,
					isLeft ? -1.85f : -0.18f, isLeft ? 0.18f : 1.85f,
					-0.75f, 0.75f,
					0.56f, 0.85f
				);
			} else {
				joint = createAnatomicalJoint(parentRig.rigidBody, node.rigidBody, anchorWorld, twistAxisWorld, archetype);
			}
			sim.addJoint(joint);
		}

		// Suppress tight cluster self-collision between spider legs & finalize rest overlaps
		if (archetype == RigArchetype.SPIDER) {
			List<RigidBodyPart> parts = sim.getParts();
			for (int i = 0; i < parts.size(); i++) {
				for (int j = i + 1; j < parts.size(); j++) {
					if (parts.get(i).role == RigidBodyPart.PartRole.LEG && parts.get(j).role == RigidBodyPart.PartRole.LEG) {
						sim.ignoreSelfCollision(parts.get(i).index, parts.get(j).index);
					}
				}
			}
		}
		sim.finalizeRestPose();

		LivingEntityRendererAccessor<T, S, M> rendererAcc = (LivingEntityRendererAccessor<T, S, M>) renderer;
		boolean bodyVisible = rendererAcc.kineticRagdoll$invokeIsBodyVisible(state);
		boolean translucent = !bodyVisible && !state.isInvisibleToPlayer;
		RenderType baseRenderType = rendererAcc.kineticRagdoll$invokeGetRenderType(state, bodyVisible, translucent, false);
		int modelTint = ARGB.multiply(translucent ? 654311423 : -1, rendererAcc.kineticRagdoll$invokeGetModelTint(state));

		return new ExtractedRig(sim, renderBaseInv, partOrder, modelPartsByName, partScaleByName, syncedSiblingOffsets, baseRenderType, modelTint);
	}

	public static <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> Matrix4f buildEntityToModelRootMatrix(
		LivingEntityRenderer<T, S, M> renderer,
		S state
	) {
		PoseStack stack = new PoseStack();
		if (state.hasPose(Pose.SLEEPING) && state.bedOrientation != null) {
			float f = state.eyeHeight - 0.1F;
			stack.translate(-state.bedOrientation.getStepX() * f, 0.0F, -state.bedOrientation.getStepZ() * f);
		}
		float g = state.scale;
		stack.scale(g, g, g);
		((LivingEntityRendererAccessor<T, S, M>) renderer).kineticRagdoll$invokeSetupRotations(state, stack, state.bodyRot, g);
		stack.scale(-1.0F, -1.0F, 1.0F);
		((LivingEntityRendererAccessor<T, S, M>) renderer).kineticRagdoll$invokeScale(state, stack);
		stack.translate(0.0F, -1.501F, 0.0F);
		return new Matrix4f(stack.last().pose());
	}

	@SuppressWarnings("unchecked")
	public static <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> M resolveModel(
		LivingEntityRenderer<T, S, M> renderer,
		S state
	) {
		if (renderer instanceof AgeableMobRenderer<?, ?, ?> ageable) {
			AgeableMobRendererAccessor<?, S, M> acc = (AgeableMobRendererAccessor<?, S, M>) ageable;
			return state.isBaby ? acc.kineticRagdoll$getBabyModel() : acc.kineticRagdoll$getAdultModel();
		}
		return renderer.getModel();
	}

	private static void collectNodesRecursive(
		String name,
		ModelPart part,
		PartNode parentRigidCandidate,
		Matrix4f parentModelMat,
		Vector3f parentScale,
		Vector3f rendererScale,
		Map<String, PartNode> outNodes
	) {
		if (!part.visible) {
			return;
		}

		Matrix4f localMat = new Matrix4f()
			.translate(part.x / 16.0f, part.y / 16.0f, part.z / 16.0f)
			.rotateZYX(part.zRot, part.yRot, part.xRot);
		Matrix4f thisModelMat = new Matrix4f(parentModelMat).mul(localMat);
		Vector3f thisScale = new Vector3f(parentScale).mul(part.xScale, part.yScale, part.zScale);

		String lower = name.toLowerCase(Locale.ROOT);
		boolean attachToParent = parentRigidCandidate != null
			&& !"root".equals(parentRigidCandidate.name)
			&& (parentRigidCandidate.role == RigidBodyPart.PartRole.HEAD || isRigidAttachment(lower));

		if (attachToParent) {
			// Merge cubes into parentRigidCandidate's local frame
			Matrix4f relMat = new Matrix4f(parentRigidCandidate.modelPivotMat).invert().mul(thisModelMat);
			Vector3f effectiveScale = new Vector3f(thisScale).mul(rendererScale);
			appendCubesTransformed(part, relMat, effectiveScale, parentRigidCandidate);

			Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
			for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
				collectNodesRecursive(
					entry.getKey(),
					entry.getValue(),
					parentRigidCandidate,
					thisModelMat,
					thisScale,
					rendererScale,
					outNodes
				);
			}
			return;
		}

		String uniqueKey = outNodes.containsKey(name) ? (parentRigidCandidate != null ? parentRigidCandidate.name + "/" + name : name) : name;
		RigidBodyPart.PartRole role = classifyRole(lower);
		PartNode node = new PartNode(uniqueKey, part, parentRigidCandidate, role, thisModelMat, thisScale);

		Vector3f effectiveScale = new Vector3f(thisScale).mul(rendererScale);
		if (!part.skipDraw) {
			appendCubesLocal(part, effectiveScale, node);
		}

		outNodes.put(uniqueKey, node);

		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
		for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
			collectNodesRecursive(
				entry.getKey(),
				entry.getValue(),
				node,
				thisModelMat,
				thisScale,
				rendererScale,
				outNodes
			);
		}
	}

	private static void appendCubesLocal(ModelPart part, Vector3f scale, PartNode target) {
		List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).kineticRagdoll$getCubes();
		for (int i = 0; i < cubes.size(); i++) {
			ModelPart.Cube c = cubes.get(i);
			target.expandBox(
				(c.minX / 16.0f) * scale.x,
				(c.minY / 16.0f) * scale.y,
				(c.minZ / 16.0f) * scale.z,
				(c.maxX / 16.0f) * scale.x,
				(c.maxY / 16.0f) * scale.y,
				(c.maxZ / 16.0f) * scale.z
			);
		}
	}

	private static void appendCubesTransformed(ModelPart part, Matrix4f relMat, Vector3f scale, PartNode target) {
		List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).kineticRagdoll$getCubes();
		Vector3f tmp = new Vector3f();
		for (int i = 0; i < cubes.size(); i++) {
			ModelPart.Cube c = cubes.get(i);
			float[] xs = {c.minX / 16.0f, c.maxX / 16.0f};
			float[] ys = {c.minY / 16.0f, c.maxY / 16.0f};
			float[] zs = {c.minZ / 16.0f, c.maxZ / 16.0f};
			for (float x : xs) {
				for (float y : ys) {
					for (float z : zs) {
						relMat.transformPosition(x * scale.x, y * scale.y, z * scale.z, tmp);
						target.expandBox(tmp.x, tmp.y, tmp.z, tmp.x, tmp.y, tmp.z);
					}
				}
			}
		}
	}

	public static boolean isRigidAttachment(String lower) {
		if (RIGID_ATTACHMENT_NAMES.contains(lower)) {
			return true;
		}
		return lower.contains("overlay") || lower.contains("hat") || lower.contains("ear")
			|| lower.contains("horn") || lower.contains("nose") || lower.contains("snout")
			|| lower.contains("sleeve") || lower.contains("pants") || lower.contains("jacket");
	}

	private static RigidBodyPart.PartRole classifyRole(String lower) {
		if (lower.equals("body") || lower.equals("body0") || lower.equals("torso") || lower.equals("shell") || lower.equals("cube")) {
			return RigidBodyPart.PartRole.CORE;
		}
		if (lower.equals("head") || lower.equals("head_parts") || lower.endsWith("_head")) {
			return RigidBodyPart.PartRole.HEAD;
		}
		if (lower.contains("arm") || lower.contains("hand")) {
			return RigidBodyPart.PartRole.ARM;
		}
		if (lower.contains("leg") || lower.contains("foot") || lower.contains("hoof")) {
			return RigidBodyPart.PartRole.LEG;
		}
		if (lower.contains("wing")) {
			return RigidBodyPart.PartRole.WING;
		}
		if (lower.contains("tail")) {
			return RigidBodyPart.PartRole.TAIL;
		}
		return RigidBodyPart.PartRole.APPENDAGE;
	}

	private static RigArchetype detectArchetype(LivingEntity entity, Map<String, PartNode> nodes) {
		if (entity instanceof IronGolem) {
			return RigArchetype.IRON_GOLEM;
		}
		if (nodes.containsKey("right_middle_front_leg") || nodes.containsKey("body1")) {
			return RigArchetype.SPIDER;
		}
		if (nodes.containsKey("arms") && (nodes.containsKey("right_leg") || nodes.containsKey("left_leg"))) {
			return RigArchetype.VILLAGER;
		}
		if (nodes.containsKey("right_front_leg") || nodes.containsKey("left_hind_leg")) {
			if (!nodes.containsKey("head") && !nodes.containsKey("head_parts")) {
				return RigArchetype.QUADRUPED;
			}
			// Creeper has 4 legs + vertical body, Quadruped usually has larger horizontal body
			PartNode body = nodes.get("body");
			if (body != null && body.hasGeometry && (body.maxLocal.y - body.minLocal.y) > (body.maxLocal.z - body.minLocal.z) * 1.4f
				&& !nodes.containsKey("tail") && !nodes.containsKey("head_parts")) {
				return RigArchetype.CREEPER;
			}
			return RigArchetype.QUADRUPED;
		}
		if (nodes.containsKey("right_arm") || nodes.containsKey("left_arm")) {
			return RigArchetype.HUMANOID;
		}
		return RigArchetype.GENERIC;
	}

	private static float computeMobMassMultiplier(LivingEntity entity, RigArchetype archetype) {
		if (entity instanceof IronGolem) {
			return 2.6f;
		}
		if (entity instanceof Warden) {
			return 2.2f;
		}
		if (entity instanceof Giant) {
			return 4.0f;
		}
		if (archetype == RigArchetype.SPIDER) {
			return 0.75f;
		}
		return 1.0f;
	}

	private static PartNode chooseCoreNode(List<PartNode> rigidNodes) {
		for (PartNode node : rigidNodes) {
			if (node.role == RigidBodyPart.PartRole.CORE) {
				return node;
			}
		}
		PartNode best = rigidNodes.get(0);
		float bestVol = best.volume();
		for (int i = 1; i < rigidNodes.size(); i++) {
			PartNode n = rigidNodes.get(i);
			float v = n.volume();
			if (v > bestVol) {
				best = n;
				bestVol = v;
			}
		}
		return best;
	}

	private static PartNode findClosestRigidParent(PartNode candidate, PartNode coreNode) {
		PartNode curr = candidate;
		while (curr != null) {
			if (curr.rigidBody != null) {
				return curr;
			}
			curr = curr.parentNode;
		}
		return coreNode;
	}

	private static Map<String, Matrix4f> collectNeutralModelMats(EntityModel<?> model) {
		Map<String, Matrix4f> out = new LinkedHashMap<>();
		for (ModelPart p : model.root().getAllParts()) {
			p.resetPose();
		}
		collectNeutralMatsRecursive("root", model.root(), new Matrix4f(), out);
		return out;
	}

	private static void collectNeutralMatsRecursive(String name, ModelPart part, Matrix4f parentMat, Map<String, Matrix4f> out) {
		Matrix4f localMat = new Matrix4f()
			.translate(part.x / 16.0f, part.y / 16.0f, part.z / 16.0f)
			.rotateZYX(part.zRot, part.yRot, part.xRot);
		Matrix4f thisMat = new Matrix4f(parentMat).mul(localMat);
		out.putIfAbsent(name, thisMat);
		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
		for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
			collectNeutralMatsRecursive(entry.getKey(), entry.getValue(), thisMat, out);
		}
	}

	private static RagdollJoint createAnatomicalJoint(
		RigidBodyPart parent,
		RigidBodyPart child,
		Vector3f anchorWorld,
		Vector3f twistAxisWorld,
		RigArchetype archetype
	) {
		String lower = child.name.toLowerCase(Locale.ROOT);
		boolean isLeft = lower.contains("left");

		switch (child.role) {
			case HEAD -> {
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-0.62f, 0.72f, -0.52f, 0.52f, -0.75f, 0.75f,
					0.90f, 0.90f
				);
			}
			case ARM -> {
				if (archetype == RigArchetype.IRON_GOLEM) {
					return new RagdollJoint(
						parent, child, anchorWorld, twistAxisWorld,
						-1.65f, 0.65f,
						isLeft ? -1.35f : -0.45f, isLeft ? 0.45f : 1.35f,
						-0.50f, 0.50f,
						0.80f, 0.95f
					);
				}
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-2.05f, 0.72f,
					isLeft ? -1.85f : -0.55f, isLeft ? 0.55f : 1.85f,
					-0.75f, 0.75f,
					0.56f, 0.85f
				);
			}
			case LEG -> {
				if (archetype == RigArchetype.SPIDER) {
					return new RagdollJoint(
						parent, child, anchorWorld, twistAxisWorld,
						-0.72f, 0.72f, -0.65f, 0.65f, -0.28f, 0.28f,
						0.78f, 1.15f
					);
				}
				if (archetype == RigArchetype.QUADRUPED || archetype == RigArchetype.CREEPER) {
					return new RagdollJoint(
						parent, child, anchorWorld, twistAxisWorld,
						-1.12f, 1.02f, -0.32f, 0.32f, -0.22f, 0.22f,
						0.78f, 0.96f
					);
				}
				// Humanoid / Villager legs: fold deeply forward, allow relaxed natural splay without splits!
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-1.50f, 0.44f,
					isLeft ? -0.32f : -0.10f, isLeft ? 0.10f : 0.32f,
					-0.24f, 0.24f,
					0.75f, 0.96f
				);
			}
			case WING -> {
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-0.85f, 0.85f, -1.20f, 1.20f, -0.40f, 0.40f,
					0.48f, 0.78f
				);
			}
			case TAIL -> {
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-0.95f, 0.95f, -0.85f, 0.85f, -0.45f, 0.45f,
					0.42f, 0.75f
				);
			}
			default -> {
				if (archetype == RigArchetype.SPIDER && lower.equals("body1")) {
					return new RagdollJoint(
						parent, child, anchorWorld, twistAxisWorld,
						-0.38f, 0.45f, -0.38f, 0.38f, -0.25f, 0.25f,
						1.35f, 1.12f
					);
				}
				if (lower.equals("arms")) {
					// Villager crossed arms: compact rigid-feeling chest assembly
					return new RagdollJoint(
						parent, child, anchorWorld, twistAxisWorld,
						-0.45f, 0.35f, -0.30f, 0.30f, -0.25f, 0.25f,
						1.10f, 0.95f
					);
				}
				return new RagdollJoint(
					parent, child, anchorWorld, twistAxisWorld,
					-0.75f, 0.75f, -0.65f, 0.65f, -0.45f, 0.45f,
					0.75f, 0.88f
				);
			}
		}
	}

	private static Quaternionf extractRotation(Matrix4f mat) {
		Vector3f x = new Vector3f(mat.m00(), mat.m01(), mat.m02());
		Vector3f y = new Vector3f(mat.m10(), mat.m11(), mat.m12());
		Vector3f z = new Vector3f(mat.m20(), mat.m21(), mat.m22());
		if (x.lengthSquared() > 1e-8f) x.normalize();
		if (y.lengthSquared() > 1e-8f) y.normalize();
		if (z.lengthSquared() > 1e-8f) z.normalize();
		// Re-orthogonalize cleanly
		z.set(x).cross(y).normalize();
		y.set(z).cross(x).normalize();
		Matrix3f rotMat = new Matrix3f(x.x, x.y, x.z, y.x, y.y, y.z, z.x, z.y, z.z);
		return rotMat.getNormalizedRotation(new Quaternionf()).normalize();
	}
}
