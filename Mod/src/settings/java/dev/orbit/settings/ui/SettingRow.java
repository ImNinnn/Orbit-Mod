package dev.orbit.settings.ui;

import dev.orbit.settings.api.Media;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.List;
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

	/** Whether the value is not its default, and what puts the default back (both null: the row has no default). */
	private @Nullable BooleanSupplier changed;
	private @Nullable Runnable reset;

	/** What shows by the mouse while it points at the row's texts (see {@link dev.orbit.settings.api.Page#showcase}). */
	private @Nullable Media showcase;

	private final ScrollText descriptionText = new ScrollText(9);

	protected SettingRow(Component title, @Nullable Component description) {
		this.title = title;
		this.description = description;
	}

	/**
	 * The row's default value (see {@link dev.orbit.settings.api.Page#resetsTo}): once the setting is changed from
	 * it, a button by the control puts it back.
	 *
	 * @throws IllegalArgumentException for a row without a value, or a value of the wrong kind
	 */
	public void resetsTo(Object value) {
		throw new IllegalArgumentException(getClass().getSimpleName() + " rows have no value to reset");
	}

	public final void showcase(Media media) {
		this.showcase = media;
	}

	public final @Nullable Media showcase() {
		return showcase;
	}

	/** Whether the mouse is on the row's texts (not its control), where its showcase comes up. */
	public final boolean overTexts(double mouseX, double mouseY, int x, int y, int width, int height) {
		return Theme.inside(mouseX, mouseY, x, y, width - controlWidth() - 16, height);
	}

	/** Everything a search finds the row by. */
	public String searchText() {
		return title.getString() + (description == null ? "" : " " + description.getString());
	}

	/** Gives the row its reset button: shown while {@code changed} says so, {@code reset} puts the default back. */
	protected final void resettable(BooleanSupplier changed, Runnable reset) {
		this.changed = changed;
		this.reset = reset;
	}

	/** Whether the reset button shows: the setting differs from its default. */
	public final boolean canReset() {
		return changed != null && changed.getAsBoolean();
	}

	/** The reset button's place (x and y of its 9-pixel icon): just left of the control, in the gap the text keeps. */
	protected int[] resetSpot(int x, int y, int width, int height) {
		return new int[] {x + width - controlWidth() - 14, y + (height - 9) / 2};
	}

	/** A click on the reset button puts the default back: true when it was one (the screen then saves). */
	public final boolean clickReset(double mouseX, double mouseY, int x, int y, int width, int height) {
		if (!canReset()) {
			return false;
		}
		int[] spot = resetSpot(x, y, width, height);
		if (!Theme.inside(mouseX, mouseY, spot[0] - 2, spot[1] - 2, 13, 13)) {
			return false;
		}
		reset.run();
		return true;
	}

	/** As high as its texts need (a very long description scrolls: see {@link ScrollText}). */
	public int height(SettingsScreen screen, int width) {
		int textWidth = width - controlWidth() - 24;
		int lines = description == null ? 0 : descriptionText.lines(screen.font(), description, textWidth);
		return Math.max(24, 12 + 10 + (titleLines(screen.font(), textWidth).size() - 1 + lines) * 9);
	}

	private List<FormattedCharSequence> titleLines(Font font, int textWidth) {
		return font.split(title.copy().withStyle(ChatFormatting.BOLD), Math.max(20, textWidth));
	}

	/** How wide the control on the right is (the text wraps before it). */
	protected int controlWidth() {
		return 30;
	}

	public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
		Font font = screen.font();
		Theme.panel(graphics, x, y, width, height, Theme.PANEL);
		int textWidth = width - controlWidth() - 24;
		List<FormattedCharSequence> titleLines = titleLines(font, textWidth);
		int lineY = y + 7;
		int titleEnd = x + 8;
		for (FormattedCharSequence line : titleLines) {
			graphics.text(font, line, x + 8, lineY, Theme.TEXT, false);
			titleEnd = x + 8 + font.width(line);
			lineY += 9;
		}
		if (showcase != null) {
			// (There is something to see here.)
			int after = titleEnd + 5;
			if (after + 9 <= x + width - controlWidth() - 16) {
				Theme.icon(graphics, showcase.isVideo() || showcase.extension().equals("gif") ? "play" : "image", after, lineY - 9,
					overTexts(mouseX, mouseY, x, y, width, height) ? Theme.accent() : Theme.FAINT);
			}
		}
		if (description != null) {
			descriptionText.draw(graphics, font, description, x + 8, lineY + 2, textWidth, descriptionText.lines(font, description, textWidth), Theme.MUTED);
		}
		if (canReset()) {
			int[] spot = resetSpot(x, y, width, height);
			boolean hot = Theme.inside(mouseX, mouseY, spot[0] - 2, spot[1] - 2, 13, 13);
			if (hot) {
				graphics.fill(spot[0] - 2, spot[1] - 2, spot[0] + 11, spot[1] + 11, Theme.PANEL_HOVER);
			}
			Theme.icon(graphics, "undo", spot[0], spot[1], hot ? Theme.accent() : Theme.MUTED);
		}
	}

	public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
	}

	/** One wheel movement over the row (up is positive): false when the row does not take the wheel there. */
	public boolean wheel(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height, double amount) {
		return false;
	}

	/** Whether the mouse, held down on it since its last click, moves something of it (a slider, a list's scroll bar). */
	public boolean draggable() {
		return false;
	}

	public void drag(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
	}

	/** The mouse held on it was let go. */
	public void released() {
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
		public void resetsTo(Object value) {
			if (!(value instanceof Boolean)) {
				throw new IllegalArgumentException("A toggle resets to true or false, not " + value);
			}
			boolean wanted = (Boolean) value;
			resettable(() -> this.value.getAsBoolean() != wanted, () -> setter.accept(wanted));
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
		public void resetsTo(Object value) {
			if (!(value instanceof Number)) {
				throw new IllegalArgumentException("A slider resets to a number, not " + value);
			}
			double wanted = ((Number) value).doubleValue();
			// (Within half a step: the slider only lands on steps.)
			resettable(() -> Math.abs(this.value.getAsDouble() - wanted) > step / 2, () -> setter.accept(wanted));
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
			drag(screen, mouseX, mouseY, x, y, width, height);
		}

		@Override
		public boolean draggable() {
			return true;
		}

		/** Over the slider itself: one step per notch, for values dragging cannot hit. */
		@Override
		public boolean wheel(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height, double amount) {
			int sx = x + width - 96;
			if (mouseX < sx - 4 || mouseX > sx + 90) {
				return false;
			}
			double now = value.getAsDouble();
			double next = Math.max(min, Math.min(max, Math.round(now / step) * step + Math.signum(amount) * step));
			if (next != now) {
				setter.accept(next);
				screen.changed();
			}
			return true;
		}

		@Override
		public void drag(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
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

	/** One of a few named values, picked from the list its box opens. */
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

		/** Its values' names too. */
		@Override
		public String searchText() {
			StringBuilder text = new StringBuilder(super.searchText());
			for (E each : values) {
				text.append(' ').append(name.apply(each).getString());
			}
			return text.toString();
		}

		@Override
		public void resetsTo(Object value) {
			if (values.length == 0 || !values[0].getDeclaringClass().isInstance(value)) {
				throw new IllegalArgumentException("A choice resets to one of its values, not " + value);
			}
			E wanted = values[0].getDeclaringClass().cast(value);
			resettable(() -> this.value.get() != wanted, () -> setter.accept(wanted));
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
			graphics.text(screen.font(), Theme.clip(screen.font(), name.apply(value.get()), 64), bx + 5, by + 4, Theme.TEXT, false);
			Theme.icon(graphics, "chevron_down", bx + 70, by + 4, Theme.MUTED);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			int bx = x + width - 90;
			int by = y + (height - 16) / 2;
			if (!Theme.inside(mouseX, mouseY, bx, by, 82, 16)) {
				return;
			}
			screen.openDropdown(bx, by, 82, 16, java.util.Arrays.stream(values).map(name).toList(), value.get().ordinal(), null, index -> {
				setter.accept(values[index]);
				screen.changed();
			});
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
		public void resetsTo(Object value) {
			if (!(value instanceof Integer)) {
				throw new IllegalArgumentException("A colour resets to a 0xRRGGBB number, not " + value);
			}
			int wanted = (Integer) value & 0xFFFFFF;
			resettable(() -> (this.value.getAsInt() & 0xFFFFFF) != wanted, () -> setter.accept(wanted));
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
			// A binding knows its default key itself.
			resettable(() -> !mapping.isDefault(), () -> {
				mapping.setKey(mapping.getDefaultKey());
				KeyMapping.resetMapping();
				net.minecraft.client.Minecraft.getInstance().options.save();
			});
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
		private final Supplier<String> value;
		private final Consumer<String> setter;

		public TextSetting(Component title, @Nullable Component description, Supplier<String> value, Consumer<String> setter) {
			super(title, description);
			this.value = value;
			this.setter = setter;
		}

		@Override
		public void resetsTo(Object value) {
			if (!(value instanceof String)) {
				throw new IllegalArgumentException("A text setting resets to a string, not " + value);
			}
			String wanted = (String) value;
			resettable(() -> !wanted.equals(this.value.get()), () -> setter.accept(wanted));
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
				screen.edit(this, title, value.get(), null, typed -> {
					if (!typed.equals(value.get())) {
						setter.accept(typed);
						screen.changed();
					}
				});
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

		Consumer<dev.orbit.settings.api.Page> build() {
			return build;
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

	/** A heading that unfolds more settings under it, on the same page (see {@link dev.orbit.settings.api.Page#section}). */
	public static final class Section extends SettingRow {
		/** Which section it is, for the screen to remember it unfolded. */
		final String key;
		final boolean openAtFirst;
		private final Supplier<List<SettingRow>> build;
		private @Nullable List<SettingRow> rows;
		private boolean open;
		private final Motion.Follow unfolded = new Motion.Follow();

		public Section(Component title, @Nullable Component description, String key, boolean openAtFirst, Supplier<List<SettingRow>> build) {
			super(title, description);
			this.key = key;
			this.openAtFirst = openAtFirst;
			this.build = build;
		}

		/** Its settings, made as it unfolds (again each time: they may differ). */
		List<SettingRow> rows() {
			if (rows == null) {
				rows = build.get();
			}
			return rows;
		}

		boolean isOpen() {
			return open;
		}

		void open(boolean open) {
			if (open && !this.open) {
				rows = null;
			}
			this.open = open;
		}

		/** How much of it shows, 0 to 1 (as it unfolds). */
		double unfolded() {
			return unfolded.towards(open ? 1000 : 0) / 1000;
		}

		@Override
		public void draw(SettingsScreen screen, OrbitGraphics graphics, int x, int y, int width, int height, int mouseX, int mouseY) {
			super.draw(screen, graphics, x, y, width, height, mouseX, mouseY);
			if (open) {
				graphics.fill(x, y, x + 2, y + height, Theme.accent());
			}
			Theme.icon(graphics, open ? "chevron_up" : "chevron_down", x + width - 20, y + (height - 9) / 2, Theme.inside(mouseX, mouseY, x, y, width, height) ? Theme.accent() : Theme.MUTED);
		}

		@Override
		public void click(SettingsScreen screen, double mouseX, double mouseY, int x, int y, int width, int height) {
			screen.unfold(this, !open);
		}
	}
}
