package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.gui.ui.Widgets;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

/**
 * A player's own CurseForge API key, for the Content menu. Without one, CurseForge is reached through Orbit Cloud
 * (its key); with one, the game asks CurseForge directly. The key is shown as dots unless the field has focus.
 */
public final class CurseForgeKeyScreen extends OrbitScreen {
	private static final int WIDTH = 300;
	private @Nullable EditBox field;

	public CurseForgeKeyScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.settings.curseforge_key"), parent);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private int left() {
		return (width - WIDTH) / 2;
	}

	private int top() {
		return height / 2 - 60;
	}

	@Override
	public boolean isPrivate() {
		return true;
	}

	@Override
	protected void init() {
		int left = left();
		int y = top() + 50;
		field = new EditBox(font, left + 6, y + 3, WIDTH - 12, 10, title);
		field.setBordered(false);
		field.setMaxLength(200);
		field.setTextColor(Theme.TEXT);
		field.setHint(Component.translatable("orbit_cosmetic.settings.curseforge_key.hint").withStyle(ChatFormatting.DARK_GRAY));
		field.setValue(OrbitClient.get().config().curseForgeKey);
		addRenderableWidget(field);
		int third = (WIDTH - 8) / 3;
		addRenderableWidget(new FlatButton(left, y + 26, third, 18, Component.translatable("orbit_cosmetic.settings.curseforge_key.save"), "check", FlatButton.Style.PRIMARY,
			b -> save(field.getValue().trim())));
		addRenderableWidget(new FlatButton(left + third + 4, y + 26, third, 18, Component.translatable("orbit_cosmetic.settings.curseforge_key.clear"), null, FlatButton.Style.SECONDARY,
			b -> save("")));
		addRenderableWidget(new FlatButton(left + 2 * (third + 4), y + 26, third, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
	}

	private void save(String key) {
		OrbitClient.get().config().curseForgeKey = key;
		OrbitClient.get().config().save();
		onClose();
	}

	@Override
	protected void drawBackground(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.drawBackground(graphics, mouseX, mouseY, partialTick);
		int left = left();
		int top = top();
		Theme.panel(graphics, left - 10, top - 10, WIDTH + 20, 106, Theme.PANEL);
		graphics.text(font, title, left, top, Theme.TEXT, false);
		int y = top + 14;
		for (FormattedCharSequence line : font.split(Component.translatable("orbit_cosmetic.settings.curseforge_key.explain"), WIDTH)) {
			graphics.text(font, line, left, y, Theme.MUTED, false);
			y += 9;
		}
		Theme.panel(graphics, left, top + 48, WIDTH, 16, Theme.BACKGROUND);
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		// The key stays hidden while the field is not being edited (screenshots, streams).
		if (field != null && !field.isFocused() && !field.getValue().isEmpty()) {
			Widgets.setVisible(field, false);
			drawWidgets(graphics, mouseX, mouseY, partialTick);
			Widgets.setVisible(field, true);
			graphics.text(font, Component.literal("•".repeat(Math.min(field.getValue().length(), 40))), field.getX(), field.getY(), Theme.MUTED, false);
		} else {
			drawWidgets(graphics, mouseX, mouseY, partialTick);
		}
	}
}
