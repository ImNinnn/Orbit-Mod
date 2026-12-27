package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.common.browser.WebAddress;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Hotspot;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.net.URI;

/** Asks where a link opens: in the game or in the player's own browser (and whether to ask again). */
final class LinkScreen extends OrbitScreen {
	private static final int H = 92;

	private final URI uri;
	private boolean remember;
	private Hotspot check;

	LinkScreen(@Nullable Screen parent, URI uri) {
		super(Component.translatable("orbit_cosmetic.link.title", WebAddress.site(uri.toString())), parent);
		this.uri = uri;
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 16, 280);
		return new int[] {(width - w) / 2, (height - H) / 2, w, H};
	}

	@Override
	protected void init() {
		int[] p = panel();
		int half = (p[2] - 20) / 2;
		backButton(p[0] + p[2] - 22, p[1] + 6);
		check = addRenderableWidget(new Hotspot(Component.translatable("orbit_cosmetic.link.remember"), spot -> remember = !remember));
		check.place(p[0] + 8, p[1] + 44, p[2] - 16, 12);
		addRenderableWidget(new FlatButton(p[0] + 8, p[1] + H - 26, half, 18, Component.translatable("orbit_cosmetic.link.system"), "popout", FlatButton.Style.SECONDARY, b -> {
			remember(ClientConfig.LinkBrowser.SYSTEM);
			onClose();
			Links.openOutside(uri);
		}));
		addRenderableWidget(new FlatButton(p[0] + 12 + half, p[1] + H - 26, half, 18, Component.translatable("orbit_cosmetic.link.in_game"), "web", FlatButton.Style.PRIMARY, b -> {
			remember(ClientConfig.LinkBrowser.IN_GAME);
			Compat.setScreen(parent);
			Browser.openLink(parent, uri);
		}));
	}

	private void remember(ClientConfig.LinkBrowser choice) {
		if (remember) {
			orbit().config().linkBrowser = choice;
			orbit().config().save();
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] p = panel();
		Theme.panel(graphics, p[0], p[1], p[2], p[3]);
		graphics.fill(p[0], p[1], p[0] + 2, p[1] + p[3], Theme.RED);
		graphics.text(font, Theme.clip(font, title, p[2] - 36), p[0] + 8, p[1] + 10, Theme.TEXT, false);
		graphics.text(font, Theme.clip(font, Component.literal(uri.toString()), p[2] - 16), p[0] + 8, p[1] + 26, Theme.MUTED, false);
		Theme.checkbox(graphics, p[0] + 8, p[1] + 45, remember, check.isMouseOver(mouseX, mouseY));
		graphics.text(font, Theme.clip(font, Component.translatable("orbit_cosmetic.link.remember"), p[2] - 34), p[0] + 22, p[1] + 46, Theme.MUTED, false);
		check.drawFocus(graphics);
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
