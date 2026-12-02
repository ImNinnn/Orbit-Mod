package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;
//?}

/** The game's particle engine, swapped for the lobby's while a weather mod spawns into it (see LobbyStage). Before 26.1: nothing. */
@Mixin(Minecraft.class)
public interface MinecraftParticlesAccessor {
	//? if >=26.1 {
	@Mutable
	@Accessor("particleEngine")
	void orbit$setParticleEngine(ParticleEngine engine);
	//?}
}
