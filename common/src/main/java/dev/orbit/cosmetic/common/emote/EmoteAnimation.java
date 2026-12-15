package dev.orbit.cosmetic.common.emote;

import dev.orbit.cosmetic.common.anim.AnimationClip;
import dev.orbit.cosmetic.common.anim.AnimationPlayer;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.AnimationTrigger;
import dev.orbit.cosmetic.common.anim.BoneTrack;
import dev.orbit.cosmetic.common.anim.LoopMode;
import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.anim.molang.MolangContext;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * An emote: one emote file, played on the player's body.
 *
 * <p>Emote files have this group tree, with the player model inside for reference:
 * <pre>
 * ROOT              moves the whole player
 * ├── LEFT_LEG
 * ├── RIGHT_LEG
 * └── UPPERHALF     bends everything but the legs, around the bottom of the body
 *     ├── BODY
 *     ├── LEFT_ARM
 *     ├── RIGHT_ARM
 *     └── HEAD
 * </pre>
 * Animating one of the six body part groups moves that part of the player. Any other geometry in the file (a prop
 * held in a hand, for example) is drawn like a cosmetic while the emote plays. Its animations are known by name
 * (Blockbench's own loop mode is ignored): {@code PLAY} plays once at the start; {@code LOOP} (or {@code IDLE}) then
 * loops. Any other animation is named after a player state of Figura's EZAnims script ({@code walk}, {@code sprint},
 * {@code crouch}, {@code jumpup}, {@code attackR}..., see {@link AnimationTrigger}; Orbit's older {@code WALKING},
 * {@code SPRINTING} and {@code BACKWARDS} too) and plays while the player is in that state, with EZAnims' fallbacks,
 * so an emote can replace every vanilla animation. LOOP (else IDLE) plays when no state animation does. Emotes with
 * state animations are always Mobile (see {@link #isMobile}).
 */
public final class EmoteAnimation {
	public static final String PLAY = "PLAY";
	public static final String LOOP = "LOOP";
	/** Another name for {@link #LOOP}. */
	public static final String IDLE = "IDLE";
	/** The group that moves the whole player, and the one that bends the upper half. */
	public static final String ROOT_GROUP = "ROOT";
	public static final String UPPER_GROUP = "UPPERHALF";
	/** The body parts an emote can move, in the order {@link BodyPose} stores them. */
	public static final Anchor[] PARTS = {Anchor.HEAD, Anchor.BODY, Anchor.RIGHT_ARM, Anchor.LEFT_ARM, Anchor.RIGHT_LEG, Anchor.LEFT_LEG};

	/** One animation of the emote, with the body slots it animates. */
	private record Part(AnimationClip clip, boolean[] slots) {
	}

	private final CosmeticModel model;
	/** Bone index of each part's group in the model (then UPPERHALF, then ROOT), or -1. */
	private final int[] slotBones = new int[BodyPose.ROOT + 1];
	private final Part play;
	/** LOOP, else IDLE: what plays after PLAY when no state animation does. */
	private final Part loop;
	/** The state animations (every one but PLAY and LOOP, IDLE included), with their triggers and body slots. */
	private final List<AnimationClip> stateClips = new ArrayList<>();
	private final List<AnimationSettings> stateSettings = new ArrayList<>();
	private final List<boolean[]> stateSlots = new ArrayList<>();
	/** True when a state animation other than IDLE or ALWAYS is there (see {@link #isMobile}). */
	private final boolean mobile;
	private final float[] upperPivot;
	private final float[] rootPivot;

	private EmoteAnimation(CosmeticModel model) {
		this.model = model;
		for (int part = 0; part < PARTS.length; part++) {
			slotBones[part] = partBone(model, PARTS[part]);
		}
		slotBones[BodyPose.UPPER] = namedBone(model, UPPER_GROUP);
		slotBones[BodyPose.ROOT] = namedBone(model, ROOT_GROUP);
		play = part(clip(model, PLAY));
		AnimationClip looping = clip(model, LOOP);
		loop = part(looping != null ? looping : clip(model, IDLE));
		boolean moves = false;
		for (AnimationClip clip : model.animations()) {
			AnimationTrigger trigger = stateOf(clip.name());
			if (trigger == null) {
				continue;
			}
			stateClips.add(clip);
			// Blockbench's loop mode is ignored, as for PLAY and LOOP: states loop, jumps and moments play once.
			stateSettings.add(new AnimationSettings(trigger, trigger.defaultLoop(), 1, trigger.defaultPriority(), false));
			stateSlots.add(part(clip).slots());
			moves |= trigger != AnimationTrigger.IDLE && trigger != AnimationTrigger.ALWAYS;
		}
		mobile = moves;
		upperPivot = pivot(model, slotBones[BodyPose.UPPER], new float[] {0, 12, 0});
		rootPivot = pivot(model, slotBones[BodyPose.ROOT], new float[] {0, 24, 0});
	}

	private Part part(AnimationClip clip) {
		if (clip == null) {
			return null;
		}
		boolean[] slots = new boolean[slotBones.length];
		for (BoneTrack track : clip.tracks()) {
			for (int slot = 0; slot < slotBones.length; slot++) {
				if (slotBones[slot] == track.bone()) {
					slots[slot] = true;
				}
			}
		}
		return new Part(clip, slots);
	}

	/** The emote of a parsed emote file, or null when it is not one (see {@link #problem}). */
	public static EmoteAnimation of(CosmeticModel model) {
		return problem(model) == null ? new EmoteAnimation(model) : null;
	}

	/** What is wrong with a file's animations as an emote, or null when they are fine. */
	public static String problem(CosmeticModel model) {
		List<String> others = new ArrayList<>();
		for (AnimationClip clip : model.animations()) {
			String name = clip.name().toUpperCase(Locale.ROOT);
			if (!name.equals(PLAY) && !name.equals(LOOP) && stateOf(clip.name()) == null) {
				others.add(clip.name());
			}
		}
		if (!others.isEmpty()) {
			return "Emote animations are named PLAY, LOOP, or after a player state (idle, walk, sprint, crouch, jumpup, attackR...); rename or remove "
				+ String.join(", ", others);
		}
		if (clip(model, PLAY) == null && clip(model, LOOP) == null && clip(model, IDLE) == null) {
			return "An emote needs a PLAY animation (plays once), a LOOP animation (loops), or both";
		}
		return null;
	}

	/** The player state an animation plays in (EZAnims names, Orbit's older ones), or null for PLAY, LOOP and other names. */
	private static AnimationTrigger stateOf(String name) {
		String upper = name.toUpperCase(Locale.ROOT);
		if (upper.equals(PLAY) || upper.equals(LOOP)) {
			return null;
		}
		AnimationTrigger trigger = AnimationTrigger.suggest(name);
		return trigger == AnimationTrigger.NONE ? null : trigger;
	}

	private static AnimationClip clip(CosmeticModel model, String name) {
		for (AnimationClip clip : model.animations()) {
			if (clip.name().equalsIgnoreCase(name)) {
				return clip;
			}
		}
		return null;
	}

	private static int partBone(CosmeticModel model, Anchor anchor) {
		for (Bone bone : model.bones()) {
			if (bone.parent() < 0 && bone.anchor() == anchor && bone.name().equals(anchor.name())) {
				return bone.index();
			}
		}
		return -1;
	}

	private static int namedBone(CosmeticModel model, String name) {
		for (Bone bone : model.bones()) {
			if (bone.anchor() == Anchor.ROOT && bone.name().equalsIgnoreCase(name)) {
				return bone.index();
			}
		}
		return -1;
	}

	/** A bone's pivot in model space: the anchor's pivot (the neck) plus the pivots down to it. */
	private static float[] pivot(CosmeticModel model, int index, float[] fallback) {
		if (index < 0) {
			return fallback;
		}
		float[] result = new float[3];
		for (int bone = index; bone >= 0; bone = model.bones().get(bone).parent()) {
			Bone b = model.bones().get(bone);
			result[0] += b.pivotX();
			result[1] += b.pivotY();
			result[2] += b.pivotZ();
		}
		return result;
	}

	public CosmeticModel model() {
		return model;
	}

	/** True when the emote keeps going until stopped (it loops, or moves with the player). */
	public boolean loops() {
		return loop != null || isMobile();
	}

	/**
	 * True when it has animations for player states (walk, crouch, attackR...; IDLE alone is a loop): it then keeps
	 * playing while the player moves.
	 */
	public boolean isMobile() {
		return mobile;
	}

	/**
	 * A player of its state animations for one wearer, or null when it has none. Tick it with the wearer's motion
	 * every game tick and give it to {@link #evaluate}.
	 */
	public AnimationPlayer newStates(long seed) {
		if (stateClips.isEmpty()) {
			return null;
		}
		AnimationPlayer player = new AnimationPlayer(List.copyOf(stateClips), stateSettings.toArray(new AnimationSettings[0]), seed);
		// One state hands over to the next smoothly, as vanilla animations do.
		player.setSmoothing(true);
		return player;
	}

	/** Seconds the PLAY animation lasts (0 without one). */
	public double playSeconds() {
		return play == null ? 0 : play.clip().startDelay() + play.clip().length();
	}

	/** True when the emote moves at least one body part (or the whole player). */
	public boolean movesBody() {
		List<boolean[]> all = new ArrayList<>(stateSlots);
		for (Part part : new Part[] {play, loop}) {
			if (part != null) {
				all.add(part.slots());
			}
		}
		for (boolean[] slots : all) {
			for (boolean slot : slots) {
				if (slot) {
					return true;
				}
			}
		}
		return false;
	}

	/** True once an emote that does not loop has played its PLAY animation to the end. */
	public boolean isFinished(double elapsedSeconds) {
		return !loops() && elapsedSeconds > playSeconds();
	}

	/**
	 * Samples the emote {@code elapsedSeconds} after it started: PLAY, then its state animations for what the player
	 * does (when {@code states} is given, see {@link #newStates}), else LOOP.
	 *
	 * @param time the clock time in ticks, for the state animations
	 * @param props receives the pose of the file's other bones, for drawing its props; the body part and ROOT groups
	 *              are left at rest there because the player carries their motion
	 * @param body receives the offsets of the body parts, the upper half and the whole player
	 */
	public void evaluate(double elapsedSeconds, AnimationPlayer states, double time, MolangContext context, PoseBuffer props, BodyPose body) {
		props.reset();
		body.reset();
		double elapsed = Math.max(0, elapsedSeconds);
		boolean afterPlay = play == null || elapsed > playSeconds();
		if (afterPlay && states != null) {
			states.evaluate(time, context, props);
			boolean[] slots = new boolean[slotBones.length];
			boolean any = false;
			for (int i = 0; i < stateClips.size(); i++) {
				if (states.isShown(i)) {
					any = true;
					for (int slot = 0; slot < slots.length; slot++) {
						slots[slot] |= stateSlots.get(i)[slot];
					}
				}
			}
			if (any) {
				toBody(slots, props, body);
				return;
			}
			props.reset();
		}
		Part part;
		double clipTime;
		boolean looping;
		if (!afterPlay || play != null && loop == null) {
			// PLAY, held on its last frame when nothing follows it.
			part = play;
			clipTime = play.clip().clipTime(elapsed, LoopMode.ONCE);
			looping = false;
		} else if (loop != null) {
			part = loop;
			clipTime = loop.clip().clipTime(elapsed - playSeconds(), LoopMode.LOOP);
			looping = true;
		} else {
			return;
		}
		if (clipTime < 0) {
			return;
		}
		context.resetVariables();
		part.clip().sample(clipTime, looping, context, (bone, channel, x, y, z) -> props.apply(bone, channel, x, y, z, 0));
		toBody(part.slots(), props, body);
	}

	/** Moves the animated body groups' pose from {@code props} to {@code body}, which the player carries. */
	private void toBody(boolean[] slots, PoseBuffer props, BodyPose body) {
		System.arraycopy(upperPivot, 0, body.upperPivot, 0, 3);
		System.arraycopy(rootPivot, 0, body.rootPivot, 0, 3);
		for (int slot = 0; slot < slotBones.length; slot++) {
			int bone = slotBones[slot];
			if (bone < 0 || !slots[slot]) {
				continue;
			}
			int o = bone * 3;
			int p = slot * 3;
			for (int axis = 0; axis < 3; axis++) {
				body.rotation[p + axis] = props.rotation[o + axis];
				body.position[p + axis] = props.position[o + axis];
				body.scale[p + axis] = props.scale[o + axis];
				if (slot != BodyPose.UPPER) {
					// The upper half's own pose stays for geometry placed directly in it; the player carries the rest.
					props.rotation[o + axis] = 0;
					props.position[o + axis] = 0;
					props.scale[o + axis] = 1;
				}
			}
			body.animated[slot] = true;
		}
	}
}
