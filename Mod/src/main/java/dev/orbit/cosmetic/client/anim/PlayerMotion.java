package dev.orbit.cosmetic.client.anim;

/**
 * How a player being drawn moves and looks, for the Molang values of animations (see Wearer): the walk cycle
 * (distance and speed of the legs' swing), where the head looks (degrees), and what the player is doing.
 *
 * <p>{@code capeTilt} and {@code capeSway} are how far Minecraft's cape swings back and to the side (degrees, as
 * the cape model turns: about X, then Z and back about Y), for groups named Cape (see FiguraPivot).
 */
public record PlayerMotion(float distanceMoved, float moveSpeed, float headXRotation, float headYRotation, boolean sneaking, boolean swimming,
	boolean flying, boolean inWater, float capeTilt, float capeSway) {
	/** How the cape hangs when the player stands still. */
	public static final float CAPE_AT_REST = 6.0F;
}
