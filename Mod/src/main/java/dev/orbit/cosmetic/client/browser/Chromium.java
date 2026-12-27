package dev.orbit.cosmetic.client.browser;

import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.common.browser.WebAddress;
import net.minecraft.network.chat.Component;
//? if fabric && >=1.21.10 {
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.input.OrbitChar;
import dev.orbit.settings.input.OrbitClick;
import dev.orbit.settings.input.OrbitKey;
import net.dimaskama.mcef.api.MCEFApi;
import net.dimaskama.mcef.api.MCEFBrowser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.resources.Identifier;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefFrame;
import org.cef.callback.CefBeforeDownloadCallback;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefDownloadItem;
import org.cef.callback.CefJSDialogCallback;
import org.cef.callback.CefMenuModel;
import org.cef.handler.CefAppHandlerAdapter;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefDownloadHandlerAdapter;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefRequestHandler;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.network.CefRequest;
//?}
import org.jspecify.annotations.Nullable;

/**
 * Chromium, which draws the in-game browser's pages: it comes with MCEF Modern, a separate mod the player installs
 * (Fabric, Minecraft 1.21.10 and later). MCEF downloads Chromium itself the first time it starts.
 * <p>
 * Every use of MCEF's classes is in {@link Calls} and what is in it, which only load when MCEF is installed.
 */
public final class Chromium {
	//? if fabric && >=1.21.10 {
	/** Whether there is an MCEF for this Minecraft version and loader: without one the browser is not offered at all. */
	public static final boolean SUPPORTED = true;
	//?} else {
	/*public static final boolean SUPPORTED = false;
	*///?}

	private static @Nullable Boolean installed;
	private static boolean broken;

	private Chromium() {
	}

	public static boolean isInstalled() {
		if (installed == null) {
			installed = SUPPORTED && OrbitPlatform.isModLoaded("mcef-modern");
		}
		return installed;
	}

	/** Starts it, when it is not started yet (the game goes on meanwhile). */
	static void start() {
		//? if fabric && >=1.21.10 {
		if (isInstalled() && !broken) {
			try {
				Calls.start();
			} catch (LinkageError e) {
				// An MCEF that is not the one Orbit knows: the browser says it could not start, the game goes on.
				broken = true;
				OrbitClient.LOGGER.warn("Browser: this version of MCEF does not work with Orbit", e);
			}
		}
		//?}
	}

	static boolean isReady() {
		//? if fabric && >=1.21.10 {
		return isInstalled() && !broken && Calls.ready();
		//?} else {
		/*return false;
		*///?}
	}

	static boolean hasFailed() {
		//? if fabric && >=1.21.10 {
		return broken || isInstalled() && Calls.failed();
		//?} else {
		/*return false;
		*///?}
	}

	/** How far the first start's download is, 0 to 1, or -1 when it is not downloading. */
	static float downloading() {
		//? if fabric && >=1.21.10 {
		return isInstalled() && !broken ? Calls.downloading() : -1;
		//?} else {
		/*return -1;
		*///?}
	}

	/** Opens a page; only when {@link #isReady}. */
	static @Nullable WebPage open(String address, int width, int height) {
		//? if fabric && >=1.21.10 {
		return Calls.open(address, width, height);
		//?} else {
		/*return null;
		*///?}
	}

	//? if fabric && >=1.21.10 {
	private static final class Calls {
		private static final java.util.Map<CefBrowser, Page> PAGES = new java.util.concurrent.ConcurrentHashMap<>();
		private static MCEFApi.@Nullable Initialization starting;
		private static @Nullable CefClient listened;

		/** What {@link #NEW_TABS} puts before an address: made up anew each time, so that no page's own messages are taken for it. */
		private static final String NEW_TAB = "orbit-new-tab-" + java.util.UUID.randomUUID() + ":";
		/**
		 * Chromium cancels every window a page wants to open when it is drawn in a game, without telling anyone. So this
		 * runs in each page: links that would open a window (and Ctrl or middle clicks) and window.open tell Orbit the
		 * address through the page's console instead.
		 */
		private static final String NEW_TABS = """
			(() => {
				const say = console.debug.bind(console);
				const tell = address => {
					try {
						say('%s' + new URL(address, document.baseURI).href);
					} catch (e) {
					}
				};
				const elsewhere = target => {
					target = (target || document.querySelector('base[target]')?.target || '').toLowerCase();
					if (!target || target === '_self' || target === '_parent' || target === '_top') {
						return false;
					}
					try {
						return !window.top.frames[target];
					} catch (e) {
						return true;
					}
				};
				window.open = (address, target) => {
					if (address && target && !elsewhere(target)) {
						location.href = address;
						return window;
					}
					if (address && navigator.userActivation.isActive) {
						tell(address);
					}
					return null;
				};
				const clicked = event => {
					if (event.defaultPrevented || event.button > 1) {
						return;
					}
					const link = event.composedPath().find(part => part.href && (part.tagName === 'A' || part.tagName === 'AREA'));
					if (link && (event.button === 1 || event.ctrlKey || event.metaKey || elsewhere(link.target))) {
						event.preventDefault();
						tell(link.href);
					}
				};
				window.addEventListener('click', clicked);
				window.addEventListener('auxclick', clicked);
			})();
			""".formatted(NEW_TAB);

		static void start() {
			if (starting != null) {
				return;
			}
			try {
				keepSitesApart();
			} catch (IllegalStateException e) {
				// Another mod started Chromium already, the way MCEF does by itself.
				OrbitClient.LOGGER.warn("Browser: Chromium was started by another mod, without the protection between sites");
				Notifications.warning(Component.translatable("orbit_cosmetic.browser.shared"), Component.translatable("orbit_cosmetic.browser.shared.text"));
			}
			starting = MCEFApi.initialize();
		}

		/**
		 * MCEF asks Chromium to start with "--disable-web-security": any page could then read any other site, signed in
		 * as the player. Chromium's switches go through its app handler, and one set before it starts is kept, so this
		 * one leaves that switch out.
		 */
		private static void keepSitesApart() {
			CefApp.addAppHandler(new CefAppHandlerAdapter(new String[0]) {
			});
		}

		static boolean ready() {
			return starting != null && starting.getFuture().isDone() && !starting.getFuture().isCompletedExceptionally();
		}

		static boolean failed() {
			return starting != null && starting.getFuture().isCompletedExceptionally();
		}

		static float downloading() {
			return starting != null && starting.getStage() == MCEFApi.Initialization.Stage.DOWNLOADING ? Math.max(0, starting.getPercentage() / 100) : -1;
		}

		static WebPage open(String address, int width, int height) {
			MCEFBrowser browser = MCEFApi.getInstance().createBrowser(address, false);
			Page page = new Page(browser, address);
			PAGES.put(browser.getCefBrowser(), page);
			page.resize(width, height);
			CefClient client = browser.getCefBrowser().getClient();
			if (client != listened) {
				listened = client;
				listen(client);
			}
			return page;
		}

		/**
		 * What pages tell and ask. Other mods' browsers share the client: what is not about one of Orbit's pages is
		 * answered as if nobody listened. All of this comes on Chromium's own thread.
		 */
		private static void listen(CefClient client) {
			client.addDisplayHandler(new CefDisplayHandlerAdapter() {
				@Override
				public void onAddressChange(CefBrowser browser, CefFrame frame, String url) {
					Page page = PAGES.get(browser);
					if (page != null && frame != null && frame.isMain()) {
						page.address = url;
					}
				}

				@Override
				public void onTitleChange(CefBrowser browser, String title) {
					Page page = PAGES.get(browser);
					if (page != null) {
						page.title = title == null ? "" : title;
					}
				}

				@Override
				public void onFullscreenModeChange(CefBrowser browser, boolean fullscreen) {
					Page page = PAGES.get(browser);
					if (page != null) {
						page.fullscreen = fullscreen;
					}
				}

				@Override
				public boolean onConsoleMessage(CefBrowser browser, CefSettings.LogSeverity severity, String message, String source, int line) {
					Page page = PAGES.get(browser);
					if (page == null || message == null || !message.startsWith(NEW_TAB)) {
						return false;
					}
					// One tab for each click or key press at most: a page cannot open them on its own.
					if (page.takePress()) {
						Browser.asked(message.substring(NEW_TAB.length()));
					}
					return true;
				}
			});
			client.addLoadHandler(new CefLoadHandlerAdapter() {
				@Override
				public void onLoadingStateChange(CefBrowser browser, boolean loading, boolean back, boolean forward) {
					Page page = PAGES.get(browser);
					if (page != null) {
						page.loading = loading;
						page.canGoBack = back;
						page.canGoForward = forward;
					}
				}

				@Override
				public void onLoadStart(CefBrowser browser, CefFrame frame, CefRequest.TransitionType type) {
					Page page = PAGES.get(browser);
					if (page != null && frame != null) {
						if (frame.isMain()) {
							page.error = null;
						}
						frame.executeJavaScript(NEW_TABS, "", 0);
					}
				}

				@Override
				public void onLoadError(CefBrowser browser, CefFrame frame, CefLoadHandler.ErrorCode code, String text, String url) {
					Page page = PAGES.get(browser);
					// (Aborted: another page was opened meanwhile, or it became a download.)
					if (page != null && frame != null && frame.isMain() && code != CefLoadHandler.ErrorCode.ERR_ABORTED) {
						page.failedAddress = url;
						page.error = text == null || text.isBlank() ? String.valueOf(code) : text;
					}
				}
			});
			client.addRequestHandler(new CefRequestHandlerAdapter() {
				@Override
				public boolean onBeforeBrowse(CefBrowser browser, CefFrame frame, CefRequest request, boolean gesture, boolean redirect) {
					// Web pages only: no files, and no links that start programs ("steam:"). Frames inside a page also use
					// about:, data: and blob:, which are part of it.
					String url = request.getURL();
					return PAGES.containsKey(browser) && !WebAddress.isWeb(url) && !(url.startsWith("about:") || url.startsWith("blob:") || url.startsWith("data:"));
				}

				@Override
				public boolean onOpenURLFromTab(CefBrowser browser, CefFrame frame, String url, boolean gesture) {
					if (!PAGES.containsKey(browser)) {
						return false;
					}
					Browser.asked(url);
					return true;
				}

				@Override
				public void onRenderProcessTerminated(CefBrowser browser, CefRequestHandler.TerminationStatus status, int code, String text) {
					Page page = PAGES.get(browser);
					if (page != null) {
						page.failedAddress = page.address;
						page.error = Component.translatable("orbit_cosmetic.browser.crashed").getString();
					}
				}
			});
			// Chromium's own windows (menus, questions, file pickers) would open outside the game: none are shown.
			client.addContextMenuHandler(new CefContextMenuHandlerAdapter() {
				@Override
				public void onBeforeContextMenu(CefBrowser browser, CefFrame frame, CefContextMenuParams params, CefMenuModel menu) {
					if (PAGES.containsKey(browser)) {
						menu.clear();
					}
				}
			});
			client.addJSDialogHandler(new CefJSDialogHandlerAdapter() {
				@Override
				public boolean onJSDialog(CefBrowser browser, String origin, JSDialogType type, String message, String prompt, CefJSDialogCallback callback, BoolRef suppress) {
					if (PAGES.containsKey(browser)) {
						suppress.set(true);
					}
					return false;
				}

				@Override
				public boolean onBeforeUnloadDialog(CefBrowser browser, String message, boolean reload, CefJSDialogCallback callback) {
					if (!PAGES.containsKey(browser)) {
						return false;
					}
					callback.Continue(true, "");
					return true;
				}
			});
			client.addDialogHandler((browser, mode, title, path, filters, extensions, descriptions, callback) -> {
				if (!PAGES.containsKey(browser)) {
					return false;
				}
				callback.Cancel();
				unsupported("orbit_cosmetic.browser.no_uploads");
				return true;
			});
			client.addDownloadHandler(new CefDownloadHandlerAdapter() {
				@Override
				public boolean onBeforeDownload(CefBrowser browser, CefDownloadItem item, String name, CefBeforeDownloadCallback callback) {
					if (PAGES.containsKey(browser)) {
						unsupported("orbit_cosmetic.browser.no_downloads");
					}
					// Not continued: the download does not start.
					return false;
				}
			});
		}

		private static void unsupported(String key) {
			Minecraft.getInstance().execute(() -> Notifications.info(Component.translatable(key), Component.translatable("orbit_cosmetic.browser.use_own")));
		}

		//? if <26.4 {
		/** Minecraft's texture for a page: the one MCEF paints on, which changes with the page's size. */
		private static final class Picture extends net.minecraft.client.renderer.texture.AbstractTexture {
			boolean use(MCEFBrowser browser) {
				textureView = browser.getTextureView();
				texture = browser.getTexture();
				//? if >=1.21.11 {
				if (sampler == null) {
					sampler = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(
						//? if >=26.3 {
						com.mojang.renderpearl.api.textures.FilterMode.LINEAR);
						//?} else {
						/*com.mojang.blaze3d.textures.FilterMode.LINEAR);
						*///?}
				}
				//?}
				return textureView != null;
			}

			@Override
			public void close() {
				// It is MCEF's to close.
			}
		}
		//?}

		private static final class Page implements WebPage {
			private final MCEFBrowser browser;
			//? if <26.4 {
			private static int made;
			private final Identifier id = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "browser/" + made++);
			private final Picture picture = new Picture();
			//?}
			private int width;
			private int height;
			private int rate;
			private double zoom;
			volatile String address;
			volatile String title = "";
			volatile @Nullable String error;
			volatile String failedAddress = "";
			volatile boolean loading = true;
			volatile boolean canGoBack;
			volatile boolean canGoForward;
			volatile boolean fullscreen;
			/** When the player last clicked or pressed a key in the page (nanoseconds), until a new tab came of it. */
			private volatile @Nullable Long pressed;

			Page(MCEFBrowser browser, String address) {
				this.browser = browser;
				this.address = address;
				//? if <26.4 {
				Minecraft.getInstance().getTextureManager().register(id, picture);
				//?}
			}

			/** Whether a click or key press of the last seconds can have asked for a tab, which it can once. */
			boolean takePress() {
				Long at = pressed;
				pressed = null;
				return at != null && System.nanoTime() - at < 5_000_000_000L;
			}

			private CefBrowser cef() {
				return browser.getCefBrowser();
			}

			@Override
			public String address() {
				return error != null && !failedAddress.isEmpty() ? failedAddress : address;
			}

			@Override
			public String title() {
				return error != null ? "" : title;
			}

			@Override
			public boolean isLoading() {
				return loading;
			}

			@Override
			public boolean canGoBack() {
				return canGoBack;
			}

			@Override
			public boolean canGoForward() {
				return canGoForward;
			}

			@Override
			public @Nullable String error() {
				return error;
			}

			@Override
			public boolean isFullscreen() {
				return fullscreen;
			}

			@Override
			public void open(String to) {
				error = null;
				title = "";
				address = to;
				cef().loadURL(to);
			}

			@Override
			public void back() {
				cef().goBack();
			}

			@Override
			public void forward() {
				cef().goForward();
			}

			@Override
			public void reload() {
				if (error != null) {
					open(failedAddress.isEmpty() ? address : failedAddress);
				} else {
					cef().reload();
				}
			}

			@Override
			public void stop() {
				cef().stopLoad();
			}

			@Override
			public void zoom(int step) {
				zoom = step == 0 ? 0 : Math.max(-4, Math.min(6, zoom + step * 0.5));
				cef().setZoomLevel(zoom);
			}

			@Override
			public void resize(int newWidth, int newHeight) {
				if (newWidth != width || newHeight != height) {
					width = newWidth;
					height = newHeight;
					browser.resize(width, height);
				}
			}

			@Override
			public boolean draw(OrbitGraphics graphics, int x, int y, int drawnWidth, int drawnHeight) {
				//? if >=26.4 {
				/*// 26.4's texture manager makes its textures itself; one from elsewhere is drawn straight away.
				var painted = browser.getTextureView();
				if (painted == null) {
					return false;
				}
				graphics.raw().blit(painted, com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.LINEAR),
					x, y, x + drawnWidth, y + drawnHeight, 0, 1, 0, 1);
				*///?} else {
				if (!picture.use(browser)) {
					return false;
				}
				graphics.image(id, x, y, x + drawnWidth, y + drawnHeight, 0, 1, 0, 1);
				//?}
				return true;
			}

			@Override
			public void setShown(boolean shown) {
				// (Once it has painted: before, there is no page yet to tell.)
				int wanted = shown ? 60 : 1;
				if (rate != wanted && browser.getTextureView() != null) {
					rate = wanted;
					cef().setWindowlessFrameRate(wanted);
				}
			}

			@Override
			public void setFocused(boolean focused) {
				browser.setFocus(focused);
			}

			@Override
			public void mouseMoved(int x, int y) {
				browser.onMouseMoved(x, y);
			}

			@Override
			public void mousePressed(OrbitClick click, int x, int y, boolean doubleClick) {
				pressed = System.nanoTime();
				browser.onMouseClicked(new MouseButtonEvent(x, y, click.raw().buttonInfo()), doubleClick);
			}

			@Override
			public void mouseReleased(OrbitClick click, int x, int y) {
				browser.onMouseReleased(new MouseButtonEvent(x, y, click.raw().buttonInfo()));
			}

			@Override
			public void scrolled(int x, int y, double amount) {
				browser.onMouseScrolled(x, y, amount);
			}

			@Override
			public void keyPressed(OrbitKey key) {
				pressed = System.nanoTime();
				browser.onKeyPressed(shortcut(key.raw()));
			}

			@Override
			public void keyReleased(OrbitKey key) {
				browser.onKeyReleased(shortcut(key.raw()));
			}

			/**
			 * Since 26.3 keys are told by their place on the keyboard: for shortcuts (Ctrl+A) the page is told the key
			 * that types the letter instead, which is another one on AZERTY keyboards.
			 */
			private static net.minecraft.client.input.KeyEvent shortcut(net.minecraft.client.input.KeyEvent event) {
				//? if >=26.3 {
				int letter = event.shortcutKey();
				if (event.hasControlDownWithQuirk() && letter >= 'a' && letter <= 'z') {
					int key = com.mojang.blaze3d.platform.InputConstants.KEY_A + letter - 'a';
					//? if >=26.4 {
					/*return new net.minecraft.client.input.KeyEvent(key, letter, event.modifiers(), false);
					*///?} else {
					return new net.minecraft.client.input.KeyEvent(key, letter, event.modifiers());
					//?}
				}
				//?}
				return event;
			}

			@Override
			public void typed(OrbitChar character) {
				browser.onCharTyped(character.raw());
			}

			@Override
			public void requestCursor(OrbitGraphics graphics) {
				graphics.raw().requestCursor(browser.getCursorType());
			}

			@Override
			public void close() {
				PAGES.remove(cef());
				//? if <26.4 {
				Minecraft.getInstance().getTextureManager().release(id);
				//?}
				browser.close();
			}
		}
	}
	//?}
}
