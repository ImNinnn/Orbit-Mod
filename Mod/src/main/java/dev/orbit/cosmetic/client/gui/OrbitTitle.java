package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.lobby.Lobby;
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

	private OrbitTitle() {
	}

	private static int logoHalf() {
		return Lobby.showsMenu() && Minecraft.getInstance().getWindow().getGuiScaledHeight() < 300 ? 72 : 128;
	}

	private static int titleDown() {
		return Lobby.showsMenu() ? TITLE_DOWN : 0;
	}

	/** How far the splash text moves with the title: it stays at its corner. */
	public static int[] splashShift() {
		int half = logoHalf();
		return new int[] {half - 128, titleDown() - (128 - half) * 44 / 128};
	}

	/** The logo in place of Minecraft's. */
	public static void logo(OrbitGraphics graphics, int width, int top) {
		int half = logoHalf();
		int y = top + titleDown();
		graphics.image(LOGO, width / 2 - half, y, width / 2 + half, y + half * 44 / 128, 0, 1, 0, 1);
	}
}
