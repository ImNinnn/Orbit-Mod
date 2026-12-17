package dev.orbit.cosmetic.common.model;

import java.util.List;

/**
 * The player's own parts as cosmetics see them: any cosmetic can hide some of them (the head, the body, the arms,
 * the legs) and draw its own in their place. A cosmetic's anchor groups ({@code HEAD}, {@code BODY}, the arms and the
 * legs) follow the vanilla pivots; when it hides a part, that anchor group's origin may be moved away from the joint,
 * and the player's part then turns around it (see {@link #shift}). Any cosmetic may also scale how the player looks
 * ({@link #MIN_SCALE} to {@link #MAX_SCALE}).
 *
 * <p>One rule keeps hiding fair: a cosmetic can only hide a part when it draws something where that part is (its box
 * made 50% bigger), so a cosmetic cannot make a player invisible. Every client checks this itself, so a part that
 * breaks the rule simply stays visible.
 *
 * <p>Masks are bits of {@link Anchor#ordinal()}.
 */
public final class BodyParts {
	/** The six parts a cosmetic can hide, in menu order. */
	public static final List<Anchor> PARTS = List.of(Anchor.HEAD, Anchor.BODY, Anchor.RIGHT_ARM, Anchor.LEFT_ARM, Anchor.RIGHT_LEG, Anchor.LEFT_LEG);
	/** How much bigger than the vanilla part the box a cosmetic must draw something in to hide it is, on every axis. */
	public static final float MAX_GROWTH = 1.5F;
	/** How much a cosmetic may scale the player's look. */
	public static final float MIN_SCALE = 0.75F;
	public static final float MAX_SCALE = 1.5F;

	/** Whether a part can be hidden, and if not, why. */
	public enum Check {
		/** The cosmetic draws something where the part is. */
		OK,
		/** The file has nothing for this part. */
		MISSING,
		/** Draws nothing where the vanilla part is (its box made {@link #MAX_GROWTH} times bigger). */
		AWAY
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
		return check(model, (bone, element) -> true);
	}

	/** Which faces of a model are drawn, by their group and element (-1: none). */
	public interface Shown {
		boolean draws(int bone, int element);
	}

	/** The same, counting only what is drawn now (not the parts for the other arms, or armor that is not worn). */
	public static Check[] check(CosmeticModel model, Shown shown) {
		boolean[] present = new boolean[Anchor.values().length];
		boolean[] near = new boolean[Anchor.values().length];
		quads(model, shown, (anchor, quad) -> {
			int slot = anchor.ordinal();
			present[slot] = true;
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
			if (VANILLA[anchor.ordinal()] == null || !present[anchor.ordinal()]) {
				result[anchor.ordinal()] = Check.MISSING;
			} else {
				result[anchor.ordinal()] = near[anchor.ordinal()] ? Check.OK : Check.AWAY;
			}
		}
		return result;
	}

	/** A cosmetic's scale of the player's look, kept within {@link #MIN_SCALE} and {@link #MAX_SCALE}. */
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
			if (bone.parent() >= 0 || !anchor.isBodyPart() || result[anchor.ordinal()] != null) {
				continue;
			}
			if (Math.abs(bone.pivotX()) + Math.abs(bone.pivotY()) + Math.abs(bone.pivotZ()) > 0.001F) {
				result[anchor.ordinal()] = new float[] {bone.pivotX(), bone.pivotY(), bone.pivotZ()};
			}
		}
		return result;
	}

	/** The parts a cosmetic can hide: it draws something where they are. */
	public static int valid(CosmeticModel model) {
		return valid(model, (bone, element) -> true);
	}

	public static int valid(CosmeticModel model, Shown shown) {
		Check[] checks = check(model, shown);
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

	private static void quads(CosmeticModel model, Shown shown, QuadVisitor visitor) {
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
				if (!shown.draws(bone.index(), quad.element())) {
					continue;
				}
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
