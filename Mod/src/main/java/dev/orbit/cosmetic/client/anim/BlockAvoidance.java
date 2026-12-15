package dev.orbit.cosmetic.client.anim;

import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.model.Bone;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.List;

/**
 * Bends a worn cosmetic's movement parts away from blocks they would go into (PhysicsLink#avoidBlocks): a tail
 * lifts off the floor, a cape slides along a wall. Where each part is drawn, points along it and the groups inside it
 * are checked against the blocks' collision shapes; while any is inside, the part bends a step
 * further around its pivot, about X or Z, whichever way frees a point at the smallest angle, up to its limit; once
 * clear it eases back while that stays clear. The bend is added to the part's pose for the next frame ({@link #apply}). The
 * deepest parts are checked first, and a part waits while a part inside it is still bending away: in a chain the tip
 * bends first, and only once it is as far as it goes does the group before it bend, back to the first.
 */
public final class BlockAvoidance {
	/** The steps in which each way is tried before bending that way. */
	private static final float LOOK_AHEAD = (float) Math.toRadians(15);
	/** How fast a part bends with no resistance, in radians per second. */
	private static final float SPEED = (float) Math.toRadians(300);

	private int[] bones = new int[0];
	private float[] limits = new float[0];
	private float[] speeds = new float[0];
	private float[] bendX = new float[0];
	private float[] bendZ = new float[0];
	private long lastNanos;
	private List<PhysicsLink> links = List.of();
	/** The ragdoll parts, simulated here too: they meet blocks the same way, every frame. */
	private final RagdollChains ragdolls = new RagdollChains();

	/** The movement parts to look after (those with PhysicsLink#avoidBlocks), keeping the bends of parts still there. */
	public void setLinks(List<PhysicsLink> value) {
		if (value.equals(links)) {
			return;
		}
		links = List.copyOf(value);
		ragdolls.setLinks(links);
		List<PhysicsLink> avoiding = links.stream().filter(link -> link.avoidBlocks() > 0 && link.inside() != PhysicsLink.Inside.RAGDOLL).sorted((a, b) -> Integer.compare(a.bone(), b.bone())).toList();
		int[] newBones = new int[avoiding.size()];
		float[] newLimits = new float[avoiding.size()];
		float[] newSpeeds = new float[avoiding.size()];
		float[] newX = new float[avoiding.size()];
		float[] newZ = new float[avoiding.size()];
		for (int i = 0; i < avoiding.size(); i++) {
			PhysicsLink link = avoiding.get(i);
			newBones[i] = link.bone();
			newLimits[i] = (float) Math.toRadians(link.avoidBlocks());
			// The part's own resistance (the stiffest of its moving axes) slows the bend, as it slows its movement.
			float resistance = (float) link.axes().stream().filter(AxisDrive::active).mapToDouble(AxisDrive::resistance).max().orElse(0.5);
			newSpeeds[i] = SPEED * Math.max(0.15F, 1 - Math.min(1, resistance / AxisDrive.MAX_RESISTANCE));
			for (int j = 0; j < bones.length; j++) {
				if (bones[j] == link.bone()) {
					newX[i] = Math.max(-newLimits[i], Math.min(newLimits[i], bendX[j]));
					newZ[i] = Math.max(-newLimits[i], Math.min(newLimits[i], bendZ[j]));
				}
			}
		}
		bones = newBones;
		limits = newLimits;
		speeds = newSpeeds;
		bendX = newX;
		bendZ = newZ;
	}

	public boolean isEmpty() {
		return bones.length == 0 && ragdolls.isEmpty();
	}

	/** Adds the current bends to a pose (after animations and physics). */
	public void apply(PoseBuffer pose) {
		for (int i = 0; i < bones.length; i++) {
			if (bendX[i] != 0 || bendZ[i] != 0) {
				pose.add(bones[i], PoseBuffer.ROTATION, bendX[i], 0, bendZ[i]);
			}
		}
		ragdolls.apply(pose);
	}

	/** Lets go of every bend (the wearer is out of reach, or not in a world). */
	public void relax() {
		java.util.Arrays.fill(bendX, 0);
		java.util.Arrays.fill(bendZ, 0);
		ragdolls.relax();
		lastNanos = 0;
	}

	/** Where a part's parent is (blocks, world axes, from the wearer's feet), and the points to check on the part. */
	public interface Placement {
		/** The parent's transform to the wearer's space, or null when the part is not drawn now. */
		Matrix4f parent(int bone);

		/**
		 * Points along the part and every group inside it as they are posed now, in the part's own space (blocks),
		 * or null when it has no geometry: a tendril made of a chain of groups is checked all along.
		 */
		List<Vector3f> points(int bone);
	}

	/**
	 * Checks the parts against the world as they are drawn this frame, and moves their bends for the next.
	 *
	 * @param pose the pose they are drawn with (the bends included)
	 * @param x where the wearer stands in the world (Placement's space is from there)
	 */
	public void update(List<Bone> allBones, PoseBuffer pose, Placement placement, ClientLevel level, double x, double y, double z) {
		long now = System.nanoTime();
		float seconds = lastNanos == 0 ? 0 : Math.min(0.1F, (now - lastNanos) / 1.0e9F);
		lastNanos = now;
		if (seconds <= 0) {
			return;
		}
		ragdolls.update(allBones, pose, placement, level, x, y, z, seconds);
		// Whether each part bent away from a block this frame (its parent waits for it).
		boolean[] bending = new boolean[bones.length];
		for (int i = bones.length - 1; i >= 0; i--) {
			Bone bone = allBones.get(bones[i]);
			Matrix4f parent = placement.parent(bones[i]);
			List<Vector3f> reach = placement.points(bones[i]);
			if (parent == null || reach == null || reach.isEmpty()) {
				continue;
			}
			float step = speeds[i] * seconds;
			Where where = new Where(level, x, y, z);
			int inside = inside(where, parent, bone, pose, reach, 0, 0);
			if (inside > 0 && innerBending(allBones, bending, i)) {
				continue;
			}
			if (inside > 0) {
				// Look further and further each way (up to the limit), and bend toward the way that frees a point soonest.
				float[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
				int best = -1;
				float soonest = Float.MAX_VALUE;
				for (int w = 0; w < ways.length; w++) {
					for (float angle = LOOK_AHEAD; angle < soonest; angle += LOOK_AHEAD) {
						float turnX = ways[w][0] * angle;
						float turnZ = ways[w][1] * angle;
						if (Math.abs(bendX[i] + turnX) > limits[i] + 1.0e-4F || Math.abs(bendZ[i] + turnZ) > limits[i] + 1.0e-4F) {
							break;
						}
						if (inside(where, parent, bone, pose, reach, turnX, turnZ) < inside) {
							soonest = angle;
							best = w;
							break;
						}
					}
				}
				if (best >= 0) {
					bendX[i] = clamp(bendX[i] + ways[best][0] * step, limits[i]);
					bendZ[i] = clamp(bendZ[i] + ways[best][1] * step, limits[i]);
					bending[i] = true;
				}
			} else if (bendX[i] != 0 || bendZ[i] != 0) {
				// Clear: ease back toward the part's own pose while that stays clear.
				float backX = -Math.signum(bendX[i]) * Math.min(step, Math.abs(bendX[i]));
				float backZ = -Math.signum(bendZ[i]) * Math.min(step, Math.abs(bendZ[i]));
				if (inside(where, parent, bone, pose, reach, backX, backZ) == 0) {
					bendX[i] += backX;
					bendZ[i] += backZ;
				}
			}
		}
	}

	/** Whether a part inside part {@code i} (bones are sorted, so it comes later) bent away from a block this frame. */
	private boolean innerBending(List<Bone> allBones, boolean[] bending, int i) {
		for (int j = i + 1; j < bones.length; j++) {
			if (bending[j]) {
				for (int b = allBones.get(bones[j]).parent(); b >= 0; b = allBones.get(b).parent()) {
					if (b == bones[i]) {
						return true;
					}
				}
			}
		}
		return false;
	}

	private static float clamp(float value, float limit) {
		return Math.max(-limit, Math.min(limit, value));
	}

	/** The world, and where the wearer stands in it. */
	private record Where(ClientLevel level, double x, double y, double z) {
	}

	/** How many points along the part are inside blocks with its rotation changed by {@code x} and {@code z}. */
	private static int inside(Where where, Matrix4f parent, Bone bone, PoseBuffer pose, List<Vector3f> points, float x, float z) {
		int o = bone.index() * 3;
		Matrix4f world = new Matrix4f(parent)
			.translate((bone.pivotX() + pose.position[o]) / 16F, (bone.pivotY() + pose.position[o + 1]) / 16F, (bone.pivotZ() + pose.position[o + 2]) / 16F)
			.rotate(new Quaternionf().rotationZYX(bone.rotZ() + pose.rotation[o + 2] + z, bone.rotY() + pose.rotation[o + 1], bone.rotX() + pose.rotation[o] + x))
			.scale(pose.scale[o], pose.scale[o + 1], pose.scale[o + 2]);
		int count = 0;
		Vector3f point = new Vector3f();
		for (Vector3f at : points) {
			world.transformPosition(point.set(at));
			if (solid(where.level(), where.x() + point.x, where.y() + point.y, where.z() + point.z)) {
				count++;
			}
		}
		return count;
	}

	/** Whether a point (world blocks) is inside a block's collision shape. */
	private static boolean solid(ClientLevel level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return false;
		}
		double localX = x - pos.getX();
		double localY = y - pos.getY();
		double localZ = z - pos.getZ();
		for (AABB box : shape.toAabbs()) {
			if (box.contains(localX, localY, localZ)) {
				return true;
			}
		}
		return false;
	}
}
