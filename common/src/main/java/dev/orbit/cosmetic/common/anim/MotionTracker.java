package dev.orbit.cosmetic.common.anim;

import static dev.orbit.cosmetic.common.anim.AnimationTrigger.*;

/**
 * Turns successive {@link MotionInput}s into the set of active {@link AnimationTrigger}s for one player, with the
 * rules of Figura's EZAnims script so Figura models animate the same way. Fallbacks (a sprint playing the walk
 * animation when there is no sprint one) depend on the cosmetic and are applied by {@link AnimationPlayer}.
 *
 * <p>Pure and deterministic so it can be unit tested and behaves the same on every client.
 */
public final class MotionTracker {
	/** Horizontal movement per tick above which the player counts as moving (about 0.3 blocks/s). */
	public static final double MOVING_THRESHOLD = 0.015;
	/** Vertical movement per tick within which the player counts as neither rising nor sinking. */
	public static final double HOVER_THRESHOLD = 0.01;
	/** Downward movement per tick below which the player counts as falling (EZAnims' default). */
	public static final double FALLING_THRESHOLD = -0.6;
	/** How much of the movement must point backwards to count as walking backwards (not sideways). */
	public static final double BACKWARDS_SHARE = 0.4;
	/** Ticks after leaving the ground during which the player counts as still jumping (as in EZAnims). */
	public static final int JUMP_COOLDOWN = 11;

	private final TriggerSet active = new TriggerSet();
	private final TriggerSet started = new TriggerSet();
	private final TriggerSet previous = new TriggerSet();
	private boolean wasGrounded = true;
	private boolean hasJumped;
	private boolean tookOff;
	private int cooldownTicks = JUMP_COOLDOWN;
	private MotionInput last;

	/** Advances one tick. */
	public void update(MotionInput in) {
		previous.copyFrom(active);
		active.clear();

		boolean moving = in.horizontalSpeed > MOVING_THRESHOLD;
		boolean sitting = in.riding;
		boolean passenger = in.riding && in.passenger;
		boolean creativeFlying = in.creativeFlying && !sitting;
		boolean crouching = in.crouching && !creativeFlying;
		boolean gliding = in.gliding;
		boolean spin = in.riptide;
		boolean swimming = in.swimming;
		boolean sleeping = in.sleeping && !(crouching || gliding || spin || swimming);
		boolean standing = !(crouching || gliding || spin || sleeping || swimming);
		boolean inWater = in.underWater && !sitting;
		boolean liquidSwim = swimming && in.inLiquid;
		boolean crawling = swimming && !in.inLiquid;

		double dy = in.deltaY;
		boolean hover = Math.abs(dy) < HOVER_THRESHOLD;
		boolean goingUp = dy > HOVER_THRESHOLD;
		boolean goingDown = dy < -HOVER_THRESHOLD;
		boolean falling = dy < FALLING_THRESHOLD;
		boolean grounded = in.onGround;
		boolean backwards = in.forwardSpeed < -BACKWARDS_SHARE * in.horizontalSpeed && moving;
		boolean ladder = in.climbing && !grounded && !creativeFlying;
		boolean canJump = !(in.inLiquid || in.webbed || grounded);

		// Leaving the ground upwards is a jump; for a short while after it the player still counts as jumping.
		tookOff = wasGrounded && !grounded && dy > 0;
		if (tookOff) {
			cooldownTicks = 0;
		}
		if (cooldownTicks < JUMP_COOLDOWN) {
			cooldownTicks++;
		}
		boolean cooldown = cooldownTicks < JUMP_COOLDOWN;
		if (tookOff && canJump) {
			hasJumped = true;
		}
		if (grounded && dy <= 0 && dy > -0.1 || gliding || in.inLiquid) {
			hasJumped = false;
		}
		tookOff &= hasJumped;
		wasGrounded = grounded;

		boolean neverJump = !(gliding || spin || sleeping || swimming || ladder);
		boolean jumpingUp = hasJumped && goingUp && neverJump;
		boolean jumpingDown = hasJumped && goingDown && !falling && neverJump || cooldown && !jumpingUp;
		boolean isJumping = jumpingUp || jumpingDown || falling;
		boolean sprinting = in.sprinting && standing && !in.inLiquid && !sitting;
		boolean walking = moving && !sprinting && !isJumping && !sitting;
		boolean forward = walking && !backwards;
		boolean backward = walking && backwards;

		active.add(ALWAYS);
		boolean cf = creativeFlying;
		active.set(FLYWALKBACK, cf && backward && hover);
		active.set(FLYSPRINT, cf && sprinting && !isJumping && hover);
		active.set(FLYUP, cf && goingUp);
		active.set(FLYDOWN, cf && goingDown);
		active.set(FLYWALK, cf && forward && hover && !sleeping);
		active.set(FLY, cf && !sprinting && !moving && standing && !isJumping && hover && !sleeping);

		active.set(WATERCROUCHWALKBACK, inWater && crouching && backward && !goingDown);
		active.set(WATERCROUCHWALK, inWater && crouching && forward && hover);
		active.set(WATERCROUCHUP, inWater && crouching && goingUp);
		active.set(WATERCROUCHDOWN, inWater && crouching && goingDown);
		active.set(WATERCROUCH, inWater && crouching && !moving && hover);
		active.set(WATERDOWN, inWater && goingDown && !falling && standing && !cf);
		active.set(WATERUP, inWater && goingUp && standing && !cf);
		active.set(WATERWALKBACK, inWater && backward && hover && standing && !cf);
		active.set(WATERWALK, inWater && forward && hover && standing && !cf);
		active.set(WATER, inWater && !moving && standing && hover && !cf);

		active.set(CRAWLSTILL, crawling && !moving);
		active.set(CRAWL, crawling && moving);
		active.set(SWIM, liquidSwim);
		active.set(ELYTRADOWN, gliding && goingDown);
		active.set(ELYTRA, gliding && !goingDown);

		active.set(SITPASS, passenger && standing);
		active.set(SITJUMPDOWN, sitting && !passenger && standing && (jumpingDown || falling));
		active.set(SITJUMPUP, sitting && !passenger && jumpingUp && standing);
		active.set(SITMOVEBACK, sitting && !passenger && !isJumping && backwards && standing);
		active.set(SITMOVE, sitting && !passenger && (moving || !hover) && !backwards && standing && !isJumping);
		active.set(SIT, sitting && !passenger && !moving && hover && !isJumping && standing);

		active.set(TRIDENT, spin);
		active.set(SLEEP, sleeping);
		active.set(CLIMBCROUCHWALK, ladder && crouching && !inWater && (moving || !hover));
		active.set(CLIMBCROUCH, ladder && crouching && hover && !moving);
		active.set(CLIMBDOWN, ladder && goingDown && !crouching);
		active.set(CLIMBSTILL, ladder && !crouching && hover);
		active.set(CLIMB, ladder && goingUp && !crouching);

		active.set(CROUCHJUMPDOWN, crouching && jumpingDown && !inWater && !ladder);
		active.set(CROUCHJUMPUP, crouching && jumpingUp && !inWater && !ladder);
		active.set(CROUCHWALKBACK, backward && crouching && !gliding && !inWater && !ladder);
		active.set(CROUCHWALK, forward && crouching && !gliding && !(jumpingDown || jumpingUp) && !inWater && !ladder);
		active.set(CROUCH, crouching && !walking && !inWater && !isJumping && !ladder && !cooldown);
		active.set(FALL, falling && !gliding && !cf && !sitting && !crouching);
		active.set(CROUCHFALL, falling && !gliding && !cf && !sitting && crouching);

		boolean airborneWalk = !ladder && !crouching && !sitting && !cf && !inWater;
		active.set(SPRINTJUMPDOWN, jumpingDown && sprinting && !cf && !ladder);
		active.set(SPRINTJUMPUP, jumpingUp && sprinting && !cf && !ladder);
		active.set(WALKJUMPDOWN, jumpingDown && moving && !sprinting && airborneWalk && !sleeping && !gliding && !spin);
		active.set(WALKJUMPUP, jumpingUp && moving && !sprinting && airborneWalk);
		active.set(JUMPDOWN, jumpingDown && !moving && !sprinting && airborneWalk && !sleeping && !gliding && !spin);
		active.set(JUMPUP, jumpingUp && !moving && !sprinting && airborneWalk);

		active.set(SPRINT, sprinting && !isJumping && !cf && !ladder && !cooldown && !inWater);
		active.set(WALKBACK, backward && standing && !cf && !ladder && !inWater);
		active.set(WALK, forward && standing && !cf && !ladder && !cooldown && !inWater);
		active.set(IDLE, !moving && !sprinting && standing && !isJumping && !sitting && !inWater && !cf && !ladder);
		active.set(DEATH, in.dead);
		active.set(HURT, in.hurt);

		// Hand actions. A loaded crossbow or an item in use replaces the plain holding animations.
		boolean exclude = !(in.chargedRight || in.chargedLeft || in.usingItem);
		active.set(ATTACK_R, in.attackRight);
		active.set(ATTACK_L, in.attackLeft);
		active.set(MINE_R, in.mineRight);
		active.set(MINE_L, in.mineLeft);
		active.set(HOLD_R, in.holdRight && exclude);
		active.set(HOLD_L, in.holdLeft && exclude);
		use(in.useRight, EAT_R, DRINK_R, BLOCK_R, BOW_R, LOAD_R, SPEAR_R, SPYGLASS_R, HORN_R, BRUSH_R);
		use(in.useLeft, EAT_L, DRINK_L, BLOCK_L, BOW_L, LOAD_L, SPEAR_L, SPYGLASS_L, HORN_L, BRUSH_L);
		active.set(CROSS_R, in.chargedRight);
		active.set(CROSS_L, in.chargedLeft);

		started.copyFrom(active);
		started.removeAll(previous);
		last = in;
	}

	private void use(MotionInput.ItemUse use, AnimationTrigger eat, AnimationTrigger drink, AnimationTrigger block, AnimationTrigger bow,
		AnimationTrigger load, AnimationTrigger spear, AnimationTrigger spyglass, AnimationTrigger horn, AnimationTrigger brush) {
		active.set(eat, use == MotionInput.ItemUse.EAT);
		active.set(drink, use == MotionInput.ItemUse.DRINK);
		active.set(block, use == MotionInput.ItemUse.BLOCK);
		active.set(bow, use == MotionInput.ItemUse.BOW);
		active.set(load, use == MotionInput.ItemUse.CROSSBOW);
		active.set(spear, use == MotionInput.ItemUse.SPEAR);
		active.set(spyglass, use == MotionInput.ItemUse.SPYGLASS);
		active.set(horn, use == MotionInput.ItemUse.HORN);
		active.set(brush, use == MotionInput.ItemUse.BRUSH);
	}

	/** The triggers active this tick (before fallbacks). Do not keep or change it. */
	public TriggerSet active() {
		return active;
	}

	/** The triggers that became active this tick (moments such as {@link AnimationTrigger#HURT} are always new). */
	public TriggerSet started() {
		return started;
	}

	/** The player jumped this tick: jump animations start again even when the last jump's are still playing. */
	public boolean tookOff() {
		return tookOff;
	}

	public boolean isActive(AnimationTrigger trigger) {
		return active.contains(trigger);
	}

	public MotionInput last() {
		return last;
	}
}
