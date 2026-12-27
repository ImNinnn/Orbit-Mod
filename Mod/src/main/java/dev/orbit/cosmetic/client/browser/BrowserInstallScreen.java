package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.content.NeededMod;
import dev.orbit.cosmetic.client.gui.ui.OrbitScreen;
import dev.orbit.cosmetic.client.relaunch.Relaunch;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.Theme;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.net.URI;

/** The in-game browser without MCEF: what it is, and a button that installs it. */
final class BrowserInstallScreen extends OrbitScreen {
	private NeededMod.State shown = NeededMod.MCEF.state();

	BrowserInstallScreen(@Nullable Screen parent) {
		super(Component.translatable("orbit_cosmetic.browser.title"), parent);
	}

	@Override
	protected boolean isSmallWindow() {
		return true;
	}

	private Component text() {
		return Component.translatable(shown == NeededMod.State.INSTALLED ? "orbit_cosmetic.browser.installed" : "orbit_cosmetic.browser.needs");
	}

	@Override
	protected int[] panel() {
		int w = Math.min(width - 16, 300);
		int h = 28 + font.split(text(), w - 16).size() * 10 + 58;
		return new int[] {(width - w) / 2, (height - h) / 2, w, h};
	}

	@Override
	protected void init() {
		int[] p = panel();
		int half = (p[2] - 20) / 2;
		int y = p[1] + p[3] - 26;
		backButton(p[0] + p[2] - 22, p[1] + 6);
		NeededMod mcef = NeededMod.MCEF;
		shown = mcef.state();
		addRenderableWidget(new FlatButton(p[0] + 8, y, half, 18, Component.translatable("orbit_cosmetic.content.page"), "folder", FlatButton.Style.SECONDARY,
			b -> Compat.openUri(URI.create(mcef.page()))));
		if (shown == NeededMod.State.INSTALLED) {
			addRenderableWidget(new FlatButton(p[0] + 12 + half, y, half, 18,
				Component.translatable(Relaunch.available() ? "orbit_cosmetic.content.restart" : "orbit_cosmetic.content.quit"), "update", FlatButton.Style.PRIMARY, b -> {
					if (!Relaunch.restart()) {
						minecraft.stop();
					}
				}));
			return;
		}
		boolean installing = shown == NeededMod.State.INSTALLING;
		addRenderableWidget(new FlatButton(p[0] + 12 + half, y, half, 18,
			Component.translatable(installing ? "orbit_cosmetic.content.installing" : "orbit_cosmetic.browser.install"), "download", FlatButton.Style.PRIMARY, b -> {
				mcef.install();
				rebuildWidgets();
			})).active = !installing;
	}

	@Override
	public void tick() {
		if (shown != NeededMod.MCEF.state()) {
			rebuildWidgets();
		}
	}

	@Override
	protected void draw(OrbitGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int[] p = panel();
		Theme.panel(graphics, p[0], p[1], p[2], p[3]);
		graphics.fill(p[0], p[1], p[0] + 2, p[1] + p[3], Theme.RED);
		graphics.text(font, title, p[0] + 8, p[1] + 10, Theme.TEXT, false);
		int y = p[1] + 26;
		for (var line : font.split(text(), p[2] - 16)) {
			graphics.text(font, line, p[0] + 8, y, Theme.MUTED, false);
			y += 10;
		}
		String error = NeededMod.MCEF.error();
		if (shown == NeededMod.State.INSTALLING) {
			Theme.progressBar(graphics, p[0] + 8, y + 8, p[2] - 16, 8, NeededMod.MCEF.progress());
		} else if (error != null) {
			int errorY = y + 2;
			for (var line : font.split(Component.translatable("orbit_cosmetic.content.install_failed", NeededMod.MCEF.title(), error), p[2] - 16)) {
				graphics.text(font, line, p[0] + 8, errorY, Theme.YELLOW, false);
				errorY += 10;
			}
		}
		drawWidgets(graphics, mouseX, mouseY, partialTick);
	}
}
