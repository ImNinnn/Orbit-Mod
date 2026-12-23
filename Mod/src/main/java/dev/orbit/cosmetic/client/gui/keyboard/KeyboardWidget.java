package dev.orbit.cosmetic.client.gui.keyboard;

import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.ui.OrbitWidget;
import dev.orbit.settings.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * A picture of a keyboard that shows which keys are used: white with something bound to them, grey without, yellow
 * when two bindings get in each other's way. Pointing at a key names what is on it; clicking tells the screen.
 */
public final class KeyboardWidget extends OrbitWidget {
	private static final int BOUND = 0xFFF1F1F4;
	private static final int UNBOUND = 0xFF6A6A73;
	private static final int CONFLICT = 0xFFF5C52B;
	private static final int FIXED = 0xFF35353C;
	private static final int DARK_TEXT = 0xFF1B1B20;
	/** The legend's line under the keys. */
	private static final int LEGEND = 12;
	private static final int LARGEST_KEY = 28;

	private final Consumer<KeyboardLayout.Key> onKey;
	/** The binding that waits for a key (clicked in Minecraft's list), or null. */
	private final Supplier<@Nullable KeyMapping> waiting;
	private KeyboardLayout layout;
	private int unit = 1;
	private int left;
	private int top;

	public KeyboardWidget(KeyboardLayout layout, Supplier<@Nullable KeyMapping> waiting, Consumer<KeyboardLayout.Key> onKey) {
		super(0, 0, 0, 0, Component.translatable("orbit_cosmetic.keyboard"));
		this.layout = layout;
		this.waiting = waiting;
		this.onKey = onKey;
	}

	public void layout(KeyboardLayout layout) {
		this.layout = layout;
	}

	/** As large as fits in this area, in its middle, with the legend under it. */
	public void place(int areaX, int areaY, int areaWidth, int areaHeight) {
		// (Whole pixels, so that every key is as wide as the next.)
		unit = Math.max(6, Math.min(LARGEST_KEY, (int) Math.min((areaHeight - LEGEND) / layout.height(), areaWidth / layout.width())));
		int w = Math.round(layout.width() * unit);
		int h = Math.round(layout.height() * unit);
		left = areaX + (areaWidth - w) / 2;
		top = areaY + (areaHeight - LEGEND - h) / 2;
		//? if >=1.20.2 {
		setRectangle(w, h, left, top);
		//?} else {
		/*setX(left);
		setY(top);
		setWidth(w);
		this.height = h;
		*///?}
	}

	private int x0(KeyboardLayout.Key key) {
		return left + Math.round(key.x() * unit);
	}

	private int x1(KeyboardLayout.Key key) {
		return left + Math.round((key.x() + key.w()) * unit) - 1;
	}

	private int y0(KeyboardLayout.Key key) {
		return top + Math.round(key.y() * unit);
	}

	private int y1(KeyboardLayout.Key key) {
		return top + Math.round((key.y() + key.h()) * unit) - 1;
	}

	/** The key at this point of the screen, or null. */
	public KeyboardLayout.@Nullable Key keyAt(double mouseX, double mouseY) {
		for (KeyboardLayout.Key key : layout.keys()) {
			// (A key reaches over the thin gap after it, so that there is no dead spot between two.)
			if (mouseX >= x0(key) && mouseX <= x1(key) && mouseY >= y0(key) && mouseY <= y1(key)) {
				return key;
			}
		}
		return null;
	}

	/** Where a key's middle is on the screen (for tests). */
	public double[] middle(String label) {
		for (KeyboardLayout.Key key : layout.keys()) {
			if (key.label().equals(label)) {
				return new double[] {(x0(key) + x1(key)) / 2.0, (y0(key) + y1(key)) / 2.0};
			}
		}
		throw new IllegalArgumentException(label);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		Font font = Minecraft.getInstance().font;
		var bindings = KeyBindings.byKey();
		KeyMapping wanted = waiting.get();
		KeyboardLayout.Key under = isHovered() ? keyAt(mouseX, mouseY) : null;
		Theme.panel(graphics, left - 4, top - 4, getWidth() + 7, getHeight() + 7);
		for (KeyboardLayout.Key key : layout.keys()) {
			List<KeyMapping> on = key.input() == null ? List.of() : bindings.getOrDefault(key.input(), List.of());
			int color = key.input() == null ? FIXED : on.isEmpty() ? UNBOUND : KeyBindings.conflict(on) ? CONFLICT : BOUND;
			boolean lit = key == under && key.input() != null;
			drawKey(graphics, key, lit ? Theme.mix(color, on.isEmpty() ? 0xFFFFFFFF : 0xFF000000, 0.2F) : color);
			if (wanted != null && key.input() != null && key.input().equals(KeyBindings.key(wanted))) {
				graphics.outline(x0(key) - 1, y0(key) - 1, x1(key) - x0(key) + 2, y1(key) - y0(key) + 2, Theme.RED);
			}
			label(graphics, font, key, key.input() == null ? Theme.FAINT : on.isEmpty() ? Theme.TEXT : DARK_TEXT);
		}
		legend(graphics, font);
		if (under != null) {
			graphics.tooltip(font, tooltip(under, bindings.getOrDefault(under.input(), List.of()), wanted), mouseX, mouseY);
		}
	}

	/** A key cap: its face, with a darker edge under it. */
	private void drawKey(OrbitGraphics graphics, KeyboardLayout.Key key, int color) {
		int x0 = x0(key);
		int y0 = y0(key);
		int x1 = x1(key);
		int y1 = y1(key);
		int edge = unit >= 18 ? 2 : 1;
		int shade = Theme.shade(color, 0.62F);
		graphics.fill(x0, y0, x1, y1 - edge, color);
		graphics.fill(x0, y1 - edge, x1, y1, shade);
		if (key.notch() > 0) {
			// The tall Enter's upper half is wider.
			int notch = left + Math.round((key.x() - key.notch()) * unit);
			int bottom = top + Math.round((key.y() + 1) * unit) - 1;
			graphics.fill(notch, y0, x0, bottom - edge, color);
			graphics.fill(notch, bottom - edge, x0, bottom, shade);
		}
	}

	/** The key's label in its middle, smaller when it would not fit. */
	private void label(OrbitGraphics graphics, Font font, KeyboardLayout.Key key, int color) {
		int w = font.width(key.label());
		if (w == 0) {
			return;
		}
		float scale = Math.min(1, Math.min((x1(key) - x0(key) - 2) / (float) w, (unit - 3) / 8F));
		graphics.push();
		graphics.translate((x0(key) + x1(key)) / 2F - (w - 1) * scale / 2, (y0(key) + y1(key)) / 2F - 4 * scale);
		graphics.scale(scale, scale);
		graphics.text(font, key.label(), 0, 0, color, false);
		graphics.pop();
	}

	private void legend(OrbitGraphics graphics, Font font) {
		int[] colors = {BOUND, UNBOUND, CONFLICT};
		Component[] names = {Component.translatable("orbit_cosmetic.keyboard.bound"), Component.translatable("orbit_cosmetic.keyboard.unbound"),
			Component.translatable("orbit_cosmetic.keyboard.conflict")};
		int w = -10;
		for (Component name : names) {
			w += font.width(name) + 20;
		}
		int x = left + (getWidth() - w) / 2;
		int y = top + getHeight() + 5;
		for (int i = 0; i < names.length; i++) {
			graphics.fill(x, y, x + 7, y + 7, colors[i]);
			graphics.text(font, names[i], x + 10, y, Theme.TEXT, true);
			x += font.width(names[i]) + 20;
		}
	}

	private List<FormattedCharSequence> tooltip(KeyboardLayout.Key key, List<KeyMapping> on, @Nullable KeyMapping wanted) {
		List<Component> lines = new ArrayList<>();
		if (key.input() == null) {
			lines.add(Component.literal(key.label()));
			lines.add(Component.translatable("orbit_cosmetic.keyboard.fixed").withStyle(ChatFormatting.GRAY));
		} else {
			lines.add(key.input().getDisplayName());
			boolean conflict = KeyBindings.conflict(on);
			for (KeyMapping mapping : on) {
				lines.add(KeyBindings.name(mapping).copy().withStyle(conflict ? ChatFormatting.YELLOW : ChatFormatting.WHITE)
					.append(Component.literal(" (").append(KeyBindings.category(mapping)).append(")").withStyle(ChatFormatting.DARK_GRAY)));
			}
			lines.add((wanted != null ? Component.translatable("orbit_cosmetic.keyboard.click_bind", KeyBindings.name(wanted))
				: Component.translatable("orbit_cosmetic.keyboard.click")).withStyle(ChatFormatting.GRAY));
		}
		return lines.stream().map(Component::getVisualOrderText).toList();
	}

	@Override
	public void onClick(OrbitClick click, boolean doubleClick) {
		KeyboardLayout.Key key = keyAt(click.x(), click.y());
		if (key != null && key.input() != null) {
			onKey.accept(key);
		}
	}

	/** Tab and the arrows pass it by: Minecraft's list under it does the same with the keyboard. */
	@Override
	public @Nullable ComponentPath nextFocusPath(FocusNavigationEvent event) {
		return null;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		defaultButtonNarrationText(output);
	}
}
