package com.kineticragdoll.client.mixin;

import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TextureSheetParticle.class)
public interface SingleQuadParticleAccessor {
	@Accessor("sprite")
	TextureAtlasSprite kineticRagdoll$getSprite();
}
