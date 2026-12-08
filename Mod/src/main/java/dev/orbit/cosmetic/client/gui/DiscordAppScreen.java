package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.gui.ui.Widgets;
import dev.orbit.cosmetic.client.DiscordVoice;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gui.ui.FlatButton;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.common.discord.DiscordApp;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The player's own Discord application for the Discord component: how to make one, its ID and its secret. */
public final class DiscordAppScreen extends OrbitScreen {
	private static final String PORTAL = "https://discord.com/developers/applications";
	private static final int STEPS = 4;

	private EditBox id;
	private EditBox secret;
	private FlatButton save;
	private final List<FormattedCharSequence> lines = new ArrayList<>();

	public DiscordAppScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.discord_app.title"), parent);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	/** The secret is typed here. */
	@Override
	public boolean isPrivate() {
		return true;
	}

	private int panelW() {
		return Math.min(width - 16, 340);
	}

	@Override
	protected int[] panel() {
		int h = 24 + lines.size() * 10 + 4 + 36 * 2 + 24 * 2 + 6;
		return new int[] {(width - panelW()) / 2, Math.max(2, (height - h) / 2), panelW(), h};
	}

	private EditBox field(int y, String key, @Nullable EditBox before, String value, int length) {
		EditBox box = new EditBox(font, panel()[0] + 14, y, panelW() - 28, 10, Component.translatable(key));
		box.setBordered(false);
		box.setMaxLength(length);
		box.setTextColor(Theme.TEXT);
		box.setValue(before != null ? before.getValue() : value);
		return addRenderableWidget(box);
	}

	@Override
	protected void init() {
		lines.clear();
		for (int i = 0; i <= STEPS; i++) {
			Component text = i == 0 ? Component.translatable("orbit_cosmetic.discord_app.explain") : Component.translatable("orbit_cosmetic.discord_app.step" + i, DiscordApp.REDIRECT);
			lines.addAll(font.split(text.copy().withStyle(i == 0 ? ChatFormatting.GRAY : ChatFormatting.WHITE), panelW() - 20));
		}
		int[] panel = panel();
		DiscordApp app = DiscordVoice.ownApp();
		int y = panel[1] + 24 + lines.size() * 10 + 4;
		id = field(y + 15, "orbit_cosmetic.discord_app.id", id, app == null ? "" : app.id(), 24);
		secret = field(y + 36 + 15, "orbit_cosmetic.discord_app.secret", secret, app == null ? "" : app.secret(), 140);
		int x = panel[0] + 8;
		int half = (panelW() - 20) / 2;
		int by = y + 72 + 2;
		addRenderableWidget(new FlatButton(x, by, half, 18, Component.translatable("orbit_cosmetic.discord_app.portal"), "web", FlatButton.Style.SECONDARY,
			//? if >=1.20.2 {
			b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(this, java.net.URI.create(PORTAL), true)));
			//?} else {
			/*b -> net.minecraft.client.gui.screens.ConfirmLinkScreen.confirmLinkNow(PORTAL, this, true)));
			*///?}
		FlatButton orbit = addRenderableWidget(new FlatButton(x + half + 4, by, half, 18, Component.translatable("orbit_cosmetic.discord_app.orbit"), "orbit", FlatButton.Style.SECONDARY, b -> {
			DiscordVoice.useApp(null);
			onClose();
		}));
		orbit.active = app != null;
		addRenderableWidget(new FlatButton(x, by + 22, half, 18, CommonComponents.GUI_CANCEL, null, FlatButton.Style.SECONDARY, b -> onClose()));
		save = addRenderableWidget(new FlatButton(x + half + 4, by + 22, half, 18, Component.translatable("orbit_cosmetic.discord_app.save"), "discord", FlatButton.Style.PRIMARY, b -> {
			DiscordVoice.useApp(new DiscordApp(id.getValue().strip(), secret.getValue().strip()));
			onClose();
		}));
		setInitialFocus(id);
	}

	private boolean valid() {
		return DiscordApp.validId(id.getValue().strip()) && DiscordApp.validSecret(secret.getValue().strip());
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] panel = panel();
		Theme.panel(graphics, panel[0], panel[1], panel[2], panel[3]);
		graphics.fill(panel[0], panel[1], panel[0] + 2, panel[1] + panel[3], Theme.RED);
		graphics.text(font, title, panel[0] + 8, panel[1] + 8, Theme.TEXT, false);
		int y = panel[1] + 24;
		for (FormattedCharSequence line : lines) {
			graphics.text(font, line, panel[0] + 10, y, Theme.TEXT, false);
			y += 10;
		}
		for (EditBox box : new EditBox[] {id, secret}) {
			graphics.text(font, box.getMessage(), box.getX() - 4, box.getY() - 14, Theme.MUTED, false);
			graphics.fill(box.getX() - 4, box.getY() - 4, box.getX() + box.getWidth() + 4, box.getY() + 14, Theme.PANEL_2);
			graphics.outline(box.getX() - 4, box.getY() - 4, box.getWidth() + 8, 18, box.isFocused() ? Theme.BORDER_LIGHT : Theme.BORDER);
		}
		save.active = valid();
		// The secret stays hidden while it is not being edited (screenshots, streams).
		boolean hide = !secret.isFocused() && !secret.getValue().isEmpty();
		Widgets.setVisible(secret, !hide);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
		Widgets.setVisible(secret, true);
		if (hide) {
			graphics.text(font, Component.literal("•".repeat(Math.min(secret.getValue().length(), 32))), secret.getX(), secret.getY(), Theme.MUTED, false);
		}
	}
}
