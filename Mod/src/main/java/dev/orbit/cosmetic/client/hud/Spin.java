package dev.orbit.cosmetic.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

/**
 * The way the game's compass and clock turn where they do not work (the Nether and the End): towards a new random
 * angle every tick, with a little inertia, so they spin and jitter. The compass and time components do the same there
 * unless set to work in every dimension.
 */
final class Spin {
	static final Spin COMPASS = new Spin(0.8);
	static final Spin CLOCK = new Spin(0.9);

	/** How much of its turning speed it keeps from one tick to the next (the game's: 0.8 for the compass, 0.9 for the clock). */
	private final double keep;
	/** Where it points, in turns (0 to 1). */
	private double turn;
	private double speed;
	private long lastTick = Long.MIN_VALUE;

	private Spin(double keep) {
		this.keep = keep;
	}

	/** Whether the game's compass and clock spin where the player is now. */
	static boolean here() {
		Level level = Minecraft.getInstance().level;
		return level != null && (level.dimension() == Level.NETHER || level.dimension() == Level.END);
	}

	/** Where it points now, in turns (0 to 1): once a game tick, a step towards a new random angle, as the game's do. */
	double turn() {
		Level level = Minecraft.getInstance().level;
		long tick = level == null ? 0 : level.getGameTime();
		if (tick != lastTick) {
			lastTick = tick;
			double towards = Mth.positiveModulo(Math.random() - turn + 0.5, 1.0) - 0.5;
			speed += towards * 0.1;
			speed *= keep;
			turn = Mth.positiveModulo(turn + speed, 1.0);
		}
		return turn;
	}
}
