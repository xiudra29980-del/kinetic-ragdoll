package com.kineticragdoll.client.blood;

import com.kineticragdoll.client.ragdoll.RagdollManager;
import net.minecraft.client.multiplayer.ClientLevel;
//? if >=1.21.11 {
import net.minecraft.client.particle.SingleQuadParticle;
//?} else {
/*import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
*///?}
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;

/**
 * Ballistic Minecraft-style liquid blood droplet that sprays along impact vectors,
 * arcs under gravity, leaves small pixel blood spatters on floors, and fades cleanly.
 */
//? if >=1.21.11 {
public final class BloodDropletParticle extends SingleQuadParticle {
//?} else {
/*public final class BloodDropletParticle extends TextureSheetParticle {
*///?}
	private int groundedTicks;
	private final int maxGroundedTicks;
	private final BloodProfile profile;
	private final boolean leaveGroundSpatter;
	private final float spatterScale;
	private boolean spawnedSpatter;

	public BloodDropletParticle(
		ClientLevel level,
		double x,
		double y,
		double z,
		double vx,
		double vy,
		double vz,
		TextureAtlasSprite sprite,
		float r,
		float g,
		float b,
		float size,
		int lifetimeTicks
	) {
		this(level, x, y, z, vx, vy, vz, sprite, r, g, b, size, lifetimeTicks, null, false, 1.0f);
	}

	public BloodDropletParticle(
		ClientLevel level,
		double x,
		double y,
		double z,
		double vx,
		double vy,
		double vz,
		TextureAtlasSprite sprite,
		float r,
		float g,
		float b,
		float size,
		int lifetimeTicks,
		BloodProfile profile,
		boolean leaveGroundSpatter,
		float spatterScale
	) {
		//? if >=1.21.11 {
		super(level, x, y, z, sprite);
		//?} else {
		/*super(level, x, y, z);
		this.setSprite(sprite);
		*///?}
		this.xd = vx;
		this.yd = vy;
		this.zd = vz;
		this.setSize(0.02f, 0.02f);
		this.quadSize = size;
		this.lifetime = Math.max(6, lifetimeTicks);
		this.gravity = 0.052f + this.random.nextFloat() * 0.016f;
		this.friction = 0.97f;
		this.hasPhysics = true;
		this.alpha = 0.95f;
		this.profile = profile;
		this.leaveGroundSpatter = leaveGroundSpatter;
		this.spatterScale = spatterScale;
		this.maxGroundedTicks = leaveGroundSpatter ? (2 + this.random.nextInt(3)) : (4 + this.random.nextInt(4));

		float shade = 0.72f + this.random.nextFloat() * 0.42f;
		this.setColor(Mth.clamp(r * shade, 0.0f, 1.0f), Mth.clamp(g * shade, 0.0f, 1.0f), Mth.clamp(b * shade, 0.0f, 1.0f));
	}

	//? if >=1.21.11 {
	@Override
	public SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
	//?} else {
	/*@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}
	*///?}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;

		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}

		this.yd -= this.gravity;
		double preX = this.xd;
		double preZ = this.zd;
		this.move(this.xd, this.yd, this.zd);
		this.xd *= this.friction;
		this.yd *= this.friction;
		this.zd *= this.friction;

		boolean hitWall = (Math.abs(preX) > 0.01 && Math.abs(this.xd) < 1e-4)
			|| (Math.abs(preZ) > 0.01 && Math.abs(this.zd) < 1e-4);

		if (this.onGround && this.leaveGroundSpatter && !this.spawnedSpatter && this.profile != null && this.profile.hasBlood()) {
			this.spawnedSpatter = true;
			RagdollManager.getInstance().spawnCombatBloodSpatter(this.level, this.x, this.y, this.z, this.profile, this.spatterScale);
		}

		if (this.onGround || hitWall) {
			this.xd *= 0.35f;
			this.zd *= 0.35f;
			this.groundedTicks++;
			this.quadSize *= 1.04f;
			float t = (float) this.groundedTicks / (float) this.maxGroundedTicks;
			this.alpha = 0.85f * (1.0f - t);
			if (this.groundedTicks >= this.maxGroundedTicks) {
				this.remove();
			}
		}
	}
}
