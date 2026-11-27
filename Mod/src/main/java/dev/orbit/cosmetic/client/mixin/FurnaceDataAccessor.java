package dev.orbit.cosmetic.client.mixin;

import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The numbers its screen shows (lit time, its fuel's length, cooking progress and length), for the "looking at" component in singleplayer. */
@Mixin(AbstractFurnaceBlockEntity.class)
public interface FurnaceDataAccessor {
	@Accessor("dataAccess")
	ContainerData orbit$data();
}
