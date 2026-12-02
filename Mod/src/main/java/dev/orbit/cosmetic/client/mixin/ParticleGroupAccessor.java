package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.particle.ParticleGroup;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import org.spongepowered.asm.mixin.gen.Accessor;
//?}

/** A group's particles, for the lobby to draw them itself (26.2 has no way to ask). */
@Mixin(ParticleGroup.class)
public interface ParticleGroupAccessor {
	//? if >=26.1 {
	@Accessor("particles")
	java.util.Queue<?> orbit$all();
	//?}
}
