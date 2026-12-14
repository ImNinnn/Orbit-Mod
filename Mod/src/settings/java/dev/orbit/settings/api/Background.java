package dev.orbit.settings.api;

import org.jspecify.annotations.Nullable;

/**
 * What a mod's screens have behind them: Minecraft's own menu background (the blurred world or panorama), or a solid
 * colour, with or without Orbit's grid (still or moving). The player's own menu settings win where they have one:
 * with Orbit's grid background turned off every screen shows Minecraft's own, and their still or moving grid is used
 * wherever a mod asked for a grid.
 */
public final class Background {
	/** The grid over a solid colour. */
	public enum Grid {
		NONE,
		/** One layer that stays in place. */
		STILL,
		/** Two layers drifting, the nearer crosses faster. */
		MOVING
	}

	/** Orbit's dark background colour. */
	public static final int ORBIT_COLOR = 0xFF141416;

	private static final Background VANILLA = new Background(true, 0, Grid.NONE);
	private static final Background ORBIT = new Background(false, ORBIT_COLOR, null);

	private final boolean vanilla;
	private final int color;
	/** Null: the grid in the player's style (Orbit's own background). */
	private final @Nullable Grid grid;

	private Background(boolean vanilla, int color, @Nullable Grid grid) {
		this.vanilla = vanilla;
		this.color = color;
		this.grid = grid;
	}

	/** Minecraft's own menu background. */
	public static Background vanilla() {
		return VANILLA;
	}

	/** A solid colour (ARGB; an alpha of 0 is taken as opaque), without a grid. */
	public static Background solid(int color) {
		return new Background(false, (color >>> 24) == 0 ? color | 0xFF000000 : color, Grid.NONE);
	}

	/** Orbit's own: its dark colour with the grid, still or moving as the player chose. */
	public static Background orbit() {
		return ORBIT;
	}

	/** This colour with Orbit's still grid over it. */
	public Background grid() {
		return new Background(vanilla, color, Grid.STILL);
	}

	/** This colour with Orbit's moving grid over it. */
	public Background movingGrid() {
		return new Background(vanilla, color, Grid.MOVING);
	}

	public boolean isVanilla() {
		return vanilla;
	}

	public int color() {
		return color;
	}

	/** The grid asked for, or null for the player's (Orbit's own background). */
	public @Nullable Grid gridAsked() {
		return grid;
	}
}
