package dev.orbit.cosmetic.common.anim;

/**
 * What one player is doing this tick, from which {@link MotionTracker} works out the animation triggers. Everything
 * here is shared by the game with every client (position, pose, flags, vehicle, health, held and used items, swings)
 * or by Orbit ({@link #creativeFlying}), so every client plays the same animations.
 *
 * <p>A plain holder filled in each tick: set the fields that apply and leave the others at their defaults. "Right"
 * and "left" are the player's hands as seen on the model, so for a left-handed player the main hand is the left one.
 */
public final class MotionInput {
	public boolean onGround = true;
	/** Vertical movement since the last tick, in blocks. */
	public double deltaY;
	/** Horizontal movement since the last tick, in blocks. */
	public double horizontalSpeed;
	/** The part of it towards where the player looks (negative when moving backwards), in blocks. */
	public double forwardSpeed;
	public boolean sprinting;
	/** In the crouching pose. */
	public boolean crouching;
	/** Swimming or crawling (the game's swimming pose). */
	public boolean swimming;
	/** Touching water or lava. */
	public boolean inLiquid;
	/** Eyes under water. */
	public boolean underWater;
	/** Gliding with an elytra. */
	public boolean gliding;
	/** Flying in creative or spectator mode (shared by Orbit). */
	public boolean creativeFlying;
	/** Spinning with a Riptide trident. */
	public boolean riptide;
	public boolean sleeping;
	/** On a ladder, vines or anything else climbable. */
	public boolean climbing;
	/** Stuck in cobweb: jumps are not jumps there. */
	public boolean webbed;
	/** Riding something. */
	public boolean riding;
	/** Riding something someone else steers (a passenger). */
	public boolean passenger;
	public boolean dead;
	/** Took damage this tick. */
	public boolean hurt;

	/** Holding something in that hand. */
	public boolean holdRight;
	public boolean holdLeft;
	/** Using an item (eating, drawing a bow…), whichever hand. */
	public boolean usingItem;
	/** What the item being used in that hand does, or {@link ItemUse#NONE}. */
	public ItemUse useRight = ItemUse.NONE;
	public ItemUse useLeft = ItemUse.NONE;
	/** Holding a loaded crossbow in that hand. */
	public boolean chargedRight;
	public boolean chargedLeft;
	/** Hit a creature or player with that hand this tick. */
	public boolean attackRight;
	public boolean attackLeft;
	/** Breaking a block with that hand. */
	public boolean mineRight;
	public boolean mineLeft;

	/** What using an item does (the game's use animation). */
	public enum ItemUse {
		NONE, EAT, DRINK, BLOCK, BOW, CROSSBOW, SPEAR, SPYGLASS, HORN, BRUSH;

		/** From the game's name for it ({@code EAT}, {@code TOOT_HORN}…); unknown names are {@link #NONE}. */
		public static ItemUse fromGame(String name) {
			if (name == null) {
				return NONE;
			}
			return switch (name.toUpperCase(java.util.Locale.ROOT)) {
				case "EAT" -> EAT;
				case "DRINK" -> DRINK;
				case "BLOCK" -> BLOCK;
				case "BOW" -> BOW;
				case "CROSSBOW" -> CROSSBOW;
				case "SPEAR", "TRIDENT" -> SPEAR;
				case "SPYGLASS" -> SPYGLASS;
				case "TOOT_HORN", "HORN" -> HORN;
				case "BRUSH" -> BRUSH;
				default -> NONE;
			};
		}
	}

	/** A player standing on the ground, doing nothing. */
	public MotionInput() {
	}

	/** Moving on the ground (or in the air when {@code onGround} is false) at the given speeds, in blocks per tick. */
	public static MotionInput moving(boolean onGround, double deltaY, double horizontalSpeed, double forwardSpeed) {
		MotionInput input = new MotionInput();
		input.onGround = onGround;
		input.deltaY = deltaY;
		input.horizontalSpeed = horizontalSpeed;
		input.forwardSpeed = forwardSpeed;
		return input;
	}
}
