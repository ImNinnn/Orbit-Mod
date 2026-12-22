package dev.orbit.settings.ui;

import dev.orbit.settings.api.Media;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.impl.MediaPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

/** A picture or a video on a settings page (see {@link dev.orbit.settings.api.Page#media}), and how they are drawn. */
public final class MediaRow extends SettingRow {
	/** How wide a picture shown by the mouse is, unless the mod says otherwise. */
	private static final int CARD = 200;

	private final Media media;

	public MediaRow(Media media) {
		super(media.caption() == null ? Component.empty() : media.caption(), null);
		this.media = media;
	}

	/** The size it is drawn at with this much room: as wide as fits, its shape kept. */
	private static int[] size(Media media, int width, int height) {
		int w = media.maxWidth() > 0 ? Math.min(width, media.maxWidth()) : width;
		double ratio = MediaPlayer.of(media).ratio();
		if (w * ratio > height) {
			w = (int) (height / ratio);
		}
		return new int[] {Math.max(16, w), Math.max(16, (int) Math.round(w * ratio))};
	}

	private static int captionHeight(Font font, Media media, int width) {
		return media.caption() == null ? 0 : 4 + 9 * font.split(media.caption(), width).size();
	}

	@Override
	public int height(SettingsScreen screen, int width) {
		// (Never taller than the page, so it can be seen whole.)
		return size(media, width - 2, Math.max(40, screen.pageHeight() - 20))[1] + 2 + captionHeight(screen.font(), media, width);
	}

	@Override
	public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
		int[] size = size(media, width - 2, Math.max(40, screen.pageHeight() - 20));
		int left = x + (width - size[0]) / 2;
		picture(graphics, screen.font(), media, left, y + 1, size[0], size[1]);
		caption(graphics, screen.font(), media, x, y + 2 + size[1], width);
	}

	private static void caption(OrbitGraphics graphics, Font font, Media media, int x, int y, int width) {
		if (media.caption() == null) {
			return;
		}
		int lineY = y + 4;
		for (FormattedCharSequence line : font.split(media.caption(), width)) {
			graphics.text(font, line, x + (width - font.width(line)) / 2, lineY, Theme.MUTED, false);
			lineY += 9;
		}
	}

	/** The picture itself with a thin edge around it, or why there is none. */
	private static void picture(OrbitGraphics graphics, Font font, Media media, int x, int y, int width, int height) {
		int pixels = (int) Math.round(width * Minecraft.getInstance().getWindow().getGuiScale());
		MediaPlayer player = MediaPlayer.of(media);
		Identifier texture = player.frame(pixels);
		if (texture == null && player.state() == MediaPlayer.State.NEEDS_FFMPEG && media.poster() != null) {
			player = MediaPlayer.of(media.poster());
			texture = player.frame(pixels);
		}
		graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, Theme.BORDER);
		graphics.fill(x, y, x + width, y + height, Theme.BACKGROUND);
		if (texture != null) {
			graphics.image(texture, x, y, x + width, y + height, 0, 1, 0, 1);
			return;
		}
		Component why = Component.translatable("orbit_settings_api.media." + switch (player.state()) {
			case NEEDS_FFMPEG -> "ffmpeg";
			case FAILED -> "failed";
			default -> "loading";
		});
		int lineY = y + height / 2 - font.split(why, width - 8).size() * 9 / 2;
		for (FormattedCharSequence line : font.split(why, width - 8)) {
			graphics.text(font, line, x + (width - font.width(line)) / 2, lineY, Theme.FAINT, false);
			lineY += 9;
		}
	}

	/** Gets it ready to show soon. */
	static void prepare(Media media) {
		int width = media.maxWidth() > 0 ? media.maxWidth() : CARD;
		MediaPlayer.of(media).frame((int) Math.round(width * Minecraft.getInstance().getWindow().getGuiScale()));
	}

	/** A card by the mouse with the picture on it, kept on the screen. */
	static void card(OrbitGraphics graphics, Font font, Media media, int mouseX, int mouseY, int screenWidth, int screenHeight) {
		int[] size = size(media, Math.min(media.maxWidth() > 0 ? media.maxWidth() : CARD, screenWidth - 24), screenHeight - 24 - captionHeight(font, media, CARD));
		int width = size[0] + 10;
		int height = size[1] + 10 + captionHeight(font, media, size[0]);
		int x = Math.max(4, Math.min(mouseX + 12, screenWidth - 4 - width));
		// Under the mouse, or over it where there is no room: never under the pointer itself.
		int y = mouseY + 14 + height <= screenHeight - 4 ? mouseY + 14 : Math.max(4, mouseY - 8 - height);
		graphics.layer();
		Theme.panel(graphics, x, y, width, height, Theme.PANEL_2);
		picture(graphics, font, media, x + 5, y + 5, size[0], size[1]);
		caption(graphics, font, media, x + 5, y + 5 + size[1], size[0]);
	}
}
