package dev.orbit.cosmetic.client.mixin;

import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A horse's (donkey's, llama's...) inventory, for the "looking at" component in singleplayer. */
@Mixin(AbstractHorse.class)
public interface AbstractHorseAccessor {
	@Accessor("inventory")
	SimpleContainer orbit$inventory();
}
