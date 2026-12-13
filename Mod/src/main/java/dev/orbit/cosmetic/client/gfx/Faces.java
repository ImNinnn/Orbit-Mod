package dev.orbit.cosmetic.client.gfx;

import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.components.PlayerFaceExtractor;

/** Players' faces in Orbit's screens (the drawing layer itself is the settings library's, which knows no skins). */
public final class Faces {
	private Faces() {
	}

	/** A player's face (with their hat layer), {@code size} pixels square. */
	public static void face(OrbitGraphics graphics, OrbitSkin skin, int x, int y, int size) {
		//? if >=1.20.2 {
		PlayerFaceExtractor.extractRenderState(graphics.raw(), skin.raw(), x, y, size);
		//?} else {
		/*PlayerFaceExtractor.extractRenderState(graphics.raw(), skin.texture(), x, y, size);
		*///?}
	}
}
