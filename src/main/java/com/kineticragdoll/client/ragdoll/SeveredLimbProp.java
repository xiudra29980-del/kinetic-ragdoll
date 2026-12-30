package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.blood.BloodParticleEffects;
import com.kineticragdoll.client.blood.BloodPool;
import com.kineticragdoll.client.blood.BloodProfile;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.client.mixin.ModelPartAccessor;
import com.kineticragdoll.client.physics.MinecraftWorldCollider;
import com.kineticragdoll.physics.PhysicsConfig;
import com.kineticragdoll.physics.RagdollSimulation;
import com.kineticragdoll.physics.RigidBodyPart;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
//? if legacy_render {
/*import com.mojang.blaze3d.vertex.VertexConsumer;*/
//?}
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
//? if modern_render {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;*/
//?}
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Detached original ModelPart limb (head, arm, leg) rendered via an isolated shallow-cloned
 * ModelPart hierarchy so multiple severed limbs never overwrite each other's pose state.
 */
public final class SeveredLimbProp {
	public final ModelPart detachedModelPart;
	public final RenderType renderType;
	public final float rendererScale;
	public final int tintColor;
	public final RagdollSimulation simulation;
	public final RigidBodyPart body;
	public final BloodProfile bloodProfile;
	public final List<StuckArrowAttachment> attachedArrows = new ArrayList<>(2);

	private final float maxLifetimeSeconds;
	private final List<BloodPool> limbPools = new ArrayList<>(1);
	private final List<WorldCollider.ColliderBox> probeBoxes = new ArrayList<>(8);
	private float soundCooldown;
	private float flightDripTimer = 0.03f;
	private boolean spawnedLandingBlood;

	public SeveredLimbProp(
		ModelPart sourcePart,
		Set<ModelPart> allRigidParts,
		RenderType renderType,
		float rendererScale,
		int tintColor,
		RigidBodyPart existingPart,
		Vector3f launchImpulse,
		Vector3f launchAngVel,
		BloodProfile bloodProfile,
		float maxLifetimeSeconds,
		PhysicsConfig physicsConfig
	) {
		this.detachedModelPart = cloneDetachedRoot(sourcePart, allRigidParts);
		this.renderType = renderType;
		this.rendererScale = rendererScale;
		this.tintColor = tintColor;
		this.bloodProfile = bloodProfile;
		this.maxLifetimeSeconds = maxLifetimeSeconds;

		this.simulation = new RagdollSimulation(physicsConfig);
		this.simulation.setWaterBuoyancyScale(1.78f);
		this.body = new RigidBodyPart(
			0,
			existingPart.name,
			existingPart.role,
			existingPart.pos,
			existingPart.rot,
			existingPart.halfExtents,
			existingPart.pivotOffsetLocal,
			existingPart.mass
		);
		this.body.vel.set(existingPart.vel).fma(this.body.invMass, launchImpulse);
		this.body.angVel.set(existingPart.angVel).add(launchAngVel);
		this.simulation.addPart(this.body, true);
		this.simulation.finalizeRestPose();
	}

	public boolean isExpired() {
		return this.simulation.getAgeSeconds() >= this.maxLifetimeSeconds;
	}

	public void attachArrow(StuckArrowAttachment arrow) {
		arrow.attachedPart = this.body;
		this.attachedArrows.add(arrow);
	}

	public void step(ClientLevel level, float dt, WorldCollider collider, RagdollConfig cfg) {
		if (this.soundCooldown > 0.0f) {
			this.soundCooldown = Math.max(0.0f, this.soundCooldown - dt);
		}
		this.simulation.setConfig(cfg.toPhysicsConfig());
		this.simulation.step(dt, collider);

		if (cfg.bloodEnabled && cfg.bloodMistEnabled && this.bloodProfile.hasBlood()
			&& !this.simulation.isSleeping() && !this.body.inWater
			&& this.simulation.getAgeSeconds() < 1.6f && this.body.vel.lengthSquared() > 1.8f * 1.8f) {
			this.flightDripTimer -= dt;
			if (this.flightDripTimer <= 0.0f) {
				this.flightDripTimer = 0.055f + level.random.nextFloat() * 0.030f;
				BloodParticleEffects.spawnGibTrailDrop(level, this.bloodProfile, this.body.pos, this.body.vel, cfg.bloodIntensity);
			}
		}

		Vector3f splashPos = new Vector3f();
		float waterSplash = this.simulation.consumeWaterSplash(splashPos);
		if (waterSplash > 1.25f && this.soundCooldown <= 0.0f) {
			this.soundCooldown = 0.20f;
			BloodParticleEffects.spawnWaterSplash(level, splashPos, waterSplash * 0.7f);
			if (cfg.impactSounds) {
				level.playLocalSound(splashPos.x, splashPos.y, splashPos.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, Math.min(0.50f, 0.16f + waterSplash * 0.05f), 1.05f, false);
			}
		}

		for (int i = 0; i < this.limbPools.size(); i++) {
			this.limbPools.get(i).step(dt);
		}

		float impact = this.simulation.consumeMaxImpactSpeed();
		if (impact > 2.4f && this.soundCooldown <= 0.0f) {
			this.soundCooldown = 0.16f;
			if (cfg.impactSounds) {
				level.playLocalSound(
					this.body.pos.x, this.body.pos.y, this.body.pos.z,
					SoundEvents.MUD_BREAK, SoundSource.NEUTRAL,
					Math.min(0.45f, 0.14f + (impact - 2.0f) * 0.05f),
					0.85f, false
				);
			}
			if (cfg.bloodEnabled && this.bloodProfile.hasBlood()) {
				if (cfg.bloodMistEnabled && impact > 3.2f) {
					BloodParticleEffects.spawnGroundImpactSpatter(level, this.bloodProfile, this.body.pos, impact, cfg.bloodIntensity * 0.7f);
				}
				if (cfg.bloodPoolEnabled && !this.spawnedLandingBlood) {
					Double gy = findGroundY(level, this.body.pos.x, this.body.pos.y, this.body.pos.z);
					if (gy != null) {
						this.spawnedLandingBlood = true;
						int variant = Math.abs(this.body.name.hashCode() + (int) (this.body.pos.z * 17)) & 3;
						this.limbPools.add(new BloodPool(
							this.body.pos.x, gy, this.body.pos.z,
							variant,
							this.bloodProfile,
							cfg.bloodPoolMaxRadius * 0.50f * this.bloodProfile.poolScale(),
							2.0f
						));
					}
				}
			}
		}
	}

	public void applyExplosion(Vector3f center, float radius, float strength, long seed) {
		this.simulation.applyRadialExplosion(center, radius, strength, seed);
	}

	//? if modern_render {
	public void submit(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
	//?} else {
	/*public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {*/
	//?}
		Vector3f pivotWorld = this.body.getPivotWorldPos(new Vector3f());
		double dx = pivotWorld.x - cameraPos.x;
		double dy = pivotWorld.y - cameraPos.y;
		double dz = pivotWorld.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 72.0 * 72.0) {
			return;
		}

		float age = this.simulation.getAgeSeconds();
		float fadeWindow = Math.min(1.4f, this.maxLifetimeSeconds * 0.2f);
		float remaining = this.maxLifetimeSeconds - age;
		float sinkY = remaining < fadeWindow ? (1.0f - Math.max(0.0f, remaining / Math.max(fadeWindow, 0.01f))) * 0.45f : 0.0f;

		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.limbPools.isEmpty()) {
			for (int i = 0; i < this.limbPools.size(); i++) {
				//? if modern_render {
				this.limbPools.get(i).submitGeometry(level, poseStack, submitNodeCollector, cameraPos, remaining, cfg);
				//?} else {
				/*this.limbPools.get(i).render(level, poseStack, bufferSource, cameraPos, remaining, cfg);*/
				//?}
			}
		}

		BlockPos probePos = BlockPos.containing(this.body.pos.x, this.body.pos.y + 0.15, this.body.pos.z);
		int light = LightTexture.pack(
			level.getBrightness(LightLayer.BLOCK, probePos),
			level.getBrightness(LightLayer.SKY, probePos)
		);

		poseStack.pushPose();
		poseStack.translate((float) dx, (float) (dy - sinkY), (float) dz);
		poseStack.mulPose(this.body.rot);
		poseStack.scale(this.rendererScale, this.rendererScale, this.rendererScale);
		//? if modern_render {
		submitNodeCollector.submitModelPart(
			this.detachedModelPart,
			poseStack,
			this.renderType,
			light,
			OverlayTexture.NO_OVERLAY,
			null,
			false,
			false,
			this.tintColor,
			null,
			0
		);
		//?} else if >=1.21 {
		/*VertexConsumer vc = bufferSource.getBuffer(this.renderType);
		this.detachedModelPart.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, this.tintColor);*/
		//?} else {
		/*VertexConsumer vc = bufferSource.getBuffer(this.renderType);
		float a = ((this.tintColor >>> 24) & 0xFF) / 255.0f;
		float r = ((this.tintColor >>> 16) & 0xFF) / 255.0f;
		float g = ((this.tintColor >>> 8) & 0xFF) / 255.0f;
		float b = (this.tintColor & 0xFF) / 255.0f;
		this.detachedModelPart.render(poseStack, vc, light, OverlayTexture.NO_OVERLAY, r, g, b, a);*/
		//?}
		poseStack.popPose();

		for (int i = 0; i < this.attachedArrows.size(); i++) {
			//? if modern_render {
			this.attachedArrows.get(i).submit(level, poseStack, submitNodeCollector, cameraPos, sinkY);
			//?} else {
			/*this.attachedArrows.get(i).render(level, poseStack, bufferSource, cameraPos, sinkY);*/
			//?}
		}
	}

	private Double findGroundY(ClientLevel level, double x, double y, double z) {
		MinecraftWorldCollider collider = new MinecraftWorldCollider(level);
		this.probeBoxes.clear();
		collider.collectBlockColliders(x - 0.1, y - 0.5, z - 0.1, x + 0.1, y + 0.1, z + 0.1, this.probeBoxes);
		double best = Double.NEGATIVE_INFINITY;
		for (int i = 0; i < this.probeBoxes.size(); i++) {
			WorldCollider.ColliderBox box = this.probeBoxes.get(i);
			if (box.maxY() <= y + 0.12 && box.maxY() > best) {
				best = box.maxY();
			}
		}
		return best > Double.NEGATIVE_INFINITY ? best : null;
	}

	private static ModelPart cloneDetachedRoot(ModelPart src, Set<ModelPart> allRigidParts) {
		ModelPartAccessor acc = (ModelPartAccessor) (Object) src;
		Map<String, ModelPart> childrenSrc = acc.kineticRagdoll$getChildren();
		Map<String, ModelPart> childrenCopy = new HashMap<>(childrenSrc.size());
		for (Map.Entry<String, ModelPart> entry : childrenSrc.entrySet()) {
			ModelPart child = entry.getValue();
			if (child != src && allRigidParts.contains(child)) {
				continue;
			}
			childrenCopy.put(entry.getKey(), cloneChildKeepPose(child, src, allRigidParts));
		}
		ModelPart clone = new ModelPart(acc.kineticRagdoll$getCubes(), childrenCopy);
		clone.xScale = src.xScale;
		clone.yScale = src.yScale;
		clone.zScale = src.zScale;
		clone.visible = src.visible;
		clone.skipDraw = src.skipDraw;
		return clone;
	}

	private static ModelPart cloneChildKeepPose(ModelPart src, ModelPart rootSrc, Set<ModelPart> allRigidParts) {
		ModelPartAccessor acc = (ModelPartAccessor) (Object) src;
		Map<String, ModelPart> childrenSrc = acc.kineticRagdoll$getChildren();
		Map<String, ModelPart> childrenCopy = new HashMap<>(childrenSrc.size());
		for (Map.Entry<String, ModelPart> entry : childrenSrc.entrySet()) {
			ModelPart child = entry.getValue();
			if (child != rootSrc && allRigidParts.contains(child)) {
				continue;
			}
			childrenCopy.put(entry.getKey(), cloneChildKeepPose(child, rootSrc, allRigidParts));
		}
		ModelPart clone = new ModelPart(acc.kineticRagdoll$getCubes(), childrenCopy);
		clone.x = src.x;
		clone.y = src.y;
		clone.z = src.z;
		clone.xRot = src.xRot;
		clone.yRot = src.yRot;
		clone.zRot = src.zRot;
		clone.xScale = src.xScale;
		clone.yScale = src.yScale;
		clone.zScale = src.zScale;
		clone.visible = src.visible;
		clone.skipDraw = src.skipDraw;
		return clone;
	}
}
