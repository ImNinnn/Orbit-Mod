package dev.orbit.cosmetic.common.anim;

import java.util.Arrays;
import java.util.List;

/**
 * Makes one part (bone) of a cosmetic react to the wearer's movement, like a cape lifting while running.
 * Axes are in Blockbench terms: position X, Y, Z (pixels) then rotation X, Y, Z (degrees).
 *
 * @param bone index into the model's bones
 * @param avoidBlocks how far the part may bend away from blocks it would go into, in degrees (0: it goes through
 *                    them); see {@link #MAX_AVOID_BLOCKS}
 */
public record PhysicsLink(int bone, List<AxisDrive> axes, int avoidBlocks) {
	public static final int AXES = 6;
	/** The most a part bends away from blocks, in degrees. */
	public static final int MAX_AVOID_BLOCKS = 90;
	public static final String[] AXIS_NAMES = {"position_x", "position_y", "position_z", "rotation_x", "rotation_y", "rotation_z"};

	public PhysicsLink {
		AxisDrive[] normalized = new AxisDrive[AXES];
		Arrays.fill(normalized, AxisDrive.OFF);
		if (axes != null) {
			for (int i = 0; i < Math.min(AXES, axes.size()); i++) {
				if (axes.get(i) != null) {
					normalized[i] = axes.get(i).clamped(i >= 3);
				}
			}
		}
		axes = List.of(normalized);
		avoidBlocks = Math.max(0, Math.min(MAX_AVOID_BLOCKS, avoidBlocks));
	}

	public PhysicsLink(int bone, List<AxisDrive> axes) {
		this(bone, axes, 0);
	}

	public PhysicsLink withAvoidBlocks(int degrees) {
		return new PhysicsLink(bone, axes, degrees);
	}

	public static PhysicsLink empty(int bone) {
		return new PhysicsLink(bone, null);
	}

	public PhysicsLink withAxis(int axis, AxisDrive drive) {
		AxisDrive[] copy = axes.toArray(new AxisDrive[0]);
		copy[axis] = drive;
		return new PhysicsLink(bone, List.of(copy), avoidBlocks);
	}

	/** Whether the part moves at all: with the wearer's movement, or away from blocks. */
	public boolean active() {
		return avoidBlocks > 0 || axes.stream().anyMatch(AxisDrive::active);
	}
}
