package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
import dev.orbit.settings.ui.Motion;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Orbit's title over the main menu (either menu, every version), in place of Minecraft's when it is chosen. In the
 * lobby it stands a little lower, and smaller on short windows.
 */
public final class OrbitTitle {
	private static final Identifier LOGO = Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "textures/gui/lobby/logo.png");
	/** How much lower the lobby's title stands. */
	public static final int TITLE_DOWN = 14;
	/** Its size and place glide when the menus switch. */
	private static final Motion.Follow HALF = new Motion.Follow();
	private static final Motion.Follow DOWN = new Motion.Follow();
	private static final Motion.Follow VERSION_X = new Motion.Follow();
	private static final Motion.Follow VERSION_Y = new Motion.Follow();

	private OrbitTitle() {
	}

	private static int logoHalf() {
		return (int) Math.round(HALF.towards(Lobby.showsMenu() && Minecraft.getInstance().getWindow().getGuiScaledHeight() < 300 ? 72 : 128));
	}

	private static int titleDown() {
		return (int) Math.round(DOWN.towards(Lobby.showsMenu() ? TITLE_DOWN : 0));
	}

	/** How far the splash text moves with the title: it stays at its corner. */
	public static int[] splashShift() {
		int half = logoHalf();
		return new int[] {half - 128, titleDown() - (128 - half) * 44 / 128};
	}

	/** Where Minecraft's version text stands: in the lobby over the Quit button, gliding there. */
	public static int versionX(int x) {
		return (int) Math.round(VERSION_X.towards(Lobby.showsMenu() ? 10 : x));
	}

	public static int versionY(int y) {
		return (int) Math.round(VERSION_Y.towards(Lobby.showsMenu() ? y - 34 : y));
	}

	/** The logo in place of Minecraft's. */
	public static void logo(OrbitGraphics graphics, int width, int top) {
		int half = logoHalf();
		int y = top + titleDown();
		graphics.image(LOGO, width / 2 - half, y, width / 2 + half, y + half * 44 / 128, 0, 1, 0, 1);
	}
}
