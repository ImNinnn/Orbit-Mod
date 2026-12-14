package dev.orbit.settings.ui;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * One row of a settings page: its name and what it does on the left, its control on the right. Rows draw themselves
 * and handle their own clicks; {@link dev.orbit.settings.api.Page} makes them.
 */
public abstract class SettingRow {
	protected final Component title;
	protected final @Nullable Component description;

	protected SettingRow(Component title, @Nullable Component description) {
		this.title = title;
		this.description = description;
	}

	public int height(SettingsScreen screen, int width) {
		int lines = description == null ? 0 : Math.min(3, screen.font().split(description, width - controlWidth() - 24).size());
		return Math.max(24, 12 + 10 + lines * 9);
	}

	/** How wide the control on the right is (the text wraps before it). */
	protected int controlWidth() {
		return 30;
	}

	public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
		Font font = screen.font();
		Theme.panel(graphics, x, y, width, height, Theme.PANEL);
		graphics.text(font, title.copy().withStyle(ChatFormatting.BOLD), x + 8, y + 7, Theme.TEXT, false);
		if (description != null) {
			int lineY = y + 18;
			for (FormattedCharSequence line : font.split(description, width - controlWidth() - 24)) {
				if (lineY > y + height - 9) {
					break;
				}
				graphics.text(font, line, x + 8, lineY, Theme.MUTED, false);
				lineY += 9;
			}
		}
	}

	public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
	}

	/** Whether holding the mouse down on it and moving changes it (sliders). */
	public boolean draggable() {
		return false;
	}

	public void drag(SettingsScreen screen, double mouseX, int x, int width) {
	}

	/** A key pressed while this row listens for one (see {@link SettingsScreen#listen}); true when it took it. */
	public boolean keyPressed(SettingsScreen screen, OrbitKey key) {
		return false;
	}

	/** The box on the right of buttons, choices and keys: 82 by 16. */
	protected static void box(OrbitGraphics graphics, int x, int y, boolean hot, boolean lit) {
		graphics.fill(x, y, x + 82, y + 16, hot ? Theme.PANEL_HOVER : Theme.PANEL_2);
		graphics.outline(x, y, 82, 16, lit ? Theme.accent() : Theme.BORDER);
	}

	/** A section heading inside a page. */
	public static final class Heading extends SettingRow {
		public Heading(Component title) {
			super(title, null);
		}

		@Override
		public int height(SettingsScreen screen, int width) {
			return 16;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			Theme.separator(graphics, screen.font(), x, y + 9, width, title);
		}
	}

	/** On or off, with the switch. */
	public static final class Toggle extends SettingRow {
		private final BooleanSupplier value;
		private final Consumer<Boolean> setter;

		public Toggle(Component title, @Nullable Component description, BooleanSupplier value, Consumer<Boolean> setter) {
			super(title, description);
			this.value = value;
			this.setter = setter;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			Theme.toggleSwitch(graphics, x + width - 30, y + (height - 10) / 2, value.getAsBoolean());
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			setter.accept(!value.getAsBoolean());
			screen.changed();
		}
	}

	/** A number between two others, in steps, dragged along a bar. */
	public static final class Slider extends SettingRow {
		private final double min;
		private final double max;
		private final double step;
		private final DoubleSupplier value;
		private final DoubleConsumer setter;
		private final DoubleFunction<String> format;

		public Slider(Component title, @Nullable Component description, double min, double max, double step, DoubleSupplier value, DoubleConsumer setter,
			DoubleFunction<String> format) {
			super(title, description);
			this.min = min;
			this.max = max;
			this.step = step;
			this.value = value;
			this.setter = setter;
			this.format = format;
		}

		@Override
		protected int controlWidth() {
			return 96;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int sx = x + width - 96;
			int sy = y + height / 2 + 2;
			double fraction = Math.max(0, Math.min(1, (value.getAsDouble() - min) / (max - min)));
			graphics.fill(sx, sy, sx + 86, sy + 2, Theme.PANEL_2);
			graphics.fill(sx, sy, sx + (int) (86 * fraction), sy + 2, screen.sliderColor());
			int knob = sx + (int) (86 * fraction);
			graphics.fill(knob - 2, sy - 3, knob + 3, sy + 5, Theme.TEXT);
			String text = format.apply(value.getAsDouble());
			graphics.text(screen.font(), text, sx + 86 - screen.font().width(text), sy - 13, Theme.MUTED, false);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			drag(screen, mouseX, x, width);
		}

		@Override
		public boolean draggable() {
			return true;
		}

		@Override
		public void drag(SettingsScreen screen, double mouseX, int x, int width) {
			int sx = x + width - 96;
			double fraction = Math.max(0, Math.min(1, (mouseX - sx) / 86.0));
			double raw = min + fraction * (max - min);
			setter.accept(Math.max(min, Math.min(max, Math.round(raw / step) * step)));
			screen.changed();
		}
	}

	/** A button on the right that does something (opens a screen, a folder). */
	public static final class Action extends SettingRow {
		private final Supplier<Component> label;
		private final Runnable action;

		public Action(Component title, @Nullable Component description, Supplier<Component> label, Runnable action) {
			super(title, description);
			this.label = label;
			this.action = action;
		}

		@Override
		protected int controlWidth() {
			return 90;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			box(graphics, bx, by, Theme.inside(mouseX, mouseY, bx, by, 82, 16), false);
			graphics.centeredText(screen.font(), Theme.clip(screen.font(), label.get(), 76), bx + 41, by + 4, Theme.TEXT);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (Theme.inside(mouseX, mouseY, x + width - 90, y + (height - 16) / 2, 82, 16)) {
				action.run();
			}
		}
	}

	/** One of a few named values, the next one at each click. */
	public static final class Choice<E extends Enum<E>> extends SettingRow {
		private final E[] values;
		private final Supplier<E> value;
		private final Consumer<E> setter;
		private final java.util.function.Function<E, Component> name;

		public Choice(Component title, @Nullable Component description, E[] values, Supplier<E> value, Consumer<E> setter, java.util.function.Function<E, Component> name) {
			super(title, description);
			this.values = values;
			this.value = value;
			this.setter = setter;
			this.name = name;
		}

		@Override
		protected int controlWidth() {
			return 90;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			box(graphics, bx, by, false, false);
			graphics.text(screen.font(), Theme.clip(screen.font(), name.apply(value.get()), 64), bx + 5, by + 4, Theme.TEXT, false);
			Theme.icon(graphics, "chevron_down", bx + 70, by + 4, Theme.MUTED);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			setter.accept(values[(value.get().ordinal() + 1) % values.length]);
			screen.changed();
		}
	}

	/** A colour (0xRRGGBB): its swatch and code; clicking opens the colour picker. */
	public static final class ColorSetting extends SettingRow {
		private final IntSupplier value;
		private final IntConsumer setter;

		public ColorSetting(Component title, @Nullable Component description, IntSupplier value, IntConsumer setter) {
			super(title, description);
			this.value = value;
			this.setter = setter;
		}

		@Override
		protected int controlWidth() {
			return 90;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			box(graphics, bx, by, Theme.inside(mouseX, mouseY, bx, by, 82, 16), false);
			int color = value.getAsInt() & 0xFFFFFF;
			graphics.fill(bx + 3, by + 3, bx + 13, by + 13, 0xFF000000 | color);
			graphics.outline(bx + 3, by + 3, 10, 10, Theme.EDGE);
			graphics.text(screen.font(), ColorRow.format(color), bx + 18, by + 4, Theme.TEXT, false);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			screen.pickColor(title, value.getAsInt() & 0xFFFFFF, color -> {
				setter.accept(color);
				screen.changed();
			});
		}
	}

	/** A key binding: click, then press a key (Escape unbinds it). */
	public static final class KeySetting extends SettingRow {
		private final KeyMapping mapping;

		public KeySetting(Component title, @Nullable Component description, KeyMapping mapping) {
			super(title, description);
			this.mapping = mapping;
		}

		@Override
		protected int controlWidth() {
			return 90;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			boolean listening = screen.listening(this);
			box(graphics, bx, by, Theme.inside(mouseX, mouseY, bx, by, 82, 16), listening);
			Component label = listening ? Component.translatable("orbit_settings_api.key.listening")
				: mapping.isUnbound() ? Component.translatable("orbit_settings_api.key.none") : mapping.getTranslatedKeyMessage();
			graphics.centeredText(screen.font(), Theme.clip(screen.font(), label, 76), bx + 41, by + 4, listening ? Theme.accent() : mapping.isUnbound() ? Theme.MUTED : Theme.TEXT);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (Theme.inside(mouseX, mouseY, x + width - 90, y + (height - 16) / 2, 82, 16)) {
				screen.listen(screen.listening(this) ? null : this);
			}
		}

		@Override
		public boolean keyPressed(SettingsScreen screen, OrbitKey key) {
			com.mojang.blaze3d.platform.InputConstants.Key pressed;
			if (key.key() == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
				pressed = com.mojang.blaze3d.platform.InputConstants.UNKNOWN;
			} else {
				//? if >=1.21.9 {
				pressed = com.mojang.blaze3d.platform.InputConstants.getKey(key.raw());
				//?} else
				/*pressed = com.mojang.blaze3d.platform.InputConstants.getKey(key.key(), key.scanCode());*/
			}
			mapping.setKey(pressed);
			KeyMapping.resetMapping();
			net.minecraft.client.Minecraft.getInstance().options.save();
			screen.listen(null);
			return true;
		}
	}

	/** A line of text, typed in a field on the right (Enter or clicking elsewhere keeps it). */
	public static final class TextSetting extends SettingRow {
		final Supplier<String> value;
		final Consumer<String> setter;

		public TextSetting(Component title, @Nullable Component description, Supplier<String> value, Consumer<String> setter) {
			super(title, description);
			this.value = value;
			this.setter = setter;
		}

		@Override
		protected int controlWidth() {
			return 130;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			int bx = x + width - 130;
			int by = y + (height - 16) / 2;
			boolean editing = screen.editing(this);
			graphics.fill(bx, by, bx + 122, by + 16, Theme.BACKGROUND);
			graphics.outline(bx, by, 122, 16, editing ? Theme.accent() : Theme.inside(mouseX, mouseY, bx, by, 122, 16) ? Theme.BORDER_LIGHT : Theme.BORDER);
			if (editing) {
				screen.placeEditor(bx + 5, by + 4, 114);
			} else {
				graphics.text(screen.font(), Theme.clip(screen.font(), Component.literal(value.get()), 112), bx + 5, by + 4, Theme.TEXT, false);
			}
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			if (Theme.inside(mouseX, mouseY, x + width - 130, y + (height - 16) / 2, 122, 16)) {
				screen.edit(this);
			}
		}
	}

	/** A button that opens more settings on a page of their own. */
	public static final class SubPage extends SettingRow {
		private final Consumer<dev.orbit.settings.api.Page> build;

		public SubPage(Component title, @Nullable Component description, Consumer<dev.orbit.settings.api.Page> build) {
			super(title, description);
			this.build = build;
		}

		@Override
		protected int controlWidth() {
			return 30;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			Theme.icon(graphics, "chevron_right", x + width - 20, y + (height - 9) / 2, Theme.inside(mouseX, mouseY, x, y, width, height) ? Theme.accent() : Theme.MUTED);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			screen.openSubPage(title, build);
		}
	}
}
