package com.kineticragdoll.client.ragdoll;

import com.kineticragdoll.client.blood.BloodParticleEffects;
import com.kineticragdoll.client.blood.BloodPool;
import com.kineticragdoll.client.blood.BloodProfile;
import com.kineticragdoll.client.config.RagdollConfig;
import com.kineticragdoll.physics.PhysicsConfig;
import com.kineticragdoll.physics.RagdollSimulation;
import com.kineticragdoll.physics.RigidBodyPart;
import com.kineticragdoll.physics.WorldCollider;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LightTexture;
//? if >=1.21.11 {
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
//?} else {
/*import net.minecraft.client.renderer.MultiBufferSource;
*///?}
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Client-side 6-DOF rigid body item prop used for both disarmed NPC weapons and
 * Half-Life 1 style bone/skull/flesh gib chunks.
 */
public final class RigidItemProp {
	public enum PropKind {
		DISARMED_WEAPON,
		BONE_GIB,
		SKULL_GIB,
		FLESH_GIB,
		METAL_GIB,
		EXPLOSIVE_GIB,
		SLIME_GIB
	}

	public final PropKind kind;
	public final ItemStack sourceStack;
	//? if >=1.21.11 {
	public final ItemStackRenderState itemState = new ItemStackRenderState();
	//?}
	public final RagdollSimulation simulation;
	public final RigidBodyPart body;
	public final BloodProfile bloodProfile;
	public final float visualScale;
	public final boolean flatOnRest;

	private final float maxLifetimeSeconds;
	private float soundCooldown;
	private float flightDripTimer = 0.05f;
	private boolean spawnedLandingBlood;
	private boolean dedupedAgainstDrop;
	private boolean discarded;
	private final List<BloodPool> gibPools = new ArrayList<>(1);
	private final List<WorldCollider.ColliderBox> probeBoxes = new ArrayList<>(8);

	public RigidItemProp(
		PropKind kind,
		ItemStack stack,
		Vector3f worldPos,
		Quaternionf initialRot,
		Vector3f initialVel,
		Vector3f initialAngVel,
		Vector3f halfExtents,
		float mass,
		float visualScale,
		boolean flatOnRest,
		BloodProfile bloodProfile,
		float maxLifetimeSeconds,
		PhysicsConfig physicsConfig
	) {
		this.kind = kind;
		this.sourceStack = stack.copy();
		this.visualScale = visualScale;
		this.flatOnRest = flatOnRest;
		this.bloodProfile = bloodProfile;
		this.maxLifetimeSeconds = maxLifetimeSeconds;

		//? if >=1.21.11 {
		Minecraft mc = Minecraft.getInstance();
		mc.getItemModelResolver().updateForTopItem(
			this.itemState,
			this.sourceStack,
			ItemDisplayContext.GROUND,
			mc.level,
			null,
			stack.hashCode() ^ System.identityHashCode(this)
		);
		//?}

		this.simulation = new RagdollSimulation(physicsConfig);
		boolean denseMetal = kind == PropKind.METAL_GIB || kind == PropKind.DISARMED_WEAPON;
		this.simulation.setWaterBuoyancyScale(denseMetal ? 0.65f : 1.78f);
		this.body = new RigidBodyPart(
			0,
			kind.name().toLowerCase(),
			RigidBodyPart.PartRole.APPENDAGE,
			worldPos,
			initialRot,
			halfExtents,
			new Vector3f(),
			mass
		);
		this.body.vel.set(initialVel);
		this.body.angVel.set(initialAngVel);
		this.simulation.addPart(this.body, true);
		this.simulation.finalizeRestPose();
	}

	public boolean isExpired() {
		return this.discarded || this.simulation.getAgeSeconds() >= this.maxLifetimeSeconds;
	}

	public void step(ClientLevel level, float dt, WorldCollider collider, RagdollConfig cfg) {
		if (this.discarded) {
			return;
		}
		if (this.soundCooldown > 0.0f) {
			this.soundCooldown = Math.max(0.0f, this.soundCooldown - dt);
		}

		// Suppress cosmetic disarmed prop if server simultaneously dropped an identical ItemEntity
		if (this.kind == PropKind.DISARMED_WEAPON && !this.dedupedAgainstDrop && this.simulation.getAgeSeconds() < 0.30f) {
			AABB search = new AABB(
				this.body.pos.x - 1.4, this.body.pos.y - 1.4, this.body.pos.z - 1.4,
				this.body.pos.x + 1.4, this.body.pos.y + 1.4, this.body.pos.z + 1.4
			);
			List<ItemEntity> drops = level.getEntitiesOfClass(ItemEntity.class, search, ie -> ie.getItem().is(this.sourceStack.getItem()));
			if (!drops.isEmpty()) {
				this.discarded = true;
				return;
			}
			if (this.simulation.getAgeSeconds() > 0.25f) {
				this.dedupedAgainstDrop = true;
			}
		}

		this.simulation.setConfig(cfg.toPhysicsConfig());
		this.simulation.step(dt, collider);

		if ((this.kind == PropKind.FLESH_GIB || this.kind == PropKind.SLIME_GIB)
			&& cfg.bloodEnabled && cfg.bloodMistEnabled && this.bloodProfile.hasBlood()
			&& !this.simulation.isSleeping() && !this.body.inWater
			&& this.simulation.getAgeSeconds() < 1.35f && this.body.vel.lengthSquared() > 2.2f * 2.2f) {
			this.flightDripTimer -= dt;
			if (this.flightDripTimer <= 0.0f) {
				this.flightDripTimer = 0.085f + level.random.nextFloat() * 0.045f;
				BloodParticleEffects.spawnGibTrailDrop(level, this.bloodProfile, this.body.pos, this.body.vel, cfg.bloodIntensity * 0.85f);
			}
		}

		Vector3f splashPos = new Vector3f();
		float waterSplash = this.simulation.consumeWaterSplash(splashPos);
		if (waterSplash > 1.3f && this.soundCooldown <= 0.0f) {
			this.soundCooldown = 0.20f;
			BloodParticleEffects.spawnWaterSplash(level, splashPos, waterSplash * 0.6f);
			if (cfg.impactSounds) {
				level.playLocalSound(splashPos.x, splashPos.y, splashPos.z, SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, Math.min(0.45f, 0.14f + waterSplash * 0.05f), 1.15f, false);
			}
		}
		float lavaSplash = this.simulation.consumeLavaSplash(splashPos);
		if (cfg.lavaBurnEnabled && lavaSplash > 1.1f && this.soundCooldown <= 0.0f) {
			this.soundCooldown = 0.22f;
			BloodParticleEffects.spawnLavaSplash(level, splashPos, lavaSplash * 0.45f);
			if (cfg.impactSounds) {
				level.playLocalSound(splashPos.x, splashPos.y, splashPos.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.NEUTRAL, 0.28f, 1.35f, false);
			}
		}

		for (int i = 0; i < this.gibPools.size(); i++) {
			this.gibPools.get(i).step(dt);
		}

		float impact = this.simulation.consumeMaxImpactSpeed();
		boolean isBoneProp = this.kind == PropKind.BONE_GIB || this.kind == PropKind.SKULL_GIB;
		float impactThreshold = isBoneProp ? 0.82f : 2.2f;
		if (impact > impactThreshold && this.soundCooldown <= 0.0f) {
			this.soundCooldown = isBoneProp ? 0.085f : 0.16f;
			if (cfg.impactSounds) {
				if (isBoneProp) {
					float strength = Mth.clamp((impact - 0.70f) / 4.2f, 0.08f, 1.0f);
					float pitch = Mth.clamp(
						(this.kind == PropKind.SKULL_GIB ? 0.86f : 1.08f) + (level.random.nextFloat() - 0.35f) * 0.42f,
						0.78f, 1.56f
					);
					float vol = Mth.clamp(0.16f + strength * 0.38f, 0.16f, 0.56f);
					level.playLocalSound(this.body.pos.x, this.body.pos.y, this.body.pos.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, vol, pitch, false);
					if (impact > 1.55f) {
						level.playLocalSound(this.body.pos.x, this.body.pos.y, this.body.pos.z, SoundEvents.BONE_BLOCK_FALL, SoundSource.NEUTRAL, vol * 0.85f, Mth.clamp(pitch * 0.92f, 0.72f, 1.48f), false);
					}
					if (impact > 2.40f) {
						level.playLocalSound(this.body.pos.x, this.body.pos.y, this.body.pos.z, SoundEvents.SKELETON_STEP, SoundSource.NEUTRAL, vol * 0.55f, Mth.clamp(pitch * 1.08f, 0.85f, 1.58f), false);
					}
				} else {
					SoundEvent snd = switch (this.kind) {
						case DISARMED_WEAPON, METAL_GIB -> SoundEvents.CHAIN_FALL;
						case SLIME_GIB -> SoundEvents.SLIME_BLOCK_FALL;
						case EXPLOSIVE_GIB -> SoundEvents.SAND_BREAK;
						default -> SoundEvents.MUD_FALL;
					};
					float vol = Math.min(0.45f, 0.12f + (impact - 2.0f) * 0.05f);
					float pitch = (this.kind == PropKind.DISARMED_WEAPON || this.kind == PropKind.METAL_GIB)
						? 1.35f : (this.kind == PropKind.FLESH_GIB || this.kind == PropKind.SLIME_GIB ? 0.88f : 1.12f);
					level.playLocalSound(this.body.pos.x, this.body.pos.y, this.body.pos.z, snd, SoundSource.NEUTRAL, vol, pitch, false);
				}
			}

			if ((this.kind == PropKind.FLESH_GIB || this.kind == PropKind.SLIME_GIB) && cfg.bloodEnabled && this.bloodProfile.hasBlood()) {
				if (cfg.bloodMistEnabled && impact > 3.2f) {
					BloodParticleEffects.spawnGroundImpactSpatter(level, this.bloodProfile, this.body.pos, impact, cfg.bloodIntensity * 0.6f);
				}
				if (cfg.bloodPoolEnabled && !this.spawnedLandingBlood) {
					Double gy = findGroundY(level, this.body.pos.x, this.body.pos.y, this.body.pos.z);
					if (gy != null) {
						this.spawnedLandingBlood = true;
						int variant = Math.abs(this.sourceStack.hashCode() + (int) (this.body.pos.x * 13)) & 3;
						this.gibPools.add(new BloodPool(
							this.body.pos.x, gy, this.body.pos.z,
							variant,
							this.bloodProfile,
							cfg.bloodPoolMaxRadius * 0.42f * this.bloodProfile.poolScale(),
							1.6f
						));
					}
				}
			}
		}
	}

	public void applyExplosion(Vector3f center, float radius, float strength, long seed) {
		this.simulation.applyRadialExplosion(center, radius, strength, seed);
	}

	public double raycastDistance(Vec3 rayOrigin, Vec3 rayDir, double maxDist) {
		if (this.discarded) {
			return -1.0;
		}
		double rad = Math.max(0.20, this.body.boundingRadius + 0.12);
		double ox = rayOrigin.x - this.body.pos.x;
		double oy = rayOrigin.y - this.body.pos.y;
		double oz = rayOrigin.z - this.body.pos.z;
		double proj = -(ox * rayDir.x + oy * rayDir.y + oz * rayDir.z);
		if (proj < 0.0 || proj > maxDist) {
			return -1.0;
		}
		double cx = ox + rayDir.x * proj;
		double cy = oy + rayDir.y * proj;
		double cz = oz + rayDir.z * proj;
		double dSq = cx * cx + cy * cy + cz * cz;
		return dSq <= rad * rad ? proj : -1.0;
	}

	public void applySingleMeleeKick(Vector3f hitPoint, Vector3f directionNorm, float speed) {
		Vector3f imp = new Vector3f(directionNorm).mul(speed * this.body.mass);
		this.simulation.applyImpulseToPart(this.body, hitPoint, imp, speed * 1.25f);
	}

	//? if >=1.21.11 {
	public void submit(
		ClientLevel level,
		PoseStack poseStack,
		SubmitNodeCollector submitNodeCollector,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (this.discarded || this.itemState.isEmpty()) {
			return;
		}
	//?} else {
	/*public void render(
		ClientLevel level,
		PoseStack poseStack,
		MultiBufferSource bufferSource,
		Vec3 cameraPos,
		RagdollConfig cfg
	) {
		if (this.discarded || this.sourceStack.isEmpty()) {
			return;
		}
	*///?}
		double dx = this.body.pos.x - cameraPos.x;
		double dy = this.body.pos.y - cameraPos.y;
		double dz = this.body.pos.z - cameraPos.z;
		if (dx * dx + dy * dy + dz * dz > 72.0 * 72.0) {
			return;
		}

		float age = this.simulation.getAgeSeconds();
		float fadeWindow = Math.min(1.4f, this.maxLifetimeSeconds * 0.2f);
		float remaining = this.maxLifetimeSeconds - age;
		float sinkY = remaining < fadeWindow ? (1.0f - Math.max(0.0f, remaining / Math.max(fadeWindow, 0.01f))) * 0.35f : 0.0f;

		if (cfg.bloodEnabled && cfg.bloodPoolEnabled && !this.gibPools.isEmpty()) {
			for (int i = 0; i < this.gibPools.size(); i++) {
				//? if >=1.21.11 {
				this.gibPools.get(i).submitGeometry(level, poseStack, submitNodeCollector, cameraPos, remaining, cfg);
				//?} else {
				/*this.gibPools.get(i).render(level, poseStack, bufferSource, cameraPos, remaining, cfg);
				*///?}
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
		if (this.flatOnRest) {
			poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
		}
		poseStack.scale(this.visualScale, this.visualScale, this.visualScale);
		//? if >=1.21.11 {
		this.itemState.submit(poseStack, submitNodeCollector, light, OverlayTexture.NO_OVERLAY, 0);
		//?} else {
		/*Minecraft.getInstance().getItemRenderer().renderStatic(
			this.sourceStack,
			ItemDisplayContext.GROUND,
			light,
			OverlayTexture.NO_OVERLAY,
			poseStack,
			bufferSource,
			level,
			this.sourceStack.hashCode() ^ System.identityHashCode(this)
		);
		*///?}
		poseStack.popPose();
	}

	private Double findGroundY(ClientLevel level, double x, double y, double z) {
		com.kineticragdoll.client.physics.MinecraftWorldCollider collider =
			new com.kineticragdoll.client.physics.MinecraftWorldCollider(level);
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
}
