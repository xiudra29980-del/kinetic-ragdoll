package com.kineticragdoll.client.mixin;

import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ParticleEngine.class)
public interface ParticleEngineAccessor {
	@Invoker("makeParticle")
	<T extends ParticleOptions> @Nullable Particle kineticRagdoll$invokeMakeParticle(
		T particleOptions, double x, double y, double z, double xd, double yd, double zd
	);
}
