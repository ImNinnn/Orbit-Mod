package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.gen.Accessor;
//?}

/**
 * Where the game's camera is, moved to the lobby while a weather mod runs there (its particles go away when they are
 * far from the camera; see LobbyStage). Before 26.1: nothing.
 */
@Mixin(Camera.class)
public interface CameraPositionAccessor {
	//? if >=26.1 {
	@Accessor("position")
	Vec3 orbit$position();

	@Accessor("position")
	void orbit$setPosition(Vec3 position);
	//?}
}
