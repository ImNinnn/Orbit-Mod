package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * What the server allows the map to show. Servers tell map mods in chat, with lines that are only colour codes: the
 * ones of Xaero's maps and of VoxelMap are heard. They count until the player leaves the server.
 */
public final class MapRules {
	private static final String FAIR = "§f§a§i§r§x§a§e§r§o";
	private static final String NO_MINIMAP = "§n§o§m§i§n§i§m§a§p";
	private static final String RESET = "§r§e§s§e§t§x§a§e§r§o";
	/** (One for the minimap, one for the world map.) */
	private static final String[] NETHER = {"§x§a§e§r§o§m§m§n§e§t§h§e§r§i§s§f§a§i§r", "§x§a§e§r§o§w§m§n§e§t§h§e§r§i§s§f§a§i§r"};
	private static final String VOXEL_NO_RADAR = "§3§6§3§6§3§6§e";
	private static final String VOXEL_NO_CAVES = "§3§6§3§6§3§6§d";

	private static boolean noEntities;
	private static boolean noCaves;
	private static boolean netherCaves;
	private static boolean noMinimap;

	private MapRules() {
	}

	static void register() {
		OrbitPlatform.onLeave(MapRules::reset);
	}

	private static void reset() {
		noEntities = false;
		noCaves = false;
		netherCaves = false;
		noMinimap = false;
	}

	/** A line of the server's arrived in the chat. */
	public static void heard(Component message) {
		String text = message.getString();
		if (text.indexOf('§') < 0) {
			return;
		}
		text = text.replace(" ", "");
		if (text.contains(RESET)) {
			reset();
		}
		if (text.contains(FAIR)) {
			noEntities = true;
			noCaves = true;
		}
		noMinimap |= text.contains(NO_MINIMAP);
		netherCaves |= text.contains(NETHER[0]) || text.contains(NETHER[1]);
		noEntities |= text.contains(VOXEL_NO_RADAR);
		noCaves |= text.contains(VOXEL_NO_CAVES);
	}

	public static boolean entities() {
		return !noEntities;
	}

	public static boolean caves() {
		var level = Minecraft.getInstance().level;
		return !noCaves || netherCaves && level != null && level.dimensionType().hasCeiling();
	}

	public static boolean minimap() {
		return !noMinimap;
	}
}
