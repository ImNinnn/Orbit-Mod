package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.settings.gfx.OrbitGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/** The weather over the player (the weather component): what falls depends on the biome, as it does in the game. */
enum Weather {
	SUNNY("....y....", ".y..y..y.", "..yyyyy..", "..yyyyy..", "yyyyyyyyy", "..yyyyy..", "..yyyyy..", ".y..y..y.", "....y...."),
	CLEAR_NIGHT("...mmm...", "..mmm....", ".mmm.....", ".mmm.....", ".mmm.....", ".mmmm...m", "..mmmmmm.", "...mmmm..", "........."),
	/** It rains elsewhere: nothing falls in a desert. */
	CLOUDY(".........", "...ccc...", "..ccccc..", ".ccccccc.", "ccccccccc", "ccccccccc", ".ggggggg.", ".........", "........."),
	RAIN("...ccc...", "..ccccc..", ".ccccccc.", "ccccccccc", ".ggggggg.", ".........", ".b..b..b.", ".b..b..b.", "b..b..b.."),
	SNOW("...ccc...", "..ccccc..", ".ccccccc.", "ccccccccc", ".ggggggg.", ".........", ".w..w..w.", ".........", "...w..w.."),
	THUNDERSTORM("...ggg...", "..ggggg..", ".ggggggg.", "ggggggggg", ".dddyddd.", "...yy....", "b..yyy..b", "b...y...b", "...y.....");

	static final int SIZE = 9;
	private final String[] icon;

	Weather(String... icon) {
		this.icon = icon;
	}

	/** Null where there is none: out of a world, in the Nether and the End. */
	static @Nullable Weather now() {
		ClientLevel level = Minecraft.getInstance().level;
		LocalPlayer player = Minecraft.getInstance().player;
		if (level == null || player == null || !level.dimensionType().hasSkyLight() || level.dimensionType().hasCeiling() || Waypoints.dimension().equals("minecraft:the_end")) {
			return null;
		}
		if (!level.isRaining()) {
			long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
			return time >= 13000 && time < 23000 ? CLEAR_NIGHT : SUNNY;
		}
		// On the surface: a cave under a desert has a biome of its own.
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, player.blockPosition());
		Biome biome = level.getBiome(top).value();
		//? if >=1.21.2 {
		Biome.Precipitation falls = biome.getPrecipitationAt(top, level.getSeaLevel());
		//?} else
		/*Biome.Precipitation falls = biome.getPrecipitationAt(top);*/
		return falls == Biome.Precipitation.NONE ? CLOUDY : level.isThundering() ? THUNDERSTORM : falls == Biome.Precipitation.SNOW ? SNOW : RAIN;
	}

	Component label() {
		return Component.translatable("orbit_cosmetic.hud.weather." + name().toLowerCase(Locale.ROOT));
	}

	/** Its icon, {@link #SIZE} pixels square. */
	void draw(OrbitGraphics graphics, int x, int y) {
		for (int row = 0; row < SIZE; row++) {
			String line = icon[row];
			for (int from = 0; from < SIZE; ) {
				char color = line.charAt(from);
				int to = from + 1;
				while (to < SIZE && line.charAt(to) == color) {
					to++;
				}
				if (color != '.') {
					graphics.fill(x + from, y + row, x + to, y + row + 1, color(color));
				}
				from = to;
			}
		}
	}

	private static int color(char name) {
		return switch (name) {
			case 'y' -> 0xFFFFD23F;
			case 'm' -> 0xFFDDE3F5;
			case 'c' -> 0xFFE4E7EC;
			case 'g' -> 0xFFA3A9B4;
			case 'd' -> 0xFF757C89;
			case 'b' -> 0xFF5AA2FF;
			default -> 0xFFFFFFFF;
		};
	}
}
