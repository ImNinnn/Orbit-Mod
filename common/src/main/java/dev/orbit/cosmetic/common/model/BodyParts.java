package dev.orbit.cosmetic.common.model;

import java.util.List;

/**
 * Body parts: cosmetics that replace parts of the player instead of adding to them. A body part file uses the same
 * anchor groups as other cosmetics ({@code HEAD}, {@code BODY}, the arms and the legs, with the vanilla pivots);
 * every group with geometry replaces that vanilla part, so a file with all six replaces the whole player.
 *
 * <p>Groups inside an anchor group are drawn with that part (extra arms, tails...), and an anchor group's origin may
 * be moved away from the vanilla joint: the part then turns around it (see {@link #shift}). A body part may also
 * scale how the player looks ({@link #MIN_SCALE} to {@link #MAX_SCALE}).
 *
 * <p>Two rules keep body parts fair: everything a part draws must fit in one box around the player ({@link #BOX},
 * twice as wide and deep, half again as tall), and a replaced part must still draw something where the vanilla part
 * is (its box made 50% bigger), so a body part cannot make a player invisible. Every client checks this itself, so a
 * part that breaks a rule simply keeps the vanilla part.
 *
 * <p>Masks are bits of {@link Anchor#ordinal()}.
 */
public final class BodyParts {
	/** The six parts a body part can replace, in menu order. */
	public static final List<Anchor> PARTS = List.of(Anchor.HEAD, Anchor.BODY, Anchor.RIGHT_ARM, Anchor.LEFT_ARM, Anchor.RIGHT_LEG, Anchor.LEFT_LEG);
	/** How much bigger than the vanilla part the box a replacement must draw something in is, on every axis. */
	public static final float MAX_GROWTH = 1.5F;
	/**
	 * Everything a body part draws must fit in this box (Blockbench pixels, from x, y, z, then to x, y, z): twice the
	 * player's width with the arms, as deep as it is wide (room for a tail or wings), half again the player's height
	 * around its middle.
	 */
	public static final float[] BOX = {-16, -8, -16, 16, 40, 16};
	/** How much a body part may scale the player's look. */
	public static final float MIN_SCALE = 0.25F;
	public static final float MAX_SCALE = 2.0F;

	/** Whether a part is fine to replace, and if not, why. */
	public enum Check {
		/** Draws something and fits. */
		OK,
		/** The file has nothing for this part. */
		MISSING,
		/** Draws nothing where the vanilla part is (its box made {@link #MAX_GROWTH} times bigger). */
		AWAY,
		/** Draws something outside {@link #BOX}. */
		TOO_BIG
	}

	/** The vanilla parts' boxes in Blockbench pixels (Y up, feet at 0, facing north): from x, y, z, then to x, y, z. */
	private static final float[][] VANILLA = new float[Anchor.values().length][];

	static {
		VANILLA[Anchor.HEAD.ordinal()] = new float[] {-4, 24, -4, 4, 32, 4};
		VANILLA[Anchor.BODY.ordinal()] = new float[] {-4, 12, -2, 4, 24, 2};
		VANILLA[Anchor.RIGHT_ARM.ordinal()] = new float[] {4, 12, -2, 8, 24, 2};
		VANILLA[Anchor.LEFT_ARM.ordinal()] = new float[] {-8, 12, -2, -4, 24, 2};
		VANILLA[Anchor.RIGHT_LEG.ordinal()] = new float[] {-0.1F, 0, -2, 3.9F, 12, 2};
		VANILLA[Anchor.LEFT_LEG.ordinal()] = new float[] {-3.9F, 0, -2, 0.1F, 12, 2};
	}

	private BodyParts() {
	}

	public static int bit(Anchor anchor) {
		return 1 << anchor.ordinal();
	}

	/** Every part. */
	public static int all() {
		int mask = 0;
		for (Anchor part : PARTS) {
			mask |= bit(part);
		}
		return mask;
	}

	/** The vanilla box of a part (see {@link #VANILLA}), or null for {@link Anchor#ROOT}. */
	public static float[] vanillaBox(Anchor part) {
		float[] box = VANILLA[part.ordinal()];
		return box == null ? null : box.clone();
	}

	/** Checks every part of a model; indexed by {@link Anchor#ordinal()} ({@link Anchor#ROOT} is always MISSING). */
	public static Check[] check(CosmeticModel model) {
		float[][] extents = new float[Anchor.values().length][];
		boolean[] near = new boolean[Anchor.values().length];
		quads(model, (anchor, quad) -> {
			int slot = anchor.ordinal();
			if (extents[slot] == null) {
				extents[slot] = quad.clone();
			} else {
				for (int axis = 0; axis < 3; axis++) {
					extents[slot][axis] = Math.min(extents[slot][axis], quad[axis]);
					extents[slot][axis + 3] = Math.max(extents[slot][axis + 3], quad[axis + 3]);
				}
			}
			float[] box = VANILLA[slot];
			if (box != null && !near[slot]) {
				boolean overlaps = true;
				for (int axis = 0; axis < 3; axis++) {
					float center = (box[axis] + box[axis + 3]) / 2;
					float half = (box[axis + 3] - box[axis]) / 2 * MAX_GROWTH + 0.001F;
					overlaps &= quad[axis + 3] >= center - half && quad[axis] <= center + half;
				}
				near[slot] = overlaps;
			}
		});
		Check[] result = new Check[Anchor.values().length];
		for (Anchor anchor : Anchor.values()) {
			float[] extent = extents[anchor.ordinal()];
			if (VANILLA[anchor.ordinal()] == null || extent == null) {
				result[anchor.ordinal()] = Check.MISSING;
				continue;
			}
			boolean fits = true;
			for (int axis = 0; axis < 3; axis++) {
				fits &= extent[axis] >= BOX[axis] - 0.001F && extent[axis + 3] <= BOX[axis + 3] + 0.001F;
			}
			result[anchor.ordinal()] = !fits ? Check.TOO_BIG : near[anchor.ordinal()] ? Check.OK : Check.AWAY;
		}
		return result;
	}

	/** A body part's scale of the player's look, kept within {@link #MIN_SCALE} and {@link #MAX_SCALE}. */
	public static float clampScale(float scale) {
		return Float.isFinite(scale) ? Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale)) : 1;
	}

	/**
	 * How far each anchor group's origin is from the vanilla joint (model pixels, as bone pivots are; indexed by
	 * {@link Anchor#ordinal()}, null where it is on the joint or there is no anchor group): the player's part is
	 * moved there, so it turns around the new origin.
	 */
	public static float[][] shift(CosmeticModel model) {
		float[][] result = new float[Anchor.values().length][];
		for (Bone bone : model.bones()) {
			Anchor anchor = bone.anchor();
			if (bone.parent() >= 0 || anchor == Anchor.ROOT || result[anchor.ordinal()] != null) {
				continue;
			}
			if (Math.abs(bone.pivotX()) + Math.abs(bone.pivotY()) + Math.abs(bone.pivotZ()) > 0.001F) {
				result[anchor.ordinal()] = new float[] {bone.pivotX(), bone.pivotY(), bone.pivotZ()};
			}
		}
		return result;
	}

	/** The parts that can be replaced: present and within the size limit. */
	public static int valid(CosmeticModel model) {
		Check[] checks = check(model);
		int mask = 0;
		for (Anchor part : PARTS) {
			if (checks[part.ordinal()] == Check.OK) {
				mask |= bit(part);
			}
		}
		return mask;
	}

	/** Gets each quad's box in Blockbench pixels (from x, y, z, then to x, y, z), rest rotations included. */
	private interface QuadVisitor {
		void quad(Anchor anchor, float[] box);
	}

	private static void quads(CosmeticModel model, QuadVisitor visitor) {
		List<Bone> bones = model.bones();
		// Each bone's transform to Blockbench space: a 3x3 rotation (row-major) and an offset.
		double[][] rotations = new double[bones.size()][];
		double[][] offsets = new double[bones.size()][];
		float[] box = new float[6];
		for (Bone bone : bones) {
			double[] parentRotation;
			double[] parentOffset;
			if (bone.parent() >= 0 && rotations[bone.parent()] != null) {
				parentRotation = rotations[bone.parent()];
				parentOffset = offsets[bone.parent()];
			} else {
				// Model space (the renderer's): X and Y flipped from Blockbench, origin at the anchor's pivot.
				Anchor anchor = bone.anchor();
				parentRotation = new double[] {-1, 0, 0, 0, -1, 0, 0, 0, 1};
				parentOffset = new double[] {anchor.pivotX(), anchor.pivotY(), anchor.pivotZ()};
			}
			double[] pivot = transform(parentRotation, parentOffset, bone.pivotX(), bone.pivotY(), bone.pivotZ());
			double[] rotation = multiply(parentRotation, rotationZyx(bone.rotZ(), bone.rotY(), bone.rotX()));
			rotations[bone.index()] = rotation;
			offsets[bone.index()] = pivot;
			for (Quad quad : bone.quads()) {
				float[] positions = quad.positions();
				box[0] = box[1] = box[2] = Float.MAX_VALUE;
				box[3] = box[4] = box[5] = -Float.MAX_VALUE;
				for (int i = 0; i + 2 < positions.length; i += 3) {
					double[] p = transform(rotation, pivot, positions[i], positions[i + 1], positions[i + 2]);
					for (int axis = 0; axis < 3; axis++) {
						box[axis] = Math.min(box[axis], (float) p[axis]);
						box[axis + 3] = Math.max(box[axis + 3], (float) p[axis]);
					}
				}
				visitor.quad(bone.anchor(), box);
			}
		}
	}

	private static double[] transform(double[] rotation, double[] offset, double x, double y, double z) {
		return new double[] {
			offset[0] + rotation[0] * x + rotation[1] * y + rotation[2] * z,
			offset[1] + rotation[3] * x + rotation[4] * y + rotation[5] * z,
			offset[2] + rotation[6] * x + rotation[7] * y + rotation[8] * z,
		};
	}

	/** Rotation by x, then y, then z (radians), as the renderer turns bones. */
	private static double[] rotationZyx(double z, double y, double x) {
		double[] rx = {1, 0, 0, 0, Math.cos(x), -Math.sin(x), 0, Math.sin(x), Math.cos(x)};
		double[] ry = {Math.cos(y), 0, Math.sin(y), 0, 1, 0, -Math.sin(y), 0, Math.cos(y)};
		double[] rz = {Math.cos(z), -Math.sin(z), 0, Math.sin(z), Math.cos(z), 0, 0, 0, 1};
		return multiply(rz, multiply(ry, rx));
	}

	private static double[] multiply(double[] a, double[] b) {
		double[] result = new double[9];
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 3; column++) {
				result[row * 3 + column] = a[row * 3] * b[column] + a[row * 3 + 1] * b[3 + column] + a[row * 3 + 2] * b[6 + column];
			}
		}
		return result;
	}
}
