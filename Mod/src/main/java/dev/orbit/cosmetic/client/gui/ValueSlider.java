package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.ui.OrbitWidget;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;

/** A flat slider over a numeric range, snapped to {@code step}, with its label inside; the wheel moves it a step. */
public final class ValueSlider extends OrbitWidget implements dev.orbit.settings.ui.WheelAdjustable {
	private final double min;
	private final double max;
	private final double step;
	private final DoubleFunction<Component> label;
	private final DoubleConsumer onChange;
	private double value;

	public ValueSlider(int x, int y, int width, double min, double max, double step, double current, DoubleFunction<Component> label, DoubleConsumer onChange) {
		super(x, y, width, 20, Component.empty());
		this.min = min;
		this.max = max;
		this.step = step;
		this.label = label;
		this.onChange = onChange;
		this.value = Clamp.clamp(current, min, max);
		setMessage(label.apply(this.value));
	}

	double current() {
		return value;
	}

	private void setFromMouse(double mouseX) {
		double fraction = Clamp.clamp((mouseX - getX() - 3) / (getWidth() - 6.0), 0, 1);
		double snapped = Clamp.clamp(Math.round((min + fraction * (max - min)) / step) * step, min, max);
		if (snapped != value) {
			value = snapped;
			setMessage(label.apply(value));
			onChange.accept(value);
		}
	}

	@Override
	public boolean wheel(double amount) {
		if (!active) {
			return false;
		}
		double next = Clamp.clamp(Math.round(value / step) * step + Math.signum(amount) * step, min, max);
		if (next != value) {
			value = next;
			setMessage(label.apply(value));
			onChange.accept(value);
		}
		return true;
	}

	@Override
	public void onClick(OrbitClick event, boolean doubleClick) {
		setFromMouse(event.x());
	}

	@Override
	protected void onDrag(OrbitClick event, double dx, double dy) {
		setFromMouse(event.x());
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.fill(getX(), getY(), getRight(), getBottom(), (isHovered() || isFocused()) ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.outline(getX(), getY(), getWidth(), getHeight(), Theme.BORDER);
		double fraction = (value - min) / (max - min);
		int fillTo = getX() + 1 + (int) ((getWidth() - 2) * fraction);
		graphics.fill(getX() + 1, getBottom() - 3, fillTo, getBottom() - 1, Theme.BLUE);
		graphics.fill(fillTo - 1, getY() + 2, fillTo + 1, getBottom() - 1, Theme.TEXT);
		var font = Minecraft.getInstance().font;
		graphics.centeredText(font, Theme.clip(font, getMessage(), getWidth() - 6), getX() + getWidth() / 2, getY() + (getHeight() - 8) / 2 - 1, active ? Theme.TEXT : Theme.FAINT);
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, getMessage());
	}
}
