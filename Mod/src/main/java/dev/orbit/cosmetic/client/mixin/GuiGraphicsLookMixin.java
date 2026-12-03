package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Minecraft 1.20.1 has no GUI sprites: its buttons come from a picture that also holds the hotbar, which the look pack
 * cannot replace whole. While the pack is on, buttons are drawn from the pack's own picture instead (laid out the same).
 * Later versions take the pack's sprites as they are.
 */
@Mixin(GuiGraphicsExtractor.class)
abstract class GuiGraphicsLookMixin {
	//? if <1.20.2 {
	/*@org.spongepowered.asm.mixin.Unique
	private static final Identifier ORBIT$WIDGETS = Identifier.fromNamespaceAndPath("minecraft", "textures/gui/widgets.png");
	@org.spongepowered.asm.mixin.Unique
	private static final Identifier ORBIT$LOOK = Identifier.fromNamespaceAndPath("orbit_cosmetic", "textures/gui/look/widgets.png");
	/^* The selected packs last looked at (a new list each time they change), and whether the look pack is among them. ^/
	@org.spongepowered.asm.mixin.Unique
	private static java.util.Collection<?> orbit$packs;
	@org.spongepowered.asm.mixin.Unique
	private static boolean orbit$on;

	@org.spongepowered.asm.mixin.injection.ModifyVariable(method = "blitNineSliced(Lnet/minecraft/resources/Identifier;IIIIIIIIIIII)V",
		at = @org.spongepowered.asm.mixin.injection.At("HEAD"), argsOnly = true)
	private Identifier orbit$look(Identifier texture) {
		if (!texture.equals(ORBIT$WIDGETS)) {
			return texture;
		}
		var packs = net.minecraft.client.Minecraft.getInstance().getResourcePackRepository().getSelectedPacks();
		if (packs != orbit$packs) {
			orbit$packs = packs;
			orbit$on = packs.stream().anyMatch(pack -> pack.getId().equals(dev.orbit.cosmetic.client.gui.SetupScreen.LOOK_PACK));
		}
		return orbit$on ? ORBIT$LOOK : texture;
	}
	*///?}
}
