package dev.orbit.cosmetic.client.anim;

import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.model.Bone;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps a worn cosmetic's movement parts out of blocks (PhysicsLink#avoidBlocks): a tail lies on the floor, wings
 * fold along a wall, a tendril slides around a corner like a rope. Each part keeps a turn about its pivot on top of
 * its animated pose, carried from frame to frame. Every frame, before the cosmetic is drawn:
 * <ul>
 *   <li>when corners of it (or of the groups inside it) are inside a block's collision shape, the turn grows from
 *   where it is by the smallest angle that takes them out, kept only if it leaves the part less deep in blocks (so in
 *   a tight space it stays still rather than jumping between ways out);</li>
 *   <li>when it is clear, the turn eases back toward the animation, only as far as stays clear: the part rests
 *   against what it touches and slides along it as the wearer or the animation moves.</li>
 * </ul>
 * The turn changes by at most {@link #SPEED} a second and stays within the part's limit. The deepest parts are
 * solved first: in a chain the tip turns, and the groups before it only as much as the tip could not.
 * <p>
 * Ragdoll parts (PhysicsLink.Inside#RAGDOLL) are simulated here too ({@link RagdollChains}).
 */
public final class BlockAvoidance {
	/** How quickly a part goes back to its animation when nothing is in the way, per second. */
	private static final float RELEASE = 12;
	/** How fast the turn may change, in radians per second (fast enough for wings when running along a wall). */
	private static final float SPEED = (float) Math.toRadians(720);
	/** How far outside a block's face points are put (blocks). */
	private static final float OUTSIDE = 0.01F;
	/** Turns tried per part and frame (each takes out the point that needs the most). */
	private static final int PASSES = 4;
	/** At most this many points are checked for a part (its own corners first, then the groups inside it). */
	private static final int MAX_POINTS = 48;
	/** Points closer to the pivot than this (blocks) are not checked: turning hardly moves them. */
	private static final float NEAR_PIVOT = 1 / 16F;

	private int[] bones = new int[0];
	private float[] limits = new float[0];
	/** The turn each part has, in its parent's space (eased back from). */
	private Quaternionf[] turns = new Quaternionf[0];
	/** The rotation each part's turn added to the pose being drawn (radians, X, Y, Z), taken away to solve again. */
	private float[][] applied = new float[0][];
	private long lastNanos;
	private List<PhysicsLink> links = List.of();
	/** The ragdoll parts, simulated here too: they meet blocks the same way. */
	private final RagdollChains ragdolls = new RagdollChains();

	/** The movement parts to look after (those with PhysicsLink#avoidBlocks), keeping the turns of parts still there. */
	public void setLinks(List<PhysicsLink> value) {
		if (value.equals(links)) {
			return;
		}
		links = List.copyOf(value);
		ragdolls.setLinks(links);
		List<PhysicsLink> avoiding = links.stream().filter(link -> link.avoidBlocks() > 0 && link.inside() != PhysicsLink.Inside.RAGDOLL)
			.sorted((a, b) -> Integer.compare(a.bone(), b.bone())).toList();
		int[] newBones = new int[avoiding.size()];
		float[] newLimits = new float[avoiding.size()];
		Quaternionf[] newTurns = new Quaternionf[avoiding.size()];
		float[][] newApplied = new float[avoiding.size()][3];
		for (int i = 0; i < avoiding.size(); i++) {
			PhysicsLink link = avoiding.get(i);
			newBones[i] = link.bone();
			newLimits[i] = (float) Math.toRadians(link.avoidBlocks());
			newTurns[i] = new Quaternionf();
			for (int j = 0; j < bones.length; j++) {
				if (bones[j] == link.bone()) {
					newTurns[i].set(turns[j]);
				}
			}
		}
		bones = newBones;
		limits = newLimits;
		turns = newTurns;
		applied = newApplied;
	}

	public boolean isEmpty() {
		return bones.length == 0 && ragdolls.isEmpty();
	}

	/**
	 * Called on each newly made pose (after animations and physics): adds the ragdolls' turns. The parts that avoid
	 * blocks are turned by {@link #update} on the pose itself, just before it is drawn.
	 */
	public void apply(PoseBuffer pose) {
		for (float[] turn : applied) {
			java.util.Arrays.fill(turn, 0);
		}
		ragdolls.apply(pose);
	}

	/** Lets go of every turn (the wearer is out of reach, or not in a world). */
	public void relax() {
		for (Quaternionf turn : turns) {
			turn.identity();
		}
		ragdolls.relax();
		lastNanos = 0;
	}

	/** Where a part's parent is (blocks, world axes, from the wearer's feet), and the points to check on the part. */
	public interface Placement {
		/** The parent's transform to the wearer's space, or null when the part is not drawn now. */
		Matrix4f parent(int bone);

		/**
		 * Points along the part and every group inside it as they are posed now, in the part's own space (blocks),
		 * or null when it has no geometry (ragdolls use it for the end of a chain).
		 */
		List<Vector3f> points(int bone);

		/** The corners of a group's own geometry, in its own space (blocks); none when it is not drawn now (armor off). */
		Vector3f[] hull(int bone);
	}

	/**
	 * Moves each part's turn for this frame and puts it in {@code pose} itself, just before the pose is drawn (a pose
	 * drawn twice gets the same turns again).
	 *
	 * @param x where the wearer stands in the world (Placement's space is from there)
	 */
	public void update(List<Bone> allBones, PoseBuffer pose, Placement placement, ClientLevel level, double x, double y, double z) {
		long now = System.nanoTime();
		float seconds = lastNanos == 0 ? 0 : Math.min(0.1F, (now - lastNanos) / 1.0e9F);
		lastNanos = now;
		// The turns as they were, in the pose, before anything is placed: groups are placed inside turned parents.
		for (int i = 0; i < bones.length; i++) {
			setTurn(allBones.get(bones[i]), i, turns[i], pose);
		}
		if (seconds > 0) {
			ragdolls.update(allBones, pose, placement, level, x, y, z, seconds);
		}
		if (seconds <= 0) {
			return;
		}
		Where where = new Where(level, x, y, z);
		float release = 1 - (float) Math.exp(-RELEASE * seconds);
		float maxStep = SPEED * seconds;
		// Deepest first (bones come after their parents): a parent's placement does not change until its own turn.
		for (int i = bones.length - 1; i >= 0; i--) {
			Bone bone = allBones.get(bones[i]);
			Matrix4f parent = placement.parent(bones[i]);
			if (parent == null) {
				continue;
			}
			Part part = new Part(where, bone, parent, pose, applied[i], points(allBones, bone.index(), new Matrix4f(), pose, placement));
			Quaternionf turn = new Quaternionf(turns[i]);
			float depth = part.depth(turn);
			if (depth > 0) {
				// Out of what it went into, from where it is.
				Quaternionf out = part.local(solve(where, part.pivot(), part.world(turn), Float.MAX_VALUE)).mul(turn);
				out = limit(turn, out, maxStep, limits[i]);
				for (int tries = 0; tries < 2; tries++) {
					float outDepth = part.depth(out);
					if (outDepth < depth - 1.0e-4F) {
						turn.set(out);
						depth = outDepth;
						break;
					}
					out = new Quaternionf(turn).slerp(out, 0.5F);
				}
			}
			if (depth <= 0 && angle(turn) > 0) {
				// Back toward the animation, as far as stays clear.
				float t = release;
				for (int tries = 0; tries < 4; tries++, t /= 2) {
					Quaternionf back = limit(turn, new Quaternionf(turn).slerp(new Quaternionf(), t), maxStep, limits[i]);
					if (part.depth(back) <= 0) {
						turn.set(back);
						break;
					}
				}
				if (angle(turn) < 1.0e-3F) {
					turn.identity();
				}
			}
			turns[i].set(turn);
			setTurn(bone, i, turn, pose);
		}
	}

	/** At most {@code step} away from {@code from}, and at most {@code limit} from the animation. */
	private static Quaternionf limit(Quaternionf from, Quaternionf to, float step, float limit) {
		Quaternionf result = new Quaternionf(to);
		float total = angle(result);
		if (total > limit) {
			result = new Quaternionf().slerp(result, limit / total);
		}
		float moved = angle(new Quaternionf(from).conjugate().mul(result));
		if (moved > step) {
			result = new Quaternionf(from).slerp(result, step / moved);
		}
		return result;
	}

	/** Puts a part's turn in the pose in place of the one there. */
	private void setTurn(Bone bone, int i, Quaternionf turn, PoseBuffer pose) {
		int o = bone.index() * 3;
		float[] was = applied[i];
		float rx = bone.rotX() + pose.rotation[o] - was[0];
		float ry = bone.rotY() + pose.rotation[o + 1] - was[1];
		float rz = bone.rotZ() + pose.rotation[o + 2] - was[2];
		float[] add = {0, 0, 0};
		if (angle(turn) > 0) {
			Vector3f angles = new Quaternionf(turn).mul(new Quaternionf().rotationZYX(rz, ry, rx)).getEulerAnglesZYX(new Vector3f());
			add = new float[] {wrap(angles.x - rx), wrap(angles.y - ry), wrap(angles.z - rz)};
		}
		pose.add(bone.index(), PoseBuffer.ROTATION, add[0] - was[0], add[1] - was[1], add[2] - was[2]);
		applied[i] = add;
	}

	/**
	 * One part this frame: where its joint is, its animated rotation, and its points (and those of the groups inside
	 * it) in its own space, to try turns with.
	 */
	private static final class Part {
		private final Where where;
		private final Matrix4f joint;
		private final Matrix3f axes = new Matrix3f();
		private final Matrix3f back;
		private final Quaternionf animated;
		private final Vector3f scale;
		private final List<Vector3f> points;

		Part(Where where, Bone bone, Matrix4f parent, PoseBuffer pose, float[] applied, List<Vector3f> points) {
			this.where = where;
			int o = bone.index() * 3;
			joint = new Matrix4f(parent).translate((bone.pivotX() + pose.position[o]) / 16F, (bone.pivotY() + pose.position[o + 1]) / 16F,
				(bone.pivotZ() + pose.position[o + 2]) / 16F);
			animated = new Quaternionf().rotationZYX(bone.rotZ() + pose.rotation[o + 2] - applied[2], bone.rotY() + pose.rotation[o + 1] - applied[1],
				bone.rotX() + pose.rotation[o] - applied[0]);
			scale = new Vector3f(pose.scale[o], pose.scale[o + 1], pose.scale[o + 2]);
			parent.get3x3(axes);
			back = new Matrix3f(axes).invert();
			List<Vector3f> far = new ArrayList<>();
			for (Vector3f point : points) {
				if (point.length() * Math.max(scale.x, Math.max(scale.y, scale.z)) >= NEAR_PIVOT) {
					far.add(point);
				}
			}
			this.points = far;
		}

		Vector3f pivot() {
			return joint.transformPosition(new Vector3f());
		}

		/** The points in the wearer's space with a turn (in the parent's space). */
		List<Vector3f> world(Quaternionf turn) {
			Matrix4f posed = new Matrix4f(joint).rotate(new Quaternionf(turn).mul(animated)).scale(scale);
			List<Vector3f> result = new ArrayList<>(points.size());
			for (Vector3f point : points) {
				result.add(posed.transformPosition(new Vector3f(point)));
			}
			return result;
		}

		/** How deep the points are in blocks altogether with a turn (0: clear). */
		float depth(Quaternionf turn) {
			float total = 0;
			for (Vector3f point : world(turn)) {
				total += BlockAvoidance.depth(where, point);
			}
			return total;
		}

		/** A turn in world axes as a turn in the parent's space (its transform may be mirrored, as entity models are). */
		Quaternionf local(Quaternionf world) {
			return new Matrix3f(back).mul(new Matrix3f().set(world)).mul(axes).getNormalizedRotation(new Quaternionf());
		}
	}

	/** How far a point (the wearer's space) is inside a block: to the nearest face that opens onto free space. */
	private static float depth(Where where, Vector3f point) {
		double px = where.x + point.x;
		double py = where.y + point.y;
		double pz = where.z + point.z;
		BlockPos pos = BlockPos.containing(px, py, pz);
		AABB box = boxAt(where.level, pos, px, py, pz);
		if (box == null) {
			return 0;
		}
		double lx = px - pos.getX();
		double ly = py - pos.getY();
		double lz = pz - pos.getZ();
		double[] depth = {lx - box.minX, box.maxX - lx, ly - box.minY, box.maxY - ly, lz - box.minZ, box.maxZ - lz};
		double best = Double.MAX_VALUE;
		double any = Double.MAX_VALUE;
		for (int face = 0; face < 6; face++) {
			any = Math.min(any, depth[face]);
			double out = depth[face] + OUTSIDE;
			double ox = px + (face == 0 ? -out : face == 1 ? out : 0);
			double oy = py + (face == 2 ? -out : face == 3 ? out : 0);
			double oz = pz + (face == 4 ? -out : face == 5 ? out : 0);
			if (depth[face] < best && boxAt(where.level, BlockPos.containing(ox, oy, oz), ox, oy, oz) == null) {
				best = depth[face];
			}
		}
		return (float) (best == Double.MAX_VALUE ? any + 1 : best) + OUTSIDE;
	}

	/**
	 * The points to keep out of blocks, in the wearer's space: the corners of the part and of every group inside it,
	 * posed as they are about to be drawn (the turns of the groups inside, solved already, included).
	 */
	private static List<Vector3f> points(List<Bone> allBones, int part, Matrix4f posed, PoseBuffer pose, Placement placement) {
		List<Vector3f> points = new ArrayList<>();
		Matrix4f[] placed = new Matrix4f[allBones.size()];
		placed[part] = posed;
		for (int b = part; b < allBones.size() && points.size() < MAX_POINTS; b++) {
			Bone bone = allBones.get(b);
			if (b != part) {
				if (bone.parent() < 0 || placed[bone.parent()] == null) {
					continue;
				}
				int o = b * 3;
				placed[b] = new Matrix4f(placed[bone.parent()])
					.translate((bone.pivotX() + pose.position[o]) / 16F, (bone.pivotY() + pose.position[o + 1]) / 16F, (bone.pivotZ() + pose.position[o + 2]) / 16F)
					.rotate(new Quaternionf().rotationZYX(bone.rotZ() + pose.rotation[o + 2], bone.rotY() + pose.rotation[o + 1], bone.rotX() + pose.rotation[o]))
					.scale(pose.scale[o], pose.scale[o + 1], pose.scale[o + 2]);
			}
			for (Vector3f corner : placement.hull(b)) {
				if (points.size() >= MAX_POINTS) {
					break;
				}
				points.add(placed[b].transformPosition(new Vector3f(corner)));
			}
		}
		return points;
	}

	/**
	 * The smallest turn about {@code pivot} (world axes) that takes the points out of blocks, at most {@code limit}:
	 * a few passes, each turning just far enough to take out the point that needs the most.
	 */
	private static Quaternionf solve(Where where, Vector3f pivot, List<Vector3f> points, float limit) {
		Quaternionf total = new Quaternionf();
		List<Vector3f> moved = new ArrayList<>(points.size());
		for (Vector3f point : points) {
			moved.add(new Vector3f(point).sub(pivot));
		}
		for (int pass = 0; pass < PASSES; pass++) {
			float worst = 0;
			Vector3f axis = null;
			for (Vector3f arm : moved) {
				Exit exit = exit(where, pivot, arm);
				if (exit != null && exit.angle > worst) {
					worst = exit.angle;
					axis = exit.axis;
				}
			}
			if (axis == null) {
				break;
			}
			float room = limit - angle(total);
			if (room <= 1.0e-4F) {
				break;
			}
			Quaternionf step = new Quaternionf().rotationAxis(Math.min(worst, room), axis);
			for (Vector3f arm : moved) {
				step.transform(arm);
			}
			total.premul(step);
		}
		return total;
	}

	/** How to turn a point out of the block it is in: about which axis (world, through the pivot) and how far. */
	private record Exit(Vector3f axis, float angle) {
	}

	/** The turn that takes a point (from the pivot) out through the nearest open face of the block it is in, or null. */
	private static Exit exit(Where where, Vector3f pivot, Vector3f arm) {
		double px = where.x + pivot.x + arm.x;
		double py = where.y + pivot.y + arm.y;
		double pz = where.z + pivot.z + arm.z;
		BlockPos pos = BlockPos.containing(px, py, pz);
		AABB box = boxAt(where.level, pos, px, py, pz);
		if (box == null) {
			return null;
		}
		double lx = px - pos.getX();
		double ly = py - pos.getY();
		double lz = pz - pos.getZ();
		double[] depth = {lx - box.minX, box.maxX - lx, ly - box.minY, box.maxY - ly, lz - box.minZ, box.maxZ - lz};
		float length = arm.length();
		if (length < 1.0e-3F) {
			return null;
		}
		Exit best = null;
		// The faces from the nearest, skipping those that open into another solid block (a floor's sides).
		boolean[] tried = new boolean[6];
		for (int n = 0; n < 6; n++) {
			int face = -1;
			for (int f = 0; f < 6; f++) {
				if (!tried[f] && (face < 0 || depth[f] < depth[face])) {
					face = f;
				}
			}
			tried[face] = true;
			Vector3f normal = new Vector3f(face == 0 ? -1 : face == 1 ? 1 : 0, face == 2 ? -1 : face == 3 ? 1 : 0, face == 4 ? -1 : face == 5 ? 1 : 0);
			double out = depth[face] + OUTSIDE;
			if (boxAt(where.level, BlockPos.containing(px + normal.x * out, py + normal.y * out, pz + normal.z * out),
				px + normal.x * out, py + normal.y * out, pz + normal.z * out) != null) {
				continue;
			}
			best = turnOut(arm, length, normal, (float) out);
			if (best != null) {
				break;
			}
		}
		return best;
	}

	/**
	 * The turn that moves {@code arm} {@code out} further along {@code normal}: toward the normal, in the plane of the
	 * arm and the normal (or upward, when the arm points straight into the face).
	 */
	private static Exit turnOut(Vector3f arm, float length, Vector3f normal, float out) {
		Vector3f along = new Vector3f(arm).div(length);
		Vector3f side = new Vector3f(normal).sub(new Vector3f(along).mul(along.dot(normal)));
		if (side.lengthSquared() < 0.0025F) {
			Vector3f up = Math.abs(along.y) < 0.9F ? new Vector3f(0, 1, 0) : new Vector3f(1, 0, 0);
			side = up.sub(new Vector3f(along).mul(along.dot(up)));
		}
		side.normalize();
		// Turned by t, the arm is cos(t) arm + sin(t) |arm| side: it must gain `out` along the normal.
		float a = arm.dot(normal);
		float b = length * side.dot(normal);
		float c = a + out;
		float r = (float) Math.sqrt(a * a + b * b);
		float phi = (float) Math.atan2(b, a);
		float angle = c >= r ? phi : Math.max(0, phi - (float) Math.acos(c / r));
		if (angle <= 1.0e-4F) {
			return null;
		}
		return new Exit(new Vector3f(along).cross(side).normalize(), angle);
	}

	/** The box of a block's collision shape a point (world blocks) is inside, or null. */
	private static AABB boxAt(ClientLevel level, BlockPos pos, double x, double y, double z) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return null;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return null;
		}
		double lx = x - pos.getX();
		double ly = y - pos.getY();
		double lz = z - pos.getZ();
		for (AABB box : shape.toAabbs()) {
			if (box.contains(lx, ly, lz)) {
				return box;
			}
		}
		return null;
	}

	private static float angle(Quaternionf q) {
		return 2 * (float) Math.acos(Math.min(1, Math.abs(q.w)));
	}

	private static float wrap(float angle) {
		float pi = (float) Math.PI;
		while (angle > pi) {
			angle -= 2 * pi;
		}
		while (angle < -pi) {
			angle += 2 * pi;
		}
		return angle;
	}

	/** The world, and where the wearer stands in it. */
	private record Where(ClientLevel level, double x, double y, double z) {
	}
}
