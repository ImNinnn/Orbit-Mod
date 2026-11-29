package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.hud.RecordingIndicator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//? if >=1.21.6
import net.minecraft.client.renderer.state.gui.GuiRenderState;

import java.util.List;
import java.util.function.Consumer;

/** Once the frame is drawn and taken: draws what only the player sees over it (a second, small GUI pass). */
public final class FrameOverlay {
	private FrameOverlay() {
	}

	//? if >=1.21.6 {
	public static void draw(GuiRenderState state, Runnable render) {
		if (!Recorder.get().isCapturing()) {
			return;
		}
		List<Consumer<OrbitGraphics>> overlays = Recorder.get().frameDrawn();
		//? if >=1.21.11 {
		GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(Minecraft.getInstance(), state, -1, -1);
		//?} else
		/*GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(Minecraft.getInstance(), state);*/
		all(OrbitGraphics.of(graphics), overlays);
		render.run();
	}
	//?} else {
	/*public static void draw() {
		if (!Recorder.get().isCapturing()) {
			return;
		}
		List<Consumer<OrbitGraphics>> overlays = Recorder.get().frameDrawn();
		Minecraft minecraft = Minecraft.getInstance();
		GuiGraphicsExtractor graphics = new GuiGraphicsExtractor(minecraft, minecraft.renderBuffers().bufferSource());
		OrbitGraphics orbit = OrbitGraphics.of(graphics);
		orbit.layer();
		all(orbit, overlays);
		graphics.flush();
	}
	*///?}

	private static void all(OrbitGraphics graphics, List<Consumer<OrbitGraphics>> overlays) {
		for (Consumer<OrbitGraphics> overlay : overlays) {
			overlay.accept(graphics);
			graphics.layer();
		}
		RecordingIndicator.draw(graphics);
	}
}
