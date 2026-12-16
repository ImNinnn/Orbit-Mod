package dev.orbit.cosmetic.common.anim;

import dev.orbit.cosmetic.common.model.Bone;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Makes one part (bone) of a cosmetic react to the wearer's movement, like a cape lifting while running.
 * Axes are in Blockbench terms: position X, Y, Z (pixels) then rotation X, Y, Z (degrees).
 *
 * @param bone index into the model's bones
 * @param avoidBlocks how far the part may bend away from blocks it would go into, in degrees (0: it goes through
 *                    them); see {@link #MAX_AVOID_BLOCKS}
 * @param inside whether the groups inside the part move too, each like the part (a tail made of segments curls)
 * @param followDelay with {@code inside}: how many ticks each group inside reacts later than the group it is in, so
 *                    the movement runs down the chain like a wave (0: all at once); see {@link #MAX_FOLLOW_DELAY}
 * @param lag how many ticks behind the wearer's movement this part reacts: set by {@link #expand} on the groups a
 *            part's movement is passed to, 0 in what is saved and sent
 * @param ragdoll with {@code inside} {@link Inside#RAGDOLL}: how the chain hangs and springs back
 * @param when while the axes move the part (the groups of its chain too); otherwise it eases back to rest
 */
public record PhysicsLink(int bone, List<AxisDrive> axes, int avoidBlocks, Inside inside, int followDelay, int lag, Ragdoll ragdoll, ActionCondition when) {
	public static final int AXES = 6;
	/** The most a part bends away from blocks, in degrees. */
	public static final int MAX_AVOID_BLOCKS = 90;
	/** The longest a group inside waits for the group it is in, in ticks (half a second). */
	public static final int MAX_FOLLOW_DELAY = 10;
	/** The longest any group lags behind the wearer, in ticks (however deep the chain). */
	public static final int MAX_LAG = 100;
	public static final String[] AXIS_NAMES = {"position_x", "position_y", "position_z", "rotation_x", "rotation_y", "rotation_z"};

	/** How a part's movement is given to the groups inside it. */
	public enum Inside {
		/** Only the part moves; the groups inside go with it, stiffly. */
		OFF,
		/** The part's settings are shared out: each group of a chain of n moves 1/n as much, so the tip ends where a stiff part's would, along a curve. */
		SPLIT,
		/** Each group moves as much as the part: a chain curls further the more groups it has. */
		EACH,
		/**
		 * The part and the groups inside it hang from each other like a ragdoll: they fall with gravity, swing with the
		 * wearer's movement, spring back toward their modelled (and animated) pose and slide around blocks.
		 */
		RAGDOLL
	}

	/**
	 * How a ragdoll chain behaves.
	 *
	 * @param stiffness 0 hangs loose like a rope, 1 springs back to the modelled pose almost at once
	 * @param gravity how strongly it falls, 1 as things fall in the game, up to {@link #MAX_GRAVITY}
	 * @param damping 0 swings on and on, 1 settles quickly, up to {@link #MAX_DAMPING} (stiff as if in honey)
	 */
	public record Ragdoll(float stiffness, float gravity, float damping) {
		public static final float MAX_GRAVITY = 2;
		public static final float MAX_DAMPING = 3;
		public static final Ragdoll DEFAULT = new Ragdoll(0.3F, 1, 0.3F);

		public Ragdoll {
			stiffness = clamp01(stiffness, 0.3F);
			gravity = Float.isFinite(gravity) ? Math.max(0, Math.min(MAX_GRAVITY, gravity)) : 1;
			damping = Float.isFinite(damping) ? Math.max(0, Math.min(MAX_DAMPING, damping)) : 0.3F;
		}

		private static float clamp01(float value, float fallback) {
			return Float.isFinite(value) ? Math.max(0, Math.min(1, value)) : fallback;
		}
	}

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
		if (inside == null) {
			inside = Inside.OFF;
		}
		followDelay = Math.max(0, Math.min(MAX_FOLLOW_DELAY, followDelay));
		lag = Math.max(0, Math.min(MAX_LAG, lag));
		if (ragdoll == null) {
			ragdoll = Ragdoll.DEFAULT;
		}
		if (when == null) {
			when = ActionCondition.ALWAYS;
		}
	}

	public PhysicsLink(int bone, List<AxisDrive> axes) {
		this(bone, axes, 0);
	}

	public PhysicsLink(int bone, List<AxisDrive> axes, int avoidBlocks) {
		this(bone, axes, avoidBlocks, Inside.OFF, 0, 0, Ragdoll.DEFAULT, ActionCondition.ALWAYS);
	}

	public PhysicsLink(int bone, List<AxisDrive> axes, int avoidBlocks, Inside inside, int followDelay, int lag, Ragdoll ragdoll) {
		this(bone, axes, avoidBlocks, inside, followDelay, lag, ragdoll, ActionCondition.ALWAYS);
	}

	public PhysicsLink withAvoidBlocks(int degrees) {
		return new PhysicsLink(bone, axes, degrees, inside, followDelay, lag, ragdoll, when);
	}

	public PhysicsLink withInside(Inside value, int delay) {
		return new PhysicsLink(bone, axes, avoidBlocks, value, delay, lag, ragdoll, when);
	}

	public PhysicsLink withRagdoll(Ragdoll value) {
		return new PhysicsLink(bone, axes, avoidBlocks, Inside.RAGDOLL, followDelay, lag, value, when);
	}

	public PhysicsLink withWhen(ActionCondition value) {
		return new PhysicsLink(bone, axes, avoidBlocks, inside, followDelay, lag, ragdoll, value);
	}

	public static PhysicsLink empty(int bone) {
		return new PhysicsLink(bone, null);
	}

	public PhysicsLink withAxis(int axis, AxisDrive drive) {
		AxisDrive[] copy = axes.toArray(new AxisDrive[0]);
		copy[axis] = drive;
		return new PhysicsLink(bone, List.of(copy), avoidBlocks, inside, followDelay, lag, ragdoll, when);
	}

	/** Whether the part moves at all: with the wearer's movement, or away from blocks. */
	public boolean active() {
		return avoidBlocks > 0 || axes.stream().anyMatch(AxisDrive::active);
	}

	/**
	 * The parts that actually move: a part whose movement goes to the groups inside it ({@link #inside}) becomes one
	 * part for itself and one for each group inside, those deeper lagging further behind. A group inside that is a
	 * movement part of its own keeps its own settings, for itself and what is inside it. A ragdoll part stays one part
	 * (its axes move it as a stiff part would; the groups inside are simulated, see {@link #chain}).
	 */
	public static List<PhysicsLink> expand(List<PhysicsLink> links, List<Bone> bones) {
		if (links.stream().allMatch(link -> link.inside == Inside.OFF || link.inside == Inside.RAGDOLL)) {
			return links;
		}
		Set<Integer> own = new HashSet<>();
		for (PhysicsLink link : links) {
			own.add(link.bone);
		}
		List<PhysicsLink> result = new ArrayList<>();
		for (PhysicsLink link : links) {
			if (link.inside == Inside.OFF || link.inside == Inside.RAGDOLL || link.bone < 0 || link.bone >= bones.size()) {
				result.add(link);
				continue;
			}
			int[] depth = depths(link.bone, bones, own);
			int deepest = 0;
			for (int d : depth) {
				deepest = Math.max(deepest, d);
			}
			float share = link.inside == Inside.SPLIT ? 1F / (deepest + 1) : 1;
			List<AxisDrive> axes = new ArrayList<>(AXES);
			for (AxisDrive drive : link.axes) {
				axes.add(new AxisDrive(drive.source(), drive.strength() * share, drive.min() * share, drive.max() * share, drive.resistance()));
			}
			for (int b = link.bone; b < bones.size(); b++) {
				if (depth[b] >= 0) {
					result.add(new PhysicsLink(b, axes, link.avoidBlocks, Inside.OFF, 0, depth[b] * link.followDelay, Ragdoll.DEFAULT, link.when));
				}
			}
		}
		return result;
	}

	/**
	 * The groups of a part's chain: the part and every group inside it, parents before what is inside them, leaving
	 * out the groups that are movement parts of their own (and what is inside those).
	 */
	public static List<Integer> chain(int part, List<Bone> bones, List<PhysicsLink> links) {
		Set<Integer> own = new HashSet<>();
		for (PhysicsLink link : links) {
			own.add(link.bone);
		}
		List<Integer> result = new ArrayList<>();
		if (part < 0 || part >= bones.size()) {
			return result;
		}
		int[] depth = depths(part, bones, own);
		for (int b = part; b < bones.size(); b++) {
			if (depth[b] >= 0) {
				result.add(b);
			}
		}
		return result;
	}

	/** How deep each group is under {@code part} (bones come after their parents); -1 for groups not in its chain. */
	private static int[] depths(int part, List<Bone> bones, Set<Integer> own) {
		int[] depth = new int[bones.size()];
		Arrays.fill(depth, -1);
		depth[part] = 0;
		for (int b = part + 1; b < bones.size(); b++) {
			int parent = bones.get(b).parent();
			if (parent >= 0 && depth[parent] >= 0 && !own.contains(b)) {
				depth[b] = depth[parent] + 1;
			}
		}
		return depth;
	}
}
