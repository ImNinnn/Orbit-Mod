package dev.orbit.cosmetic.client.anim;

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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The ragdoll chains of one worn cosmetic (PhysicsLink.Inside#RAGDOLL): a part and the groups inside it hang from each
 * other. Each group's far end (where the group inside it starts, or the end of its own geometry) is a point in the
 * world that falls with gravity, keeps its speed (so it swings when the wearer moves), springs toward where the
 * animated pose puts it, stays as far from the group's joint as in the model and is pushed out of blocks at once. Each
 * group is then turned so it points at its end; the turn is added to the pose for the next frame ({@link #apply}),
 * like the bends of BlockAvoidance, which runs this.
 */
final class RagdollChains {
	/** How fast things fall at gravity 1, in blocks per second per second (the game's falling entities: about 32). */
	private static final float GRAVITY = 24;
	/** How fast a stiffness of 1 pulls the end to the pose, per second. */
	private static final float SPRING = 25;
	/** How fast a damping of 1 takes away the speed, per second. */
	private static final float DRAG = 10;
	/** Further than this from where the pose puts it (blocks), an end starts over there: the wearer moved far at once. */
	private static final double JUMP = 4;
	/** How far outside a block an end is put (blocks). */
	private static final double OUTSIDE = 0.02;

	private record Chain(PhysicsLink link, int[] bones) {
	}

	/** One group's end point (world blocks), its speed (blocks per second) and the turn added to its pose (radians). */
	private static final class End {
		double x;
		double y;
		double z;
		double vx;
		double vy;
		double vz;
		boolean placed;
		float turnX;
		float turnY;
		float turnZ;
		/** The turn added to the pose being drawn: taken away again to find the pose without it. */
		float appliedX;
		float appliedY;
		float appliedZ;
	}

	private List<PhysicsLink> links = List.of();
	private List<PhysicsLink> ragdolls = List.of();
	private List<Bone> chainsFor;
	private List<Chain> chains = List.of();
	private final Map<Integer, End> ends = new HashMap<>();

	/** The cosmetic's moving parts (the ragdolls among them are simulated); ends start over when they change. */
	void setLinks(List<PhysicsLink> value) {
		if (value.equals(links)) {
			return;
		}
		links = List.copyOf(value);
		ragdolls = links.stream().filter(link -> link.inside() == PhysicsLink.Inside.RAGDOLL).toList();
		chainsFor = null;
		ends.clear();
	}

	boolean isEmpty() {
		return ragdolls.isEmpty();
	}

	/** Adds the turns to a pose (after animations and physics). */
	void apply(PoseBuffer pose) {
		for (Map.Entry<Integer, End> entry : ends.entrySet()) {
			End end = entry.getValue();
			end.appliedX = end.turnX;
			end.appliedY = end.turnY;
			end.appliedZ = end.turnZ;
			if (end.turnX != 0 || end.turnY != 0 || end.turnZ != 0) {
				pose.add(entry.getKey(), PoseBuffer.ROTATION, end.turnX, end.turnY, end.turnZ);
			}
		}
	}

	/** Lets go: the chains hang as posed and start over when next simulated. */
	void relax() {
		ends.clear();
	}

	/**
	 * Moves the ends for this frame and the turns for the next.
	 *
	 * @param pose the pose drawn this frame (the turns included)
	 * @param x where the wearer stands in the world (the placement's space is from there, in world axes)
	 */
	void update(List<Bone> bones, PoseBuffer pose, BlockAvoidance.Placement placement, ClientLevel level, double x, double y, double z, float seconds) {
		if (ragdolls.isEmpty()) {
			return;
		}
		if (chainsFor != bones) {
			chainsFor = bones;
			List<Chain> made = new ArrayList<>();
			for (PhysicsLink link : ragdolls) {
				if (link.bone() < bones.size()) {
					made.add(new Chain(link, PhysicsLink.chain(link.bone(), bones, links).stream().mapToInt(Integer::intValue).toArray()));
				}
			}
			chains = made;
		}
		for (Chain chain : chains) {
			Matrix4f root = placement.parent(chain.bones()[0]);
			if (root == null) {
				continue;
			}
			simulate(chain, bones, pose, placement, root, level, x, y, z, seconds);
		}
	}

	private void simulate(Chain chain, List<Bone> bones, PoseBuffer pose, BlockAvoidance.Placement placement, Matrix4f root, ClientLevel level,
		double x, double y, double z, float seconds) {
		PhysicsLink.Ragdoll settings = chain.link().ragdoll();
		// Each group's transform as drawn after this frame (wearer space), for the groups inside it.
		Map<Integer, Matrix4f> placed = new HashMap<>();
		for (int index : chain.bones()) {
			Bone bone = bones.get(index);
			Matrix4f parent = index == chain.bones()[0] ? root : placed.get(bone.parent());
			if (parent == null) {
				continue;
			}
			End end = ends.computeIfAbsent(index, k -> new End());
			int o = index * 3;
			// The pose without this chain's own turn: where the animation and the part's movement put the group. (A
			// player drawn more than once a frame is simulated more than once, with the turn the pose was made with.)
			float rx = bone.rotX() + pose.rotation[o] - end.appliedX;
			float ry = bone.rotY() + pose.rotation[o + 1] - end.appliedY;
			float rz = bone.rotZ() + pose.rotation[o + 2] - end.appliedZ;
			Matrix4f joint = new Matrix4f(parent).translate((bone.pivotX() + pose.position[o]) / 16F, (bone.pivotY() + pose.position[o + 1]) / 16F,
				(bone.pivotZ() + pose.position[o + 2]) / 16F);
			Matrix4f posed = new Matrix4f(joint).rotate(new Quaternionf().rotationZYX(rz, ry, rx)).scale(pose.scale[o], pose.scale[o + 1], pose.scale[o + 2]);
			Vector3f far = farEnd(chain, index, bones, pose, placement);
			Vector3f at = joint.transformPosition(new Vector3f());
			Vector3f want = far == null ? null : posed.transformPosition(new Vector3f(far));
			float length = want == null ? 0 : at.distance(want);
			if (length < 1.0e-3F) {
				// Nothing to point with: it stays as posed.
				end.turnX = end.turnY = end.turnZ = 0;
				placed.put(index, posed);
				continue;
			}
			double jx = x + at.x;
			double jy = y + at.y;
			double jz = z + at.z;
			double wx = x + want.x;
			double wy = y + want.y;
			double wz = z + want.z;
			if (!end.placed || Math.abs(end.x - wx) + Math.abs(end.y - wy) + Math.abs(end.z - wz) > JUMP) {
				end.x = wx;
				end.y = wy;
				end.z = wz;
				end.vx = end.vy = end.vz = 0;
				end.placed = true;
			}
			double fromX = end.x;
			double fromY = end.y;
			double fromZ = end.z;
			// Falls, slows down, moves, and springs toward the pose.
			end.vy -= GRAVITY * settings.gravity() * seconds;
			double keep = Math.exp(-settings.damping() * DRAG * seconds);
			end.x += end.vx * keep * seconds;
			end.y += end.vy * keep * seconds;
			end.z += end.vz * keep * seconds;
			double pull = 1 - Math.exp(-settings.stiffness() * SPRING * seconds);
			end.x += (wx - end.x) * pull;
			end.y += (wy - end.y) * pull;
			end.z += (wz - end.z) * pull;
			// As far from the joint as in the model, and out of blocks.
			keepLength(end, jx, jy, jz, length);
			for (int i = 0; i < 3 && pushOut(level, end); i++) {
				keepLength(end, jx, jy, jz, length);
			}
			// Its speed is how far it went (the joint pulling it along when the wearer moves included).
			end.vx = (end.x - fromX) / seconds;
			end.vy = (end.y - fromY) / seconds;
			end.vz = (end.z - fromZ) / seconds;
			// The turn that points the group from where the pose puts its end to where the end is, in the parent's own
			// axes (the parent's transform may be mirrored, as entity models are, so it is not a plain rotation).
			Matrix4f back = new Matrix4f(parent).invert();
			Vector3f wanted = back.transformDirection(new Vector3f((float) (wx - jx), (float) (wy - jy), (float) (wz - jz))).normalize();
			Vector3f now = back.transformDirection(new Vector3f((float) (end.x - jx), (float) (end.y - jy), (float) (end.z - jz))).normalize();
			Quaternionf local = new Quaternionf().rotationTo(wanted, now).mul(new Quaternionf().rotationZYX(rz, ry, rx));
			Vector3f angles = local.getEulerAnglesZYX(new Vector3f());
			end.turnX = wrap(angles.x - rx);
			end.turnY = wrap(angles.y - ry);
			end.turnZ = wrap(angles.z - rz);
			placed.put(index, new Matrix4f(joint).rotate(new Quaternionf().rotationZYX(rz + end.turnZ, ry + end.turnY, rx + end.turnX))
				.scale(pose.scale[o], pose.scale[o + 1], pose.scale[o + 2]));
		}
	}

	/**
	 * Where a group of the chain ends, in its own space: where the groups of the chain inside it start (the middle of
	 * them), or else the furthest point of its own geometry; null when it has neither.
	 */
	private static Vector3f farEnd(Chain chain, int index, List<Bone> bones, PoseBuffer pose, BlockAvoidance.Placement placement) {
		Vector3f sum = new Vector3f();
		int children = 0;
		for (int other : chain.bones()) {
			if (bones.get(other).parent() == index) {
				Bone child = bones.get(other);
				int o = other * 3;
				sum.add((child.pivotX() + pose.position[o]) / 16F, (child.pivotY() + pose.position[o + 1]) / 16F, (child.pivotZ() + pose.position[o + 2]) / 16F);
				children++;
			}
		}
		if (children > 0) {
			return sum.div(children);
		}
		List<Vector3f> points = placement.points(index);
		Vector3f furthest = null;
		if (points != null) {
			for (Vector3f point : points) {
				if (furthest == null || point.lengthSquared() > furthest.lengthSquared()) {
					furthest = point;
				}
			}
		}
		return furthest;
	}

	private static void keepLength(End end, double jx, double jy, double jz, float length) {
		double dx = end.x - jx;
		double dy = end.y - jy;
		double dz = end.z - jz;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 1.0e-6) {
			// Right on the joint: hang straight down.
			end.x = jx;
			end.y = jy - length;
			end.z = jz;
			return;
		}
		double scale = length / distance;
		end.x = jx + dx * scale;
		end.y = jy + dy * scale;
		end.z = jz + dz * scale;
	}

	/** Moves an end inside a block's collision shape out through the nearest face; false when it is not inside one. */
	private static boolean pushOut(ClientLevel level, End end) {
		BlockPos pos = BlockPos.containing(end.x, end.y, end.z);
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return false;
		}
		double lx = end.x - pos.getX();
		double ly = end.y - pos.getY();
		double lz = end.z - pos.getZ();
		for (AABB box : shape.toAabbs()) {
			if (!box.contains(lx, ly, lz)) {
				continue;
			}
			double[] depth = {lx - box.minX, box.maxX - lx, ly - box.minY, box.maxY - ly, lz - box.minZ, box.maxZ - lz};
			int face = 0;
			for (int i = 1; i < depth.length; i++) {
				if (depth[i] < depth[face]) {
					face = i;
				}
			}
			double by = depth[face] + OUTSIDE;
			if (face == 0) {
				end.x -= by;
			} else if (face == 1) {
				end.x += by;
			} else if (face == 2) {
				end.y -= by;
			} else if (face == 3) {
				end.y += by;
			} else if (face == 4) {
				end.z -= by;
			} else {
				end.z += by;
			}
			return true;
		}
		return false;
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
}
