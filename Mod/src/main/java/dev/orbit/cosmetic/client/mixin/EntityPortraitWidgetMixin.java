package dev.orbit.cosmetic.client.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=26.4 {
/*import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
*///?}

/**
 * What InventoryScreenMixin does before 26.4, where the inventory's creature drawing moved (to
 * EntityPortraitWidget): the own nameplate stays out of GUI previews, and HUD components pose the creature they draw.
 * Since 26.4 that drawing reads the mouse itself, so while Orbit poses a creature its tilt towards the mouse is
 * taken out. Applied only from 26.4 (see OrbitMixinPlugin); named, not imported, as the class is not there before.
 */
@Mixin(targets = "net.minecraft.client.gui.screens.social.EntityPortraitWidget")
abstract class EntityPortraitWidgetMixin {
	//? if >=26.4 {
	/*private static final String DRAW = "extractEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIFFFLnet/minecraft/client/renderer/entity/state/EntityRenderState;)V";
	private static final String ENTITY = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;entity(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;FLorg/joml/Vector3fc;Lorg/joml/Quaternionfc;Lorg/joml/Quaternionfc;IIII)V";

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;", at = @At("RETURN"))
	private static void orbit$hideOwnNameplate(Entity entity, CallbackInfoReturnable<EntityRenderState> cir) {
		if (entity == Minecraft.getInstance().player) {
			cir.getReturnValue().nameTag = null;
		}
	}

	@ModifyArg(method = DRAW, at = @At(value = "INVOKE", target = ENTITY), index = 0)
	private static EntityRenderState orbit$hudPose(EntityRenderState state) {
		OrbitGraphics.poseEntity(state);
		return state;
	}

	@ModifyArg(method = DRAW, at = @At(value = "INVOKE", target = ENTITY), index = 3)
	private static Quaternionfc orbit$straight(Quaternionfc rotation) {
		return OrbitGraphics.posingEntity() ? new Quaternionf().rotateZ((float) Math.PI) : rotation;
	}

	@ModifyArg(method = DRAW, at = @At(value = "INVOKE", target = ENTITY), index = 4)
	private static Quaternionfc orbit$level(Quaternionfc cameraRotation) {
		return OrbitGraphics.posingEntity() ? new Quaternionf() : cameraRotation;
	}
	*///?}
}
