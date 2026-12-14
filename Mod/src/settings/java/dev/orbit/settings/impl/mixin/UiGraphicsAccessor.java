package dev.orbit.settings.impl.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
//? if <1.21.6 {
/*import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.gen.Invoker;
*///?}

/** The game's drawing object, for what OrbitGraphics needs of it that is not public. */
@Mixin(GuiGraphicsExtractor.class)
public interface UiGraphicsAccessor {
	//? if <1.21.6 {
	/*/^* Draws a texture between two corners with any UVs (before 1.21.6 only this method of the game's does). ^/
	@Invoker("innerBlit")
	void orbit_settings_api$innerBlit(Identifier texture, int x0, int x1, int y0, int y1, int z, float u0, float u1, float v0, float v1);
	*///?}
}
