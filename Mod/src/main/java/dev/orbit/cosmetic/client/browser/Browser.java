package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.common.browser.Bookmark;
import dev.orbit.cosmetic.common.browser.WebAddress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * The in-game browser's tabs. They stay open while the browser's screen is closed (a video goes on playing) and until
 * the game closes. Chromium itself only starts when the first page is opened.
 */
public final class Browser {
	/** Each page takes a good deal of memory. */
	public static final int MAX_TABS = 12;
	public static final int MAX_BOOKMARKS = 60;

	/** A tab: a page, one waiting for Chromium to start, or the start page (neither). */
	public static final class Tab {
		@Nullable WebPage page;
		@Nullable String waiting;

		public String address() {
			return page != null ? page.address() : waiting != null ? waiting : "";
		}

		public String title() {
			return page != null && !page.title().isBlank() ? page.title() : WebAddress.site(address());
		}
	}

	private static final List<Tab> TABS = new ArrayList<>();
	private static int selected;
	private static int pageWidth = 1280;
	private static int pageHeight = 720;
	/** When the volume last changed, until it is saved (0). */
	private static long volumeChanged;
	/** Pages opened by pages, to add at the next tick (Chromium tells of them on its own thread). */
	private static final java.util.Queue<String> ASKED = new java.util.concurrent.ConcurrentLinkedQueue<>();

	private Browser() {
	}

	/** Opens the browser, or the window that installs what it needs. */
	public static void open(@Nullable Screen parent) {
		Compat.setScreen(Chromium.isInstalled() ? new BrowserScreen(parent) : new BrowserInstallScreen(parent));
	}

	/** Opens a link in a new tab and shows it. */
	static void openLink(@Nullable Screen parent, URI uri) {
		if (tab().page != null || tab().waiting != null) {
			newTab();
		}
		go(uri.toString());
		if (!(parent instanceof BrowserScreen)) {
			Compat.setScreen(new BrowserScreen(parent));
		}
	}

	static List<Tab> tabs() {
		if (TABS.isEmpty()) {
			TABS.add(new Tab());
		}
		return TABS;
	}

	static int selected() {
		return selected;
	}

	static Tab tab() {
		List<Tab> tabs = tabs();
		selected = Math.max(0, Math.min(selected, tabs.size() - 1));
		return tabs.get(selected);
	}

	static void select(int tab) {
		selected = Math.floorMod(tab, tabs().size());
	}

	/** A new tab after the others, on the start page; at the limit the one shown is used. */
	static void newTab() {
		if (tabs().size() < MAX_TABS) {
			TABS.add(new Tab());
			selected = TABS.size() - 1;
		}
	}

	static void closeTab(int index) {
		if (index < 0 || index >= tabs().size()) {
			return;
		}
		Tab tab = TABS.remove(index);
		if (tab.page != null) {
			tab.page.close();
		}
		if (index < selected) {
			selected--;
		}
		tab();
	}

	/** Opens an address in the tab shown. */
	static void go(String address) {
		if (!WebAddress.isWeb(address)) {
			return;
		}
		Tab tab = tab();
		if (tab.page != null) {
			tab.page.open(address);
		} else {
			tab.waiting = address;
			Chromium.start();
		}
	}

	/** The size pages are shown in, in pixels of the window. */
	static void size(int width, int height) {
		pageWidth = Math.max(1, width);
		pageHeight = Math.max(1, height);
	}

	/** A page asked for another one to be opened (a link to a new tab, a popup). */
	static void asked(String address) {
		if (WebAddress.isWeb(address) && ASKED.size() < 3) {
			ASKED.add(address);
		}
	}

	public static void tick() {
		Links.tick();
		if (volumeChanged != 0 && System.currentTimeMillis() - volumeChanged > 1000) {
			volumeChanged = 0;
			OrbitClient.get().config().save();
		}
		String asked = ASKED.poll();
		if (asked != null && TABS.size() < MAX_TABS) {
			newTab();
			go(asked);
		}
		if (TABS.isEmpty() || !Chromium.isReady()) {
			return;
		}
		boolean open = Compat.screen() instanceof BrowserScreen;
		boolean onHud = !open && BrowserWindow.isShown();
		float heard = heard();
		Tab shown = tab();
		for (Tab tab : TABS) {
			if (tab.waiting != null) {
				tab.page = Chromium.open(tab.waiting, pageWidth, pageHeight);
				tab.waiting = null;
			}
			if (tab.page != null) {
				tab.page.setFrameRate(tab != shown ? 1 : open ? 60 : onHud ? 30 : 1);
				tab.page.watchMedia(onHud && tab == shown);
				tab.page.setVolume(heard);
			}
		}
	}

	// ---------------------------------------------------------------- volume

	/** Whether there is a browser to hear: its volume is only offered then. */
	public static boolean isInstalled() {
		return Chromium.isInstalled();
	}

	/** The browser's volume, 0 to 1: the slider in the sound settings and on the HUD. */
	public static float volume() {
		return OrbitClient.get().config().browserVolume;
	}

	/** Sets it at once; saved a moment later, once it no longer changes (a slider being dragged). */
	public static void setVolume(float volume) {
		OrbitClient.get().config().browserVolume = Math.max(0, Math.min(1, volume));
		volumeChanged = System.currentTimeMillis();
	}

	/** What pages play at: as Minecraft's own sounds, under its master volume. */
	static float heard() {
		return volume() * Minecraft.getInstance().options.getSoundSourceOptionInstance(SoundSource.MASTER).get().floatValue();
	}

	// ---------------------------------------------------------------- bookmarks

	static List<Bookmark> bookmarks() {
		return OrbitClient.get().config().bookmarks;
	}

	static boolean isBookmarked(String address) {
		return bookmarks().stream().anyMatch(bookmark -> bookmark.url.equals(address));
	}

	/** Adds the page to the start page, or takes it off. */
	static void toggleBookmark(String title, String address) {
		if (!bookmarks().removeIf(bookmark -> bookmark.url.equals(address)) && WebAddress.isWeb(address) && bookmarks().size() < MAX_BOOKMARKS) {
			bookmarks().add(new Bookmark(title.length() > 80 ? title.substring(0, 80) : title, address));
		}
		OrbitClient.get().config().save();
	}
}
