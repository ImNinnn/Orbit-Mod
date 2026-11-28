package dev.orbit.cosmetic.client.video;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.video.VideoInfo;
import net.minecraft.client.gui.Font;

/** A video player's bar: play or pause, how far it is (click or drag to seek), the time, and the volume. */
public final class PlayerControls {
	public static final int HEIGHT = 16;
	private static final int VOLUME = 40;
	private final VideoPlayer player;
	private int x;
	private int y;
	private int w;
	private int timeWidth;
	private boolean seeking;
	private boolean turning;
	private boolean wasPlaying;

	public PlayerControls(VideoPlayer player) {
		this.player = player;
	}

	private boolean hasSound() {
		return player.info() != null && player.info().sound();
	}

	private int barX() {
		return x + 18;
	}

	private int barW() {
		return Math.max(10, w - 18 - timeWidth - 8 - (hasSound() ? VOLUME + 16 : 4));
	}

	private int volumeX() {
		return x + w - VOLUME - 4;
	}

	public void draw(OrbitGraphics graphics, Font font, int x, int y, int w, int mouseX, int mouseY) {
		this.x = x;
		this.y = y;
		this.w = w;
		long length = player.info() == null ? 0 : player.info().millis();
		String time = VideoInfo.clock(player.position()) + " / " + VideoInfo.clock(length);
		timeWidth = font.width(time);
		graphics.fill(x, y, x + w, y + HEIGHT, 0xC0141416);
		boolean hot = Theme.inside(mouseX, mouseY, x, y, 16, HEIGHT);
		int color = hot ? 0xFFFFFFFF : Theme.TEXT;
		if (player.playing()) {
			graphics.fill(x + 5, y + 4, x + 8, y + 12, color);
			graphics.fill(x + 10, y + 4, x + 13, y + 12, color);
		} else {
			Theme.icon(graphics, "play", x + 5, y + 4, color);
		}
		int bx = barX();
		int bw = barW();
		graphics.fill(bx, y + 7, bx + bw, y + 9, 0x60FFFFFF);
		int at = length <= 0 ? 0 : (int) (bw * Clamp.clamp(player.position() / (double) length, 0, 1));
		graphics.fill(bx, y + 7, bx + at, y + 9, Theme.RED);
		graphics.fill(bx + at - 2, y + 5, bx + at + 2, y + 11, Theme.TEXT);
		graphics.text(font, time, bx + bw + 6, y + 4, Theme.MUTED, false);
		if (hasSound()) {
			float volume = OrbitClient.get().config().videoVolume;
			int vx = volumeX();
			// A little speaker.
			graphics.fill(vx - 11, y + 6, vx - 8, y + 10, Theme.MUTED);
			graphics.fill(vx - 8, y + 4, vx - 6, y + 12, Theme.MUTED);
			graphics.fill(vx, y + 7, vx + VOLUME, y + 9, 0x60FFFFFF);
			graphics.fill(vx, y + 7, vx + Math.round(VOLUME * volume), y + 9, Theme.TEXT);
		}
	}

	private void seekTo(double mouseX) {
		if (player.info() != null) {
			player.seek(Math.round(Clamp.clamp((mouseX - barX()) / barW(), 0, 1) * player.info().millis()));
		}
	}

	private void turn(double mouseX) {
		float volume = (float) Clamp.clamp((mouseX - volumeX()) / VOLUME, 0, 1);
		OrbitClient.get().config().videoVolume = volume;
		player.volume(volume);
	}

	public boolean click(double mouseX, double mouseY) {
		if (!Theme.inside(mouseX, mouseY, x, y, w, HEIGHT)) {
			return false;
		}
		if (mouseX < x + 16) {
			player.toggle();
		} else if (mouseX < barX() + barW() + 3) {
			wasPlaying = player.playing();
			player.pause();
			seeking = true;
			seekTo(mouseX);
		} else if (hasSound() && mouseX >= volumeX() - 3) {
			turning = true;
			turn(mouseX);
		}
		return true;
	}

	public boolean drag(double mouseX) {
		if (seeking) {
			seekTo(mouseX);
		} else if (turning) {
			turn(mouseX);
		}
		return seeking || turning;
	}

	public void release() {
		if (turning) {
			OrbitClient.get().config().save();
		}
		if (seeking && wasPlaying) {
			player.play();
		}
		seeking = false;
		turning = false;
	}
}
