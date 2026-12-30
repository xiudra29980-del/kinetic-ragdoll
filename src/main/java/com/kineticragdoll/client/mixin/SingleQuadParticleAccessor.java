package com.kineticragdoll.client.mixin;

//? if >=1.21.11 {
import net.minecraft.client.particle.SingleQuadParticle;
//?} else {
/*import net.minecraft.client.particle.TextureSheetParticle;
*///?}
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

//? if >=1.21.11 {
@Mixin(SingleQuadParticle.class)
//?} else {
/*@Mixin(TextureSheetParticle.class)
*///?}
public interface SingleQuadParticleAccessor {
	@Accessor("sprite")
	TextureAtlasSprite kineticRagdoll$getSprite();
}
