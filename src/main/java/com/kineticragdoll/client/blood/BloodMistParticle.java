package com.kineticragdoll.client.blood;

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
 * Fine, translucent crimson blood mist particle imitating GTA IV's brief directional blood vapor puff.
 */
//? if >=1.21.11 {
public final class BloodMistParticle extends SingleQuadParticle {
//?} else {
/*public final class BloodMistParticle extends TextureSheetParticle {
*///?}
	private final float startAlpha;
	private final float growthPerTick;
	private final float fadeExponent;

	public BloodMistParticle(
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
		float initialSize,
		float startAlpha,
		int lifetimeTicks
	) {
		this(level, x, y, z, vx, vy, vz, sprite, r, g, b, initialSize, startAlpha, lifetimeTicks, 1.038f, 0.004f, 0.76f, 1.35f);
	}

	public BloodMistParticle(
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
		float initialSize,
		float startAlpha,
		int lifetimeTicks,
		float growthPerTick,
		float gravity,
		float friction,
		float fadeExponent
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
		this.quadSize = initialSize;
		this.growthPerTick = growthPerTick;
		this.startAlpha = startAlpha;
		this.alpha = startAlpha;
		this.lifetime = Math.max(4, lifetimeTicks);
		this.gravity = gravity;
		this.friction = friction;
		this.fadeExponent = fadeExponent;
		this.hasPhysics = true;
		this.roll = this.random.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;

		float shade = 0.80f + this.random.nextFloat() * 0.35f;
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
		this.oRoll = this.roll;

		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}

		this.yd -= this.gravity;
		this.move(this.xd, this.yd, this.zd);
		this.xd *= this.friction;
		this.yd *= this.friction;
		this.zd *= this.friction;

		if (this.onGround) {
			this.xd *= 0.65f;
			this.zd *= 0.65f;
		}

		this.quadSize *= this.growthPerTick;
		float t = (float) this.age / (float) this.lifetime;
		this.alpha = this.startAlpha * (float) Math.pow(1.0f - t, this.fadeExponent);
	}
}
