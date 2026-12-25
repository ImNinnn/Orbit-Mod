package dev.orbit.cosmetic.client.chat;

import dev.orbit.cosmetic.client.zoom.Zoom;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3fc;
import org.joml.Vector4f;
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


	/** The way the camera looks: what is under the crosshair is along it. */
	public static Vec3 look() {
		Vector3fc forward = axes()[0];
		return new Vec3(forward.x(), forward.y(), forward.z());
	}

	/** The projection the world was last drawn with (see ViewProjectionMixin), or null before the first frame. */
	private static @Nullable Matrix4f projection;

	public static void projection(Matrix4f drawnWith) {
		if (projection == null) {
			projection = new Matrix4f();
		}
		projection.set(drawnWith);
	}

	/** The way the camera looks, what is up and left of it, as the game turned it (roll and camera mods included). */
	private static Vector3fc[] axes() {
		Camera camera = camera();
		//? if >=1.21.11 {
		return new Vector3fc[] {camera.forwardVector(), camera.upVector(), camera.leftVector()};
		//?} else
		/*return new Vector3fc[] {camera.getLookVector(), camera.getUpVector(), camera.getLeftVector()};*/
	}

	/**
	 * Null for what is behind the camera. Placed with the camera's own directions and the projection the world was
	 * drawn with, so what marks a place follows view bobbing, the hurt shake, zoom and mods that move or tilt the view.
	 */
	public static @Nullable Spot project(Vec3 place) {
		Minecraft minecraft = Minecraft.getInstance();
		Vec3 to = place.subtract(eye());
		Vector3fc[] axes = axes();
		// In the camera's own terms: right, up, and along the view (which looks down -z).
		double right = -(to.x * axes[2].x() + to.y * axes[2].y() + to.z * axes[2].z());
		double up = to.x * axes[1].x() + to.y * axes[1].y() + to.z * axes[1].z();
		double depth = to.x * axes[0].x() + to.y * axes[0].y() + to.z * axes[0].z();
		if (depth < 0.1) {
			return null;
		}
		int w = minecraft.getWindow().getGuiScaledWidth();
		int h = minecraft.getWindow().getGuiScaledHeight();
		Matrix4f drawn = projection;
		if (drawn != null) {
			Vector4f clip = drawn.transform(new Vector4f((float) right, (float) up, (float) -depth, 1));
			if (clip.w < 0.05f) {
				return null;
			}
			return new Spot((float) ((clip.x / clip.w + 1) / 2 * w), (float) ((1 - clip.y / clip.w) / 2 * h), depth);
		}
		// Before the world was drawn once: a plain view with the field of view.
		double unit = h / 2.0 / Math.tan(Math.toRadians(Math.max(1, Math.min(170, Zoom.lastFov)) / 2));
		return new Spot((float) (w / 2.0 + right / depth * unit), (float) (h / 2.0 - up / depth * unit), depth);
	}
}
