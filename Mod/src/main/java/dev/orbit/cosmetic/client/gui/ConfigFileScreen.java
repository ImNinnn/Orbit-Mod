package dev.orbit.cosmetic.client.gui;

import dev.orbit.settings.ui.Widgets;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.settings.ui.Theme;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.content.ConfigDocument;
import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * A mod's config files, for mods without a settings screen of their own: shown as settings (switches for true/false,
 * choices, checked fields for numbers and text, grouped by section, with the file's comments as descriptions) when the
 * file can be read that way, else as text. Saving rewrites only what changed, keeps a copy of the file as it was (in
 * Orbit's folder), and most mods read it again when the game starts.
 */
public final class ConfigFileScreen extends OrbitScreen {
	private static final int HEADER = 24;
	private static final int PAD = 8;
	private static final int ROW = 24;
	private static final int HEADING = 16;
	private static final int CONTROL = 130;

	private final String modName;
	private final List<Path> files;
	private int fileIndex;
	/** Each file's text as edited (kept when switching between files), and as it was read. */
	private final Map<Path, String> edited = new HashMap<>();
	private final Map<Path, String> original = new HashMap<>();
	private @Nullable ConfigDocument document;
	private boolean textMode;
	private String query = "";
	private @Nullable String status;
	private boolean failed;
	/** Escape pressed once with unsaved changes. */
	private boolean leaving;
	private final Map<ConfigDocument.Entry, EditBox> fields = new IdentityHashMap<>();
	private final Set<ConfigDocument.Entry> invalid = new HashSet<>();
	private final List<Hit> hits = new ArrayList<>();
	private @Nullable MultiLineEditBox textBox;
	private double scroll;

	/** The list glides as it scrolls. */
	private final dev.orbit.settings.ui.SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	private int contentHeight;
	/** Files backed up during this game (once each). */
	private static final Set<Path> BACKED_UP = new HashSet<>();

	private record Hit(int x, int y, int w, int h, Runnable action) {
		boolean contains(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	/** Runs when the screen closes (after saving or not): who opened it reads the files again. */
	private @Nullable Runnable afterClose;

	/** Opens the editor on Orbit's own files (a cosmetic's or emote's settings); {@code afterClose} reads them again. */
	public static ConfigFileScreen forOrbitFile(@Nullable Screen parent, String name, Path file, Runnable afterClose) {
		ConfigFileScreen screen = new ConfigFileScreen(parent, name, List.of(file));
		screen.afterClose = afterClose;
		return screen;
	}

	public ConfigFileScreen(@Nullable Screen parent, String modName, List<Path> files) {
		super(Component.translatable("orbit_cosmetic.config.title", modName), parent);
		this.modName = modName;
		// Files that read as settings first (a file of comments only, or YAML, after).
		List<Path> sorted = new ArrayList<>(files);
		sorted.sort(java.util.Comparator.comparingInt(path -> readsAsSettings(path) ? 0 : 1));
		this.files = List.copyOf(sorted);
		load();
	}

	private static boolean readsAsSettings(Path path) {
		ConfigDocument.Format format = ConfigDocument.Format.of(path.getFileName().toString());
		try {
			return format != null && Files.size(path) < 1 << 20 && ConfigDocument.parse(Files.readString(path, StandardCharsets.UTF_8), format) != null;
		} catch (IOException | RuntimeException e) {
			return false;
		}
	}

	private Path file() {
		return files.get(fileIndex);
	}

	/** Reads the current file (or takes its edited text) and finds out whether it can be shown as settings. */
	private void load() {
		Path file = file();
		if (!original.containsKey(file)) {
			try {
				original.put(file, Files.readString(file, StandardCharsets.UTF_8));
			} catch (IOException | RuntimeException e) {
				original.put(file, "");
				status(Component.translatable("orbit_cosmetic.config.unreadable", e.getMessage()).getString(), true);
			}
		}
		String text = edited.getOrDefault(file, original.get(file));
		ConfigDocument.Format format = ConfigDocument.Format.of(file.getFileName().toString());
		document = format == null ? null : ConfigDocument.parse(text, format);
		textMode = document == null;
		scroll = 0;
	}

	private String currentText() {
		return edited.getOrDefault(file(), original.getOrDefault(file(), ""));
	}

	private boolean dirty(Path file) {
		return edited.containsKey(file) && !edited.get(file).equals(original.get(file));
	}

	private void status(String text, boolean error) {
		status = text;
		failed = error;
	}

	// ---------------------------------------------------------------- layout

	private int px() {
		return panel()[0];
	}

	private int py() {
		return panel()[1];
	}

	private int pw() {
		return panel()[2];
	}

	private int ph() {
		return panel()[3];
	}

	private int listTop() {
		return py() + HEADER + (files.size() > 1 ? 50 : 28);
	}

	private int listBottom() {
		return py() + ph() - PAD - (status != null ? 18 : 0);
	}

	@Override
	protected void init() {
		fields.clear();
		textBox = null;
		backButton(px() - 22, py());
		int right = px() + pw() - PAD;
		// Save, the file in the system's editor, settings or text.
		Component save = Component.translatable("orbit_cosmetic.config.save");
		int saveWidth = font.width(save) + 28;
		FlatButton saveButton = addRenderableWidget(new FlatButton(right - saveWidth, py() + 3, saveWidth, 18, save, "check", FlatButton.Style.PRIMARY, b -> save()));
		saveButton.active = dirty(file()) && invalid.isEmpty();
		int x = right - saveWidth - 22;
		addRenderableWidget(FlatButton.icon(x, py() + 3, 18, "folder", Component.translatable("orbit_cosmetic.config.open_file"), FlatButton.Style.SECONDARY,
			b -> Compat.openPath(file()))).setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.config.open_file")));
		if (document != null || textMode) {
			Component label = Component.translatable(textMode ? "orbit_cosmetic.config.as_settings" : "orbit_cosmetic.config.as_text");
			int width = font.width(label) + 28;
			x -= width + 4;
			FlatButton mode = addRenderableWidget(new FlatButton(x, py() + 3, width, 18, label, textMode ? "settings" : "edit", FlatButton.Style.SECONDARY,
				b -> switchMode()));
			mode.active = !textMode || ConfigDocument.Format.of(file().getFileName().toString()) != null;
		}
		// The files, when there are several.
		int y = py() + HEADER + 4;
		if (files.size() > 1) {
			int fx = px() + PAD;
			for (int i = 0; i < files.size(); i++) {
				int index = i;
				Path relative = OrbitPlatform.configDir().relativize(files.get(i));
				Component name = Component.literal(relative.toString().replace('\\', '/') + (dirty(files.get(i)) ? " *" : ""));
				int width = Math.min(font.width(name) + 14, 160);
				if (fx + width > right) {
					break;
				}
				addRenderableWidget(new FlatButton(fx, y, width, 18, name, null, FlatButton.Style.GHOST, b -> {
					fileIndex = index;
					invalid.clear();
					load();
					rebuildWidgets();
				})).setSelected(i == fileIndex);
				fx += width + 4;
			}
			y += 22;
		}
		if (textMode) {
			initTextBox();
			return;
		}
		// The search, then a field for each value typed in.
		EditBox search = new EditBox(font, px() + PAD + 14, y + 6, 150, 10, Component.translatable("orbit_cosmetic.menu.search"));
		search.setBordered(false);
		search.setTextColor(Theme.TEXT);
		search.setHint(Component.translatable("orbit_cosmetic.menu.search").withStyle(ChatFormatting.DARK_GRAY));
		search.setValue(query);
		search.setResponder(text -> {
			if (!text.strip().equals(query)) {
				query = text.strip();
				scroll = 0;
				rebuildWidgets();
			}
		});
		addRenderableWidget(search);
		if (!query.isEmpty()) {
			setInitialFocus(search);
		}
		ConfigDocument shown = document;
		if (shown == null) {
			return;
		}
		for (ConfigDocument.Entry entry : visibleEntries()) {
			if (!typed(entry) || !editable(entry)) {
				continue;
			}
			EditBox field = new EditBox(font, 0, 0, CONTROL - 8, 10, Component.literal(entry.key));
			field.setBordered(false);
			field.setMaxLength(4096);
			field.setValue(entry.value());
			field.setTextColor(invalid.contains(entry) ? 0xFFFF8A8A : Theme.TEXT);
			field.setResponder(value -> {
				String problem = shown.problem(entry, value);
				if (problem == null) {
					if (!value.equals(entry.value())) {
						shown.set(entry, value);
						edited.put(file(), shown.text());
					}
					invalid.remove(entry);
					field.setTextColor(Theme.TEXT);
					field.setTooltip(null);
				} else {
					invalid.add(entry);
					field.setTextColor(0xFFFF8A8A);
					field.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.config.must_be", problem)));
				}
				updateSave();
			});
			Widgets.setVisible(field, false);
			fields.put(entry, addRenderableWidget(field));
		}
	}

	private void initTextBox() {
		int x = px() + PAD;
		int y = listTop() - 22;
		int width = pw() - PAD * 2;
		int height = listBottom() - y;
		//? if >=1.21.6 {
		// Orbit's look (the frame is drawn under it), without the character count.
		textBox = MultiLineEditBox.builder().setX(x + 2).setY(y + 2).setTextColor(Theme.TEXT).setShowBackground(false).setShowDecorations(false)
			.build(font, width - 4, height - 4, Component.literal(file().getFileName().toString()));
		//?} else {
		/*textBox = new MultiLineEditBox(font, x, y, width, height, Component.empty(), Component.literal(file().getFileName().toString()));
		*///?}
		textBox.setCharacterLimit(4 * 1024 * 1024);
		textBox.setValue(currentText());
		textBox.setValueListener(text -> {
			edited.put(file(), text);
			updateSave();
		});
		addRenderableWidget(textBox);
	}

	/** Save is on while something changed and every field is right. */
	private void updateSave() {
		for (var child : children()) {
			if (child instanceof FlatButton button && button.getMessage().getString().equals(Component.translatable("orbit_cosmetic.config.save").getString())) {
				button.active = dirty(file()) && invalid.isEmpty();
			}
		}
	}

	/** Between settings and text; text that no longer reads as settings stays text. */
	private void switchMode() {
		if (textMode) {
			ConfigDocument.Format format = ConfigDocument.Format.of(file().getFileName().toString());
			ConfigDocument parsed = format == null ? null : ConfigDocument.parse(currentText(), format);
			if (parsed == null) {
				status(Component.translatable("orbit_cosmetic.config.not_settings").getString(), true);
				return;
			}
			document = parsed;
			textMode = false;
		} else {
			textMode = true;
		}
		invalid.clear();
		scroll = 0;
		rebuildWidgets();
	}

	/** Values typed into a field (the rest are switches and choices). */
	private static boolean typed(ConfigDocument.Entry entry) {
		return entry.type != ConfigDocument.Type.BOOLEAN && entry.type != ConfigDocument.Type.CHOICE;
	}

	/** Values on several lines are edited as text (a field would join their lines). */
	private static boolean editable(ConfigDocument.Entry entry) {
		return !entry.value().contains("\n");
	}

	private List<ConfigDocument.Entry> visibleEntries() {
		if (document == null) {
			return List.of();
		}
		String needle = query.toLowerCase(Locale.ROOT);
		List<ConfigDocument.Entry> out = new ArrayList<>();
		for (ConfigDocument.Entry entry : document.entries()) {
			if (needle.isEmpty() || entry.path().toLowerCase(Locale.ROOT).contains(needle) || label(entry.key).toLowerCase(Locale.ROOT).contains(needle)
				|| entry.comment.toLowerCase(Locale.ROOT).contains(needle)) {
				out.add(entry);
			}
		}
		return out;
	}

	/** "maxShadowDistance" and "max_shadow_distance" as "Max shadow distance". */
	static String label(String key) {
		String spaced = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2").replace('_', ' ').replace('-', ' ').replace('.', ' ').strip();
		if (spaced.isEmpty()) {
			return key;
		}
		String lower = spaced.equals(spaced.toUpperCase(Locale.ROOT)) ? spaced : spaced.toLowerCase(Locale.ROOT);
		return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}

	// ---------------------------------------------------------------- saving

	private void save() {
		Path file = file();
		String text = currentText();
		try {
			// The file as it was before Orbit first changed it, once per game, in Orbit's folder.
			if (BACKED_UP.add(file) && Files.isRegularFile(file)) {
				Path relative = OrbitPlatform.configDir().relativize(file);
				Path backup = OrbitClient.get().paths().root().resolve("config-backups").resolve(relative.toString());
				Files.createDirectories(backup.getParent());
				Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
			}
			boolean changedOnDisk = Files.isRegularFile(file) && !Files.readString(file, StandardCharsets.UTF_8).equals(original.get(file));
			Path temporary = file.resolveSibling(file.getFileName() + ".orbit-saving");
			Files.writeString(temporary, text, StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			original.put(file, text);
			edited.remove(file);
			// Most mods read their config when the game starts: the Content menu offers to restart.
			dev.orbit.cosmetic.client.content.ContentManager.get().settingsChanged();
			status(Component.translatable(changedOnDisk ? "orbit_cosmetic.config.saved_over" : "orbit_cosmetic.config.saved", modName).getString(), false);
		} catch (IOException | RuntimeException e) {
			status(Component.translatable("orbit_cosmetic.config.save_failed", e.getMessage()).getString(), true);
		}
		rebuildWidgets();
	}

	/**
	 * A section's heading. Sections named by an ID that hold a {@code "part"} (Orbit's settings files, keyed by group
	 * UUID) show that group's name instead.
	 */
	private String heading(List<String> section) {
		List<String> names = new ArrayList<>();
		for (int i = 0; i < section.size(); i++) {
			List<String> prefix = section.subList(0, i + 1);
			String part = null;
			if (document != null) {
				for (ConfigDocument.Entry entry : document.entries()) {
					if (entry.key.equals("part") && entry.section.equals(prefix) && !entry.value().isBlank()) {
						part = entry.value();
						break;
					}
				}
			}
			names.add(part != null ? part : label(section.get(i)));
		}
		return String.join(" › ", names);
	}

	@Override
	public void onClose() {
		boolean unsaved = files.stream().anyMatch(this::dirty);
		if (unsaved && !leaving) {
			leaving = true;
			status(Component.translatable("orbit_cosmetic.config.unsaved").getString(), true);
			rebuildWidgets();
			return;
		}
		if (afterClose != null) {
			afterClose.run();
		}
		super.onClose();
	}

	// ---------------------------------------------------------------- drawing

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int px = px();
		int py = py();
		int pw = pw();
		int ph = ph();
		Theme.panel(graphics, px, py, pw, ph);
		graphics.fill(px + 1, py + 1, px + pw - 1, py + HEADER, Theme.PANEL_2);
		Theme.icon(graphics, "settings", px + PAD, py + 8, Theme.RED);
		String title = this.title.getString() + " · " + file().getFileName();
		graphics.text(font, Component.literal(font.plainSubstrByWidth(title, pw - 260)), px + PAD + 13, py + 8, Theme.TEXT, false);
		hits.clear();
		Component tooltip = null;
		if (textMode && textBox != null) {
			Theme.panel(graphics, textBox.getX() - 2, textBox.getY() - 2, textBox.getWidth() + 4, textBox.getHeight() + 4, Theme.BACKGROUND);
		}
		if (!textMode) {
			// The search box's frame.
			int sy = listTop() - 22;
			Theme.panel(graphics, px + PAD, sy + 2, 168, 16, Theme.BACKGROUND);
			Theme.icon(graphics, "search", px + PAD + 3, sy + 6, Theme.FAINT);
			tooltip = drawSettings(graphics, mouseX, mouseY);
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		if (status != null) {
			ContentScreen.statusBar(graphics, font, status, failed, px + PAD, listBottom() + 3, pw - PAD * 2);
		}
		if (tooltip != null) {
			graphics.tooltip(font, tooltip, mouseX, mouseY);
		}
	}

	private @Nullable Component drawSettings(OrbitGraphics graphics, int mouseX, int mouseY) {
		int top = listTop();
		int bottom = listBottom();
		int x = px() + PAD;
		int width = pw() - PAD * 2;
		boolean inList = mouseY >= top && mouseY < bottom;
		Component tooltip = null;
		graphics.enableScissor(x, top, x + width, bottom);
		int y = top - (int) scroll;
		List<String> section = null;
		List<ConfigDocument.Entry> entries = visibleEntries();
		for (ConfigDocument.Entry entry : entries) {
			if (!entry.section.equals(section)) {
				section = entry.section;
				if (!section.isEmpty()) {
					if (y + HEADING >= top && y <= bottom) {
						graphics.text(font, Component.literal(heading(section)), x + 2, y + 5, Theme.MUTED, false);
						graphics.fill(x, y + HEADING - 2, x + width, y + HEADING - 1, Theme.BORDER);
					}
					y += HEADING;
				}
			}
			boolean visible = y >= top && y + ROW <= bottom;
			EditBox field = fields.get(entry);
			if (field != null) {
				Widgets.setVisible(field, visible);
				field.setX(x + width - CONTROL + 4);
				field.setY(y + 7);
			}
			if (y + ROW >= top && y <= bottom) {
				Component hovered = row(graphics, entry, x, y, width, mouseX, mouseY, inList);
				tooltip = hovered != null ? hovered : tooltip;
			}
			y += ROW;
		}
		contentHeight = y + (int) scroll - top;
		graphics.disableScissor();
		if (entries.isEmpty()) {
			graphics.centeredText(font, Component.translatable("orbit_cosmetic.config.nothing").withStyle(ChatFormatting.GRAY), x + width / 2, top + 20, Theme.TEXT);
		}
		return tooltip;
	}

	private @Nullable Component row(OrbitGraphics graphics, ConfigDocument.Entry entry, int x, int y, int width, int mouseX, int mouseY, boolean inList) {
		boolean hot = inList && mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + ROW - 2;
		if (hot) {
			graphics.fill(x, y, x + width, y + ROW - 2, Theme.PANEL_HOVER);
		}
		int textWidth = width - CONTROL - 12;
		graphics.text(font, Component.literal(font.plainSubstrByWidth(label(entry.key), textWidth)), x + 4, y + 3, Theme.TEXT, false);
		String description = entry.comment.isEmpty() ? entry.key : entry.comment.replace('\n', ' ');
		graphics.text(font, Component.literal(font.plainSubstrByWidth(description, textWidth)), x + 4, y + 13, Theme.FAINT, false);
		int cx = x + width - CONTROL;
		switch (entry.type) {
			case BOOLEAN -> {
				boolean on = entry.value().equals("true");
				Theme.toggleSwitch(graphics, cx + CONTROL - 26, y + 6, on);
				hits.add(new Hit(cx + CONTROL - 26, y + 6, 20, 10, () -> change(entry, on ? "false" : "true")));
			}
			case CHOICE -> {
				boolean buttonHot = inList && mouseX >= cx && mouseX < cx + CONTROL - 4 && mouseY >= y + 3 && mouseY < y + 19;
				Theme.panel(graphics, cx, y + 3, CONTROL - 4, 16, buttonHot ? Theme.PANEL_HOVER : Theme.PANEL_2);
				graphics.centeredText(font, Component.literal(font.plainSubstrByWidth(entry.value(), CONTROL - 24)), cx + (CONTROL - 4) / 2, y + 7, Theme.TEXT);
				Theme.icon(graphics, "chevron_down", cx + CONTROL - 16, y + 7, Theme.FAINT);
				hits.add(new Hit(cx, y + 3, CONTROL - 4, 16, () -> {
					openDropdown(cx, y + 3, CONTROL - 4, 16, entry.choices.stream().map(value -> (Component) Component.literal(value)).toList(), entry.choices.indexOf(entry.value()), null,
						index -> change(entry, entry.choices.get(index)));
				}));
			}
			default -> {
				Theme.panel(graphics, cx, y + 3, CONTROL - 4, 16, invalid.contains(entry) ? 0xFF3A1E22 : Theme.BACKGROUND);
				EditBox field = fields.get(entry);
				if (field != null && !Widgets.visible(field)) {
					// A row only partly shown: its value, without the field.
					graphics.text(font, Component.literal(font.plainSubstrByWidth(entry.value(), CONTROL - 12)), cx + 4, y + 7, Theme.MUTED, false);
				}
				if (!editable(entry)) {
					// On several lines: as text.
					graphics.text(font, Component.translatable("orbit_cosmetic.config.multiline"), cx + 4, y + 7, Theme.FAINT, false);
					hits.add(new Hit(cx, y + 3, CONTROL - 4, 16, this::switchMode));
				}
			}
		}
		boolean labelHot = inList && mouseX >= x && mouseX < x + textWidth && mouseY >= y && mouseY < y + ROW - 2;
		if (labelHot) {
			StringBuilder text = new StringBuilder(entry.path());
			if (!entry.comment.isEmpty()) {
				text.append("\n").append(entry.comment);
			}
			return Component.literal(text.toString());
		}
		return null;
	}

	private void change(ConfigDocument.Entry entry, String value) {
		if (document == null) {
			return;
		}
		document.set(entry, value);
		edited.put(file(), document.text());
		updateSave();
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (!textMode && event.y() >= listTop() && event.y() < listBottom()) {
			for (Hit hit : List.copyOf(hits)) {
				if (hit.contains(event.x(), event.y())) {
					hit.action().run();
					return true;
				}
			}
		}
		return false;
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (textMode) {
			return super.wheelScrolled(mouseX, mouseY, scrollX, scrollY);
		}
		smooth.by(-scrollY * 30, contentHeight - (listBottom() - listTop()));
		return true;
	}
}
