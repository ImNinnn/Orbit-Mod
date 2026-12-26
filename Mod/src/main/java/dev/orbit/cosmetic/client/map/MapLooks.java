package dev.orbit.cosmetic.client.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitImage;
import dev.orbit.cosmetic.common.map.BlockLook;
import dev.orbit.cosmetic.common.map.BlockTops;
import dev.orbit.cosmetic.common.map.MapPainter;
import dev.orbit.cosmetic.common.map.MapPalette;
import dev.orbit.cosmetic.common.map.MapScan;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import org.jspecify.annotations.Nullable;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/** What the game's blocks and biomes are to the map: their kinds, colours and pictures. Any thread. */
final class MapLooks implements MapPainter.Looks, MapScan.Kinds {
	static final MapLooks INSTANCE = new MapLooks();
	private static final byte UNKNOWN = -1;

	/** (States are compared by identity, as each is one object.) */
	private final Map<BlockState, Character> numbers = new ConcurrentHashMap<>();
	private volatile byte[] kinds = new byte[0];
	private final Map<Character, BlockLook> looks = new ConcurrentHashMap<>();
	private final Map<Character, Biome> biomes = new ConcurrentHashMap<>();
	private volatile BlockTops tops = new BlockTops(new Packs());

	private MapLooks() {
	}

	/** Other resource packs: blocks may look different. */
	void forgetPictures() {
		tops = new BlockTops(new Packs());
		looks.clear();
	}

	/** Another world: a biome of the same name may have other colours. */
	void forgetBiomes() {
		biomes.clear();
	}

	// ---------------------------------------------------------------- block states and their names

	char number(BlockState state) {
		Character known = numbers.get(state);
		if (known != null) {
			return known;
		}
		char number = MapPalette.STATES.of(name(state));
		numbers.put(state, number);
		return number;
	}

	private static String name(BlockState state) {
		String block = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
		Map<String, String> properties = new TreeMap<>();
		for (Property<?> property : state.getProperties()) {
			// (What says nothing about the look of leaves.)
			if (!property.getName().equals("distance") && !property.getName().equals("persistent")) {
				properties.put(property.getName(), value(state, property));
			}
		}
		if (properties.isEmpty()) {
			return block;
		}
		StringBuilder text = new StringBuilder(block).append('[');
		properties.forEach((name, value) -> text.append(text.charAt(text.length() - 1) == '[' ? "" : ",").append(name).append('=').append(value));
		return text.append(']').toString();
	}

	private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
		return property.getName(state.getValue(property));
	}

	/** Blocks renamed between the versions Orbit is for: a map may come from a member on another one, or an older world. */
	private static final String[][] RENAMED = {{"minecraft:grass", "minecraft:short_grass"}, {"minecraft:chain", "minecraft:iron_chain"}};

	/** A name as this version has it. */
	private static String present(String name) {
		String block = MapPalette.block(name);
		for (String[] pair : RENAMED) {
			int was = pair[0].equals(block) ? 0 : pair[1].equals(block) ? 1 : -1;
			Identifier id = was < 0 ? null : Identifier.tryParse(block);
			if (id != null && !BuiltInRegistries.BLOCK.containsKey(id)) {
				return pair[1 - was] + name.substring(block.length());
			}
		}
		return name;
	}

	/** The state of a name, as far as this game knows it; null for a block it does not have. */
	private static @Nullable BlockState state(String name) {
		Identifier id = Identifier.tryParse(MapPalette.block(name));
		if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) {
			return null;
		}
		Block block = BuiltInRegistries.BLOCK.getValue(id);
		BlockState state = block.defaultBlockState();
		for (Map.Entry<String, String> entry : MapPalette.properties(name).entrySet()) {
			Property<?> property = block.getStateDefinition().getProperty(entry.getKey());
			if (property != null) {
				state = with(state, property, entry.getValue());
			}
		}
		return state;
	}

	private static <T extends Comparable<T>> BlockState with(BlockState state, Property<T> property, String value) {
		return property.getValue(value).map(found -> state.setValue(property, found)).orElse(state);
	}

	// ---------------------------------------------------------------- kinds

	@Override
	public byte kind(char number) {
		byte[] known = kinds;
		if (number < known.length && known[number] != UNKNOWN) {
			return known[number];
		}
		byte kind = find(number);
		synchronized (this) {
			if (number >= kinds.length) {
				byte[] more = Arrays.copyOf(kinds, Math.max(number + 256, kinds.length * 2));
				Arrays.fill(more, kinds.length, more.length, UNKNOWN);
				kinds = more;
			}
			kinds[number] = kind;
		}
		return kind;
	}

	@Override
	public boolean inWater(char number) {
		BlockState state = number == 0 ? null : state(present(MapPalette.STATES.name(number)));
		return state != null && state.hasProperty(BlockStateProperties.WATERLOGGED) && !state.is(BlockTags.LEAVES) && mapColor(state) != 0;
	}

	private static byte find(char number) {
		BlockState state = number == 0 ? null : state(present(MapPalette.STATES.name(number)));
		if (state == null) {
			// Nothing, or a block of a mod that is gone.
			return number == 0 ? MapScan.AIR : MapScan.SOLID;
		}
		if (state.isAir() || state.is(Blocks.BARRIER) || state.is(Blocks.LIGHT) || state.is(Blocks.STRUCTURE_VOID)) {
			return MapScan.AIR;
		}
		FluidState fluid = state.getFluidState();
		if (fluid.is(FluidTags.WATER)) {
			return MapScan.WATER;
		}
		if (!fluid.isEmpty()) {
			return MapScan.SOLID;
		}
		if (state.is(Blocks.LILY_PAD) || mapColor(state) == 0) {
			return MapScan.OVER;
		}
		try {
			if (state.is(BlockTags.LEAVES)) {
				return MapScan.SOLID;
			}
			// The ground shows beside a fence, a dripstone or a lantern, and through glass and ice.
			return state.canOcclude() && state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs().stream()
				.anyMatch(box -> box.minX <= 0 && box.minZ <= 0 && box.maxX >= 1 && box.maxZ >= 1) ? MapScan.SOLID : MapScan.OVER;
		} catch (RuntimeException e) {
			// A mod's block that asks the world for its shape.
			return MapScan.SOLID;
		}
	}

	private static int mapColor(BlockState state) {
		try {
			return state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
		} catch (RuntimeException e) {
			return 0x707070;
		}
	}

	// ---------------------------------------------------------------- looks

	@Override
	public BlockLook look(char number) {
		BlockLook known = looks.get(number);
		if (known != null) {
			return known;
		}
		BlockLook made = make(present(MapPalette.STATES.name(number)));
		looks.put(number, made);
		return made;
	}

	private BlockLook make(String name) {
		String block = MapPalette.block(name);
		BlockState state = state(name);
		int mapColor = state == null ? 0x707070 : mapColor(state);
		BlockTops.Top top = null;
		try {
			if (block.equals("minecraft:water") || block.equals("minecraft:lava")) {
				boolean water = block.equals("minecraft:water");
				int[] pixels;
				synchronized (this) {
					pixels = tops.flat(water ? "minecraft:block/water_still" : "minecraft:block/lava_still");
				}
				if (pixels != null) {
					byte[] tints = new byte[pixels.length];
					Arrays.fill(tints, (byte) (water ? 1 : 0));
					top = new BlockTops.Top(pixels, tints, false);
				}
			} else if (!block.endsWith("_bed")) {
				// (Beds have no model to look at, only the planks they break into: the maps' colour is closer.)
				synchronized (this) {
					top = tops.look(block, MapPalette.properties(name));
				}
			}
		} catch (RuntimeException e) {
			OrbitClient.LOGGER.debug("Map: no picture of {}", name, e);
		}
		return new BlockLook(mapColor, top, tint(block), fixedTint(block, name), state == null);
	}

	/** Where a block's tinted parts take their colour: as Minecraft's own list has it. */
	private static BlockLook.Tint tint(String block) {
		String path = block.substring(block.indexOf(':') + 1);
		switch (path) {
			case "water", "water_cauldron":
				return BlockLook.Tint.WATER;
			case "leaf_litter":
				return BlockLook.Tint.DRY_FOLIAGE;
			case "spruce_leaves", "birch_leaves", "lily_pad", "redstone_wire", "melon_stem", "pumpkin_stem", "attached_melon_stem", "attached_pumpkin_stem":
				return BlockLook.Tint.FIXED;
			default:
				return path.contains("leaves") || path.contains("vine") ? BlockLook.Tint.FOLIAGE : BlockLook.Tint.GRASS;
		}
	}

	private static int fixedTint(String block, String name) {
		switch (block.substring(block.indexOf(':') + 1)) {
			case "spruce_leaves":
				return 0x619961;
			case "birch_leaves":
				return 0x80A755;
			case "lily_pad":
				return 0x208030;
			case "redstone_wire":
				return "0".equals(MapPalette.properties(name).get("power")) ? 0x4B0000 : 0xC80000;
			default:
				return 0xE0C71C;
		}
	}

	@Override
	public int biomeTint(char number, BlockLook.Tint tint, int x, int z) {
		Biome biome = biomes.get(number);
		if (biome == null) {
			biome = biome(MapPalette.BIOMES.name(number));
			if (biome != null) {
				biomes.put(number, biome);
			}
		}
		if (biome == null) {
			return tint == BlockLook.Tint.WATER ? 0x3F76E4 : tint == BlockLook.Tint.GRASS ? 0x91BD59 : tint == BlockLook.Tint.DRY_FOLIAGE ? 0xA37546 : 0x77AB2F;
		}
		return 0xFFFFFF & switch (tint) {
			case WATER -> biome.getWaterColor();
			case GRASS -> biome.getGrassColor(x, z);
			//? if >=1.21.5 {
			case DRY_FOLIAGE -> biome.getDryFoliageColor();
			//?}
			default -> biome.getFoliageColor();
		};
	}

	private static @Nullable Biome biome(String name) {
		var level = Minecraft.getInstance().level;
		Identifier id = name.isEmpty() ? null : Identifier.tryParse(name);
		if (level == null || id == null) {
			return null;
		}
		//? if >=1.21.2 {
		return level.registryAccess().lookupOrThrow(Registries.BIOME).getValue(id);
		//?} else
		/*return level.registryAccess().registryOrThrow(Registries.BIOME).get(id);*/
	}

	// ---------------------------------------------------------------- the resource packs

	/** The files of the packs in use, the topmost first. */
	private static final class Packs implements BlockTops.Source {
		private static @Nullable Identifier id(String file, String before, String after) {
			int colon = file.indexOf(':');
			return Identifier.tryParse(file.substring(0, colon + 1) + before + file.substring(colon + 1) + after);
		}

		@Override
		public @Nullable JsonObject json(String file) {
			Identifier id = id(file, "", "");
			var resource = id == null ? null : Minecraft.getInstance().getResourceManager().getResource(id).orElse(null);
			if (resource == null) {
				return null;
			}
			try (var in = new InputStreamReader(resource.open(), StandardCharsets.UTF_8)) {
				return JsonParser.parseReader(in).getAsJsonObject();
			} catch (java.io.IOException | RuntimeException e) {
				return null;
			}
		}

		@Override
		public BlockTops.@Nullable Picture texture(String texture) {
			Identifier id = id(texture, "textures/", ".png");
			var resource = id == null ? null : Minecraft.getInstance().getResourceManager().getResource(id).orElse(null);
			if (resource == null) {
				return null;
			}
			try (var in = resource.open(); OrbitImage image = OrbitImage.read(in)) {
				int[] pixels = new int[image.width() * image.height()];
				for (int i = 0; i < pixels.length; i++) {
					pixels[i] = image.pixel(i % image.width(), i / image.width());
				}
				return new BlockTops.Picture(image.width(), image.height(), pixels);
			} catch (java.io.IOException | RuntimeException e) {
				return null;
			}
		}
	}
}
