package dev.orbit.settings.api;

import dev.orbit.settings.ui.SettingRow;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * A page of settings being filled, in order. Each setting is named by an id, which picks its texts from the language
 * files (see {@link ModSettings#translations}); after every change the mod's settings are saved.
 */
public final class Page {
	private final ModSettings mod;
	private final Screen screen;
	private final List<SettingRow> rows = new ArrayList<>();

	/** Made by the settings screen for each page it shows. */
	public Page(ModSettings mod, Screen screen) {
		this.mod = mod;
		this.screen = screen;
	}

	/** The settings screen showing this page: the parent for screens a setting opens. */
	public Screen screen() {
		return screen;
	}

	/** A heading between groups of settings. */
	public Page heading(Component text) {
		rows.add(new SettingRow.Heading(text));
		return this;
	}

	/** On or off. */
	public Page toggle(String id, BooleanSupplier value, Consumer<Boolean> set) {
		rows.add(new SettingRow.Toggle(title(id), description(id), value, set));
		return this;
	}

	/** A number from {@code min} to {@code max} in steps of {@code step}, shown as it is (whole numbers without decimals). */
	public Page slider(String id, double min, double max, double step, DoubleSupplier value, DoubleConsumer set) {
		return slider(id, min, max, step, value, set, v -> step == Math.rint(step) ? String.valueOf(Math.round(v)) : String.format(Locale.ROOT, "%.2f", v));
	}

	/** A number from {@code min} to {@code max} in steps of {@code step}, shown as {@code format} writes it. */
	public Page slider(String id, double min, double max, double step, DoubleSupplier value, DoubleConsumer set, DoubleFunction<String> format) {
		rows.add(new SettingRow.Slider(title(id), description(id), min, max, step, value, set, format));
		return this;
	}

	/** One of an enum's values, each named by {@code <prefix>.<id>.<value in lower case>}. */
	public <E extends Enum<E>> Page choice(String id, E[] values, Supplier<E> value, Consumer<E> set) {
		String prefix = mod.translations() + "." + id + ".";
		rows.add(new SettingRow.Choice<>(title(id), description(id), values, value, set, v -> Component.translatable(prefix + v.name().toLowerCase(Locale.ROOT))));
		return this;
	}

	/** A button that does something; its label can change (asked for each time it is drawn). */
	public Page action(String id, Supplier<Component> label, Runnable action) {
		rows.add(new SettingRow.Action(title(id), description(id), label, action));
		return this;
	}

	/** A colour, as 0xRRGGBB, picked from swatches or typed as a code. */
	public Page color(String id, IntSupplier value, IntConsumer set) {
		rows.add(new SettingRow.ColorSetting(title(id), description(id), value, set));
		return this;
	}

	/** A key binding (the game's, as in its Controls screen); named by the binding's own name. */
	public Page key(String id, KeyMapping mapping) {
		rows.add(new SettingRow.KeySetting(Component.translatable(mapping.getName()), description(id), mapping));
		return this;
	}

	/** A line of text. */
	public Page text(String id, Supplier<String> value, Consumer<String> set) {
		rows.add(new SettingRow.TextSetting(title(id), description(id), value, set));
		return this;
	}

	/** More settings on a page of their own, opened from this row. */
	public Page page(String id, Consumer<Page> build) {
		rows.add(new SettingRow.SubPage(title(id), description(id), build));
		return this;
	}

	/**
	 * The default of the setting just added: once it is changed, a button by its control puts this back. A toggle's is
	 * a boolean, a slider's a number, a choice's one of its values, a colour's 0xRRGGBB and a text's a string. Key
	 * rows know their default themselves.
	 *
	 * @throws IllegalArgumentException with no row yet, for a row without a value, or a value of the wrong kind
	 */
	public Page resetsTo(Object value) {
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("resetsTo comes after the setting it is for");
		}
		rows.get(rows.size() - 1).resetsTo(value);
		return this;
	}

	/** The rows so far, for the settings screen. */
	public List<SettingRow> rows() {
		return rows;
	}

	private Component title(String id) {
		return Component.translatable(mod.translations() + "." + id);
	}

	/** {@code <prefix>.<id>.description}, or {@code .tooltip} (Orbit's own name for it); none when neither exists. */
	private @Nullable Component description(String id) {
		Language language = Language.getInstance();
		for (String suffix : new String[] {".description", ".tooltip"}) {
			String key = mod.translations() + "." + id + suffix;
			if (language.has(key)) {
				return Component.translatable(key);
			}
		}
		return null;
	}
}
