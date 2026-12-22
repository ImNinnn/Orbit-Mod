package dev.orbit.settings.api;

import dev.orbit.settings.ui.ListRows;
import dev.orbit.settings.ui.MediaRow;
import dev.orbit.settings.ui.SettingRow;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * A page of settings being filled, in order. Each setting is named by an id, which picks its texts from the language
 * files (see {@link ModSettings#translations}); after every change the mod's settings are saved.
 */
public final class Page {
	private final ModSettings mod;
	private final Screen screen;
	/** Which part of the settings this fills (its category, its sections): tells apart lists and sections of the same id. */
	private final String place;
	private final List<SettingRow> rows = new ArrayList<>();

	/** Made by the settings screen for each page it shows. */
	public Page(ModSettings mod, Screen screen, String place) {
		this.mod = mod;
		this.screen = screen;
		this.place = place;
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
	 * More settings behind a heading of their own, on this same page: clicking it unfolds them under it, and folds them
	 * away again. {@code build} fills it each time it unfolds. Sections can hold sections.
	 */
	public Page section(String id, Consumer<Page> build) {
		return section(id, false, build);
	}

	/** The same, unfolded from the start when {@code open} is true. */
	public Page section(String id, boolean open, Consumer<Page> build) {
		String inside = place + "/" + id;
		rows.add(new SettingRow.Section(title(id), description(id), inside, open, () -> {
			Page page = new Page(mod, screen, inside);
			build.accept(page);
			return page.rows();
		}));
		return this;
	}

	/**
	 * A list of things to tick, each on or off by itself. Long lists scroll, and get a search field and buttons that
	 * tick or clear everything found.
	 *
	 * @param checked whether the entry of this id is ticked
	 * @param set told when the player ticks (true) or clears (false) one
	 */
	public Page checklist(String id, List<ListEntry> entries, Predicate<String> checked, BiConsumer<String, Boolean> set) {
		rows.add(new ListRows.Checklist(title(id), description(id), place + "/" + id, entries, checked, set));
		return this;
	}

	/**
	 * Two lists side by side, as in Minecraft's resource pack screen: what is available, and what is selected, in an
	 * order the player chooses.
	 *
	 * @param entries everything there is
	 * @param selected the ids of the selected ones, the top one first (ids that are not in {@code entries} stay in it, unseen)
	 * @param set given the new list after each change
	 */
	public Page packList(String id, List<ListEntry> entries, Supplier<List<String>> selected, Consumer<List<String>> set) {
		rows.add(new ListRows.PackList(title(id), description(id), place + "/" + id, entries, selected, set));
		return this;
	}

	/** A picture or a video on the page. */
	public Page media(Media media) {
		rows.add(new MediaRow(media));
		return this;
	}

	/**
	 * A picture or a video of what the setting just added does: it shows by the mouse while it points at the setting's
	 * name or description.
	 */
	public Page showcase(Media media) {
		if (rows.isEmpty()) {
			throw new IllegalArgumentException("showcase comes after the setting it is for");
		}
		rows.get(rows.size() - 1).showcase(media);
		return this;
	}

	/**
	 * The default of the setting just added: once it is changed, a button by its control puts this back. A toggle's is
	 * a boolean, a slider's a number, a choice's one of its values, a colour's 0xRRGGBB, a text's a string, a checklist's
	 * the ids ticked (any collection) and a pack list's the list of ids selected. Key rows know their default themselves.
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
