package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import net.minecraft.client.particle.ParticleResources;
import org.spongepowered.asm.mixin.gen.Accessor;
//?}

/** The particle types and their pictures, for the lobby's particles. */
@Mixin(ParticleEngine.class)
public interface ParticleEngineAccessor {
	//? if >=26.1 {
	@Accessor("resourceManager")
	ParticleResources orbit$resources();

	@Accessor("particles")
	java.util.Map<net.minecraft.client.particle.ParticleRenderType, net.minecraft.client.particle.ParticleGroup<?>> orbit$particles();
	//?}
}
