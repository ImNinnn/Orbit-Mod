package dev.orbit.cosmetic.client.mixin;

import net.minecraft.client.gui.GuiGraphicsExtractor;
//? if >=1.21.6 {
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.gen.Accessor;
//?}
import org.spongepowered.asm.mixin.Mixin;

@Mixin(GuiGraphicsExtractor.class)
public interface GuiGraphicsExtractorAccessor {
	//? if >=1.21.6 {
	/** Lets Orbit add its own picture-in-picture states (batches of player previews). */
	@Accessor("guiRenderState")
	GuiRenderState orbit$guiRenderState();
	//?}
}
