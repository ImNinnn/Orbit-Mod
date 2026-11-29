package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.zoom.Zoom;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Where a place in the world is on the screen, for what the HUD shows there (waypoints, chat bubbles). */
public final class WorldView {
	/** A place on the screen (GUI pixels), and how far it is along the view. */
	public record Spot(float x, float y, double depth) {
	}

	private WorldView() {
	}

	private static Camera camera() {
		//? if >=26.2 {
		return Minecraft.getInstance().gameRenderer.mainCamera();
		//?} else
		/*return Minecraft.getInstance().gameRenderer.getMainCamera();*/
	}

	public static Vec3 eye() {
		//? if >=1.21.11 {
		return camera().position();
		//?} else
		/*return camera().getPosition();*/
	}

	public static float yaw() {
		//? if >=1.21.11 {
		return camera().yRot();
		//?} else
		/*return camera().getYRot();*/
	}

	private static float pitch() {
		//? if >=1.21.11 {
		return camera().xRot();
		//?} else
		/*return camera().getXRot();*/
	}

	/** Null for what is behind the camera. */
	public static @Nullable Spot project(Vec3 place) {
		Minecraft minecraft = Minecraft.getInstance();
		Vec3 to = place.subtract(eye());
		double yaw = Math.toRadians(yaw());
		double pitch = Math.toRadians(pitch());
		// The way the camera looks, what is right of it, and up.
		Vec3 forward = new Vec3(-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch));
		Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
		Vec3 up = right.cross(forward);
		double depth = to.dot(forward);
		if (depth < 0.1) {
			return null;
		}
		int w = minecraft.getWindow().getGuiScaledWidth();
		int h = minecraft.getWindow().getGuiScaledHeight();
		// GUI pixels for one block, one block away.
		double unit = h / 2.0 / Math.tan(Math.toRadians(Math.max(1, Math.min(170, Zoom.lastFov)) / 2));
		return new Spot((float) (w / 2.0 + to.dot(right) / depth * unit), (float) (h / 2.0 - to.dot(up) / depth * unit), depth);
	}
}
