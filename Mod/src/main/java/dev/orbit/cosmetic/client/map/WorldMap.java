package dev.orbit.cosmetic.client.map;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.mixin.BiomeManagerAccessor;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.waypoint.Waypoints;
import dev.orbit.cosmetic.common.map.MapChunk;
import dev.orbit.cosmetic.common.util.Clamp;
import dev.orbit.cosmetic.common.map.MapCodec;
import dev.orbit.cosmetic.common.map.MapPalette;
import dev.orbit.cosmetic.common.map.MapScan;
import dev.orbit.cosmetic.common.map.SavedChunks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * The map of the world or server being played: draws up what the player's game sees as they go, and keeps it, in the
 * world's own folder (singleplayer) or in {@code Orbit/Maps} (servers). The game's thread only looks at a few chunks
 * a tick; files are for the map's own thread.
 */
public final class WorldMap {
	/** How far down a cave is looked at from over the player's head (blocks). */
	private static final int CAVE_REACH = 40;
	/** So many chunks around are looked at for caves. */
	private static final int CAVE_NEAR = 6;
	/** The time a tick may take for looking at chunks. */
	private static final long BUDGET_NS = 1_500_000;
	private static final long SAVE_EVERY_MS = 20_000;
	/** With this many chunks seen, a server's world is told apart from its others. */
	private static final int ENOUGH_TO_TELL = 24;
	private static final String[] OTHERS = {"xaeroworldmap", "xaerominimap", "xaerominimapfair", "xaerobetterpvp", "journeymap", "voxelmap"};

	/** A dimension of this world, with its sheets. */
	static final class Dimension {
		/** "minecraft:overworld". */
		final String id;
		/** Null until it is known which of a server's worlds it is. */
		volatile @Nullable Path folder;
		volatile MapLayer surface;
		/** What Distant Horizons knows of the surface (see {@link FarMap}), shown where this player has not been. */
		final MapLayer far;
		private final Map<Integer, MapLayer> caves = new ConcurrentHashMap<>();

		Dimension(String id, @Nullable Path folder) {
			this.id = id;
			this.folder = folder;
			this.surface = new MapLayer(folder, false);
			this.far = new MapLayer(folder == null ? null : folder.resolve("distant"), false, true);
			this.surface.beneath = far;
			this.far.above = surface;
			if (manyWorlds(id, folder)) {
				noFar();
			}
		}

		/** Distant Horizons cannot tell this world from others of the server: what it knows may be of any of them. */
		void noFar() {
			surface.beneath = null;
		}

		boolean showsFar() {
			return surface.beneath != null && FarMap.on();
		}

		MapLayer cave(int slice) {
			return caves.computeIfAbsent(slice, s -> {
				Path in = folder;
				return new MapLayer(in == null ? null : in.resolve("cave" + s), true);
			});
		}

		private void save() {
			surface.save();
			far.save();
			caves.values().forEach(MapLayer::save);
		}
	}

	private static final ExecutorService FILES = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "Orbit map");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY + 1);
		return thread;
	});

	/** The world's or server's folder, and its dimensions opened so far (by folder name). */
	private static @Nullable Path root;
	private static final Map<String, Dimension> OPEN = new ConcurrentHashMap<>();
	private static @Nullable Dimension here;
	private static @Nullable ClientLevel level;
	/** Which world {@link #here} is, being found out from what is seen: chunks so far. */
	private static boolean telling;
	private static int seenWhileTelling;
	private static boolean askedToTell;

	/** When each chunk around was last looked at, and which one it was (a chunk sent again is another object). */
	private record Seen(LevelChunk chunk, long at) {
	}

	/** The same for the cave, with the height it was looked at from. */
	private record SeenCave(int top, long at) {
	}

	private static final Map<Long, Seen> SEEN = new HashMap<>();
	/** Those of them in which a block changed since. */
	private static final Set<Long> CHANGED = new HashSet<>();
	private static final Map<Long, SeenCave> SEEN_CAVES = new HashMap<>();
	private static int[] around = new int[0];
	private static int aroundRadius = -1;
	private static int next;
	private static long lastSave;
	private static int ticks;
	/** The resource packs as loaded: other objects after every reload. */
	private static List<net.minecraft.server.packs.PackResources> packs = List.of();

	/** Under a roof: how high the cave map looks from, or none. */
	private static boolean inCave;
	private static int caveFor;
	private static int caveTop;
	/** The height caves were last looked at from. */
	private static int lookedFrom = Integer.MIN_VALUE;
	/** Caves show always, from this height; null while they do not. What is seen from there is kept apart: at one height it is exact. */
	private static @Nullable Integer chosenY;
	private static MapLayer chosen = new MapLayer(null, true);

	private WorldMap() {
	}

	// ---------------------------------------------------------------- on or off

	public static boolean otherMapMod() {
		for (String mod : OTHERS) {
			if (OrbitPlatform.isModLoaded(mod)) {
				return true;
			}
		}
		return false;
	}

	public static boolean enabled() {
		Boolean chosen = OrbitClient.get().config().worldMap;
		return chosen != null ? chosen : !otherMapMod();
	}

	public static void register() {
		MapRules.register();
		OrbitPlatform.onStopping(() -> {
			leave();
			FILES.shutdown();
			try {
				if (!FILES.awaitTermination(8, TimeUnit.SECONDS)) {
					OrbitClient.LOGGER.warn("Map: the last parts were not saved in time");
				}
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		});
	}

	// ---------------------------------------------------------------- what is shown

	/** The dimension being played, or null (no world, or the map is off). */
	static @Nullable Dimension here() {
		return here;
	}

	/** Whether the map shows the cave the player is in. */
	static boolean showsCave() {
		return MapRules.caves() && (chosenY != null || inCave && OrbitClient.get().config().mapCaves);
	}

	/** When the map shows caves: under a roof, always (looking down from a chosen height), or never. */
	enum Caves {
		AUTO, ALWAYS, NEVER
	}

	static Caves caves() {
		return chosenY != null ? Caves.ALWAYS : OrbitClient.get().config().mapCaves ? Caves.AUTO : Caves.NEVER;
	}

	/** ALWAYS is for this visit of the world only. */
	static void caves(Caves when) {
		ClientLevel now = level;
		LocalPlayer player = Minecraft.getInstance().player;
		chosenY = null;
		if (when == Caves.ALWAYS && now != null && player != null) {
			chosen = new MapLayer(null, true);
			SEEN_CAVES.clear();
			chooseY(player.getBlockY() + 3);
			return;
		}
		OrbitClient.get().config().mapCaves = when == Caves.AUTO;
		OrbitClient.get().config().save();
	}

	/** The height looked down from where caves show always, or null. */
	static @Nullable Integer chosenY() {
		return chosenY;
	}

	/** The lowest and highest that can be chosen. */
	static int[] heights() {
		ClientLevel now = level;
		int low = now == null ? 0 : bottom(now);
		return new int[] {low + 1, now == null ? 255 : Math.min(256, low + now.dimensionType().logicalHeight() - 1)};
	}

	static void chooseY(int y) {
		int[] heights = heights();
		y = Math.max(heights[0], Math.min(heights[1], y));
		LocalPlayer player = Minecraft.getInstance().player;
		Dimension dimension = here;
		if (dimension == null || player == null || chosenY != null && chosenY == y) {
			return;
		}
		chosenY = y;
		next = 0;
		MapLayer layer = chosen;
		int slice = slice();
		int x = player.getBlockX() >> 4;
		int z = player.getBlockZ() >> 4;
		later(() -> {
			// What is near is drawn up again from the new height; farther away, what was seen around that height.
			layer.behind(dimension.cave(slice));
			layer.keepNear(x, z, CAVE_NEAR);
			MapTiles.changed(layer);
		});
	}

	private static int caveTop() {
		Integer y = chosenY;
		return y != null ? y : caveTop;
	}

	private static int slice() {
		return Math.floorDiv(caveTop(), 16);
	}

	/**
	 * The sheets to draw, the lowest first: the surface alone, or in a cave the depths just under and over the
	 * player's with theirs on top (so nothing vanishes on a staircase), in the Nether over what is known of it all.
	 */
	static List<MapLayer> layers(Dimension dimension) {
		if (dimension != here || !showsCave()) {
			return dimension.showsFar() ? List.of(dimension.far, dimension.surface) : List.of(dimension.surface);
		}
		if (chosenY != null) {
			return List.of(chosen);
		}
		List<MapLayer> out = new ArrayList<>();
		if (level != null && level.dimensionType().hasCeiling()) {
			if (dimension.showsFar()) {
				out.add(dimension.far);
			}
			out.add(dimension.surface);
		}
		out.add(dimension.cave(slice() - 1));
		out.add(dimension.cave(slice() + 1));
		out.add(dimension.cave(slice()));
		return out;
	}

	/** What is known of a column of what is shown (only what is in memory), or null. */
	static @Nullable Integer height(Dimension dimension, int x, int z) {
		List<MapLayer> layers = layers(dimension);
		for (int i = layers.size() - 1; i >= 0; i--) {
			MapChunk chunk = layers.get(i).peek(x >> 4, z >> 4);
			if (chunk != null && chunk.top(x & 15, z & 15) != 0) {
				return chunk.height(x & 15, z & 15);
			}
		}
		return null;
	}

	/** The dimensions there is a map of, by folder name, the one being played first. */
	static List<String> dimensions() {
		List<String> out = new ArrayList<>();
		Dimension now = here;
		Path in = root;
		if (now != null && now.folder != null) {
			out.add(now.folder.getFileName().toString());
		}
		if (in != null && Files.isDirectory(in)) {
			try (Stream<Path> folders = Files.list(in)) {
				folders.filter(Files::isDirectory).map(folder -> folder.getFileName().toString()).filter(name -> name.indexOf('.') > 0 && !out.contains(name)).sorted().forEach(out::add);
			} catch (IOException e) {
				OrbitClient.LOGGER.debug("Map: the dimensions cannot be listed", e);
			}
		}
		return out;
	}

	/** The folder there is (or would be) of a dimension by its ID. */
	static String folderOf(String dimension) {
		return dimensions().stream().filter(folder -> id(folder).equals(dimension)).findFirst().orElse(folderName(dimension));
	}

	/** One of {@link #dimensions}. */
	static @Nullable Dimension open(String folder) {
		Path in = root;
		return in == null ? null : OPEN.computeIfAbsent(folder, name -> new Dimension(id(name), in.resolve(name)));
	}

	/** "minecraft.the_nether~2" is a "minecraft:the_nether". */
	static String id(String folder) {
		int copy = folder.lastIndexOf('~');
		String name = copy < 0 ? folder : folder.substring(0, copy);
		return name.replaceFirst("\\.", ":").replace('+', '/');
	}

	/**
	 * Whether a server has several worlds of this name (lobbies, minigames) and does not say which is which. Distant
	 * Horizons goes by the seed alone, so it keeps the land of all of them as one.
	 */
	private static boolean manyWorlds(String id, @Nullable Path folder) {
		ClientLevel now = level;
		if (now == null || Minecraft.getInstance().getSingleplayerServer() != null) {
			return false;
		}
		return folder == null || seed(now).isEmpty()
			&& dimensions().stream().anyMatch(name -> id(name).equals(id) && !name.equals(folder.getFileName().toString()));
	}

	private static String folderName(String dimension) {
		return dimension.replaceFirst(":", ".").replace('/', '+');
	}

	/** The highest known block of a column of the dimension being played, or null. */
	public static @Nullable Integer ground(int x, int z) {
		Dimension now = here;
		MapChunk chunk = now == null ? null : now.surface.peek(x >> 4, z >> 4);
		return chunk == null || chunk.top(x & 15, z & 15) == 0 ? null : chunk.height(x & 15, z & 15);
	}

	// ---------------------------------------------------------------- day, night and light

	/** How far a dimension's sky is towards night, and how much of dawn or dusk is in it (each 0 to 1). */
	record Sky(float night, float glow) {
		static final Sky DAY = new Sky(0, 0);
	}

	static Sky sky(String dimension) {
		ClientLevel now = level;
		Dimension in = here;
		if (now == null || !OrbitClient.get().config().mapLight || dimension.equals("minecraft:the_nether") || dimension.equals("minecraft:the_end")
			|| in != null && in.id.equals(dimension) && now.dimensionType().hasFixedTime()) {
			return Sky.DAY;
		}
		//? if >=26.1 {
		long time = now.getOverworldClockTime();
		//?} else
		/*long time = now.getDayTime();*/
		// As the game moves the sun: a little slower around noon and midnight.
		double part = Mth.frac(time / 24000.0 - 0.25);
		double sun = Math.cos((part * 2 + 0.5 - Math.cos(part * Math.PI) / 2) / 3 * Math.PI * 2);
		double glow = Math.abs(sun) < 0.4 ? Math.pow(Math.cos(sun / 0.4 * Math.PI / 2), 2) : 0;
		return new Sky((float) (1 - Clamp.clamp(sun * 2 + 0.5, 0, 1)), (float) glow);
	}

	/** How strongly what no light reaches is darkened on a dimension's map now, 0 to 1. */
	static float shade(Dimension dimension) {
		ClientLevel now = level;
		if (now == null || !OrbitClient.get().config().mapLight || dimension.id.equals("minecraft:the_end")) {
			return 0;
		}
		if (dimension.id.equals("minecraft:the_nether") || dimension == here && now.dimensionType().hasCeiling()) {
			return 0.4F;
		}
		return dimension == here && showsCave() ? 0.6F : 0.68F * sky(dimension.id).night();
	}

	// ---------------------------------------------------------------- for the party (see PartyMap)

	/** On the map's own thread; nothing any more once the game is closing (all is saved by then). */
	static void later(Runnable task) {
		try {
			FILES.execute(task);
		} catch (java.util.concurrent.RejectedExecutionException e) {
			OrbitClient.LOGGER.debug("Map: the game is closing");
		}
	}

	static @Nullable Path root() {
		return root;
	}

	/** The names of a dimension's cave sheets. */
	static List<String> caves(String folder) {
		Path in = root;
		if (in == null || !Files.isDirectory(in.resolve(folder))) {
			return List.of();
		}
		try (Stream<Path> folders = Files.list(in.resolve(folder))) {
			return folders.filter(Files::isDirectory).map(cave -> cave.getFileName().toString()).filter(name -> name.startsWith("cave")).sorted().limit(64).toList();
		} catch (IOException e) {
			return List.of();
		}
	}

	/** Keeps a chunk someone else saw, unless this player knows that place already. On the map's own thread. */
	static boolean keepMissing(MapLayer layer, int x, int z, MapChunk chunk) {
		if (layer.chunk(x, z) != null || chunk.isEmpty()) {
			return false;
		}
		keep(layer, x, z, chunk, false);
		return true;
	}

	/**
	 * Which folder here is the world a member has in one of theirs: told by the seeds, never by guessing (a part of
	 * another world on this map would stay there). Where there are none (or other ones every time), only when both
	 * know a single world of that dimension on this very server. Null when it is not certain.
	 */
	static @Nullable String match(String theirs, List<String> seeds, boolean only, boolean sameServer) {
		Path in = root;
		String id = id(theirs);
		if (in == null || !id.matches("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,64}") || id.contains("..")) {
			return null;
		}
		List<String> same = dimensions().stream().filter(folder -> id(folder).equals(id)).toList();
		boolean told = !seeds.isEmpty();
		for (String folder : same) {
			List<String> ours = seedsOf(open(folder));
			if (ours.stream().anyMatch(seeds::contains)) {
				return folder;
			}
			told &= !ours.isEmpty() && (ours.size() < 5 || seeds.size() < 5);
		}
		String name = folderName(id);
		if (told || same.isEmpty()) {
			if (seeds.isEmpty() && (!only || !sameServer || in.getFileName().toString().equals("hosted by friends"))) {
				return null;
			}
			// One this player has not been in yet.
			int copy = 1;
			while (same.contains(copy == 1 ? name : name + "~" + copy)) {
				copy++;
			}
			String made = copy == 1 ? name : name + "~" + copy;
			Path folder = in.resolve(made);
			// (At once: the next question about it finds it.)
			List<String> known = seeds.subList(0, Math.min(20, seeds.size())).stream().filter(seed -> seed.matches("[0-9a-f]{1,16}")).toList();
			try {
				Files.createDirectories(folder);
				Files.write(folder.resolve("seeds.txt"), known);
			} catch (IOException e) {
				OrbitClient.LOGGER.warn("Map: {} cannot be written", folder, e);
				return null;
			}
			SEEDS.remove(folder);
			return made;
		}
		return same.size() == 1 && only && sameServer && !in.getFileName().toString().equals("hosted by friends") ? same.get(0) : null;
	}

	// ---------------------------------------------------------------- every tick

	public static void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (minecraft.level == null || player == null || !enabled()) {
			if (level != null && (minecraft.level == null || !enabled())) {
				leave();
			}
			return;
		}
		if (minecraft.level != level) {
			enter(minecraft, minecraft.level);
		}
		MapTiles.tick();
		if (++ticks % 40 == 0) {
			checkPacks(minecraft);
		}
		if (ticks % 5 == 0) {
			findCave(minecraft.level, player);
		}
		look(minecraft.level, player);
		FarMap.tick(minecraft.level, here);
		long now = System.currentTimeMillis();
		if (now - lastSave > SAVE_EVERY_MS) {
			lastSave = now;
			List<Dimension> open = List.copyOf(OPEN.values());
			later(() -> open.forEach(Dimension::save));
		}
	}

	private static void checkPacks(Minecraft minecraft) {
		List<net.minecraft.server.packs.PackResources> now = minecraft.getResourceManager().listPacks().toList();
		if (!now.equals(packs)) {
			boolean first = packs.isEmpty();
			packs = now;
			if (!first) {
				MapLooks.INSTANCE.forgetPictures();
				List<Dimension> open = List.copyOf(OPEN.values());
				later(() -> {
					open.forEach(dimension -> {
						dimension.surface.forgetSmalls();
						dimension.far.forgetSmalls();
					});
					MapTiles.allChanged();
				});
			}
		}
	}

	private static void leave() {
		level = null;
		here = null;
		telling = false;
		inCave = false;
		chosenY = null;
		SEEN.clear();
		CHANGED.clear();
		SEEN_CAVES.clear();
		FarMap.leave();
		List<Dimension> open = List.copyOf(OPEN.values());
		OPEN.clear();
		root = null;
		MapTiles.clear();
		later(() -> open.forEach(Dimension::save));
	}

	/** Where a world's or server's maps are kept. */
	private static @Nullable Path rootOf(Minecraft minecraft) {
		var integrated = minecraft.getSingleplayerServer();
		if (integrated != null) {
			// With the world itself: copied, renamed and deleted with it.
			return integrated.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().resolve("orbit_map");
		}
		String place = Waypoints.place();
		if (place.isEmpty()) {
			return null;
		}
		String name = place.substring(place.indexOf(':') + 1);
		var server = minecraft.getCurrentServer();
		if (server != null && server.isLan()) {
			// Its port is another one every time.
			name = "lan " + server.name;
		} else if (name.endsWith(".e4mc.link")) {
			// A friend's world: its address is another one every time, but the world is told by its seed.
			name = "hosted by friends";
		}
		name = name.replaceAll("[^A-Za-z0-9._ -]", "_").strip();
		name = name.length() > 80 ? name.substring(0, 80) : name;
		return OrbitClient.get().paths().root().resolve("Maps").resolve(name.isEmpty() || name.startsWith(".") ? "_" + name : name);
	}

	private static void enter(Minecraft minecraft, ClientLevel now) {
		Path in = rootOf(minecraft);
		if (in == null) {
			return;
		}
		if (!in.equals(root)) {
			leave();
			root = in;
		}
		level = now;
		SEEN.clear();
		CHANGED.clear();
		SEEN_CAVES.clear();
		inCave = false;
		chosenY = null;
		telling = false;
		seenWhileTelling = 0;
		askedToTell = false;
		MapLooks.INSTANCE.forgetBiomes();
		String id = Waypoints.dimension();
		String name = folderName(id);
		if (minecraft.getSingleplayerServer() != null) {
			here = open(name);
			// (For the party: friends who join tell this world from others by it.)
			String seed = seed(now);
			later(() -> remember(in.resolve(name), seed));
			fillFromSave(minecraft, now, here);
			return;
		}
		// Servers can have several worlds that call themselves the Overworld (lobbies, minigames): told apart by the
		// seed the game is told, or by what they look like where a server hides it.
		String seed = seed(now);
		List<String> same = dimensions().stream().filter(folder -> id(folder).equals(id)).toList();
		for (String folder : same) {
			if (!seed.isEmpty() && seeds(in.resolve(folder)).contains(seed)) {
				here = open(folder);
				return;
			}
		}
		if (same.isEmpty()) {
			here = open(name);
			Path folder = in.resolve(name);
			later(() -> remember(folder, seed));
			return;
		}
		here = new Dimension(id, null);
		telling = true;
	}

	/** Of the world being played (see below), or empty. */
	static String seed() {
		ClientLevel now = Minecraft.getInstance().level;
		return now == null ? "" : seed(now);
	}

	/** What the server says of the world's seed (hashed); empty where it hides it, or the game is no longer told (26.4). */
	private static String seed(ClientLevel level) {
		//? if >=26.4 {
		/*return "";
		*///?} else
		return ((BiomeManagerAccessor) level.getBiomeManager()).orbit$seed() == 0 ? "" : Long.toHexString(((BiomeManagerAccessor) level.getBiomeManager()).orbit$seed());
	}

	/** Those read so far (asked for while drawing). */
	private static final Map<Path, List<String>> SEEDS = new ConcurrentHashMap<>();

	static List<String> seedsOf(@Nullable Dimension dimension) {
		Path folder = dimension == null ? null : dimension.folder;
		return folder == null ? List.of() : SEEDS.computeIfAbsent(folder, WorldMap::seeds);
	}

	private static List<String> seeds(Path folder) {
		try {
			return Files.readAllLines(folder.resolve("seeds.txt"));
		} catch (IOException e) {
			return List.of();
		}
	}

	private static void remember(Path folder, String seed) {
		if (seed.isEmpty()) {
			return;
		}
		try {
			List<String> seeds = new ArrayList<>(seeds(folder));
			if (!seeds.contains(seed)) {
				seeds.add(seed);
				Files.createDirectories(folder);
				// (A server that makes one up every time: the last ones are enough.)
				Files.write(folder.resolve("seeds.txt"), seeds.subList(Math.max(0, seeds.size() - 20), seeds.size()));
				SEEDS.remove(folder);
			}
		} catch (IOException e) {
			OrbitClient.LOGGER.warn("Map: {} cannot be written", folder, e);
		}
	}

	/** Compares what was seen so far with each world known here: the one that looks the same, or a new one. */
	private static void tell() {
		askedToTell = true;
		Dimension unknown = here;
		Path in = root;
		ClientLevel now = level;
		if (unknown == null || in == null || now == null) {
			return;
		}
		String seed = seed(now);
		List<String> same = dimensions().stream().filter(folder -> id(folder).equals(unknown.id)).toList();
		Minecraft minecraft = Minecraft.getInstance();
		later(() -> {
			List<MapCodec.Placed> seen = unknown.surface.all();
			String found = null;
			String perhaps = null;
			for (String folder : same) {
				MapLayer other = new MapLayer(in.resolve(folder), false);
				int both = 0;
				int alike = 0;
				for (MapCodec.Placed placed : seen) {
					MapChunk known = other.chunk(placed.x(), placed.z());
					// (Two empty ones say nothing: most of a lobby's world is empty, and of a minigame's.)
					if (known != null && !(known.isEmpty() && placed.chunk().isEmpty())) {
						both++;
						int equal = 0;
						for (int i = 0; i < MapChunk.COLUMNS; i += 5) {
							boolean alikeTop = known.top(i & 15, i >> 4) == 0 == (placed.chunk().top(i & 15, i >> 4) == 0);
							equal += alikeTop && Math.abs(known.height(i & 15, i >> 4) - placed.chunk().height(i & 15, i >> 4)) <= 1 ? 1 : 0;
						}
						alike += equal > 40 ? 1 : 0;
					}
				}
				if (both >= 6 && alike * 10 >= both * 7) {
					found = folder;
					break;
				}
				// Somewhere not seen yet of a world with no telling seed (none, or another one every time).
				if (perhaps == null && both < 6 && (seed.isEmpty() || seeds(in.resolve(folder)).size() >= 5)) {
					perhaps = folder;
				}
			}
			found = found == null ? perhaps : found;
			if (found == null) {
				int copy = 2;
				String name = folderName(unknown.id);
				while (Files.exists(in.resolve(name + "~" + copy))) {
					copy++;
				}
				found = name + "~" + copy;
			}
			remember(in.resolve(found), seed);
			String folder = found;
			minecraft.execute(() -> {
				if (here != unknown || !in.equals(root)) {
					return;
				}
				Dimension known = open(folder);
				here = known;
				telling = false;
				// (One opened while it was the only one of its name.)
				OPEN.values().stream().filter(one -> manyWorlds(one.id, one.folder)).forEach(Dimension::noFar);
				later(() -> {
					for (MapCodec.Placed placed : unknown.surface.all()) {
						keep(known.surface, placed.x(), placed.z(), placed.chunk(), false);
					}
				});
			});
		});
	}

	// ---------------------------------------------------------------- looking at the world

	private static void keep(MapLayer layer, int x, int z, MapChunk chunk, boolean fill) {
		boolean fresh = layer.beneath != null && layer.chunk(x, z) == null;
		if (layer.put(x, z, chunk, fill)) {
			MapTiles.changed(layer, x, z);
			MapLayer far = layer.beneath;
			if (far != null && FarMap.on() && chunk.hasHoles()) {
				// What is known from afar must not show through them.
				MapTiles.cutOut(far, x, z);
			}
			if (fresh) {
				MapTiles.outlineChanged(layer, x << 4, z << 4, 16);
			}
		}
	}

	/** The offsets of the chunks around, the nearest first. */
	private static int[] around(int radius) {
		if (radius != aroundRadius) {
			List<int[]> list = new ArrayList<>();
			for (int z = -radius; z <= radius; z++) {
				for (int x = -radius; x <= radius; x++) {
					list.add(new int[] {x, z});
				}
			}
			list.sort(Comparator.comparingInt(at -> at[0] * at[0] + at[1] * at[1]));
			around = list.stream().flatMapToInt(java.util.Arrays::stream).toArray();
			aroundRadius = radius;
			next = 0;
		}
		return around;
	}

	/** A block is another one now: its chunk is looked at again soon, not only when its turn comes. */
	public static void blockChanged(ClientLevel in, BlockPos pos) {
		if (in == level) {
			long key = MapLayer.key(pos.getX() >> 4, pos.getZ() >> 4);
			if (SEEN.containsKey(key)) {
				CHANGED.add(key);
			}
		}
	}

	private static void look(ClientLevel level, LocalPlayer player) {
		Dimension dimension = here;
		if (dimension == null) {
			return;
		}
		int radius = Math.min(33, Minecraft.getInstance().options.getEffectiveRenderDistance() + 1);
		int[] offsets = around(radius);
		int px = player.getBlockX() >> 4;
		int pz = player.getBlockZ() >> 4;
		long began = System.nanoTime();
		long now = System.currentTimeMillis();
		boolean cave = showsCave();
		int caveTop = caveTop();
		if (cave && caveTop != lookedFrom) {
			// The nearest first, not wherever the round around the player was.
			next = 0;
		}
		lookedFrom = cave ? caveTop : Integer.MIN_VALUE;
		MapLayer exact = chosenY != null ? chosen : null;
		// (Quicker while the height is being chosen: one sees it follow.)
		long budget = exact != null ? 2 * BUDGET_NS : BUDGET_NS;
		for (int i = 0; i < 400 && System.nanoTime() - began < budget; i++) {
			if (next >= offsets.length / 2) {
				next = 0;
			}
			int dx = offsets[next * 2];
			int dz = offsets[next * 2 + 1];
			next++;
			int x = px + dx;
			int z = pz + dz;
			LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
			if (chunk == null) {
				continue;
			}
			long key = MapLayer.key(x, z);
			Seen seen = SEEN.get(key);
			int near = Math.max(Math.abs(dx), Math.abs(dz));
			SeenCave seenCave = cave && near <= CAVE_NEAR ? SEEN_CAVES.get(key) : null;
			if (cave && near <= CAVE_NEAR && (seenCave == null || seenCave.top() != caveTop || now - seenCave.at() > (near <= 2 ? 1_500 : 6_000))) {
				MapChunk map = MapScan.scan(new Live(level, chunk, caveTop), MapLooks.INSTANCE, CAVE_REACH, true, now);
				MapLayer layer = dimension.cave(slice());
				SEEN_CAVES.put(key, new SeenCave(caveTop, now));
				later(() -> {
					keep(layer, x, z, map, true);
					if (exact != null) {
						exact.show(x, z, map);
						MapTiles.changed(exact, x, z);
					}
				});
			}
			long wait = CHANGED.contains(key) ? near <= 8 ? 1_000 : 3_000 : near <= 3 ? 2_000 : near <= 8 ? 15_000 : 60_000;
			if (seen != null && seen.chunk() == chunk && now - seen.at() < wait) {
				continue;
			}
			CHANGED.remove(key);
			MapChunk map = surface(level, chunk, now);
			SEEN.put(key, new Seen(chunk, now));
			MapLayer layer = dimension.surface;
			later(() -> keep(layer, x, z, map, false));
			if (telling && ++seenWhileTelling >= ENOUGH_TO_TELL && !askedToTell) {
				tell();
			}
		}
		if (SEEN.size() > 8000) {
			SEEN.values().removeIf(seen -> now - seen.at() > 120_000);
			CHANGED.retainAll(SEEN.keySet());
			SEEN_CAVES.values().removeIf(seen -> now - seen.at() > 120_000);
		}
	}

	private static MapChunk surface(ClientLevel level, LevelChunk chunk, long now) {
		DimensionType type = level.dimensionType();
		if (type.hasCeiling()) {
			// Under the Nether's bedrock roof: the first ground seen from there.
			return MapScan.scan(new Live(level, chunk, bottom(level) + type.logicalHeight() - 1), MapLooks.INSTANCE, 400, true, now);
		}
		return MapScan.scan(new Live(level, chunk, null), MapLooks.INSTANCE, 5000, false, now);
	}

	static int bottom(ClientLevel level) {
		//? if >=1.21.2 {
		return level.getMinY();
		//?} else
		/*return level.getMinBuildHeight();*/
	}

	/** Its number in {@link MapPalette#BIOMES}, 0 for one without a name. */
	static char biomeNumber(net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome> biome) {
		return biome.unwrapKey()
			//? if >=1.21.11 {
			.map(key -> MapPalette.BIOMES.of(key.identifier().toString())).orElse((char) 0);
			//?} else
			/*.map(key -> MapPalette.BIOMES.of(key.location().toString())).orElse((char) 0);*/
	}

	/** The blocks of a chunk the game has. */
	private static final class Live implements MapScan.Blocks {
		private final ClientLevel level;
		private final LevelChunk chunk;
		private final @Nullable Integer top;
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		private final int x0;
		private final int z0;

		Live(ClientLevel level, LevelChunk chunk, @Nullable Integer top) {
			this.level = level;
			this.chunk = chunk;
			this.top = top;
			this.x0 = chunk.getPos().getMinBlockX();
			this.z0 = chunk.getPos().getMinBlockZ();
		}

		@Override
		public int bottom() {
			return WorldMap.bottom(level);
		}

		@Override
		public int start(int x, int z) {
			int highest = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			return top == null ? highest : Math.min(top, highest);
		}

		@Override
		public char state(int x, int y, int z) {
			return MapLooks.INSTANCE.number(chunk.getBlockState(pos.set(x0 + x, y, z0 + z)));
		}

		@Override
		public byte light(int x, int y, int z) {
			pos.set(x0 + x, y, z0 + z);
			// (The sky's only counts in caves.)
			return (byte) ((top == null ? 0 : level.getBrightness(LightLayer.SKY, pos) << 4) | level.getBrightness(LightLayer.BLOCK, pos));
		}

		@Override
		public char biome(int x, int y, int z) {
			//? if >=26.4 {
			/*return biomeNumber(chunk.getBiome(x0 + x, y, z0 + z));
			*///?} else
			return biomeNumber(level.getBiomeManager().getNoiseBiomeAtQuart(x0 + x >> 2, y >> 2, z0 + z >> 2));
		}
	}

	// ---------------------------------------------------------------- caves

	/**
	 * In a cave: rock (three blocks or more; not leaves, nor a house's thin roof) over the player and all around
	 * them. The Nether is one everywhere. A little slow to change, so a doorway does not flicker.
	 */
	private static void findCave(ClientLevel level, LocalPlayer player) {
		boolean roofed = level.dimensionType().hasCeiling() ? player.getY() < bottom(level) + level.dimensionType().logicalHeight() : true;
		if (roofed && !level.dimensionType().hasCeiling()) {
			int[][] spots = {{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}};
			for (int[] spot : spots) {
				if (rockOver(level, player.getBlockX() + spot[0], Mth.floor(player.getEyeY()), player.getBlockZ() + spot[1]) < 3) {
					roofed = false;
					break;
				}
			}
		}
		caveFor = roofed == inCave ? 0 : caveFor + 1;
		if (caveFor >= 3) {
			inCave = roofed;
			caveFor = 0;
		}
		if (inCave) {
			// (Steps and jumps do not move it.)
			int wanted = player.getBlockY() + 3;
			if (!roofed || Math.abs(wanted - caveTop) > 1) {
				caveTop = wanted;
			}
		}
	}

	private static int rockOver(ClientLevel level, int x, int y, int z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		LevelChunk chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
		if (chunk == null) {
			return 0;
		}
		int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15);
		int rock = 0;
		for (int at = y + 1; at <= top && rock < 3; at++) {
			BlockState state = chunk.getBlockState(pos.set(x, at, z));
			if (state.canOcclude() && !state.is(BlockTags.LEAVES) && !state.is(BlockTags.LOGS)) {
				rock++;
			}
		}
		return rock;
	}

	// ---------------------------------------------------------------- a world played before there was a map

	private static void fillFromSave(Minecraft minecraft, ClientLevel level, Dimension dimension) {
		Path to = dimension.folder;
		var integrated = minecraft.getSingleplayerServer();
		if (to == null || integrated == null || Files.exists(to.resolve("filled.txt"))) {
			return;
		}
		Path region = DimensionType.getStorageFolder(level.dimension(), integrated.getWorldPath(LevelResource.ROOT)).resolve("region");
		boolean ceiling = level.dimensionType().hasCeiling();
		int roof = bottom(level) + level.dimensionType().logicalHeight() - 1;
		later(() -> {
			List<Path> files = new ArrayList<>();
			if (Files.isDirectory(region)) {
				try (Stream<Path> list = Files.list(region)) {
					list.filter(file -> file.getFileName().toString().matches("r\\.-?\\d+\\.-?\\d+\\.mca")).forEach(files::add);
				} catch (IOException e) {
					OrbitClient.LOGGER.warn("Map: the world's files cannot be listed", e);
				}
			}
			fill(files, 0, 0, to, dimension, ceiling ? roof : null);
		});
	}

	/** A few rows of chunks at a time, so what is seen in the game meanwhile gets its turn. */
	private static void fill(List<Path> files, int at, int row, Path to, Dimension dimension, @Nullable Integer roof) {
		if (OPEN.get(to.getFileName().toString()) != dimension) {
			// Left the world: it goes on (from the start, past what is there) the next time.
			return;
		}
		if (at >= files.size()) {
			try {
				dimension.save();
				Files.createDirectories(to);
				Files.writeString(to.resolve("filled.txt"), "The map was filled from the world's save files.\n");
				OrbitClient.LOGGER.info("Map: {} filled from {} save files", dimension.id, files.size());
			} catch (IOException e) {
				OrbitClient.LOGGER.debug("Map: not marked as filled", e);
			}
			return;
		}
		String[] name = files.get(at).getFileName().toString().split("\\.");
		try (SavedChunks saved = new SavedChunks(files.get(at))) {
			int x0 = Integer.parseInt(name[1]) * 32;
			int z = Integer.parseInt(name[2]) * 32 + row;
			for (int x = x0; x < x0 + 32; x++) {
				if (!saved.has(x, z) || dimension.surface.chunk(x, z) != null) {
					continue;
				}
				try {
					MapScan.Blocks blocks = saved.read(x, z);
					if (blocks != null) {
						keep(dimension.surface, x, z, MapScan.scan(roof == null ? blocks : under(blocks, roof), MapLooks.INSTANCE, 5000, roof != null, saved.time(x, z)), false);
					}
				} catch (IOException e) {
					OrbitClient.LOGGER.debug("Map: chunk {} {} is left out", x, z, e);
				}
			}
		} catch (IOException | NumberFormatException e) {
			// (An empty file, or one being written.)
			OrbitClient.LOGGER.debug("Map: {} is left out", files.get(at), e);
			row = 31;
		}
		int nextRow = row == 31 ? 0 : row + 1;
		int nextFile = row == 31 ? at + 1 : at;
		later(() -> fill(files, nextFile, nextRow, to, dimension, roof));
	}

	/** The same blocks looked at from a roof down. */
	static MapScan.Blocks under(MapScan.Blocks blocks, int roof) {
		return new MapScan.Blocks() {
			@Override
			public int bottom() {
				return blocks.bottom();
			}

			@Override
			public int start(int x, int z) {
				return Math.min(roof, blocks.start(x, z));
			}

			@Override
			public char state(int x, int y, int z) {
				return blocks.state(x, y, z);
			}

			@Override
			public char biome(int x, int y, int z) {
				return blocks.biome(x, y, z);
			}

			@Override
			public byte light(int x, int y, int z) {
				return blocks.light(x, y, z);
			}
		};
	}
}
