package dev.orbit.settings.ui;

import dev.orbit.settings.api.Style;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;

/** A colour setting's picker: the swatches and a code field, the colour large, Done keeps it. */
final class ColorPickScreen extends OrbitPanelScreen {
	private static final int WIDTH = ColorRow.WIDTH + 20;
	private final Style style;
	private final IntConsumer picked;
	private int color;
	private ColorRow row;

	ColorPickScreen(Component title, Style style, int color, IntConsumer picked, Screen parent) {
		super(title, parent);
		this.style = style;
		this.color = color & 0xFFFFFF;
		this.picked = picked;
	}

	@Override
	protected Style style() {
		return style;
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 50;
	}

	@Override
	protected void init() {
		int left = left();
		int top = top();
		row = new ColorRow(font, left + 10, top + 52, color, chosen -> color = chosen, this::addRenderableWidget);
		int half = (WIDTH - 24) / 2;
		addRenderableWidget(new FlatButton(left + 10, top + 76, half, 18, CommonComponents.GUI_DONE, "check", FlatButton.Style.PRIMARY, b -> {
			picked.accept(color);
			onClose();
		}));
		addRenderableWidget(new FlatButton(left + 14 + half, top + 76, half, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		int left = left();
		int top = top();
		Theme.panel(graphics, left, top, WIDTH, 104, Theme.PANEL);
		graphics.text(font, title, left + 10, top + 8, Theme.TEXT, false);
		graphics.fill(left + 10, top + 22, left + WIDTH - 10, top + 44, 0xFF000000 | color);
		graphics.outline(left + 10, top + 22, WIDTH - 20, 22, Theme.EDGE);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		row.draw(graphics);
	}
}
