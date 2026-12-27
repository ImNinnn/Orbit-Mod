package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.common.browser.WebAddress;
import net.minecraft.client.gui.screens.Screen;

import java.net.URI;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Where links open: the player's own browser, the in-game one, or asked each time. Every link the game opens comes by
 * here (LinkMixin), after Minecraft's own warning about chat links.
 */
public final class Links {
	/** Links to open in the game or to ask about, at the next tick: Minecraft first goes back to its screen after the warning. */
	private static final Queue<URI> WAITING = new ConcurrentLinkedQueue<>();
	/** Set while a link is meant for the player's own browser. */
	private static final ThreadLocal<Boolean> OUTSIDE = ThreadLocal.withInitial(() -> false);

	private Links() {
	}

	/** Opens a page in the player's own browser, whatever the setting says. */
	public static void openOutside(URI uri) {
		OUTSIDE.set(true);
		try {
			Compat.openUri(uri);
		} finally {
			OUTSIDE.set(false);
		}
	}

	/** Called before the game opens a link: true when Orbit takes care of it. */
	public static boolean take(URI uri) {
		if (OUTSIDE.get() || uri == null || !Chromium.isInstalled() || !WebAddress.isWeb(uri.toString()) || WebAddress.isSignIn(uri)
			|| OrbitClient.get() == null || OrbitClient.get().config().linkBrowser == ClientConfig.LinkBrowser.SYSTEM) {
			return false;
		}
		WAITING.add(uri);
		return true;
	}

	static void tick() {
		URI uri = WAITING.poll();
		if (uri == null) {
			return;
		}
		Screen screen = Compat.screen();
		if (OrbitClient.get().config().linkBrowser == ClientConfig.LinkBrowser.ASK) {
			Compat.setScreen(new LinkScreen(screen, uri));
		} else {
			Browser.openLink(screen, uri);
		}
	}
}
