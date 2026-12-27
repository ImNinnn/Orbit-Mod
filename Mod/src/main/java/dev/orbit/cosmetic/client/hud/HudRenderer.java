package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.browser.BrowserWindow;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.social.FloatingChats;
import dev.orbit.cosmetic.client.video.PrivateOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Draws the HUD components: in game on the HUD (hidden with F1), and the ones set to show in menus over every other
 * screen too. The editor draws them itself.
 */
public final class HudRenderer {
	/** The components' HUD layer. */
	public static final Identifier ID = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "hud_components");

	private HudRenderer() {
	}

	public static void register() {
		HudLayout.components();
		HudTargets.register();
		// Under the chat: screens (the inventory too), toasts and Orbit's popups go over the components.
		OrbitPlatform.hudUnderChat(ID, (graphics, partialTick) -> {
			if (Compat.hudHidden() || Compat.screen() instanceof HudEditorScreen) {
				return;
			}
			// With a screen open, the ones shown in menus are drawn over it instead.
			draw(graphics, Compat.screen() == null ? Filter.ALL : Filter.NOT_IN_MENUS, partialTick);
		});
		OrbitPlatform.onScreenOpened((screen, hooks) -> {
			if (!(screen instanceof HudEditorScreen)) {
				hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> {
					graphics.layer();
					draw(graphics, Filter.IN_MENUS, partialTick);
				});
				// The media component's buttons, clicked while the chat or inventory (or another screen) is open.
				hooks.onClick(MediaButtons::click);
				// A note is written on with a click on it while the chat is open.
				hooks.onClick((x, y) -> {
					HudComponent note = screen instanceof net.minecraft.client.gui.screens.ChatScreen ? noteAt(x, y) : null;
					if (note != null) {
						Compat.setScreen(new NoteScreen(null, note));
					}
					return note != null;
				});
				// What a container held when opened: the "looking at" component shows it later (servers).
				LookDetails.screenOpened(screen);
				hooks.afterDraw((graphics, mouseX, mouseY, partialTick) -> LookDetails.screenDrawn(screen));
			}
		});
		OrbitPlatform.onLeave(LookDetails::forget);
		Battery.start(() -> HudLayout.components().stream().anyMatch(component -> component.type == HudComponent.Type.BATTERY && !component.hidden));
		// What plays on the computer is read only while there is a media component.
		dev.orbit.cosmetic.client.media.SystemMedia.start(() -> HudLayout.components().stream().anyMatch(component -> component.type == HudComponent.Type.MEDIA
			&& !component.hidden));
	}

	private static @org.jspecify.annotations.Nullable HudComponent noteAt(double x, double y) {
		Minecraft minecraft = Minecraft.getInstance();
		int w = minecraft.getWindow().getGuiScaledWidth();
		int h = minecraft.getWindow().getGuiScaledHeight();
		if (HudLayout.allHidden()) {
			return null;
		}
		for (HudComponent component : HudLayout.components()) {
			if (component.type == HudComponent.Type.NOTES && !component.hidden && x >= component.x(w) && x < component.x(w) + component.scaledWidth() && y >= component.y(h)
				&& y < component.y(h) + component.scaledHeight()) {
				return component;
			}
		}
		return null;
	}

	private enum Filter {
		ALL, IN_MENUS, NOT_IN_MENUS
	}

	private static void draw(OrbitGraphics graphics, Filter filter, float partialTick) {
		if (HudLayout.components().isEmpty() || HudLayout.allHidden()) {
			return;
		}
		HudInput.frame();
		Minecraft minecraft = Minecraft.getInstance();
		int w = minecraft.getWindow().getGuiScaledWidth();
		int h = minecraft.getWindow().getGuiScaledHeight();
		for (HudComponent component : HudLayout.components()) {
			boolean pass = switch (filter) {
				case ALL -> true;
				case IN_MENUS -> component.inMenus;
				case NOT_IN_MENUS -> !component.inMenus;
			};
			// The recording indicator is drawn once the frame is taken (RecordingIndicator).
			if (component.chat != null) {
				// Friends' messages: never in a video. Where the chats can be used, they are drawn over the screen instead.
				if (pass && component.available() && !component.hidden && !FloatingChats.interactive(Compat.screen(), component.chat)) {
					PrivateOverlay.draw(graphics, later -> component.draw(later, w, h, false, partialTick));
				}
			} else if (component.type == HudComponent.Type.BROWSER) {
				// Pages show accounts and messages: not in videos either.
				if (pass && !component.hidden && !BrowserWindow.interactive(Compat.screen(), component)) {
					PrivateOverlay.draw(graphics, later -> component.draw(later, w, h, false, partialTick));
				}
			} else if (pass && component.type != HudComponent.Type.RECORDING && component.available() && !component.hidden) {
				if (GameElements.byCrosshair(component)) {
					// By the crosshair: held still with it where another mod holds the crosshair still.
					GameElements.withCrosshair(graphics, () -> component.draw(graphics, w, h, false, partialTick));
				} else {
					component.draw(graphics, w, h, false, partialTick);
				}
			}
		}
	}
}
