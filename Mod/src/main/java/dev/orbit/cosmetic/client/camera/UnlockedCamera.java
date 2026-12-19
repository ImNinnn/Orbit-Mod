package dev.orbit.cosmetic.client.camera;

import dev.orbit.cosmetic.common.util.Clamp;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Unlock camera: while its key is held in second or third person, the mouse turns the camera around the player
 * instead of turning the player, whose head and body keep looking where they did (and walking goes that way too).
 * The camera starts where the player looks and goes back behind them when the key is released.
 */
public final class UnlockedCamera {
	/** As Minecraft turns the player: degrees per unit of mouse movement. */
	private static final float DEGREES = 0.15f;

	private static KeyMapping key;
	private static boolean unlocked;
	private static float yRot;
	private static float xRot;

	private UnlockedCamera() {
	}

	public static void setKey(KeyMapping value) {
		key = value;
	}

	/** Whether the camera turns on its own now (following the key, in second or third person only). */
	public static boolean unlocked() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		boolean held = key != null && key.isDown() && player != null && !minecraft.options.getCameraType().isFirstPerson()
			&& dev.orbit.cosmetic.client.compat.Compat.screen() == null;
		if (held && !unlocked) {
			yRot = player.getYRot();
			xRot = player.getXRot();
		}
		unlocked = held;
		return unlocked;
	}

	/** The mouse moved while the camera is unlocked: it turns instead of the player. */
	public static void turn(double dx, double dy) {
		yRot += (float) dx * DEGREES;
		xRot = Clamp.clamp(xRot + (float) dy * DEGREES, -90f, 90f);
	}

	public static float yRot() {
		return yRot;
	}

	public static float xRot() {
		return xRot;
	}
}
