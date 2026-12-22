package dev.orbit.settings.api;

import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.ui.SettingsScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One mod's settings: its name, look, categories of settings, and what saves them. Made by {@link OrbitSettings#mod}. */
public final class ModSettings {
	/** A sidebar entry: its id (the name's key) and what fills its page, each time it is shown. */
	public record Category(String id, Component label, Consumer<Page> build) {
	}

	/** A link in the header's top right corner (a website, a Discord server). */
	public record Link(Icon icon, Component label, String url) {
	}

	private final String id;
	private @Nullable Component name;
	private Style style = Style.ORBIT;
	private String translations;
	private final List<Category> categories = new ArrayList<>();
	private final List<Link> links = new ArrayList<>();
	private Runnable onSave = () -> {
	};
	private @Nullable Supplier<Component> footer;
	private @Nullable String shown;
	private int windowWidth = 520;
	private int windowHeight = 320;
	private boolean searchable;
	private boolean showsVersion = true;
	private @Nullable Component version;

	ModSettings(String id) {
		this.id = id;
		this.translations = id + ".settings";
	}

	/** Settings outside the list of mods (the library's own page). */
	public static ModSettings create(String id) {
		return new ModSettings(id);
	}

	/** The name in the header and the list of mods (by default {@code <mod>.settings.title}, else the mod id). */
	public ModSettings name(Component name) {
		this.name = name;
		return this;
	}

	/** The accent colour and background of the mod's screens (Orbit's red on its grid unless set). */
	public ModSettings style(Style style) {
		this.style = style;
		return this;
	}

	/**
	 * Where the texts are in the language files: {@code <prefix>.<id>} names a setting, {@code <prefix>.<id>.description}
	 * says what it does, {@code <prefix>.<id>.<value>} names a choice's values and {@code <prefix>.category.<id>} a
	 * category. By default {@code <mod>.settings}.
	 */
	public ModSettings translations(String prefix) {
		this.translations = prefix;
		return this;
	}

	/** A category in the sidebar; {@code build} fills its page each time it is shown (it may show different rows). */
	public ModSettings category(String id, Consumer<Page> build) {
		categories.add(new Category(id, Component.translatable(translations + ".category." + id), build));
		return this;
	}

	/** Called after every change and when the screen closes: where the mod saves its settings. */
	public ModSettings onSave(Runnable onSave) {
		this.onSave = onSave;
		return this;
	}

	/** Saves into a JSON file the library keeps (for mods without a config of their own; see {@link ConfigFile}). */
	public ModSettings saves(ConfigFile<?> file) {
		return onSave(file::save);
	}

	/**
	 * How big the settings window is, in GUI pixels (520 by 320 unless set): at least 280 by 140, and never more than
	 * fits the game's window. Switching between mods whose windows differ, one grows or shrinks into the other.
	 */
	public ModSettings window(int width, int height) {
		windowWidth = Math.max(280, width);
		windowHeight = Math.max(140, height);
		return this;
	}

	/** A search field in the header, which finds settings by name and description in every category, section and sub-page. */
	public ModSettings searchable() {
		searchable = true;
		return this;
	}

	/** A link button in the header's top right corner: an icon of the library's set, and what it says when pointed at. */
	public ModSettings link(String icon, Component label, String url) {
		return link(Icon.of(icon), label, url);
	}

	/** The same with any icon: a picture of the mod's ({@link Icon#texture}, {@link Icon#tinted}), or an item. */
	public ModSettings link(Icon icon, Component label, String url) {
		links.add(new Link(icon, label, url));
		return this;
	}

	/** A line under the categories, in place of the mod's version. */
	public ModSettings footer(Supplier<Component> footer) {
		this.footer = footer;
		return this;
	}

	/** Leaves out the mod's version, shown under the categories otherwise. */
	public ModSettings hideVersion() {
		showsVersion = false;
		return this;
	}

	/** Opens on this category next time (by default the one shown last, else the first). */
	public ModSettings select(String categoryId) {
		this.shown = categoryId;
		return this;
	}

	public String id() {
		return id;
	}

	public Component name() {
		if (name != null) {
			return name;
		}
		String key = translations + ".title";
		if (Language.getInstance().has(key)) {
			return Component.translatable(key);
		}
		String readable = id.replace('_', ' ').replace('-', ' ');
		return Component.literal(readable.isEmpty() ? id : readable.substring(0, 1).toUpperCase(Locale.ROOT) + readable.substring(1));
	}

	public Style style() {
		return style;
	}

	public String translations() {
		return translations;
	}

	public List<Category> categories() {
		return categories;
	}

	public List<Link> links() {
		return links;
	}

	/** The line under the categories: the mod's own, else its version; null for none. */
	public @Nullable Component footer() {
		if (footer != null) {
			return footer.get();
		}
		if (!showsVersion) {
			return null;
		}
		if (version == null) {
			String known = UiCompat.modVersion(id);
			version = known == null ? Component.empty() : Component.translatable("orbit_settings_api.version", known);
		}
		return version;
	}

	public int windowWidth() {
		return windowWidth;
	}

	public int windowHeight() {
		return windowHeight;
	}

	public boolean isSearchable() {
		return searchable;
	}

	/** Saves (the mod's own way). */
	public void save() {
		onSave.run();
	}

	/** The category to show: the one shown last if it still exists, else the first. */
	public @Nullable Category shownCategory() {
		for (Category category : categories) {
			if (category.id().equals(shown)) {
				return category;
			}
		}
		return categories.isEmpty() ? null : categories.get(0);
	}

	public void show(Category category) {
		shown = category.id();
	}

	/** The mod's settings screen, going back to {@code parent}. */
	public Screen screen(@Nullable Screen parent) {
		return new SettingsScreen(this, parent);
	}
}
