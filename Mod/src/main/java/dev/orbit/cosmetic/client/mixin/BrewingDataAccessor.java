package dev.orbit.cosmetic.client.mixin;

import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The numbers its screen shows (brew time, fuel), for the "looking at" component in singleplayer. */
@Mixin(BrewingStandBlockEntity.class)
public interface BrewingDataAccessor {
	@Accessor("dataAccess")
	ContainerData orbit$data();
}
