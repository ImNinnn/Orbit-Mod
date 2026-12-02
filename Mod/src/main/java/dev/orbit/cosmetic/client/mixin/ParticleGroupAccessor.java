package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.gen.Accessor;
//?} else {
/*import net.minecraft.client.particle.ParticleEngine;
*///?}

/** A group's particles, for the lobby to draw them itself (26.2 has no way to ask). Before 26.1: nothing. */
//? if >=26.1 {
@Mixin(ParticleGroup.class)
//?} else
/*@Mixin(ParticleEngine.class)*/
public interface ParticleGroupAccessor {
	//? if >=26.1 {
	@Accessor("particles")
	java.util.Queue<?> orbit$all();
	//?}
}
