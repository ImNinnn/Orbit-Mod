package dev.orbit.cosmetic.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.toasts.Toast;
//? if >=1.21.2 {
import net.minecraft.client.gui.components.toasts.ToastManager;
//?} else {
/*import net.minecraft.client.gui.components.toasts.ToastComponent;
*///?}
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * An Orbit notification: the Orbit-red panel with the Orbit dot, a coloured title and up to two lines. Always one
 * toast slot (32 pixels) high, so notifications stack without gaps.
 */
public final class OrbitToast implements Toast {
	public enum Kind {
		INFO(0xFFFFFFFF),
		SUCCESS(0xFF7CE38B),
		WARNING(0xFFFFCC4D),
		ERROR(0xFFFF6E6E);

		final int color;

		Kind(int color) {
			this.color = color;
		}
	}

	private static final Identifier BACKGROUND = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "notification");
	private static final Identifier ICON = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "notification_icon");
	private static final long DISPLAY_MS = 5000;
	private static final int TEXT_LEFT = 30;
	private static final int MIN_WIDTH = 160;
	private static final int MAX_WIDTH = 300;
	private static final int MAX_LINES = 2;

	private final Kind kind;
	private final Component title;
	private final List<FormattedCharSequence> lines;
	private final int width;
	//? if >=1.21.2
	private Visibility wanted = Visibility.SHOW;

	public OrbitToast(Font font, Kind kind, Component title, Component message) {
		this.kind = kind;
		this.title = title;
		int textWidth = Math.max(MIN_WIDTH, Math.min(MAX_WIDTH, Math.max(font.width(title), message == null ? 0 : font.width(message)) + TEXT_LEFT + 8)) - TEXT_LEFT - 8;
		List<FormattedCharSequence> split = message == null ? List.of() : font.split(message, textWidth);
		this.lines = split.size() > MAX_LINES ? split.subList(0, MAX_LINES) : split;
		this.width = textWidth + TEXT_LEFT + 8;
	}

	//? if >=1.21.2 {
	@Override
	public Visibility getWantedVisibility() {
		return wanted;
	}

	@Override
	public void update(ToastManager manager, long visibleTime) {
		wanted = visibleTime >= DISPLAY_MS * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}
	//?}

	@Override
	public int width() {
		return width;
	}

	@Override
	public int height() {
		return SLOT_HEIGHT;
	}

	//? if >=1.21.2 {
	@Override
	public void extractRenderState(GuiGraphicsExtractor extractor, Font font, long visibleTime) {
		draw(OrbitGraphics.of(extractor), font);
	}
	//?} else {
	/*// Before 1.21.2 drawing the toast also says whether it should still show.
	@Override
	public Visibility extractRenderState(GuiGraphicsExtractor extractor, ToastComponent toasts, long visibleTime) {
		draw(OrbitGraphics.of(extractor), toasts.getMinecraft().font);
		return visibleTime >= DISPLAY_MS * toasts.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
	}
	*///?}

	private void draw(OrbitGraphics graphics, Font font) {
		dev.orbit.cosmetic.client.video.PrivateOverlay.draw(graphics, later -> drawNow(later, font));
	}

	private void drawNow(OrbitGraphics graphics, Font font) {
		int height = height();
		graphics.sprite(BACKGROUND, 0, 0, width, height);
		int iconY = (height - 16) / 2;
		graphics.sprite(ICON, 3, iconY, 16, 16);
		if (kind != Kind.INFO) {
			// A small status pip on the dot: green, yellow or red.
			graphics.fill(14, iconY + 11, 18, iconY + 15, 0xFF0A0A0D);
			graphics.fill(15, iconY + 12, 17, iconY + 14, kind.color);
		}
		int y = switch (lines.size()) {
			case 0 -> 12;
			case 1 -> 7;
			default -> 4;
		};
		graphics.text(font, title, TEXT_LEFT, y, kind.color, false);
		for (FormattedCharSequence line : lines) {
			y += lines.size() > 1 ? 9 : 10;
			graphics.text(font, line, TEXT_LEFT, y, 0xFFC9C9D2, false);
		}
	}
}
