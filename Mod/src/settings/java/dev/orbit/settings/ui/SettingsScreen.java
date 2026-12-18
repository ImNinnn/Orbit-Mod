package dev.orbit.settings.ui;

import dev.orbit.settings.api.ModSettings;
import dev.orbit.settings.api.OrbitSettings;
import dev.orbit.settings.api.Page;
import dev.orbit.settings.api.Style;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.impl.UiCompat;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * A mod's settings (see {@link OrbitSettings}), in its style: its categories in the sidebar, the rows of the one shown
 * on the right. The header names the mod; when other mods have settings here too, it opens a list of them to switch
 * to. A sub-page ({@link Page#page}) is a screen of its own, without the sidebar.
 */
public class SettingsScreen extends OrbitPanelScreen {
	private static final int HEADER = 22;
	private static final int ROW_GAP = 4;
	private static final int MOD_ROW = 16;

	private final ModSettings mod;
	/** A sub-page's own rows (null for the mod's categories). */
	private final @Nullable Consumer<Page> subPage;
	private final List<SettingRow> rows = new ArrayList<>();
	private double scroll;
	private final SmoothScroll smooth = smoothScroll(() -> scroll, v -> scroll = v);
	/** The rows fade in one after another, as the screen opens and each time another category shows. */
	private final Reveal reveal = new Reveal();
	private int contentHeight;
	private @Nullable SettingRow dragging;
	private @Nullable SettingRow listening;
	private SettingRow.@Nullable TextSetting editing;
	private @Nullable EditBox editor;
	private boolean modsOpen;

	private int panelX;
	private int panelY;
	private int panelW;
	private int panelH;
	private int sideW;
	private int contentX;
	private int contentY;
	private int contentW;
	private int contentH;

	public SettingsScreen(ModSettings mod, @Nullable Screen parent) {
		this(mod, mod.name(), parent, null);
	}

	private SettingsScreen(ModSettings mod, Component title, @Nullable Screen parent, @Nullable Consumer<Page> subPage) {
		super(title, parent);
		this.mod = mod;
		this.subPage = subPage;
	}

	public ModSettings mod() {
		return mod;
	}

	public Font font() {
		return font;
	}

	@Override
	protected Style style() {
		return mod.style();
	}

	/** The sliders' colour: Orbit's are blue, other mods' in their accent. */
	int sliderColor() {
		return mod.style() == Style.ORBIT ? Theme.BLUE : Theme.accent();
	}

	@Override
	protected void init() {
		stopEditing(true);
		listening = null;
		panelW = Math.min(width - 40, 520);
		panelH = Math.min(height - 16, 320);
		panelX = Math.max(30, (width - panelW) / 2);
		panelW = Math.min(panelW, width - panelX - 8);
		panelY = (height - panelH) / 2;
		sideW = subPage != null ? 0 : Math.max(96, Math.min(130, panelW / 4));
		contentX = panelX + sideW + 8;
		contentY = panelY + HEADER + 6;
		contentW = panelW - sideW - 20;
		contentH = panelH - HEADER - 12;
		backButton(panelX - 22, panelY);
		List<ModSettings.Link> links = mod.links();
		for (int i = 0; i < links.size(); i++) {
			ModSettings.Link link = links.get(i);
			FlatButton button = addRenderableWidget(FlatButton.icon(panelX + panelW - 22 - i * 20, panelY + 3, 16, link.icon(), link.label(), FlatButton.Style.GHOST,
				//? if >=1.20.2 {
				b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(link.url()), true)));
				//?} else {
				/*b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(link.url(), this, true)));
				*///?}
			button.setTooltip(Tooltip.create(link.label()));
		}
		if (subPage == null) {
			ModSettings.Category shown = mod.shownCategory();
			int y = panelY + HEADER + 4;
			for (ModSettings.Category entry : mod.categories()) {
				addRenderableWidget(new FlatButton(panelX + 4, y, sideW - 8, 16, entry.label(), null, FlatButton.Style.GHOST, b -> {
					if (mod.shownCategory() != entry) {
						reveal.restart();
					}
					mod.show(entry);
					scroll = 0;
					rebuildWidgets();
				}).alignLeft()).setSelected(entry == shown);
				y += 17;
			}
		}
		buildRows();
	}

	private void buildRows() {
		rows.clear();
		Page page = new Page(mod, this);
		if (subPage != null) {
			subPage.accept(page);
		} else {
			ModSettings.Category shown = mod.shownCategory();
			if (shown != null) {
				shown.build().accept(page);
			}
		}
		rows.addAll(page.rows());
		contentHeight = 0;
		for (SettingRow row : rows) {
			contentHeight += row.height(this, contentW) + ROW_GAP;
		}
	}

	// ---------------------------------------------------------------- what rows ask of the screen

	/** A setting changed: the mod saves. */
	public void changed() {
		mod.save();
	}

	/** Listens for a key for this row (null: stops). */
	public void listen(@Nullable SettingRow row) {
		stopEditing(true);
		listening = row;
	}

	public boolean listening(SettingRow row) {
		return listening == row;
	}

	/** Starts typing into a text setting. */
	void edit(SettingRow.TextSetting row) {
		stopEditing(true);
		listening = null;
		editing = row;
		editor = new EditBox(font, 0, 0, 114, 10, row.title);
		editor.setBordered(false);
		editor.setMaxLength(256);
		editor.setTextColor(Theme.TEXT);
		editor.setValue(row.value.get());
		addRenderableWidget(editor);
		setFocused(editor);
		// Its place comes from the row as it draws (before the widgets), but it takes keys at once.
		Widgets.setVisible(editor, true);
	}

	boolean editing(SettingRow row) {
		return editing == row;
	}

	/** Where the field goes this frame (the row draws before the widgets, so the field shows over it). */
	void placeEditor(int x, int y, int width) {
		if (editor != null) {
			editor.setX(x);
			editor.setY(y);
			editor.setWidth(width);
			Widgets.setVisible(editor, y >= contentY && y + 10 <= contentY + contentH);
		}
	}

	/** Ends typing, keeping what was typed or not. */
	private void stopEditing(boolean keep) {
		if (editing != null && editor != null) {
			if (keep && !editor.getValue().equals(editing.value.get())) {
				editing.setter.accept(editor.getValue());
				changed();
			}
			removeWidget(editor);
		}
		editing = null;
		editor = null;
	}

	/** Opens the colour picker for a colour setting, in this screen's style. */
	void pickColor(Component title, int color, IntConsumer picked) {
		stopEditing(true);
		UiCompat.setScreen(new ColorPickScreen(title, mod.style(), color, picked, this));
	}

	/** Opens a sub-page's settings. */
	void openSubPage(Component title, Consumer<Page> build) {
		stopEditing(true);
		UiCompat.setScreen(new SettingsScreen(mod, title, this, build));
	}

	// ---------------------------------------------------------------- input

	@Override
	public void onClose() {
		stopEditing(true);
		changed();
		super.onClose();
	}

	@Override
	public boolean keyPressed(OrbitKey key) {
		if (listening != null) {
			return listening.keyPressed(this, key);
		}
		int code = key.key();
		if (editing != null && (code == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || code == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER || code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE)) {
			stopEditing(code != com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE);
			return true;
		}
		if (modsOpen && code == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
			modsOpen = false;
			return true;
		}
		return super.keyPressed(key);
	}

	@Override
	public boolean mouseClicked(OrbitClick event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		if (modsOpen) {
			// The list of mods takes the click (outside it, the click only closes it).
			List<ModSettings> mods = OrbitSettings.mods();
			int[] list = modList(mods.size());
			modsOpen = false;
			if (Theme.inside(mx, my, list[0], list[1], list[2], list[3])) {
				ModSettings picked = mods.get(Math.min(mods.size() - 1, (int) (my - list[1] - 2) / MOD_ROW));
				if (picked != mod) {
					// Its background (another colour, a grid or Minecraft's own) fades in over this one's.
					fadeBackgroundIntoNext();
					UiCompat.setScreen(picked.screen(parent));
				}
			}
			return true;
		}
		if (subPage == null && OrbitSettings.mods().size() > 1 && Theme.inside(mx, my, panelX + 1, panelY + 1, sideW - 2, HEADER - 1)) {
			stopEditing(true);
			listening = null;
			modsOpen = true;
			return true;
		}
		if (editor != null && !Theme.inside(mx, my, editor.getX() - 5, editor.getY() - 4, editor.getWidth() + 8, 16)) {
			stopEditing(true);
		}
		if (listening != null) {
			// A click anywhere else stops listening.
			listening = null;
		}
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		if (!Theme.inside(mx, my, contentX, contentY, contentW, contentH)) {
			return false;
		}
		int y = contentY - (int) scroll;
		for (SettingRow row : rows) {
			int height = row.height(this, contentW);
			if (my >= y && my < y + height) {
				if (row.clickReset(mx, my, contentX, y, contentW, height)) {
					// Its reset button: the default is back.
					dragging = null;
					changed();
					return true;
				}
				row.click(this, mx, my, contentX, y, contentW, height);
				dragging = row.draggable() ? row : null;
				return true;
			}
			y += height + ROW_GAP;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(OrbitClick event, double dx, double dy) {
		if (dragging != null) {
			dragging.drag(this, event.x(), contentX, contentW);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	@Override
	public boolean mouseReleased(OrbitClick event) {
		dragging = null;
		return super.mouseReleased(event);
	}

	/** The wheel over a row's slider moves it a step. */
	@Override
	protected boolean adjustByWheel(double mouseX, double mouseY, double amount) {
		if (modsOpen || !Theme.inside(mouseX, mouseY, contentX, contentY, contentW, contentH)) {
			return super.adjustByWheel(mouseX, mouseY, amount);
		}
		int y = contentY - (int) scroll;
		for (SettingRow row : rows) {
			int height = row.height(this, contentW);
			if (mouseY >= y && mouseY < y + height) {
				return row.wheel(this, mouseX, contentX, contentW, amount);
			}
			y += height + ROW_GAP;
		}
		return false;
	}

	@Override
	public boolean wheelScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!modsOpen) {
			smooth.by(-scrollY * 24, contentHeight - contentH);
		}
		return true;
	}

	// ---------------------------------------------------------------- drawing

	/** The list of mods under the header: x, y, width, height. */
	private int[] modList(int count) {
		int w = Math.max(sideW, 140);
		return new int[] {panelX, panelY + HEADER, w, count * MOD_ROW + 4};
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		if (sideW > 0) {
			Theme.panel(graphics, panelX, panelY, sideW, panelH, Theme.PANEL);
		}
		Theme.panel(graphics, panelX + Math.max(0, sideW - 1), panelY, panelW - Math.max(0, sideW - 1), panelH, Theme.BACKGROUND);
		graphics.fill(panelX + 1, panelY + 1, panelX + panelW - 1, panelY + HEADER, Theme.PANEL_2);
		graphics.fill(panelX + 1, panelY + HEADER, panelX + panelW - 1, panelY + HEADER + 1, Theme.BORDER);
		if (subPage != null) {
			graphics.text(font, Theme.clip(font, title, panelW - 16), panelX + 8, panelY + 7, Theme.TEXT, false);
			return;
		}
		// The mod's name; with other mods here too, it opens the list of them.
		boolean several = OrbitSettings.mods().size() > 1;
		boolean hot = several && (modsOpen || Theme.inside(mouseX, mouseY, panelX + 1, panelY + 1, sideW - 2, HEADER - 1));
		if (hot) {
			graphics.fill(panelX + 1, panelY + 1, panelX + sideW - 1, panelY + HEADER, Theme.PANEL_HOVER);
		}
		graphics.text(font, Theme.clip(font, mod.name(), sideW - (several ? 26 : 14)), panelX + 8, panelY + 7, Theme.TEXT, false);
		if (several) {
			Theme.icon(graphics, modsOpen ? "chevron_up" : "chevron_down", panelX + sideW - 15, panelY + 7, hot ? Theme.TEXT : Theme.MUTED);
		}
		ModSettings.Category shown = mod.shownCategory();
		if (shown != null) {
			graphics.text(font, shown.label(), contentX, panelY + 7, Theme.MUTED, false);
		}
		if (mod.footer() != null) {
			graphics.text(font, Theme.clip(font, mod.footer().get(), sideW - 12), panelX + 8, panelY + panelH - 12, Theme.FAINT, false);
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		if (editor != null) {
			Widgets.setVisible(editor, false);
		}
		// The rows first: a text setting's field is a widget, drawn over its row.
		graphics.enableScissor(contentX, contentY, contentX + contentW, contentY + contentH);
		int y = contentY - (int) scroll;
		reveal.begin();
		for (SettingRow row : rows) {
			int height = row.height(this, contentW);
			if (y + height >= contentY && y <= contentY + contentH) {
				float was = reveal.item();
				try {
					row.draw(this, graphics, contentX, y, contentW, height, modsOpen ? -1 : mouseX, modsOpen ? -1 : mouseY);
				} finally {
					reveal.done(was);
				}
			}
			y += height + ROW_GAP;
		}
		graphics.disableScissor();
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		if (modsOpen) {
			drawMods(graphics, mouseX, mouseY);
		}
	}

	/** The list of mods with settings here, each with a dot in its accent colour. */
	private void drawMods(OrbitGraphics graphics, int mouseX, int mouseY) {
		List<ModSettings> mods = OrbitSettings.mods();
		int[] list = modList(mods.size());
		graphics.layer();
		Theme.panel(graphics, list[0], list[1], list[2], list[3], Theme.PANEL_2);
		for (int i = 0; i < mods.size(); i++) {
			ModSettings each = mods.get(i);
			int ry = list[1] + 2 + i * MOD_ROW;
			boolean hot = Theme.inside(mouseX, mouseY, list[0] + 2, ry, list[2] - 4, MOD_ROW);
			if (hot || each == mod) {
				graphics.fill(list[0] + 2, ry, list[0] + list[2] - 2, ry + MOD_ROW, hot ? Theme.PANEL_HOVER : Theme.PANEL);
			}
			graphics.fill(list[0] + 7, ry + 5, list[0] + 13, ry + 11, each.style().accent());
			graphics.text(font, Theme.clip(font, each.name(), list[2] - 26), list[0] + 18, ry + 4, each == mod ? Theme.TEXT : Theme.MUTED, false);
		}
	}
}
