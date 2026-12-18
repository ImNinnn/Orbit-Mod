package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.library.CosmeticSettingsFile;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.SmoothScroll;
import dev.orbit.settings.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Every screen of the cosmetic and emote editor, all laid out the same: the tabs and "Edit file" at the top, the
 * player wearing it on the left (see MotionPreview), one scrolling list on the right, and at the bottom the tab's own
 * buttons, Done and Wiki (the guide on the website, at the tab's part). A tab only says what is in its list ({@link
 * #build}) and its buttons ({@link #footer}). A part's own screen (one movement part, one emitter) is the same screen
 * with its tab still open: clicking the tab goes back to it.
 */
public abstract class EditorScreen extends OrbitScreen {
	/** The tabs, each with the part of the guide about it. */
	enum Tab {
		ANIMATIONS("animations", "animations"),
		VELOCITY("velocity", "physics"),
		PARTICLES("particles", "particles"),
		ARMOR("armor", "armor"),
		PLAYER("player", "body-parts"),
		NAMES("names", "names"),
		/** An emote's textures (a cosmetic's are under its animations). */
		TEXTURES("textures", "animated-textures");

		final String key;
		final String guide;

		Tab(String key, String guide) {
			this.key = key;
			this.guide = guide;
		}
	}

	private static final String GUIDE = "https://orbitcosmetics.dev/guide.html#";
	private static final int TABS_HEIGHT = 26;
	private static final int ROW_HEIGHT = 24;
	private static final int MARGIN = 10;
	private static final int MAX_ROW_WIDTH = 560;

	/** A line of the list's text: in a row, {@code dy} down from its top. */
	private record Line(int row, int x, int dy, FormattedCharSequence text, boolean centered) {
	}

	protected final EditorTarget target;
	protected final MotionPreview preview;
	private final Tab tab;
	private final Component subtitle;
	/** Where Done leads from the tabs (the menu the editor was opened from). */
	private final @Nullable Screen root;
	private final ScrollRows rows = new ScrollRows(ROW_HEIGHT);
	private final SmoothScroll smooth = smoothScroll(() -> rows.scroll, v -> rows.scroll = v, rows::place);
	private final List<Line> lines = new ArrayList<>();
	/** The headings' rows: each has a line under it. */
	private final List<Integer> headings = new ArrayList<>();
	/** The model shown: the list is made again when the file was read again. */
	private @Nullable CosmeticModel model;

	EditorScreen(Component title, Component subtitle, @Nullable Screen parent, EditorTarget target, Tab tab) {
		super(title, parent);
		this.target = target;
		this.tab = tab;
		this.subtitle = subtitle;
		this.root = parent instanceof EditorScreen editor ? editor.root : parent;
		this.preview = new MotionPreview(target);
	}

	/** Fills the list, row by row, from the top. */
	protected abstract void build();

	/** The tab's own buttons at the bottom, left of Done (their place and width are set here). */
	protected List<FlatButton> footer() {
		return List.of();
	}

	// ---------------------------------------------------------------- the list

	protected final int left() {
		int free = width - MARGIN - MotionPreview.widthFor(width) - 8 - MARGIN;
		return MARGIN + MotionPreview.widthFor(width) + 8 + Math.max(0, (free - rowWidth()) / 2);
	}

	protected final int rowWidth() {
		return Math.min(MAX_ROW_WIDTH, width - MARGIN - MotionPreview.widthFor(width) - 8 - 16);
	}

	protected final int nextRow() {
		return rows.next();
	}

	protected final <T extends AbstractWidget> T add(int row, T widget) {
		return addRenderableWidget(rows.add(row, widget));
	}

	protected final void text(int row, int x, int dy, int width, Component text) {
		lines.add(new Line(row, x, dy, Theme.clip(font, text, width), false));
	}

	protected final void centeredText(int row, int x, int dy, int width, Component text) {
		lines.add(new Line(row, x, dy, Theme.clip(font, text, width), true));
	}

	/** A row's name on the left, {@code space} wide (a long path keeps its end), and a grey line under it (or null). */
	protected final void name(int row, String name, @Nullable Component detail, int space) {
		lines.add(new Line(row, left(), detail == null ? 6 : 1, Component.literal(ScrollRows.tail(font, name, space)).getVisualOrderText(), false));
		if (detail != null) {
			text(row, left(), 11, space, detail.copy().withStyle(ChatFormatting.GRAY));
		}
	}

	/** A heading over the rows that follow; its row (a button can go at its right end). */
	protected final int heading(Component title) {
		int row = rows.next();
		text(row, left(), 8, rowWidth() - 110, title.copy().withStyle(ChatFormatting.BOLD));
		headings.add(row);
		return row;
	}

	/** Grey text over as many rows as it needs. */
	protected final void paragraph(Component text) {
		int row = rows.next();
		int dy = 4;
		for (FormattedCharSequence line : font.split(text.copy().withStyle(ChatFormatting.GRAY), rowWidth())) {
			if (dy >= ROW_HEIGHT) {
				row = rows.next();
				dy -= ROW_HEIGHT;
			}
			lines.add(new Line(row, left(), dy, line, false));
			dy += 10;
		}
	}

	// ---------------------------------------------------------------- the frame

	@Override
	protected final void init() {
		model = target.model();
		tabButtons();
		int top = TABS_HEIGHT + 4;
		preview.layout(MARGIN, top, MotionPreview.widthFor(width), height - 34 - top).forEach(this::addRenderableWidget);
		lines.clear();
		headings.clear();
		rows.start(TABS_HEIGHT + 38, height - 34);
		build();
		rows.finish();

		List<FlatButton> buttons = new ArrayList<>(footer());
		buttons.add(new FlatButton(0, 0, 0, 20, CommonComponents.GUI_DONE, null, FlatButton.Style.SECONDARY, b -> onClose()));
		int wikiWidth = 54;
		// In the middle, unless that would reach the Wiki button.
		int each = Math.min(150, (width - 2 * MARGIN - wikiWidth - 4 * buttons.size()) / buttons.size());
		int all = each * buttons.size() + 4 * (buttons.size() - 1);
		int x = Math.min((width - all) / 2, width - MARGIN - wikiWidth - 4 - all);
		for (FlatButton button : buttons) {
			button.setX(x);
			button.setY(height - 28);
			button.setWidth(each);
			addRenderableWidget(button);
			x += each + 4;
		}
		FlatButton wiki = addRenderableWidget(new FlatButton(width - MARGIN - wikiWidth, height - 28, wikiWidth, 20, Component.translatable("orbit_cosmetic.editor.wiki"), "web",
			FlatButton.Style.SECONDARY, b -> Compat.openUri(URI.create(GUIDE + tab.guide))));
		wiki.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.editor.wiki.tooltip")));
	}

	/** The tabs from the left, as wide as their names need (a little wider when there is room), then Edit file. */
	private void tabButtons() {
		List<Tab> tabs = target.emote() != null ? List.of(Tab.PARTICLES, Tab.TEXTURES)
			: List.of(Tab.ANIMATIONS, Tab.VELOCITY, Tab.PARTICLES, Tab.ARMOR, Tab.PLAYER, Tab.NAMES);
		int fileWidth = 60;
		int needed = 0;
		for (Tab each : tabs) {
			needed += font.width(tabName(each)) + 12 + 4;
		}
		int spare = Math.max(0, Math.min(24, (width - 2 * MARGIN - fileWidth - 4 - needed) / tabs.size()));
		int x = MARGIN;
		for (Tab each : tabs) {
			int tabWidth = font.width(tabName(each)) + 12 + spare;
			FlatButton button = addRenderableWidget(new FlatButton(x, 4, tabWidth, 18, tabName(each), null, FlatButton.Style.GHOST, b -> {
				if (each == tab && parent instanceof EditorScreen) {
					onClose();
				} else if (each != tab) {
					Compat.setScreen(open(each));
				}
			}));
			button.setSelected(each == tab);
			x += tabWidth + 4;
		}
		// The settings file itself, in the config editor (everything the tabs set is saved in it).
		LocalCosmetic cosmetic = target.cosmetic();
		EmoteLibrary.LocalEmote emote = target.emote();
		Path file = cosmetic != null ? cosmetic.settingsPath() : emote == null ? null : CosmeticSettingsFile.pathFor(emote.file().path());
		if (target.editable() && file != null && Files.isRegularFile(file)) {
			FlatButton edit = addRenderableWidget(new FlatButton(width - MARGIN - fileWidth, 4, fileWidth, 18, Component.translatable("orbit_cosmetic.tabs.file"), null,
				FlatButton.Style.GHOST, b -> Compat.setScreen(ConfigFileScreen.forOrbitFile(this, target.name(), file, () -> {
					if (cosmetic != null) {
						orbit().library().reloadSettingsNow(cosmetic);
					} else {
						orbit().emotes().reload();
					}
				}))));
			edit.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.tabs.file.tooltip")));
		}
	}

	private static Component tabName(Tab tab) {
		return Component.translatable("orbit_cosmetic.tabs." + tab.key);
	}

	private Screen open(Tab to) {
		LocalCosmetic cosmetic = target.cosmetic();
		return switch (to) {
			case ANIMATIONS, TEXTURES -> new AnimationSettingsScreen(root, target);
			case VELOCITY -> new PhysicsScreen(root, cosmetic);
			case PARTICLES -> new ParticlesScreen(root, target);
			case ARMOR -> new ArmorScreen(root, cosmetic);
			case PLAYER -> new PlayerPartsScreen(root, cosmetic);
			case NAMES -> new NamesScreen(root, cosmetic);
		};
	}

	@Override
	public void tick() {
		super.tick();
		if (target.model() != model && target.model() != null) {
			rebuildWidgets();
		}
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (preview.wheel(mouseX, mouseY, scrollY)) {
			return true;
		}
		if (rows.contains(mouseX, mouseY, left(), left() + rowWidth() + 8)) {
			smooth.by(-scrollY * ROW_HEIGHT, rows.max());
			return true;
		}
		return super.wheelScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		return rows.press(event.x(), event.y()) || super.mouseClicked(event, doubleClick) || preview.mouseClicked(event.x(), event.y());
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		preview.mouseReleased();
		rows.release();
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		return rows.drag(event.y()) || preview.mouseDragged(dx, dy) || super.mouseDragged(event, dx, dy);
	}

	@Override
	protected final void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		preview.extract(graphics, partialTick);
		int left = left();
		int rowWidth = rowWidth();
		int center = left + rowWidth / 2;
		graphics.centeredText(font, Theme.clip(font, title, rowWidth), center, TABS_HEIGHT + 6, Theme.TEXT);
		Component under = target.editable() ? subtitle : Component.translatable("orbit_cosmetic.particles.featured");
		graphics.centeredText(font, Theme.clip(font, under.copy().withStyle(ChatFormatting.GRAY), rowWidth), center, TABS_HEIGHT + 19, Theme.TEXT);
		graphics.enableScissor(left, rows.top(), left + rowWidth + 8, rows.bottom());
		for (int row : headings) {
			if (rows.shown(row)) {
				graphics.fill(left, rows.y(row) + 19, left + rowWidth, rows.y(row) + 20, Theme.BORDER);
			}
		}
		for (Line line : lines) {
			if (!rows.shown(line.row)) {
				continue;
			}
			int y = rows.y(line.row) + line.dy;
			if (line.centered) {
				graphics.centeredText(font, line.text, line.x, y, Theme.TEXT);
			} else {
				graphics.text(font, line.text, line.x, y, Theme.TEXT);
			}
		}
		graphics.disableScissor();
		rows.drawBar(graphics, left + rowWidth + 4, mouseX, mouseY);
	}
}
