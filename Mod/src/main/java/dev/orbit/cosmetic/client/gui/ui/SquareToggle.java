package dev.orbit.cosmetic.client.gui.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.input.OrbitClick;
import dev.orbit.cosmetic.client.input.OrbitKey;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * A setting as a small square: its icon (or a colour), lit while it is on, with its name, value and what it does as
 * the tooltip.
 */
public final class SquareToggle extends OrbitWidget {
	public static final int SIZE = 18;

	private final @Nullable String icon;
	private final @Nullable IntSupplier color;
	private final BooleanSupplier on;
	private final Supplier<Component> tooltip;
	private final Runnable press;
	private boolean danger;

	public SquareToggle(Component name, @Nullable String icon, @Nullable IntSupplier color, BooleanSupplier on, Supplier<Component> tooltip, Runnable press) {
		super(0, 0, SIZE, SIZE, name);
		this.icon = icon;
		this.color = color;
		this.on = on;
		this.tooltip = tooltip;
		this.press = press;
		setTooltip(Tooltip.create(tooltip.get()));
	}

	/** A square that removes something: in red. */
	public SquareToggle danger() {
		danger = true;
		return this;
	}

	@Override
	public void onClick(OrbitClick event, boolean doubleClick) {
		press();
	}

	private void press() {
		press.run();
		setTooltip(Tooltip.create(tooltip.get()));
	}

	@Override
	public boolean keyPressed(OrbitKey event) {
		if (isFocused() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_SPACE)) {
			press();
			return true;
		}
		return false;
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean lit = on.getAsBoolean();
		boolean hot = (isHovered() || isFocused());
		int x = getX();
		int y = getY();
		graphics.fill(x, y, getRight(), getBottom(), danger ? hot ? 0xFF73292F : 0xFF5A2328 : hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.outline(x, y, SIZE, SIZE, lit ? Theme.RED : hot ? Theme.BORDER_LIGHT : Theme.BORDER);
		if (color != null) {
			graphics.fill(x + 4, y + 4, x + SIZE - 4, y + SIZE - 4, 0xFF000000 | color.getAsInt());
			if (icon != null) {
				// Readable on the colour it stands for.
				int rgb = color.getAsInt();
				int light = (rgb >> 16 & 255) * 3 + (rgb >> 8 & 255) * 6 + (rgb & 255);
				Theme.icon(graphics, icon, x + 5, y + 5, light > 1300 ? 0xFF16161A : 0xFFFFFFFF);
			}
		} else if (icon != null) {
			Theme.icon(graphics, icon, x + (SIZE - 9) / 2, y + (SIZE - 9) / 2, danger ? 0xFFFFB0B0 : lit ? Theme.TEXT : Theme.FAINT);
		}
		if (lit && color == null) {
			graphics.fill(x + 2, getBottom() - 2, getRight() - 2, getBottom() - 1, Theme.RED);
		}
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, tooltip.get());
	}
}
