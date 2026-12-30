package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.mixin.ModelPartAccessor;
import com.kineticragdoll.physics.RigidBodyPart;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.SpectralArrow;*/
//?}
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Tracks projectile arrow hits on living NPCs, binds each arrow directly to the closest
 * animated ModelPart in that limb's local frame, renders them live in-combat, and hands them
 * seamlessly to RagdollCorpse (and SeveredLimbProp) upon death.
 */
public final class LiveArrowTracker {
	private static final int MAX_ARROWS_PER_ENTITY = 20;
	private static final long PENDING_TTL_MS = 20_000L;
	private static final long LIVE_ENTITY_IDLE_PRUNE_MS = 1_500L;

	public record PendingArrowHit(
		Vector3f localPosInBodyYaw,
		Vector3f localDirInBodyYaw,
		StuckArrowAttachment.ArrowKind kind,
		long timestampMs
	) {
	}

	public record BoundLiveArrow(
		String rigidPartKey,
		List<String> childPathFromRoot,
		Vector3f localPosBlocks,
		Vector3f localDir,
		StuckArrowAttachment.ArrowKind kind
	) {
	}

	private static final class CandidatePart {
		final String key;
		final String rawLower;
		final List<String> childPathFromRoot;
		final Matrix4f partToEntity;
		final Vector3f minBlocks = new Vector3f(Float.POSITIVE_INFINITY);
		final Vector3f maxBlocks = new Vector3f(Float.NEGATIVE_INFINITY);
		boolean hasGeometry;

		CandidatePart(String key, String rawLower, List<String> childPathFromRoot, Matrix4f partToEntity) {
			this.key = key;
			this.rawLower = rawLower;
			this.childPathFromRoot = childPathFromRoot;
			this.partToEntity = partToEntity;
		}

		void expandBox(float x0, float y0, float z0, float x1, float y1, float z1) {
			this.hasGeometry = true;
			this.minBlocks.x = Math.min(this.minBlocks.x, Math.min(x0, x1));
			this.minBlocks.y = Math.min(this.minBlocks.y, Math.min(y0, y1));
			this.minBlocks.z = Math.min(this.minBlocks.z, Math.min(z0, z1));
			this.maxBlocks.x = Math.max(this.maxBlocks.x, Math.max(x0, x1));
			this.maxBlocks.y = Math.max(this.maxBlocks.y, Math.max(y0, y1));
			this.maxBlocks.z = Math.max(this.maxBlocks.z, Math.max(z0, z1));
		}
	}

	private final Map<Integer, List<PendingArrowHit>> pendingByEntityId = new HashMap<>();
	private final Map<Integer, List<BoundLiveArrow>> boundByEntityId = new HashMap<>();
	private long lastPruneMs;

	public void clearAll() {
		this.pendingByEntityId.clear();
		this.boundByEntityId.clear();
		this.lastPruneMs = 0L;
	}

	public boolean isEmpty() {
		return this.pendingByEntityId.isEmpty() && this.boundByEntityId.isEmpty();
	}

	public boolean hasArrows(int entityId) {
		return this.pendingByEntityId.containsKey(entityId) || this.boundByEntityId.containsKey(entityId);
	}

	public void recordHit(LivingEntity victim, AbstractArrow arrow, Vec3 hitPtWorld, Vec3 impactDirWorld, long now) {
		recordHit(victim, classifyArrowKind(arrow), hitPtWorld, impactDirWorld, now);
	}

	public static StuckArrowAttachment.ArrowKind classifyArrowKind(AbstractArrow arrow) {
		if (arrow instanceof SpectralArrow) {
			return StuckArrowAttachment.ArrowKind.SPECTRAL;
		}
		if (arrow instanceof Arrow tipped && tipped.getColor() > 0) {
			return StuckArrowAttachment.ArrowKind.TIPPED;
		}
		return StuckArrowAttachment.ArrowKind.NORMAL;
	}

	public void recordHit(
		LivingEntity victim,
		StuckArrowAttachment.ArrowKind kind,
		Vec3 hitPtWorld,
		Vec3 impactDirWorld,
		long now
	) {
		Vector3f relWorld = new Vector3f(
			(float) (hitPtWorld.x - victim.getX()),
			(float) (hitPtWorld.y - victim.getY()),
			(float) (hitPtWorld.z - victim.getZ())
		);
		Vector3f dirWorld = impactDirWorld != null && impactDirWorld.lengthSqr() > 1e-4
			? new Vector3f((float) impactDirWorld.x, (float) impactDirWorld.y, (float) impactDirWorld.z).normalize()
			: new Vector3f(0.0f, -0.2f, 1.0f).normalize();

		Quaternionf invYaw = new Quaternionf().rotateY((float) Math.toRadians(victim.yBodyRot));
		Vector3f localPos = invYaw.transform(relWorld, new Vector3f());
		Vector3f localDir = invYaw.transform(dirWorld, new Vector3f()).normalize();

		List<PendingArrowHit> list = this.pendingByEntityId.computeIfAbsent(victim.getId(), k -> new ArrayList<>(4));
		list.removeIf(p -> (now - p.timestampMs) > PENDING_TTL_MS);
		while (list.size() >= MAX_ARROWS_PER_ENTITY) {
			list.remove(0);
		}
		list.add(new PendingArrowHit(localPos, localDir, kind, now));
	}

	//? if modern_render {
	public <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> void bindAndRenderLiveArrows(
		int entityId,
		LivingEntityRenderer<T, S, M> renderer,
		M model,
		S state,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector
	) {
		List<PendingArrowHit> pending = this.pendingByEntityId.remove(entityId);
		if (pending != null && !pending.isEmpty()) {
			long now = System.currentTimeMillis();
			Matrix4f modelRootMat = ModelRigExtractor.buildEntityToModelRootMatrix(renderer, state);
			PoseStack searchStack = new PoseStack();
			searchStack.last().pose().set(modelRootMat);

			List<CandidatePart> candidates = collectCandidates(model.root(), searchStack);
			List<BoundLiveArrow> boundList = this.boundByEntityId.computeIfAbsent(entityId, k -> new ArrayList<>(4));

			Quaternionf applyBodyRot = new Quaternionf().rotateY((float) Math.toRadians(-state.bodyRot));
			for (int i = 0; i < pending.size(); i++) {
				PendingArrowHit p = pending.get(i);
				if ((now - p.timestampMs) > PENDING_TTL_MS) {
					continue;
				}
				Vector3f hitEntity = applyBodyRot.transform(p.localPosInBodyYaw, new Vector3f());
				Vector3f dirEntity = applyBodyRot.transform(p.localDirInBodyYaw, new Vector3f()).normalize();
				BoundLiveArrow bound = bindSingleArrow(candidates, hitEntity, dirEntity, p.kind);
				if (bound != null) {
					while (boundList.size() >= MAX_ARROWS_PER_ENTITY) {
						boundList.remove(0);
					}
					boundList.add(bound);
				}
			}
		}

		List<BoundLiveArrow> boundList = this.boundByEntityId.get(entityId);
		if (boundList == null || boundList.isEmpty()) {
			return;
		}
		ModelPart root = model.root();
		for (int i = 0; i < boundList.size(); i++) {
			renderBoundArrow(root, boundList.get(i), poseStack, submitNodeCollector, state.lightCoords, state.outlineColor);
		}
	}

	public <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> void transferToCorpse(
		LivingEntity entity,
		LivingEntityRenderer<T, S, M> renderer,
		S state,
		RagdollCorpse corpse,
		long now
	) {
		int id = entity.getId();
		List<BoundLiveArrow> bound = this.boundByEntityId.remove(id);
		if (bound != null && !bound.isEmpty()) {
			M model = ModelRigExtractor.resolveModel(renderer, state);
			model.setupAnim(state);
			Matrix4f modelRootMat = ModelRigExtractor.buildEntityToModelRootMatrix(renderer, state);
			Vector3f origin = new Vector3f((float) state.x, (float) state.y, (float) state.z);
			PoseStack transferStack = new PoseStack();

			for (int i = 0; i < bound.size(); i++) {
				BoundLiveArrow b = bound.get(i);
				transferStack.pushPose();
				transferStack.last().pose().set(modelRootMat);
				ModelPart targetPart = applyPartChain(model.root(), b.childPathFromRoot, transferStack);
				if (targetPart != null) {
					Matrix4f partToEntity = transferStack.last().pose();
					Vector3f worldHitPos = partToEntity.transformPosition(b.localPosBlocks, new Vector3f()).add(origin);
					Vector3f worldDir = partToEntity.transformDirection(b.localDir, new Vector3f()).normalize();
					RigidBodyPart rigidPart = corpse.findPartByName(b.rigidPartKey);
					if (rigidPart != null) {
						corpse.addStuckArrowToPart(rigidPart, worldHitPos, worldDir, b.kind);
					} else {
						corpse.addStuckArrow(worldHitPos, worldDir, b.kind);
					}
				}
				transferStack.popPose();
			}
		}

		transferPendingToCorpse(entity, corpse, now);
	}
	//?} else {
	/*public <T extends LivingEntity, M extends EntityModel<T>> void bindAndRenderLiveArrows(
		T entity,
		LivingEntityRenderer<T, M> renderer,
		M model,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		int packedLight,
		float partialTick
	) {
		int entityId = entity.getId();
		boolean baby = entity.isBaby();
		List<PendingArrowHit> pending = this.pendingByEntityId.remove(entityId);
		if (pending != null && !pending.isEmpty()) {
			long now = System.currentTimeMillis();
			Matrix4f modelRootMat = ModelRigExtractor.buildEntityToModelRootMatrix(entity, renderer, partialTick);
			PoseStack searchStack = new PoseStack();
			searchStack.last().pose().set(modelRootMat);

			List<CandidatePart> candidates = collectCandidates(model, baby, searchStack);
			List<BoundLiveArrow> boundList = this.boundByEntityId.computeIfAbsent(entityId, k -> new ArrayList<>(4));

			float bodyRot = Mth.rotLerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
			Quaternionf applyBodyRot = new Quaternionf().rotateY((float) Math.toRadians(-bodyRot));
			for (int i = 0; i < pending.size(); i++) {
				PendingArrowHit p = pending.get(i);
				if ((now - p.timestampMs) > PENDING_TTL_MS) {
					continue;
				}
				Vector3f hitEntity = applyBodyRot.transform(p.localPosInBodyYaw, new Vector3f());
				Vector3f dirEntity = applyBodyRot.transform(p.localDirInBodyYaw, new Vector3f()).normalize();
				BoundLiveArrow bound = bindSingleArrow(candidates, hitEntity, dirEntity, p.kind);
				if (bound != null) {
					while (boundList.size() >= MAX_ARROWS_PER_ENTITY) {
						boundList.remove(0);
					}
					boundList.add(bound);
				}
			}
		}

		List<BoundLiveArrow> boundList = this.boundByEntityId.get(entityId);
		if (boundList == null || boundList.isEmpty()) {
			return;
		}
		for (int i = 0; i < boundList.size(); i++) {
			renderBoundArrow(model, baby, boundList.get(i), poseStack, bufferSource, packedLight);
		}
	}

	public <T extends LivingEntity, M extends EntityModel<T>> void transferToCorpse(
		T entity,
		LivingEntityRenderer<T, M> renderer,
		RagdollCorpse corpse,
		long now
	) {
		int id = entity.getId();
		boolean baby = entity.isBaby();
		List<BoundLiveArrow> bound = this.boundByEntityId.remove(id);
		if (bound != null && !bound.isEmpty()) {
			M model = renderer.getModel();
			ModelRigExtractor.poseModelForCurrentFrame(entity, renderer, 1.0F);
			Matrix4f modelRootMat = ModelRigExtractor.buildEntityToModelRootMatrix(entity, renderer, 1.0F);
			Vector3f origin = new Vector3f((float) entity.getX(), (float) entity.getY(), (float) entity.getZ());
			PoseStack transferStack = new PoseStack();

			for (int i = 0; i < bound.size(); i++) {
				BoundLiveArrow b = bound.get(i);
				transferStack.pushPose();
				transferStack.last().pose().set(modelRootMat);
				ModelPart targetPart = applyPartChain(model, baby, b.childPathFromRoot, transferStack);
				if (targetPart != null) {
					Matrix4f partToEntity = transferStack.last().pose();
					Vector3f worldHitPos = partToEntity.transformPosition(b.localPosBlocks, new Vector3f()).add(origin);
					Vector3f worldDir = partToEntity.transformDirection(b.localDir, new Vector3f()).normalize();
					RigidBodyPart rigidPart = corpse.findPartByName(b.rigidPartKey);
					if (rigidPart != null) {
						corpse.addStuckArrowToPart(rigidPart, worldHitPos, worldDir, b.kind);
					} else {
						corpse.addStuckArrow(worldHitPos, worldDir, b.kind);
					}
				}
				transferStack.popPose();
			}
		}

		transferPendingToCorpse(entity, corpse, now);
	}*/
	//?}

	private void transferPendingToCorpse(LivingEntity entity, RagdollCorpse corpse, long now) {
		List<PendingArrowHit> pending = this.pendingByEntityId.remove(entity.getId());
		if (pending != null && !pending.isEmpty()) {
			Quaternionf applyDeathYaw = new Quaternionf().rotateY((float) Math.toRadians(-entity.yBodyRot));
			Vector3f origin = new Vector3f((float) entity.getX(), (float) entity.getY(), (float) entity.getZ());
			for (int i = 0; i < pending.size(); i++) {
				PendingArrowHit p = pending.get(i);
				if ((now - p.timestampMs) > PENDING_TTL_MS) {
					continue;
				}
				Vector3f worldHitPos = applyDeathYaw.transform(p.localPosInBodyYaw, new Vector3f()).add(origin);
				Vector3f worldDir = applyDeathYaw.transform(p.localDirInBodyYaw, new Vector3f()).normalize();
				corpse.addStuckArrow(worldHitPos, worldDir, p.kind);
			}
		}
	}

	public void pruneStale(ClientLevel level, long nowMs) {
		if ((nowMs - this.lastPruneMs) < LIVE_ENTITY_IDLE_PRUNE_MS) {
			return;
		}
		this.lastPruneMs = nowMs;

		long cutoff = nowMs - PENDING_TTL_MS;
		this.pendingByEntityId.entrySet().removeIf(e -> {
			Entity ent = level.getEntity(e.getKey());
			return ent == null || ent.isRemoved() || e.getValue().isEmpty()
				|| e.getValue().get(e.getValue().size() - 1).timestampMs < cutoff;
		});

		Iterator<Map.Entry<Integer, List<BoundLiveArrow>>> it = this.boundByEntityId.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, List<BoundLiveArrow>> entry = it.next();
			Entity ent = level.getEntity(entry.getKey());
			if (ent == null || ent.isRemoved() || entry.getValue().isEmpty()) {
				it.remove();
			}
		}
	}

	//? if modern_render {
	private static List<CandidatePart> collectCandidates(ModelPart root, PoseStack stack) {
		List<CandidatePart> all = new ArrayList<>();
		Set<String> seenKeys = new HashSet<>();
		collectRecursive("root", root, List.of(), null, stack, seenKeys, all);
	//?} else {
	/*private static List<CandidatePart> collectCandidates(EntityModel<?> model, boolean baby, PoseStack stack) {
		List<CandidatePart> all = new ArrayList<>();
		Set<String> seenKeys = new HashSet<>();
		List<ModelRigHelper.TopLevelPart> sections = ModelRigHelper.getTopLevelParts(model, baby);

		for (int i = 0; i < sections.size(); i++) {
			ModelRigHelper.TopLevelPart sec = sections.get(i);
			String lower = sec.name().toLowerCase(Locale.ROOT);
			if (!"root".equals(lower) && ModelRigHelper.overlayParentName(lower) != null) {
				continue;
			}
			stack.pushPose();
			if (sec.groupScale() != 1.0F) {
				stack.scale(sec.groupScale(), sec.groupScale(), sec.groupScale());
			}
			if (sec.groupOffsetBlocks().lengthSquared() > 1e-8f) {
				stack.translate(sec.groupOffsetBlocks().x, sec.groupOffsetBlocks().y, sec.groupOffsetBlocks().z);
			}
			collectRecursive(sec.name(), sec.part(), List.of(sec.name()), null, stack, seenKeys, all);
			stack.popPose();
		}*/
	//?}

		List<CandidatePart> geometric = new ArrayList<>(all.size());
		for (int i = 0; i < all.size(); i++) {
			CandidatePart c = all.get(i);
			if (c.hasGeometry && !"root".equals(c.key)) {
				geometric.add(c);
			}
		}
		if (geometric.isEmpty()) {
			for (int i = 0; i < all.size(); i++) {
				CandidatePart c = all.get(i);
				if (c.hasGeometry) {
					geometric.add(c);
				}
			}
		}
		return geometric;
	}

	private static void collectRecursive(
		String name,
		ModelPart part,
		List<String> pathFromRoot,
		CandidatePart parentRigidCandidate,
		PoseStack stack,
		Set<String> seenKeys,
		List<CandidatePart> outCandidates
	) {
		if (!part.visible) {
			return;
		}
		stack.pushPose();
		part.translateAndRotate(stack);
		Matrix4f partToEntity = new Matrix4f(stack.last().pose());

		String lower = name.toLowerCase(Locale.ROOT);
		boolean attachToParent = parentRigidCandidate != null
			&& !"root".equals(parentRigidCandidate.key)
			&& (parentRigidCandidate.rawLower.equals("head")
				|| parentRigidCandidate.rawLower.equals("head_parts")
				|| parentRigidCandidate.rawLower.endsWith("_head")
				|| ModelRigExtractor.isRigidAttachment(lower));

		CandidatePart targetNode;
		if (attachToParent) {
			if (Math.abs(parentRigidCandidate.partToEntity.determinant()) > 1e-8f) {
				Matrix4f relMat = parentRigidCandidate.partToEntity.invert(new Matrix4f()).mul(partToEntity);
				appendCubesTransformed(part, relMat, parentRigidCandidate);
			}
			targetNode = parentRigidCandidate;
		} else {
			String uniqueKey = seenKeys.contains(name)
				? (parentRigidCandidate != null ? parentRigidCandidate.key + "/" + name : name)
				: name;
			seenKeys.add(uniqueKey);
			CandidatePart node = new CandidatePart(uniqueKey, lower, pathFromRoot, partToEntity);
			if (!part.skipDraw) {
				appendCubesLocal(part, node);
			}
			outCandidates.add(node);
			targetNode = node;
		}

		Map<String, ModelPart> children = ((ModelPartAccessor) (Object) part).kineticRagdoll$getChildren();
		for (Map.Entry<String, ModelPart> entry : children.entrySet()) {
			List<String> nextPath = new ArrayList<>(pathFromRoot.size() + 1);
			nextPath.addAll(pathFromRoot);
			nextPath.add(entry.getKey());
			collectRecursive(entry.getKey(), entry.getValue(), nextPath, targetNode, stack, seenKeys, outCandidates);
		}
		stack.popPose();
	}

	private static void appendCubesLocal(ModelPart part, CandidatePart target) {
		List<ModelPart.Cube> cubes = ((ModelPartAccessor) (Object) part).kineticRagdoll$getCubes();
		for (int i = 0; i < cubes.size(); i++) {
			ModelPart.Cube c = cubes.get(i);
			target.expandBox(
				c.minX / 16.0f, c.minY / 16.0f, c.minZ / 16.0f,
				c.maxX / 16.0f, c.maxY / 16.0f, c.maxZ / 16.0f
			);
		}
	}

	private static void appendCubesTransformed(ModelPart part, Matrix4f relMat, CandidatePart target) {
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
						relMat.transformPosition(x, y, z, tmp);
						target.expandBox(tmp.x, tmp.y, tmp.z, tmp.x, tmp.y, tmp.z);
					}
				}
			}
		}
	}

	private static BoundLiveArrow bindSingleArrow(
		List<CandidatePart> candidates,
		Vector3f hitEntity,
		Vector3f dirEntity,
		StuckArrowAttachment.ArrowKind kind
	) {
		CandidatePart best = null;
		float bestWorldDist = Float.POSITIVE_INFINITY;
		Vector3f bestEmbedded = null;
		Vector3f bestDir = null;

		for (int i = 0; i < candidates.size(); i++) {
			CandidatePart c = candidates.get(i);
			if (Math.abs(c.partToEntity.determinant()) < 1e-8f) {
				continue;
			}
			Matrix4f inv = c.partToEntity.invert(new Matrix4f());
			Vector3f localPt = inv.transformPosition(hitEntity, new Vector3f());
			Vector3f clamped = new Vector3f(
				Mth.clamp(localPt.x, c.minBlocks.x, c.maxBlocks.x),
				Mth.clamp(localPt.y, c.minBlocks.y, c.maxBlocks.y),
				Mth.clamp(localPt.z, c.minBlocks.z, c.maxBlocks.z)
			);

			Vector3f hitWorldSample = c.partToEntity.transformPosition(localPt, new Vector3f());
			Vector3f clampWorldSample = c.partToEntity.transformPosition(clamped, new Vector3f());
			float worldDist = hitWorldSample.distance(clampWorldSample);

			if (worldDist < bestWorldDist) {
				bestWorldDist = worldDist;
				best = c;

				Vector3f center = new Vector3f(c.minBlocks).add(c.maxBlocks).mul(0.5f);
				bestEmbedded = new Vector3f(center).lerp(clamped, 0.85f);
				bestDir = inv.transformDirection(dirEntity, new Vector3f()).normalize();
			}
		}

		if (best == null || bestEmbedded == null || bestDir == null) {
			return null;
		}
		return new BoundLiveArrow(best.key, best.childPathFromRoot, bestEmbedded, bestDir, kind);
	}

	//? if modern_render {
	private static ModelPart applyPartChain(ModelPart root, List<String> childPathFromRoot, PoseStack stack) {
		if (!root.visible) {
			return null;
		}
		ModelPart curr = root;
		curr.translateAndRotate(stack);
		for (int i = 0; i < childPathFromRoot.size(); i++) {
			Map<String, ModelPart> children = ((ModelPartAccessor) (Object) curr).kineticRagdoll$getChildren();
			curr = children.get(childPathFromRoot.get(i));
			if (curr == null || !curr.visible) {
				return null;
			}
			curr.translateAndRotate(stack);
		}
		return curr;
	}

	private static void renderBoundArrow(
		ModelPart root,
		BoundLiveArrow arrow,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		int light,
		int outlineColor
	) {
		poseStack.pushPose();
		ModelPart part = applyPartChain(root, arrow.childPathFromRoot, poseStack);
		if (part != null) {
			poseStack.translate(arrow.localPosBlocks.x, arrow.localPosBlocks.y, arrow.localPosBlocks.z);
			Quaternionf rot = new Quaternionf().rotationTo(1.0f, 0.0f, 0.0f, arrow.localDir.x, arrow.localDir.y, arrow.localDir.z);
			poseStack.mulPose(rot);

			float scale = estimateUniformScale(poseStack.last().pose());
			if (scale > 1e-4f) {
				float comp = Mth.clamp(1.0f / scale, 0.25f, 1.35f);
				if (Math.abs(comp - 1.0f) > 0.01f) {
					poseStack.scale(comp, comp, comp);
				}
			}

			StuckArrowAttachment.submitArrowModel(poseStack, submitNodeCollector, arrow.kind, light, outlineColor);
		}
		poseStack.popPose();
	}
	//?} else {
	/*private static ModelPart applyPartChain(
		EntityModel<?> model,
		boolean baby,
		List<String> pathFromSections,
		PoseStack stack
	) {
		if (pathFromSections == null || pathFromSections.isEmpty()) {
			return null;
		}
		String topName = pathFromSections.get(0);
		List<ModelRigHelper.TopLevelPart> sections = ModelRigHelper.getTopLevelParts(model, baby);
		ModelRigHelper.TopLevelPart matched = null;
		for (int i = 0; i < sections.size(); i++) {
			ModelRigHelper.TopLevelPart sec = sections.get(i);
			if (sec.name().equals(topName)) {
				matched = sec;
				break;
			}
		}
		if (matched == null || !matched.part().visible) {
			return null;
		}
		if (matched.groupScale() != 1.0F) {
			stack.scale(matched.groupScale(), matched.groupScale(), matched.groupScale());
		}
		if (matched.groupOffsetBlocks().lengthSquared() > 1e-8f) {
			stack.translate(matched.groupOffsetBlocks().x, matched.groupOffsetBlocks().y, matched.groupOffsetBlocks().z);
		}
		ModelPart curr = matched.part();
		curr.translateAndRotate(stack);
		for (int i = 1; i < pathFromSections.size(); i++) {
			Map<String, ModelPart> children = ((ModelPartAccessor) (Object) curr).kineticRagdoll$getChildren();
			curr = children.get(pathFromSections.get(i));
			if (curr == null || !curr.visible) {
				return null;
			}
			curr.translateAndRotate(stack);
		}
		return curr;
	}

	private static void renderBoundArrow(
		EntityModel<?> model,
		boolean baby,
		BoundLiveArrow arrow,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		int light
	) {
		poseStack.pushPose();
		ModelPart part = applyPartChain(model, baby, arrow.childPathFromRoot, poseStack);
		if (part != null) {
			poseStack.translate(arrow.localPosBlocks.x, arrow.localPosBlocks.y, arrow.localPosBlocks.z);
			Quaternionf rot = new Quaternionf().rotationTo(1.0f, 0.0f, 0.0f, arrow.localDir.x, arrow.localDir.y, arrow.localDir.z);
			poseStack.mulPose(rot);

			float scale = estimateUniformScale(poseStack.last().pose());
			if (scale > 1e-4f) {
				float comp = Mth.clamp(1.0f / scale, 0.25f, 1.35f);
				if (Math.abs(comp - 1.0f) > 0.01f) {
					poseStack.scale(comp, comp, comp);
				}
			}

			StuckArrowAttachment.renderArrowMesh(poseStack, bufferSource, arrow.kind, light);
		}
		poseStack.popPose();
	}*/
	//?}

	private static float estimateUniformScale(Matrix4f mat) {
		float sx = (float) Math.sqrt(mat.m00() * mat.m00() + mat.m01() * mat.m01() + mat.m02() * mat.m02());
		float sy = (float) Math.sqrt(mat.m10() * mat.m10() + mat.m11() * mat.m11() + mat.m12() * mat.m12());
		float sz = (float) Math.sqrt(mat.m20() * mat.m20() + mat.m21() * mat.m21() + mat.m22() * mat.m22());
		return (sx + sy + sz) / 3.0f;
	}
}
