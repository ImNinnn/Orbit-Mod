package dev.orbit.cosmetic.client.compat;

import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.ToastManager;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.nio.file.Path;

/** The few game calls that differ between Minecraft versions; this copy is for Minecraft 26.3. */
public final class Compat {
	private Compat() {
	}

	public static void setScreen(@Nullable Screen screen) {
		Minecraft minecraft = Minecraft.getInstance();
		minecraft.gui.setScreen(screen);
	}

	public static @Nullable Screen screen() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.gui.screen();
	}

	public static ToastManager toasts() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.gui.toastManager();
	}

	/** True while the HUD is hidden (F1). */
	public static boolean hudHidden() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.gui.hud.isHidden();
	}

	public static void openPath(Path path) {
		Blaze3D.openPath(path);
	}

	public static void openUri(URI uri) {
		Blaze3D.openUri(uri);
	}

	/** The game's main framebuffer (for screenshots). */
	public static RenderTarget mainRenderTarget() {
		return Minecraft.getInstance().gameRenderer.mainRenderTarget();
	}

	/** True while a player or creature is swinging an arm (attacking, mining, using). */
	public static boolean isSwinging(net.minecraft.world.entity.LivingEntity entity) {
		return entity.isSwinging();
	}

	/** The hand a player or creature is swinging, or null when it is not swinging. */
	public static net.minecraft.world.InteractionHand swingingHand(net.minecraft.world.entity.LivingEntity entity) {
		net.minecraft.world.entity.LivingEntity.SwingDescription swing = entity.isSwinging() ? entity.getCurrentSwing() : null;
		return swing == null ? null : swing.hand();
	}

	/** Opens the singleplayer world to other players (LAN; e4mc, when installed, puts it online). */
	public static boolean publishWorld(net.minecraft.client.server.IntegratedServer server, net.minecraft.world.level.GameType mode, boolean cheats, int port) {
		server.setDefaultGameType(mode);
		return server.publishServer(net.minecraft.server.MinecraftServer.MultiplayerScope.LAN, cheats, port);
	}

	/** Closes the world to other players again; false where Minecraft cannot (26.1). */
	public static boolean unpublishWorld(net.minecraft.client.server.IntegratedServer server) {
		return server.unpublishServer();
	}

	/**
	 * Whether a key is the letter of a shortcut (Ctrl+Z: {@code 'z'}), as the keyboard's layout has it where
	 * Minecraft knows the layout (26.3).
	 */
	public static boolean isLetter(net.minecraft.client.input.KeyEvent event, char letter) {
		return event.shortcutKey() == letter;
	}

	/** The game window's GLFW handle (what Minecraft's input callbacks are called with). */
	public static long windowHandle() {
		return Minecraft.getInstance().getWindow().handle();
	}

	/** Whether a keyboard key (a GLFW key code) is held. */
	public static boolean keyDown(int key) {
		return com.mojang.blaze3d.platform.InputConstants.isKeyDown(key);
	}

	/** A keyboard key's name (a GLFW key code), as the controls show it. */
	public static String keyName(int key) {
		return com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
	}

	/** Every keyboard key code {@link #keyDown} can be asked about. */
	public static int[] keyCodes() {
		// SDL scancodes (26.3 reads the keyboard through SDL): A (4) to right GUI (231).
		return java.util.stream.IntStream.rangeClosed(4, 231).toArray();
	}

	/** Hides or shows the HUD, like F1. */
	public static void toggleHud() {
		Minecraft.getInstance().gui.hud.toggle();
	}

	/** The boss bars at the top of the screen. */
	public static net.minecraft.client.gui.components.BossHealthOverlay bossOverlay() {
		return net.minecraft.client.Minecraft.getInstance().gui.hud.getBossOverlay();
	}
}
