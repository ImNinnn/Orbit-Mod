package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.video.RecordKey;
import dev.orbit.cosmetic.client.video.Recorder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

/**
 * The red dot and time while recording: where the player put the recording component, else in the top left corner.
 * Drawn after the frame was taken, so it is never in the video.
 */
public final class RecordingIndicator {
	private RecordingIndicator() {
	}

	public static void draw(OrbitGraphics graphics) {
		if (!Recorder.get().isRecording() || !OrbitClient.get().config().recordIndicator || Compat.hudHidden()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		for (HudComponent component : HudLayout.components()) {
			if (component.type == HudComponent.Type.RECORDING) {
				if (!component.hidden && !(Compat.screen() instanceof HudEditorScreen)) {
					component.draw(graphics, minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(), false, 0);
				}
				return;
			}
		}
		Font font = minecraft.font;
		String time = RecordKey.time();
		graphics.push();
		graphics.translate(4, 4);
		graphics.fill(0, 0, RecordKey.indicatorWidth(font, time), RecordKey.INDICATOR_HEIGHT, 0x90000000);
		RecordKey.drawIndicator(graphics, font, time, Theme.TEXT);
		graphics.pop();
	}
}
