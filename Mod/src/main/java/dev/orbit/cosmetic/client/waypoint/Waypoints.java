package dev.orbit.cosmetic.client.waypoint;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.Notifications;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.chat.WorldView;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.gfx.OrbitGraphics;
import dev.orbit.settings.ui.Theme;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.social.SocialPopups;
import dev.orbit.cosmetic.common.waypoint.Waypoint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The places the player saved, by world or server, kept in {@code config/orbit_waypoints.json}. They show in the world
 * (through everything), on the compass, and in the saved locations component.
 */
public final class Waypoints {
	public static final int[] COLORS = {0xFF2626, 0xE0701E, 0xD6B21E, 0x3A9D4A, 0x1E9D9D, 0x2B5FD6, 0x8A3BD6, 0xD63B8A, 0xFFFFFF};
	private static final int MOST = 500;
	private static final Map<String, List<Waypoint>> ALL = new LinkedHashMap<>();
	private static boolean loaded;

	private Waypoints() {
	}

	public static void register() {
		OrbitPlatform.hudUnderChat(Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "waypoints"), (graphics, partialTick) -> {
			if (!Compat.hudHidden() && OrbitClient.get().config().waypointsInWorld) {
				draw(graphics);
			}
		});
	}

	private static Path file() {
		return OrbitPlatform.configDir().resolve("orbit_waypoints.json");
	}

	/** The world or server being played; empty outside one. */
	public static String place() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return "";
		}
		var integrated = minecraft.getSingleplayerServer();
		if (integrated != null) {
			// Its folder: names can be the same.
			Path folder = integrated.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
			return "world:" + folder.getFileName();
		}
		ServerData server = minecraft.getCurrentServer();
		return server == null ? "server:?" : "server:" + server.ip.toLowerCase(Locale.ROOT).strip();
	}

	/** This world's or server's, in the order they were added. Changes are kept with {@link #save}. */
	public static List<Waypoint> here() {
		load();
		String place = place();
		return place.isEmpty() ? new ArrayList<>() : ALL.computeIfAbsent(place, key -> new ArrayList<>());
	}

	public static String dimension() {
		var level = Minecraft.getInstance().level;
		//? if >=1.21.11 {
		return level == null ? "" : level.dimension().identifier().toString();
		//?} else
		/*return level == null ? "" : level.dimension().location().toString();*/
	}

	/** "The Nether", "Overworld", or another mod's name for a dimension. */
	public static String dimensionName(String dimension) {
		String path = dimension.substring(dimension.indexOf(':') + 1).replace('_', ' ');
		return path.isEmpty() ? "" : Character.toUpperCase(path.charAt(0)) + path.substring(1);
	}

	/** The ones shown in this dimension, the party's too, the nearest first. */
	public static List<Waypoint> shown() {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null) {
			return List.of();
		}
		String dimension = dimension();
		return java.util.stream.Stream.concat(here().stream(), PartyWaypoints.here().stream()).filter(waypoint -> waypoint.shown && waypoint.dimension.equals(dimension))
			.sorted(Comparator.comparingDouble(waypoint -> waypoint.distance(player.getX(), player.getY(), player.getZ()))).toList();
	}

	/** A new one where the player stands. */
	public static Waypoint create() {
		LocalPlayer player = Minecraft.getInstance().player;
		List<Waypoint> here = here();
		int x = player == null ? 0 : (int) Math.floor(player.getX());
		int y = player == null ? 64 : (int) Math.floor(player.getY());
		int z = player == null ? 0 : (int) Math.floor(player.getZ());
		long kept = here.stream().filter(waypoint -> !waypoint.temporary).count();
		return new Waypoint(UUID.randomUUID(), Component.translatable("orbit_cosmetic.waypoints.default", kept + 1).getString(), dimension(), x, y, z,
			COLORS[here.size() % COLORS.length]);
	}

	// ---------------------------------------------------------------- quick and temporary ones

	/** How near a temporary waypoint the player has arrived (blocks). */
	private static final double ARRIVED = 4;
	private static @Nullable Object connection;
	private static boolean wasDead;

	/** Places one where the crosshair points to, however far that is in the loaded world. */
	public static void place(boolean temporary) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return;
		}
		// From the camera, as the crosshair is (in third person it is not where the player looks from).
		Vec3 eye = WorldView.eye();
		double reach = Math.max(128, minecraft.options.getEffectiveRenderDistance() * 16);
		boolean inFluid = !minecraft.level.getFluidState(BlockPos.containing(eye)).isEmpty();
		BlockHitResult hit = minecraft.level.clip(new ClipContext(eye, eye.add(WorldView.look().scale(reach)), ClipContext.Block.OUTLINE,
			inFluid ? ClipContext.Fluid.NONE : ClipContext.Fluid.ANY, player));
		if (hit.getType() == HitResult.Type.MISS) {
			Notifications.info(Component.translatable("orbit_cosmetic.waypoints.nothing"), Component.translatable("orbit_cosmetic.waypoints.nothing.detail"));
			return;
		}
		Waypoint waypoint = create();
		// In front of the face pointed at: on the ground, where someone would stand.
		BlockPos at = hit.getBlockPos().relative(hit.getDirection());
		waypoint.x = at.getX();
		waypoint.y = at.getY();
		waypoint.z = at.getZ();
		if (temporary) {
			waypoint.temporary = true;
			waypoint.name = Component.translatable("orbit_cosmetic.waypoints.temporary").getString();
		}
		add(waypoint);
		if (!OrbitClient.get().config().waypointsInWorld) {
			// It does not show in the world: said instead.
			Notifications.info(Component.literal(waypoint.name), Component.literal(waypoint.x + ", " + waypoint.y + ", " + waypoint.z));
		}
	}

	/** Every tick: temporary ones go when the player gets there or leaves the world, and a death may leave one. */
	public static void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.getConnection() != connection) {
			connection = minecraft.getConnection();
			wasDead = false;
			ALL.values().forEach(list -> list.removeIf(waypoint -> waypoint.temporary));
		}
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null) {
			return;
		}
		boolean dead = player.isDeadOrDying();
		if (dead && !wasDead && OrbitClient.get().config().deathWaypoint) {
			Waypoint waypoint = create();
			waypoint.temporary = true;
			waypoint.death = true;
			waypoint.color = 0xFFFFFF;
			waypoint.name = Component.translatable("orbit_cosmetic.waypoints.death").getString();
			add(waypoint);
		}
		wasDead = dead;
		if (dead) {
			return;
		}
		String dimension = dimension();
		settle(here(), dimension, player);
		settle(PartyWaypoints.here(), dimension, player);
		here().removeIf(waypoint -> {
			if (!waypoint.temporary) {
				return false;
			}
			boolean near = waypoint.dimension.equals(dimension) && waypoint.distance(player.getX(), player.getY(), player.getZ()) < ARRIVED;
			// One placed right here (or where the player died) waits until they went away once.
			waypoint.leftBehind |= !near;
			return near && waypoint.leftBehind;
		});
	}

	/** Those without a height yet go up and down with the player, until the map knows the ground there. */
	private static void settle(List<Waypoint> waypoints, String dimension, LocalPlayer player) {
		boolean settled = false;
		for (Waypoint waypoint : waypoints) {
			if (waypoint.floating && waypoint.dimension.equals(dimension)) {
				Integer ground = dev.orbit.cosmetic.client.map.WorldMap.ground(waypoint.x, waypoint.z);
				waypoint.y = ground == null ? player.getBlockY() : ground + 1;
				waypoint.floating = ground == null;
				settled |= ground != null && waypoint.owner == null;
			}
		}
		if (settled) {
			save();
		}
	}

	public static void add(Waypoint waypoint) {
		List<Waypoint> here = here();
		if (here.size() < MOST && !here.contains(waypoint)) {
			here.add(waypoint);
		}
		save();
	}

	public static void remove(Waypoint waypoint) {
		here().remove(waypoint);
		save();
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		if (!Files.isRegularFile(file())) {
			return;
		}
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
				List<Waypoint> list = new ArrayList<>();
				if (entry.getValue() instanceof JsonArray array) {
					for (JsonElement each : array) {
						Waypoint waypoint = each instanceof JsonObject json ? Waypoint.fromJson(json) : null;
						if (waypoint != null && list.size() < MOST) {
							list.add(waypoint);
						}
					}
				}
				ALL.put(entry.getKey(), list);
			}
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Could not read the waypoints: {}", e.toString());
		}
	}

	public static void save() {
		load();
		JsonObject root = new JsonObject();
		ALL.forEach((place, list) -> {
			JsonArray array = new JsonArray();
			list.stream().filter(waypoint -> !waypoint.temporary).forEach(waypoint -> array.add(waypoint.toJson()));
			if (!array.isEmpty()) {
				root.add(place, array);
			}
		});
		try {
			Path temp = file().resolveSibling("orbit_waypoints.json.tmp");
			Files.writeString(temp, new GsonBuilder().setPrettyPrinting().create().toJson(root), StandardCharsets.UTF_8);
			Files.move(temp, file(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Could not save the waypoints: {}", e.toString());
		}
	}

	// ---------------------------------------------------------------- in the world

	private static void draw(OrbitGraphics graphics) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		List<Waypoint> shown = shown();
		int cx = minecraft.getWindow().getGuiScaledWidth() / 2;
		int cy = minecraft.getWindow().getGuiScaledHeight() / 2;
		// The farthest first.
		for (int i = shown.size() - 1; i >= 0; i--) {
			Waypoint waypoint = shown.get(i);
			double distance = waypoint.distance(player.getX(), player.getY(), player.getZ());
			if (distance < 3) {
				continue;
			}
			WorldView.Spot spot = WorldView.project(new Vec3(waypoint.x + 0.5, waypoint.y + 1, waypoint.z + 0.5));
			if (spot == null) {
				continue;
			}
			int x = Math.round(spot.x());
			int y = Math.round(spot.y());
			// Looked at: its name too. Out of the way of the crosshair's target otherwise.
			boolean near = Math.abs(x - cx) < 40 && Math.abs(y - cy) < 30;
			drawMark(graphics, minecraft.font, waypoint, x, y, distance, near);
		}
	}

	private static void drawMark(OrbitGraphics graphics, Font font, Waypoint waypoint, int x, int y, double distance, boolean named) {
		drawIcon(graphics, x, y - 7, 5, waypoint, named ? 0xFF : 0xC0);
		String letter = waypoint.death || waypoint.name.isBlank() ? "" : new String(Character.toChars(waypoint.name.strip().codePointAt(0))).toUpperCase(Locale.ROOT);
		graphics.text(font, letter, x - font.width(letter) / 2, y - 11, 0xFFFFFFFF, true);
		if (waypoint.owner != null) {
			// A party member's: their head on its top left corner.
			graphics.fill(x - 10, y - 16, x - 2, y - 8, 0xFF141416);
			SocialPopups.face(graphics, waypoint.owner, waypoint.ownerName, x - 9, y - 15, 6);
		}
		String text = Waypoint.distanceText(distance);
		if (named) {
			String name = font.plainSubstrByWidth(waypoint.name, 140);
			int w = font.width(name) + 6;
			graphics.fill(x - w / 2, y - 28, x - w / 2 + w, y - 17, 0x90000000);
			graphics.text(font, name, x - w / 2 + 3, y - 26, 0xFFFFFFFF, false);
		}
		int w = font.width(text);
		graphics.text(font, text, x - w / 2, y + 1, named ? 0xFFFFFFFF : 0xB0FFFFFF, true);
	}

	private static final String[] SKULL = {
		".#######.",
		"#########",
		"#########",
		"#..###..#",
		"#..###..#",
		"####.####",
		".#######.",
		".#.#.#.#.",
		".#.#.#.#."};
	private static final String[] SMALL_SKULL = {
		".###.",
		"#####",
		"#.#.#",
		".###.",
		".#.#."};

	/** A waypoint's icon around a place, about {@code size} pixels each way: a diamond, or a skull where someone died. */
	public static void drawIcon(OrbitGraphics graphics, int x, int y, int size, Waypoint waypoint, int alpha) {
		if (!waypoint.death) {
			drawDiamond(graphics, x, y, size, waypoint.color, alpha);
			return;
		}
		String[] skull = size < 4 ? SMALL_SKULL : SKULL;
		int left = x - skull.length / 2;
		int top = y - skull.length / 2;
		if (size >= 4) {
			// A dark edge (which fills the eyes too), so it stands out from sky and snow.
			int dark = 0x141416 | alpha << 24;
			drawPixels(graphics, skull, left - 1, top, dark);
			drawPixels(graphics, skull, left + 1, top, dark);
			drawPixels(graphics, skull, left, top - 1, dark);
			drawPixels(graphics, skull, left, top + 1, dark);
		}
		drawPixels(graphics, skull, left, top, waypoint.color | alpha << 24);
	}

	private static void drawPixels(OrbitGraphics graphics, String[] rows, int x, int y, int color) {
		for (int row = 0; row < rows.length; row++) {
			String line = rows[row];
			for (int from = line.indexOf('#'); from >= 0; ) {
				int to = line.indexOf('.', from);
				to = to < 0 ? line.length() : to;
				graphics.fill(x + from, y + row, x + to, y + row + 1, color);
				from = line.indexOf('#', to);
			}
		}
	}

	/** A diamond around a place, {@code size} pixels each way. */
	public static void drawDiamond(OrbitGraphics graphics, int x, int y, int size, int color, int alpha) {
		for (int row = -size; row <= size; row++) {
			int half = size - Math.abs(row);
			graphics.fill(x - half, y + row, x + half + 1, y + row + 1, color & 0xFFFFFF | alpha << 24);
		}
	}
}
