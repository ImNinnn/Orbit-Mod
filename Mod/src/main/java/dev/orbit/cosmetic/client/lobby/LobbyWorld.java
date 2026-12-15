package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.orbit.cosmetic.client.OrbitClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.attribute.AmbientParticle;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.CardinalLighting;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * The blocks around where the player last left a world: what stands behind the players in the lobby. Copied when a
 * world or server is left, and kept on this computer only. Read by the scene's mesh like a level.
 */
public final class LobbyWorld implements BlockAndTintGetter {
	static final int SIZE = 64;
	/** Blocks kept under and over the feet. */
	static final int DOWN = 24;
	static final int HEIGHT = 48;
	private static final int FORMAT = 7;
	/** At most this many entities are kept, the nearest to the feet. */
	private static final int MOST_ENTITIES = 256;
	private static final int MOST_BLOCK_ENTITIES = 512;
	private static final int MOST_STATES = 1 << 14;
	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final ColorResolver[] RESOLVERS = {BiomeColors.GRASS_COLOR_RESOLVER, BiomeColors.FOLIAGE_COLOR_RESOLVER, BiomeColors.DRY_FOLIAGE_COLOR_RESOLVER,
		BiomeColors.WATER_COLOR_RESOLVER};

	/** A block with data of its own (a chest, a sign), as the game saves it. */
	record Stored(BlockPos pos, CompoundTag data) {
	}

	/** The lowest corner. */
	final int x0;
	final int y0;
	final int z0;
	/** Where the player's feet were. */
	final double feetX;
	final double feetY;
	final double feetZ;
	/** How much darker the sky is (0 at day, 11 at night), and whether the world's faces are shaded as the Nether's. */
	final int skyDarken;
	final boolean nether;
	final boolean hasSky;
	/** How light the dimension is where nothing lights it (the Nether's 0.1, the End's 0.25). */
	float ambient;
	/** How hard it rained (0 to 1) and stormed when the world was left, and what falls in each column (0 nothing, 1 rain, 2 snow). */
	float rain;
	float thunder;
	final byte[] precipitation = new byte[SIZE * SIZE];
	/** Each column's biome (at its top), as an index in {@link #biomes}: for weather mods, which ask the biome. */
	final List<String> biomes = new ArrayList<>();
	final byte[] biomeAt = new byte[SIZE * SIZE];
	/** The highest block of each column one cannot walk through (rain falls on it), as captured: roofs included. */
	private int[] tops;

	/** The kinds of sky a dimension has: none (the Nether's fog), the Overworld's, the End's. */
	static final int NO_SKY = 0;
	static final int OVERWORLD_SKY = 1;
	static final int END_SKY = 2;
	/**
	 * The sky as it was when the world was left, for behind the scene: its kind, the sky's colour overhead and the fog's
	 * at the horizon (RGB).
	 */
	int sky = OVERWORLD_SKY;
	int skyColor = 0x78A7FF;
	int fogColor = 0xC0D8FF;
	/**
	 * The light as the game's lightmap made it when the world was left (see LobbyMesh.Builder.light): how strong the sky's
	 * light was, its colour, the light everywhere and the tint of block light (RGB). Rain and the time of day change the
	 * first two. A sky factor below 0: a lobby saved before these were kept.
	 */
	float skyFactor = -1;
	int skyLight = 0xFFFFFF;
	int ambientLight;
	int blockLightTint = 0xFFFFFF;

	/** What floats in the air of the biome (ash, spores). */
	List<AmbientParticle> particles = List.of();
	final List<Stored> blockEntities = new ArrayList<>();
	/** The entities (mobs, vehicles, decorations, items) as the game saves them, their riders with them. */
	final List<CompoundTag> entities = new ArrayList<>();
	/** Which of them the player rode (the bottom one of what they rode); -1 for none. */
	int ridden = -1;
	private final BlockState[] states = new BlockState[SIZE * SIZE * HEIGHT];
	private final byte[] light = new byte[SIZE * SIZE * HEIGHT];
	private final int[][] tints = new int[RESOLVERS.length][SIZE * SIZE];
	/** Blocks left out so the players can be seen, and whether they stand under a roof (all above their heads is left out). */
	private BitSet cut = new BitSet();
	private boolean roofed;

	private LobbyWorld(int x0, int y0, int z0, double feetX, double feetY, double feetZ, int skyDarken, boolean nether, boolean hasSky) {
		this.x0 = x0;
		this.y0 = y0;
		this.z0 = z0;
		this.feetX = feetX;
		this.feetY = feetY;
		this.feetZ = feetZ;
		this.skyDarken = skyDarken;
		this.nether = nether;
		this.hasSky = hasSky;
	}

	private static int index(int x, int y, int z) {
		return (y * SIZE + z) * SIZE + x;
	}

	/** Copies what is around the player. Takes a few hundredths of a second. */
	static LobbyWorld capture(ClientLevel level, Player player) {
		BlockPos feet = player.blockPosition();
		LobbyWorld world = new LobbyWorld(feet.getX() - SIZE / 2, feet.getY() - DOWN, feet.getZ() - SIZE / 2, player.getX(), player.getY(), player.getZ(), level.getSkyDarken(),
			level.cardinalLighting().equals(CardinalLighting.NETHER), level.dimensionType().hasSkyLight());
		world.ambient = level.dimensionType().ambientLight();
		world.rain = level.getRainLevel(1);
		world.thunder = level.getThunderLevel(1);
		world.particles = List.copyOf(level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_PARTICLES, feet));
		var skybox = level.dimensionType().skybox();
		world.sky = skybox == net.minecraft.world.level.dimension.DimensionType.Skybox.END ? END_SKY
			: skybox == net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD ? OVERWORLD_SKY : NO_SKY;
		world.skyColor = rgb(level.environmentAttributes().getValue(EnvironmentAttributes.SKY_COLOR, feet));
		world.fogColor = rgb(level.environmentAttributes().getValue(EnvironmentAttributes.FOG_COLOR, feet));
		world.skyFactor = level.environmentAttributes().getValue(EnvironmentAttributes.SKY_LIGHT_FACTOR, feet);
		world.skyLight = rgb(level.environmentAttributes().getValue(EnvironmentAttributes.SKY_LIGHT_COLOR, feet));
		world.ambientLight = rgb(level.environmentAttributes().getValue(EnvironmentAttributes.AMBIENT_LIGHT_COLOR, feet));
		world.blockLightTint = rgb(level.environmentAttributes().getValue(EnvironmentAttributes.BLOCK_LIGHT_TINT, feet));
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = 0; y < HEIGHT; y++) {
			for (int z = 0; z < SIZE; z++) {
				for (int x = 0; x < SIZE; x++) {
					pos.set(world.x0 + x, world.y0 + y, world.z0 + z);
					int index = index(x, y, z);
					BlockState state = level.getBlockState(pos);
					world.states[index] = state.is(Blocks.VOID_AIR) ? AIR : state;
					world.light[index] = (byte) (level.getBrightness(LightLayer.BLOCK, pos) << 4 | level.getBrightness(LightLayer.SKY, pos));
					if (state.hasBlockEntity() && world.blockEntities.size() < MOST_BLOCK_ENTITIES) {
						BlockEntity entity = level.getBlockEntity(pos);
						if (entity != null) {
							try {
								world.blockEntities.add(new Stored(pos.immutable(), entity.saveWithFullMetadata(level.registryAccess())));
							} catch (RuntimeException e) {
								OrbitClient.LOGGER.debug("Lobby: {} is left out", state, e);
							}
						}
					}
				}
			}
		}
		world.captureEntities(level, player);
		for (int z = 0; z < SIZE; z++) {
			for (int x = 0; x < SIZE; x++) {
				pos.set(world.x0 + x, feet.getY(), world.z0 + z);
				for (int i = 0; i < RESOLVERS.length; i++) {
					world.tints[i][z * SIZE + x] = level.getBlockTint(pos, RESOLVERS[i]);
				}
				int top = world.top(world.x0 + x, world.z0 + z);
				pos.set(world.x0 + x, Math.max(top + 1, world.y0), world.z0 + z);
				var biome = level.getBiome(pos);
				String biomeId = biome.unwrapKey().map(key -> key.identifier().toString()).orElse("minecraft:plains");
				int known = world.biomes.indexOf(biomeId);
				if (known < 0 && world.biomes.size() < 255) {
					known = world.biomes.size();
					world.biomes.add(biomeId);
				}
				world.biomeAt[z * SIZE + x] = (byte) Math.max(0, known);
				if (world.rain > 0) {
					var falls = biome.value().getPrecipitationAt(pos, level.getSeaLevel());
					world.precipitation[z * SIZE + x] = (byte) (falls == net.minecraft.world.level.biome.Biome.Precipitation.RAIN ? 1 : falls == net.minecraft.world.level.biome.Biome.Precipitation.SNOW ? 2 : 0);
				}
			}
		}
		return world;
	}

	/**
	 * Keeps the entities in the scene that the lobby shows: mobs, vehicles, decorations (armor stands, frames,
	 * paintings, displays, crystals), items and experience. Not players, nor what flies by (arrows, potions...). Each
	 * is kept with what rides it, so only the bottom ones are looked at.
	 */
	private void captureEntities(ClientLevel level, Player player) {
		Entity rode = player.getVehicle() == null ? null : player.getRootVehicle();
		List<Entity> kept = new ArrayList<>();
		for (Entity entity : level.entitiesForRendering()) {
			if (entity.getVehicle() == null && shown(entity) && contains(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ())) {
				kept.add(entity);
			}
		}
		kept.sort(java.util.Comparator.comparingDouble(entity -> entity.distanceToSqr(feetX, feetY, feetZ)));
		for (Entity entity : kept) {
			if (entities.size() >= MOST_ENTITIES) {
				break;
			}
			try {
				var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, level.registryAccess());
				// (Players riding it are left out by the game.)
				if (entity.saveAsPassenger(out)) {
					if (entity == rode) {
						ridden = entities.size();
					}
					entities.add(out.buildResult());
				}
			} catch (RuntimeException e) {
				OrbitClient.LOGGER.debug("Lobby: {} is left out", entity, e);
			}
		}
	}

	private static boolean shown(Entity entity) {
		return entity instanceof net.minecraft.world.entity.LivingEntity && !(entity instanceof Player)
			|| entity instanceof net.minecraft.world.entity.vehicle.VehicleEntity
			|| entity instanceof net.minecraft.world.entity.decoration.HangingEntity
			|| entity instanceof net.minecraft.world.entity.Display
			|| entity instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal
			|| entity instanceof net.minecraft.world.entity.item.ItemEntity
			|| entity instanceof net.minecraft.world.entity.ExperienceOrb;
	}

	/** A colour as the game's attributes give it (an RGB number, or red, green and blue from 0 to 1). */
	private static int rgb(Object value) {
		if (value instanceof Integer color) {
			return color & 0xFFFFFF;
		}
		if (value instanceof org.joml.Vector3fc color) {
			return channel(color.x()) << 16 | channel(color.y()) << 8 | channel(color.z());
		}
		return 0x78A7FF;
	}

	private static int channel(float value) {
		return Math.round(Math.max(0, Math.min(1, value)) * 255);
	}

	/**
	 * For worlds saved before the sky was: what it was like, from the dimension and the time. The End has sky light (as
	 * the Overworld) but its own light where nothing lights it (the Overworld none).
	 */
	private void guessSky() {
		if (nether) {
			sky = NO_SKY;
			skyColor = fogColor = 0x330808;
		} else if (!hasSky || ambient > 0.2F) {
			sky = END_SKY;
			skyColor = fogColor = 0x0A080F;
		} else {
			float day = 1 - skyDarken / 11F;
			skyColor = darker(0x78A7FF, 0.08F + 0.92F * day);
			fogColor = darker(0xC0D8FF, 0.05F + 0.95F * day);
		}
	}

	private static int darker(int color, float by) {
		return Math.round((color >> 16 & 255) * by) << 16 | Math.round((color >> 8 & 255) * by) << 8 | Math.round((color & 255) * by);
	}

	// ---------------------------------------------------------------- the file

	void save(Path file) throws IOException {
		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(temp))))) {
			out.writeInt(FORMAT);
			out.writeInt(x0);
			out.writeInt(y0);
			out.writeInt(z0);
			out.writeDouble(feetX);
			out.writeDouble(feetY);
			out.writeDouble(feetZ);
			out.writeInt(skyDarken);
			out.writeBoolean(nether);
			out.writeBoolean(hasSky);
			Map<BlockState, Integer> palette = new IdentityHashMap<>();
			List<BlockState> order = new ArrayList<>();
			for (BlockState state : states) {
				if (palette.putIfAbsent(state, order.size()) == null) {
					order.add(state);
				}
			}
			out.writeInt(order.size());
			for (BlockState state : order) {
				out.writeUTF(BlockStateParser.serialize(state));
			}
			for (BlockState state : states) {
				out.writeShort(palette.get(state));
			}
			out.write(light);
			for (int[] tint : tints) {
				for (int color : tint) {
					out.writeInt(color);
				}
			}
			out.writeInt(blockEntities.size());
			for (Stored stored : blockEntities) {
				out.writeLong(stored.pos().asLong());
				NbtIo.write(stored.data(), out);
			}
			out.writeFloat(ambient);
			CompoundTag air = new CompoundTag();
			AmbientParticle.CODEC.listOf().encodeStart(NbtOps.INSTANCE, particles).result().ifPresent(tag -> air.put("particles", tag));
			NbtIo.write(air, out);
			out.writeFloat(rain);
			out.writeFloat(thunder);
			out.write(precipitation);
			out.writeByte(biomes.size());
			for (String biome : biomes) {
				out.writeUTF(biome);
			}
			out.write(biomeAt);
			out.writeByte(sky);
			out.writeInt(skyColor);
			out.writeInt(fogColor);
			out.writeInt(entities.size());
			for (CompoundTag entity : entities) {
				NbtIo.write(entity, out);
			}
			out.writeInt(ridden);
			out.writeFloat(skyFactor);
			out.writeInt(skyLight);
			out.writeInt(ambientLight);
			out.writeInt(blockLightTint);
		}
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
	}

	/** Null when there is none, or it is from another Orbit. Blocks of mods that are gone are air. */
	static @Nullable LobbyWorld load(Path file) throws IOException {
		if (!Files.isRegularFile(file)) {
			return null;
		}
		try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(file))))) {
			int format = in.readInt();
			if (format < 1 || format > FORMAT) {
				return null;
			}
			LobbyWorld world = new LobbyWorld(in.readInt(), in.readInt(), in.readInt(), in.readDouble(), in.readDouble(), in.readDouble(), in.readInt(), in.readBoolean(), in.readBoolean());
			int count = in.readInt();
			if (count < 1 || count > MOST_STATES) {
				return null;
			}
			BlockState[] palette = new BlockState[count];
			for (int i = 0; i < count; i++) {
				String written = in.readUTF();
				try {
					palette[i] = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, written, false).blockState();
				} catch (CommandSyntaxException e) {
					palette[i] = AIR;
				}
			}
			for (int i = 0; i < world.states.length; i++) {
				int at = in.readUnsignedShort();
				world.states[i] = at < count ? palette[at] : AIR;
			}
			in.readFully(world.light);
			for (int[] tint : world.tints) {
				for (int i = 0; i < tint.length; i++) {
					tint[i] = in.readInt();
				}
			}
			int entities = Math.min(in.readInt(), MOST_BLOCK_ENTITIES);
			for (int i = 0; i < entities; i++) {
				BlockPos pos = BlockPos.of(in.readLong());
				world.blockEntities.add(new Stored(pos, NbtIo.read(in, NbtAccounter.create(1 << 20))));
			}
			if (format >= 2) {
				world.ambient = in.readFloat();
				CompoundTag air = NbtIo.read(in, NbtAccounter.create(1 << 20));
				if (air.get("particles") != null) {
					world.particles = AmbientParticle.CODEC.listOf().parse(NbtOps.INSTANCE, air.get("particles")).result().orElse(List.of());
				}
			}
			if (format >= 3) {
				world.rain = in.readFloat();
				world.thunder = in.readFloat();
				in.readFully(world.precipitation);
			}
			if (format >= 4) {
				int kinds = in.readUnsignedByte();
				for (int i = 0; i < kinds; i++) {
					world.biomes.add(in.readUTF());
				}
				in.readFully(world.biomeAt);
			}
			if (format >= 5) {
				world.sky = in.readUnsignedByte();
				world.skyColor = in.readInt();
				world.fogColor = in.readInt();
			} else {
				world.guessSky();
			}
			if (format >= 6) {
				int kept = Math.min(in.readInt(), MOST_ENTITIES);
				for (int i = 0; i < kept; i++) {
					world.entities.add(NbtIo.read(in, NbtAccounter.create(1 << 20)));
				}
				world.ridden = in.readInt();
			}
			if (format >= 7) {
				world.skyFactor = in.readFloat();
				world.skyLight = in.readInt();
				world.ambientLight = in.readInt();
				world.blockLightTint = in.readInt();
			}
			return world;
		} catch (RuntimeException e) {
			throw new IOException(e);
		}
	}

	// ---------------------------------------------------------------- as a level

	/** The highest block of a column that rain stops (roofs left out of the scene still keep it dry); y0 - 1 for none. */
	int top(int x, int z) {
		if (tops == null) {
			int[] found = new int[SIZE * SIZE];
			for (int cz = 0; cz < SIZE; cz++) {
				for (int cx = 0; cx < SIZE; cx++) {
					int at = y0 - 1;
					for (int y = HEIGHT - 1; y >= 0; y--) {
						BlockState state = states[index(cx, y, cz)];
						if (state.isSolid() || !state.getFluidState().isEmpty()) {
							at = y0 + y;
							break;
						}
					}
					found[cz * SIZE + cx] = at;
				}
			}
			tops = found;
		}
		return contains(x, y0, z) ? tops[(z - z0) * SIZE + x - x0] : y0 - 1;
	}

	/**
	 * Where rain or snow stops in a column as the scene is shown: on the highest block left in. Out in the open it falls
	 * through what was left out (leaves in front of the players); under a roof the column stays dry. MIN_VALUE for none.
	 */
	int landing(int x, int z) {
		int top = top(x, z);
		if (top < y0) {
			return Integer.MIN_VALUE;
		}
		for (int y = top; y >= y0; y--) {
			BlockState state = whole(x, y, z);
			if (state.isSolid() || !state.getFluidState().isEmpty()) {
				if (!isCut(x, y, z)) {
					return y;
				}
				if (roofed) {
					return Integer.MIN_VALUE;
				}
			}
		}
		return Integer.MIN_VALUE;
	}

	/** A column's biome (its ID), or null when it is not known (a world saved before Orbit 3.0.5). */
	@Nullable String biome(int x, int z) {
		if (!contains(x, y0, z) || biomes.isEmpty()) {
			return null;
		}
		int at = biomeAt[(z - z0) * SIZE + x - x0] & 255;
		return at < biomes.size() ? biomes.get(at) : null;
	}

	/** What falls on a column: 0 nothing, 1 rain, 2 snow. */
	int falls(int x, int z) {
		return contains(x, y0, z) ? precipitation[(z - z0) * SIZE + x - x0] : 0;
	}

	/** The least light anything has: dimensions without a sky would be black without their own. */
	float least() {
		return hasSky ? Math.max(0.14F, Math.min(0.5F, ambient * 1.6F)) : 0.46F;
	}

	boolean contains(int x, int y, int z) {
		return x >= x0 && x < x0 + SIZE && y >= y0 && y < y0 + HEIGHT && z >= z0 && z < z0 + SIZE;
	}

	/** The block there, whether it is left out or not. */
	BlockState whole(int x, int y, int z) {
		return contains(x, y, z) ? states[index(x - x0, y - y0, z - z0)] : AIR;
	}

	boolean isCut(int x, int y, int z) {
		return contains(x, y, z) && cut.get(index(x - x0, y - y0, z - z0));
	}

	/**
	 * Leaves blocks out so the players (at these places from the feet) can be seen from {@code toCamera}: what stands
	 * between them and the camera, and under a roof (a cave, a house) everything above their heads.
	 */
	void cut(org.joml.Vector3fc toCamera, java.util.List<float[]> players) {
		BitSet out = new BitSet(states.length);
		int floor = (int) Math.floor(feetY + 0.01);
		int headX = (int) Math.floor(feetX);
		int headZ = (int) Math.floor(feetZ);
		boolean roof = hasSky ? skyLight(headX, floor + 1, headZ) < 10 && roofed(floor) : roofed(floor);
		// Without a sky (the Nether), a roof is the dimension's ceiling: only what hangs from it goes, the trees and
		// what else stands under it stay.
		BitSet ceiling = roof && !hasSky ? ceiling(floor) : null;
		for (int y = 0; y < HEIGHT; y++) {
			int over = y0 + y - floor;
			for (int z = 0; z < SIZE; z++) {
				for (int x = 0; x < SIZE; x++) {
					int index = index(x, y, z);
					// (Water stays: it hides nobody, and a hole in it would show. So does lava.)
					if (states[index].isAir() || over <= 0 && states[index].hasBlockEntity() || !states[index].getFluidState().isEmpty()) {
						continue;
					}
					if (ceiling != null ? ceiling.get(index) : roof && over >= 4) {
						out.set(index);
						continue;
					}
					double bx = x0 + x + 0.5 - feetX;
					double by = y0 + y + 0.5 - feetY;
					double bz = z0 + z + 0.5 - feetZ;
					for (float[] player : players) {
						// How far the block is from the line of sight to the player's legs and head, in front of them. What
						// stands on their own layer stays (snow, grass, flowers by their legs): only what covers their head goes.
						if (by - player[1] > 1 && (hides(toCamera, bx - player[0], by - player[1] - 0.4, bz - player[2], x, y, z)
							|| hides(toCamera, bx - player[0], by - player[1] - 1.4, bz - player[2], x, y, z)
							|| hides(toCamera, bx - player[0], by - player[1] - 2.4, bz - player[2], x, y, z))) {
							out.set(index);
							break;
						}
					}
				}
			}
		}
		cut = out;
		roofed = roof;
	}

	private boolean hides(org.joml.Vector3fc toCamera, double dx, double dy, double dz, int x, int y, int z) {
		double along = dx * toCamera.x() + dy * toCamera.y() + dz * toCamera.z();
		// Wide enough for what they wear (wings, hats) and for the walls around them.
		if (along <= 0.6 || along <= 1.2 && !blocks(x, y, z)) {
			return false;
		}
		// Off the line of sight: wider to the sides (across the screen) than up and down.
		double px = dx - along * toCamera.x();
		double py = dy - along * toCamera.y();
		double pz = dz - along * toCamera.z();
		double side = (px * toCamera.z() - pz * toCamera.x()) / Math.max(1e-4, Math.hypot(toCamera.x(), toCamera.z()));
		double upDown = px * px + py * py + pz * pz - side * side;
		return side * side / (2.9 * 2.9) + upDown / (1.9 * 1.9) < 1;
	}

	/** Whether one cannot walk through the block there. */
	private boolean solid(int x, int y, int z) {
		return !whole(x, y, z).getCollisionShape(this, new BlockPos(x, y, z)).isEmpty();
	}

	/**
	 * The ceiling over the players: the blocks at least 4 over their feet joined to the top of what was copied (and
	 * through it to what is above) or to what is over their heads, so what stands on the ground under it, however
	 * high, is not part of it.
	 */
	private BitSet ceiling(int floor) {
		BitSet found = new BitSet(states.length);
		int lowest = Math.max(0, floor + 4 - y0);
		if (lowest >= HEIGHT) {
			return found;
		}
		int[] queue = new int[states.length];
		int head = 0;
		int tail = 0;
		for (int i = index(0, HEIGHT - 1, 0); i < states.length; i++) {
			if (!states[i].isAir()) {
				found.set(i);
				queue[tail++] = i;
			}
		}
		// And from what is over their heads (a cave's roof with air above it).
		int headX = (int) Math.floor(feetX) - x0;
		int headZ = (int) Math.floor(feetZ) - z0;
		if (headX >= 0 && headZ >= 0 && headX < SIZE && headZ < SIZE) {
			for (int y = lowest; y < HEIGHT - 1; y++) {
				int i = index(headX, y, headZ);
				if (!states[i].isAir() && !found.get(i)) {
					found.set(i);
					queue[tail++] = i;
				}
			}
		}
		while (head < tail) {
			int i = queue[head++];
			int x = i % SIZE;
			int z = i / SIZE % SIZE;
			int y = i / (SIZE * SIZE);
			for (int side = 0; side < 6; side++) {
				int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0);
				int ny = y + (side == 2 ? 1 : side == 3 ? -1 : 0);
				int nz = z + (side == 4 ? 1 : side == 5 ? -1 : 0);
				if (nx < 0 || nz < 0 || nx >= SIZE || nz >= SIZE || ny < lowest || ny >= HEIGHT) {
					continue;
				}
				int next = index(nx, ny, nz);
				if (!found.get(next) && !states[next].isAir()) {
					found.set(next);
					queue[tail++] = next;
				}
			}
		}
		return found;
	}

	private boolean roofed(int floor) {
		for (int y = floor + 2; y < y0 + HEIGHT; y++) {
			if (solid((int) Math.floor(feetX), y, (int) Math.floor(feetZ))) {
				return true;
			}
		}
		return false;
	}

	private boolean blocks(int x, int y, int z) {
		return solid(x0 + x, y0 + y, z0 + z);
	}

	/** How high a player stands at a place near a height: on the first ground found; NaN when there is none. */
	double ground(double x, double z, double near) {
		int bx = (int) Math.floor(x);
		int bz = (int) Math.floor(z);
		int start = (int) Math.floor(near + 0.01);
		for (int step = 0; step <= 4; step++) {
			for (int y : new int[] {start + step, start - step}) {
				BlockState under = whole(bx, y - 1, bz);
				BlockState at = whole(bx, y, bz);
				VoxelShape on = at.getCollisionShape(this, new BlockPos(bx, y, bz));
				VoxelShape below = under.getCollisionShape(this, new BlockPos(bx, y - 1, bz));
				double top = on.isEmpty() ? 0 : on.max(Direction.Axis.Y);
				// (In water too: they stand on the bottom of a pond or of the sea.)
				boolean free = top <= 0.75 && !solid(bx, y + 1, bz) && (at.getFluidState().isEmpty() || at.getFluidState().is(net.minecraft.tags.FluidTags.WATER));
				if (free && (top > 0 || !below.isEmpty() && below.max(Direction.Axis.Y) > 0.9)) {
					return y + top;
				}
			}
		}
		return Double.NaN;
	}

	/** Whether there is water at a place (blocks from the feet). */
	boolean water(double x, double y, double z) {
		return whole((int) Math.floor(feetX + x), (int) Math.floor(feetY + y), (int) Math.floor(feetZ + z)).getFluidState().is(net.minecraft.tags.FluidTags.WATER);
	}

	private int skyLight(int x, int y, int z) {
		if (isCut(x, y, z)) {
			// What was inside the rock is opened up: lit, or it would be a black hole.
			return hasSky ? 12 : 9;
		}
		return contains(x, y, z) ? light[index(x - x0, y - y0, z - z0)] & 15 : hasSky ? 15 : 0;
	}

	private int blockLight(int x, int y, int z) {
		return contains(x, y, z) ? light[index(x - x0, y - y0, z - z0)] >> 4 & 15 : 0;
	}

	@Override
	public int getBrightness(LightLayer layer, BlockPos pos) {
		return layer == LightLayer.SKY ? skyLight(pos.getX(), pos.getY(), pos.getZ()) : blockLight(pos.getX(), pos.getY(), pos.getZ());
	}

	@Override
	public CardinalLighting cardinalLighting() {
		return nether ? CardinalLighting.NETHER : CardinalLighting.DEFAULT;
	}

	@Override
	public int getBlockTint(BlockPos pos, ColorResolver resolver) {
		int x = Math.max(0, Math.min(SIZE - 1, pos.getX() - x0));
		int z = Math.max(0, Math.min(SIZE - 1, pos.getZ() - z0));
		for (int i = 0; i < RESOLVERS.length; i++) {
			if (RESOLVERS[i] == resolver) {
				return tints[i][z * SIZE + x];
			}
		}
		// A mod's own colour: the leaves' is the likeliest.
		return tints[1][z * SIZE + x];
	}

	@Override
	public LevelLightEngine getLightEngine() {
		return LevelLightEngine.EMPTY;
	}

	@Override
	public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
		return null;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		return isCut(pos.getX(), pos.getY(), pos.getZ()) ? AIR : whole(pos.getX(), pos.getY(), pos.getZ());
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		return getBlockState(pos).getFluidState();
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public int getMinY() {
		return y0;
	}
}
//?}
