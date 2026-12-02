package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.1 {
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.vertex.VertexSorting;
import dev.orbit.cosmetic.client.lobby.LobbyRenderer;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?} else {
/*import net.minecraft.client.Minecraft;
*///?}

/**
 * While the lobby is drawn, see-through faces (the players' outer skin layers) are put in order along its camera: the
 * game orders them along the z axis, which the lobby's turned camera does not look down. Before 26.1: nothing.
 */
//? if >=26.1 {
@Mixin(ProjectionType.class)
//?} else
/*@Mixin(Minecraft.class)*/
public class LobbySortingMixin {
	//? if >=26.1 {
	@Inject(method = "vertexSorting", at = @At("HEAD"), cancellable = true)
	private void orbit$lobbySorting(CallbackInfoReturnable<VertexSorting> cir) {
		VertexSorting lobby = LobbyRenderer.sorting();
		if (lobby != null) {
			cir.setReturnValue(lobby);
		}
	}
	//?}
}
