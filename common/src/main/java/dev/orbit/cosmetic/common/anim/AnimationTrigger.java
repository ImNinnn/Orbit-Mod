package dev.orbit.cosmetic.common.anim;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Player states an animation can be assigned to: the states of Figura's EZAnims script, under its names, so Figura
 * models convert as they are, plus {@link #ALWAYS} and {@link #RANDOM}. Ordinals are part of the network protocol
 * ({@code EquipCodec} format 2): append only.
 *
 * <p>Each state has fallbacks, as in EZAnims: when a cosmetic has no animation for a state that is active, the first
 * fallback it has an animation for plays instead (a sprint plays the walk animation when there is no sprint one).
 * See {@link #resolve}.
 *
 * <p>Hand actions ({@link Group#RIGHT_HAND}, {@link Group#LEFT_HAND}) play together with the states; priority decides
 * which animation moves a bone both touch.
 */
public enum AnimationTrigger {
	/** Not assigned: the animation never plays. */
	NONE("none", Group.OTHER, 0, LoopMode.LOOP),
	/** Plays all the time. */
	ALWAYS("always", Group.OTHER, 0, LoopMode.LOOP),
	/**
	 * Plays once at random moments, waiting a random time between plays (see {@link AnimationSettings#minWait()}).
	 * The schedule is derived from the shared game time, so every client plays it at the same moment.
	 */
	RANDOM("random", Group.OTHER, 15, LoopMode.ONCE),

	IDLE("idle", Group.MOVING, 10, LoopMode.LOOP),
	WALK("walk", Group.MOVING, 20, LoopMode.LOOP),
	WALKBACK("walkback", Group.MOVING, 25, LoopMode.LOOP),
	SPRINT("sprint", Group.MOVING, 30, LoopMode.LOOP),

	JUMPUP("jumpup", Group.JUMPING, 70, LoopMode.ONCE),
	JUMPDOWN("jumpdown", Group.JUMPING, 70, LoopMode.ONCE),
	WALKJUMPUP("walkjumpup", Group.JUMPING, 70, LoopMode.ONCE),
	WALKJUMPDOWN("walkjumpdown", Group.JUMPING, 70, LoopMode.ONCE),
	SPRINTJUMPUP("sprintjumpup", Group.JUMPING, 70, LoopMode.ONCE),
	SPRINTJUMPDOWN("sprintjumpdown", Group.JUMPING, 70, LoopMode.ONCE),
	FALL("fall", Group.JUMPING, 60, LoopMode.LOOP),

	CROUCH("crouch", Group.CROUCHING, 40, LoopMode.LOOP),
	CROUCHWALK("crouchwalk", Group.CROUCHING, 40, LoopMode.LOOP),
	CROUCHWALKBACK("crouchwalkback", Group.CROUCHING, 40, LoopMode.LOOP),
	CROUCHJUMPUP("crouchjumpup", Group.CROUCHING, 70, LoopMode.ONCE),
	CROUCHJUMPDOWN("crouchjumpdown", Group.CROUCHING, 70, LoopMode.ONCE),
	CROUCHFALL("crouchfall", Group.CROUCHING, 60, LoopMode.LOOP),

	ELYTRA("elytra", Group.FLYING, 50, LoopMode.LOOP),
	ELYTRADOWN("elytradown", Group.FLYING, 50, LoopMode.LOOP),
	FLY("fly", Group.FLYING, 50, LoopMode.LOOP),
	FLYWALK("flywalk", Group.FLYING, 50, LoopMode.LOOP),
	FLYWALKBACK("flywalkback", Group.FLYING, 50, LoopMode.LOOP),
	FLYSPRINT("flysprint", Group.FLYING, 50, LoopMode.LOOP),
	FLYUP("flyup", Group.FLYING, 50, LoopMode.LOOP),
	FLYDOWN("flydown", Group.FLYING, 50, LoopMode.LOOP),

	SWIM("swim", Group.WATER, 50, LoopMode.LOOP),
	CRAWL("crawl", Group.WATER, 50, LoopMode.LOOP),
	CRAWLSTILL("crawlstill", Group.WATER, 50, LoopMode.LOOP),
	WATER("water", Group.WATER, 45, LoopMode.LOOP),
	WATERWALK("waterwalk", Group.WATER, 45, LoopMode.LOOP),
	WATERWALKBACK("waterwalkback", Group.WATER, 45, LoopMode.LOOP),
	WATERUP("waterup", Group.WATER, 45, LoopMode.LOOP),
	WATERDOWN("waterdown", Group.WATER, 45, LoopMode.LOOP),
	WATERCROUCH("watercrouch", Group.WATER, 45, LoopMode.LOOP),
	WATERCROUCHWALK("watercrouchwalk", Group.WATER, 45, LoopMode.LOOP),
	WATERCROUCHWALKBACK("watercrouchwalkback", Group.WATER, 45, LoopMode.LOOP),
	WATERCROUCHUP("watercrouchup", Group.WATER, 45, LoopMode.LOOP),
	WATERCROUCHDOWN("watercrouchdown", Group.WATER, 45, LoopMode.LOOP),

	CLIMB("climb", Group.CLIMBING, 45, LoopMode.LOOP),
	CLIMBSTILL("climbstill", Group.CLIMBING, 45, LoopMode.LOOP),
	CLIMBDOWN("climbdown", Group.CLIMBING, 45, LoopMode.LOOP),
	CLIMBCROUCH("climbcrouch", Group.CLIMBING, 45, LoopMode.LOOP),
	CLIMBCROUCHWALK("climbcrouchwalk", Group.CLIMBING, 45, LoopMode.LOOP),

	SIT("sit", Group.SITTING, 40, LoopMode.LOOP),
	SITMOVE("sitmove", Group.SITTING, 40, LoopMode.LOOP),
	SITMOVEBACK("sitmoveback", Group.SITTING, 40, LoopMode.LOOP),
	SITJUMPUP("sitjumpup", Group.SITTING, 70, LoopMode.ONCE),
	SITJUMPDOWN("sitjumpdown", Group.SITTING, 70, LoopMode.ONCE),
	SITPASS("sitpass", Group.SITTING, 40, LoopMode.LOOP),

	/** Spinning with a Riptide trident. */
	TRIDENT("trident", Group.OTHER, 55, LoopMode.LOOP),
	SLEEP("sleep", Group.OTHER, 55, LoopMode.LOOP),
	/** Plays once each time the player takes damage. */
	HURT("hurt", Group.OTHER, 80, LoopMode.ONCE),
	DEATH("death", Group.OTHER, 90, LoopMode.ONCE),

	/** Plays once each time the player hits a creature or player with that hand. */
	ATTACK_R("attackR", Group.RIGHT_HAND, 75, LoopMode.ONCE),
	ATTACK_L("attackL", Group.LEFT_HAND, 75, LoopMode.ONCE),
	/** While breaking a block with that hand. */
	MINE_R("mineR", Group.RIGHT_HAND, 35, LoopMode.LOOP),
	MINE_L("mineL", Group.LEFT_HAND, 35, LoopMode.LOOP),
	/** While holding something in that hand (and not using an item or holding a loaded crossbow). */
	HOLD_R("holdR", Group.RIGHT_HAND, 15, LoopMode.LOOP),
	HOLD_L("holdL", Group.LEFT_HAND, 15, LoopMode.LOOP),
	EAT_R("eatR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	EAT_L("eatL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	DRINK_R("drinkR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	DRINK_L("drinkL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Raising a shield. */
	BLOCK_R("blockR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	BLOCK_L("blockL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Drawing a bow. */
	BOW_R("bowR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	BOW_L("bowL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Loading a crossbow. */
	LOAD_R("loadR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	LOAD_L("loadL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Holding a loaded crossbow. */
	CROSS_R("crossR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	CROSS_L("crossL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Raising a trident (or a spear) to throw it. */
	SPEAR_R("spearR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	SPEAR_L("spearL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	SPYGLASS_R("spyglassR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	SPYGLASS_L("spyglassL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	/** Blowing a goat horn. */
	HORN_R("hornR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	HORN_L("hornL", Group.LEFT_HAND, 65, LoopMode.LOOP),
	BRUSH_R("brushR", Group.RIGHT_HAND, 65, LoopMode.LOOP),
	BRUSH_L("brushL", Group.LEFT_HAND, 65, LoopMode.LOOP);

	/** Where a trigger is listed in menus. */
	public enum Group {
		MOVING, JUMPING, CROUCHING, FLYING, WATER, CLIMBING, SITTING, OTHER, RIGHT_HAND, LEFT_HAND
	}

	private static final AnimationTrigger[] VALUES = values();
	private static final Map<String, AnimationTrigger> BY_NAME = new HashMap<>();
	/**
	 * Fallbacks per trigger, tried in order when a cosmetic has no animation for it. An entry marked {@code exact} is
	 * only taken when the cosmetic has an animation for that very trigger; the others are followed further.
	 */
	private static final Fallback[][] FALLBACKS = new Fallback[VALUES.length][];

	private record Fallback(AnimationTrigger to, boolean exact) {
	}

	static {
		for (AnimationTrigger trigger : VALUES) {
			BY_NAME.put(key(trigger.id), trigger);
			FALLBACKS[trigger.ordinal()] = new Fallback[0];
		}
		// Orbit's names before the EZAnims ones; files and saved settings made with them keep working.
		alias(IDLE, "STAND", "STANDING");
		alias(WALK, "WALKING", "MOVE", "MOVING");
		alias(SPRINT, "SPRINTING", "RUN", "RUNNING");
		alias(WALKBACK, "BACKWARDS", "BACKWARD", "REVERSE", "WALKBACKWARDS", "WALK_BACKWARDS");
		alias(JUMPUP, "JUMP", "JUMPING");
		alias(FALL, "FALLING");
		alias(CROUCH, "SNEAK", "SNEAKING", "SHIFT", "CROUCHING");
		alias(SWIM, "SWIMMING");
		alias(FLY, "FLYING");
		alias(ELYTRA, "GLIDE", "GLIDING");
		alias(HURT, "DAMAGE", "DAMAGED", "OUCH");
		alias(ATTACK_R, "ATTACK", "ATTACKING", "SWING", "STRIKE", "PUNCH", "SLASH");
		alias(MINE_R, "MINE", "MINING", "DIG", "DIGGING", "BREAK", "BREAKING");
		alias(ALWAYS, "PASSIVE", "AMBIENT", "CONSTANT");
		alias(RANDOM, "FIDGET", "OCCASIONAL");
		alias(SLEEP, "SLEEPING");
		alias(DEATH, "DIE", "DEAD", "DYING");

		// As in EZAnims: a more particular state hands over to a more general one.
		fallback(WALKBACK, WALK);
		fallback(SPRINT, WALK);
		fallback(JUMPUP, IDLE);
		fallback(JUMPDOWN, JUMPUP);
		fallback(FALL, JUMPDOWN);
		// Jumps while moving use a plain jump animation if there is one, else keep the movement's.
		fallbackExact(WALKJUMPUP, JUMPUP);
		fallback(WALKJUMPUP, WALK);
		fallbackExact(WALKJUMPDOWN, JUMPDOWN);
		fallbackExact(WALKJUMPDOWN, JUMPUP);
		fallback(WALKJUMPDOWN, WALKJUMPUP);
		fallbackExact(SPRINTJUMPUP, JUMPUP);
		fallback(SPRINTJUMPUP, SPRINT);
		fallbackExact(SPRINTJUMPDOWN, JUMPDOWN);
		fallbackExact(SPRINTJUMPDOWN, JUMPUP);
		fallback(SPRINTJUMPDOWN, SPRINTJUMPUP);

		fallback(CROUCH, IDLE);
		fallback(CROUCHWALK, CROUCH);
		fallback(CROUCHWALKBACK, CROUCHWALK);
		fallbackExact(CROUCHJUMPUP, JUMPUP);
		fallback(CROUCHJUMPUP, CROUCHWALK);
		fallbackExact(CROUCHJUMPDOWN, JUMPDOWN);
		fallback(CROUCHJUMPDOWN, CROUCHJUMPUP);
		fallback(CROUCHFALL, FALL);

		// Orbit's old FLY also covered elytras, so an elytra flight uses a fly animation before a walk one.
		fallbackExact(ELYTRA, FLY);
		fallback(ELYTRA, WALK);
		fallback(ELYTRADOWN, ELYTRA);
		fallback(FLY, IDLE);
		fallback(FLYWALK, FLY);
		fallback(FLYWALKBACK, FLYWALK);
		fallback(FLYSPRINT, FLYWALK);
		fallback(FLYUP, FLYWALK);
		fallback(FLYDOWN, FLYWALK);

		fallback(SWIM, WALK);
		fallback(CRAWL, SWIM);
		fallback(CRAWLSTILL, CRAWL);
		fallback(WATER, IDLE);
		fallbackExact(WATERWALK, WATER);
		fallback(WATERWALK, WALK);
		fallback(WATERWALKBACK, WATERWALK);
		fallback(WATERUP, WATERWALK);
		fallback(WATERDOWN, WATERWALK);
		fallback(WATERCROUCH, CROUCH);
		fallbackExact(WATERCROUCHWALK, WATERCROUCH);
		fallback(WATERCROUCHWALK, CROUCHWALK);
		fallbackExact(WATERCROUCHWALKBACK, WATERCROUCHWALK);
		fallback(WATERCROUCHWALKBACK, CROUCHWALKBACK);
		fallback(WATERCROUCHUP, WATERCROUCHDOWN);
		fallback(WATERCROUCHDOWN, WATERCROUCH);

		fallback(CLIMB, WALK);
		fallback(CLIMBSTILL, CLIMB);
		fallback(CLIMBDOWN, CLIMB);
		fallback(CLIMBCROUCH, CROUCH);
		fallback(CLIMBCROUCHWALK, CLIMBCROUCH);

		fallback(SIT, IDLE);
		fallback(SITMOVE, SIT);
		fallback(SITMOVEBACK, SITMOVE);
		fallback(SITJUMPUP, SITMOVE);
		fallback(SITJUMPDOWN, SITJUMPUP);
		fallback(SITPASS, SIT);

		fallback(TRIDENT, JUMPUP);
		fallback(SLEEP, IDLE);
	}

	private final String id;
	private final Group group;
	private final int defaultPriority;
	private final LoopMode defaultLoop;

	AnimationTrigger(String id, Group group, int defaultPriority, LoopMode defaultLoop) {
		this.id = id;
		this.group = group;
		this.defaultPriority = defaultPriority;
		this.defaultLoop = defaultLoop;
	}

	/** The EZAnims name ({@code walkback}, {@code attackR}): shown in menus and written to settings files. */
	public String id() {
		return id;
	}

	public Group group() {
		return group;
	}

	public int defaultPriority() {
		return defaultPriority;
	}

	public LoopMode defaultLoop() {
		return defaultLoop;
	}

	/**
	 * Triggered by a moment rather than a state ({@link #HURT}, the attacks): the animation plays once to the end each
	 * time, even though the moment itself is over at once.
	 */
	public boolean isEvent() {
		return this == HURT || this == ATTACK_R || this == ATTACK_L;
	}

	/** A jump going up or down (plain, walking, sprinting, crouching or riding): these start again on each jump. */
	public boolean isJump() {
		return id.contains("jump");
	}

	/** Every trigger a player can be in, in menu order (everything but {@link #NONE}). */
	public static List<AnimationTrigger> menuOrder() {
		List<AnimationTrigger> result = new ArrayList<>(VALUES.length);
		result.add(NONE);
		for (Group group : Group.values()) {
			for (AnimationTrigger trigger : VALUES) {
				if (trigger != NONE && trigger.group == group) {
					result.add(trigger);
				}
			}
		}
		return Collections.unmodifiableList(result);
	}

	public static AnimationTrigger byOrdinal(int ordinal) {
		return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : NONE;
	}

	public static int count() {
		return VALUES.length;
	}

	/**
	 * The trigger for a name: an EZAnims name, an Orbit name from before them, or the enum name, in any case and with
	 * or without underscores. Null when unknown.
	 */
	public static AnimationTrigger byName(String name) {
		return name == null ? null : BY_NAME.get(key(name));
	}

	/**
	 * Suggests a trigger from an animation name such as {@code walkback}, {@code animation.hat.walk}, {@code walk2}
	 * (EZAnims' numbered copies) or {@code idle_loop}. Returns {@link #NONE} for names that are not recognized.
	 */
	public static AnimationTrigger suggest(String animationName) {
		if (animationName == null) {
			return NONE;
		}
		String name = animationName.trim();
		int dot = name.lastIndexOf('.');
		if (dot >= 0) {
			name = name.substring(dot + 1);
		}
		name = name.replace('-', '_').replace(' ', '_');
		AnimationTrigger exact = byName(stripNumber(name));
		if (exact != null && exact != NONE) {
			return exact;
		}
		String[] parts = name.split("_");
		for (String part : parts) {
			// "walk_backwards" is about walking backwards, not walking.
			if (byName(stripNumber(part)) == WALKBACK) {
				return WALKBACK;
			}
		}
		for (String part : parts) {
			AnimationTrigger partial = byName(stripNumber(part));
			if (partial != null && partial != NONE) {
				return partial;
			}
		}
		return NONE;
	}

	/**
	 * Which trigger plays for an active one, given the triggers a cosmetic has animations for: the trigger itself if
	 * it has one, else its first fallback that resolves (see {@link #FALLBACKS}), else null.
	 */
	public static AnimationTrigger resolve(AnimationTrigger trigger, TriggerSet has) {
		if (has.contains(trigger)) {
			return trigger;
		}
		for (Fallback fallback : FALLBACKS[trigger.ordinal()]) {
			if (fallback.exact) {
				if (has.contains(fallback.to)) {
					return fallback.to;
				}
				continue;
			}
			AnimationTrigger resolved = resolve(fallback.to, has);
			if (resolved != null) {
				return resolved;
			}
		}
		return null;
	}

	private static void alias(AnimationTrigger trigger, String... names) {
		for (String name : names) {
			BY_NAME.put(key(name), trigger);
		}
		// The enum name too (ATTACK_R), as written by Orbit before the EZAnims names.
		BY_NAME.put(key(trigger.name()), trigger);
	}

	private static void fallback(AnimationTrigger from, AnimationTrigger to) {
		add(from, new Fallback(to, false));
	}

	private static void fallbackExact(AnimationTrigger from, AnimationTrigger to) {
		add(from, new Fallback(to, true));
	}

	private static void add(AnimationTrigger from, Fallback fallback) {
		Fallback[] old = FALLBACKS[from.ordinal()];
		Fallback[] grown = java.util.Arrays.copyOf(old, old.length + 1);
		grown[old.length] = fallback;
		FALLBACKS[from.ordinal()] = grown;
	}

	/** Case and underscores do not matter: {@code attackR}, {@code ATTACK_R} and {@code attackr} are the same. */
	private static String key(String name) {
		return name.replace("_", "").toLowerCase(Locale.ROOT);
	}

	/** {@code walk2} is another walk animation in EZAnims. */
	private static String stripNumber(String name) {
		int end = name.length();
		while (end > 0 && Character.isDigit(name.charAt(end - 1))) {
			end--;
		}
		return end == 0 ? name : name.substring(0, end);
	}
}
