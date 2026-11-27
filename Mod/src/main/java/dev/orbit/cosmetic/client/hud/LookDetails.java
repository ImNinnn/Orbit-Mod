package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.mixin.AbstractHorseAccessor;
import dev.orbit.cosmetic.client.mixin.BrewingDataAccessor;
import dev.orbit.cosmetic.client.mixin.FurnaceDataAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * More about what the "looking at" component shows: an entity's armour; what a container holds (a chest, a shulker
 * box, a hopper, a chest minecart, a donkey's chest...); how far a furnace or brewing stand is (and crops, a composter,
 * a beehive); an entity's stats (a horse's speed and jump, armour points) and a block's (redstone power, a repeater's
 * delay, a note block's note).
 *
 * <p>In singleplayer, and in a world the player hosts, contents and progress are read from the world as they are
 * (on its own thread, a few times a second). On a server the game is not told what a container holds until it is
 * opened: what it held when the player last opened it is shown, marked "last seen".
 */
final class LookDetails {
	static final int ARMOR = 1;
	static final int CONTENTS = 2;
	static final int PROGRESS = 4;
	static final int STATS = 8;
	static final int ALL = ARMOR | CONTENTS | PROGRESS | STATS;
	/** Contents shown at most (six rows of nine, a double chest). */
	static final int MAX_SLOTS = 54;

	/** A progress bar: what it is, how far (0 to 1), its colour. */
	record Bar(Component label, float progress, int color) {
	}

	/** What there is to show beyond the name; {@code seenAt} is when contents were last seen (0: live). */
	record Extras(List<ItemStack> armor, @Nullable List<ItemStack> contents, long seenAt, List<Bar> bars, List<Component> stats) {
		static final Extras NONE = new Extras(List.of(), null, 0, List.of(), List.of());

		boolean empty() {
			return armor.isEmpty() && contents == null && bars.isEmpty() && stats.isEmpty();
		}
	}

	/** A container read: its items, and its numbers (a furnace's, a brewing stand's) as its screen has them. */
	private record Snapshot(List<ItemStack> items, int @Nullable [] data, String kind, long at) {
	}

	/** Where something is: a block in a dimension, or an entity. */
	private record Place(ResourceKey<Level> dimension, @Nullable BlockPos pos, @Nullable UUID entity) {
	}

	/** Read from the world (singleplayer): by place, refreshed while looked at. */
	private static final Map<Place, Snapshot> LIVE = new ConcurrentHashMap<>();
	private static final Map<Place, Long> ASKED = new ConcurrentHashMap<>();
	/** Seen when the player opened them (servers). */
	private static final Map<Place, Snapshot> SEEN = new ConcurrentHashMap<>();
	/** The container screen open now and what it belongs to. */
	private static @Nullable Place opened;

	private LookDetails() {
	}

	// ---------------------------------------------------------------- what is looked at

	static Extras of(HitResult hit, int parts) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || parts == 0) {
			return Extras.NONE;
		}
		if (hit instanceof EntityHitResult entityHit) {
			return entity(minecraft, entityHit.getEntity(), parts);
		}
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
			return block(minecraft, blockHit.getBlockPos(), parts);
		}
		return Extras.NONE;
	}

	private static Extras entity(Minecraft minecraft, Entity entity, int parts) {
		List<ItemStack> armor = new ArrayList<>();
		List<Component> stats = new ArrayList<>();
		if (entity instanceof LivingEntity living && (parts & ARMOR) != 0) {
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
				ItemStack stack = living.getItemBySlot(slot);
				if (!stack.isEmpty()) {
					armor.add(stack);
				}
			}
		}
		if (entity instanceof LivingEntity living && (parts & STATS) != 0) {
			if (entity instanceof AbstractHorse) {
				// Movement speed in blocks per second (the game's speed unit is about 1/42 of one), and the jump's height.
				double speed = living.getAttributeValue(Attributes.MOVEMENT_SPEED) * 42.16;
				stats.add(Component.translatable("orbit_cosmetic.hud.look.speed", String.format(Locale.ROOT, "%.1f", speed)));
				double jump = living.getAttributeValue(Attributes.JUMP_STRENGTH);
				double height = -0.1817584952 * jump * jump * jump + 3.689713992 * jump * jump + 2.128599134 * jump - 0.343930367;
				stats.add(Component.translatable("orbit_cosmetic.hud.look.jump", String.format(Locale.ROOT, "%.1f", height)));
			}
			if (entity instanceof Llama llama) {
				stats.add(Component.translatable("orbit_cosmetic.hud.look.strength", llama.getStrength()));
			}
			if (living.getArmorValue() > 0) {
				stats.add(Component.translatable("orbit_cosmetic.hud.look.armor", living.getArmorValue()));
			}
		}
		List<ItemStack> contents = null;
		long seenAt = 0;
		if ((parts & CONTENTS) != 0 && hasInventory(entity)) {
			Place place = new Place(entity.level().dimension(), null, entity.getUUID());
			Snapshot snapshot = live(minecraft, place);
			if (snapshot == null) {
				snapshot = SEEN.get(place);
				seenAt = snapshot == null ? 0 : snapshot.at();
			}
			contents = snapshot == null ? null : snapshot.items();
		}
		return new Extras(armor, contents, seenAt, List.of(), stats);
	}

	/** Entities that carry items one can look into: chest minecarts and boats, hoppers on rails, chested donkeys. */
	private static boolean hasInventory(Entity entity) {
		if (entity instanceof net.minecraft.world.entity.vehicle.ContainerEntity) {
			return true;
		}
		return entity instanceof net.minecraft.world.entity.animal.equine.AbstractChestedHorse chested && chested.hasChest();
	}

	private static Extras block(Minecraft minecraft, BlockPos pos, int parts) {
		Level level = minecraft.level;
		BlockState state = level.getBlockState(pos);
		List<Bar> bars = new ArrayList<>();
		List<Component> stats = new ArrayList<>();
		List<ItemStack> contents = null;
		long seenAt = 0;
		BlockEntity blockEntity = level.getBlockEntity(pos);
		boolean container = blockEntity instanceof Container;
		Place place = new Place(level.dimension(), pos.immutable(), null);
		Snapshot snapshot = null;
		if (container && (parts & (CONTENTS | PROGRESS)) != 0) {
			snapshot = live(minecraft, place);
			if (snapshot == null) {
				snapshot = SEEN.get(place);
				seenAt = snapshot == null ? 0 : snapshot.at();
			}
		}
		if ((parts & CONTENTS) != 0 && container && snapshot != null) {
			contents = snapshot.items();
		}
		if ((parts & PROGRESS) != 0) {
			progress(state, snapshot, bars, stats);
		}
		if ((parts & STATS) != 0) {
			stats(level, pos, state, stats);
		}
		return new Extras(List.of(), contents, seenAt, bars, stats);
	}

	/** A furnace's cooking and fuel, a brewing stand's brewing and fuel, and what a block's own state shows. */
	private static void progress(BlockState state, @Nullable Snapshot snapshot, List<Bar> bars, List<Component> stats) {
		if (snapshot != null && snapshot.data() != null) {
			int[] data = snapshot.data();
			if (snapshot.kind().equals("furnace")) {
				// Lit time, its fuel's length, cooking progress, cooking length.
				bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.cooking"), data[3] <= 0 ? 0 : data[2] / (float) data[3], 0xFFFFFFFF));
				bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.fuel"), data[1] <= 0 ? 0 : data[0] / (float) data[1], 0xFFFFA040));
			} else if (snapshot.kind().equals("brewing")) {
				// Brew time (400 counting down while brewing), fuel (0 to 20).
				bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.brewing"), data[0] <= 0 ? 0 : 1 - data[0] / 400F, 0xFFC882FF));
				bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.fuel"), data[1] / 20F, 0xFFFFA040));
			}
		}
		if (state.hasProperty(BlockStateProperties.LIT)) {
			stats.add(Component.translatable(state.getValue(BlockStateProperties.LIT) ? "orbit_cosmetic.hud.look.lit" : "orbit_cosmetic.hud.look.unlit"));
		}
		// Growth (crops, stems, berries...), compost, honey: from the block's state.
		IntegerProperty age = intProperty(state, "age");
		if (age != null) {
			bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.growth"), fraction(state, age), 0xFF7CE38B));
		}
		if (state.hasProperty(BlockStateProperties.LEVEL_COMPOSTER)) {
			bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.compost"), state.getValue(BlockStateProperties.LEVEL_COMPOSTER) / 8F, 0xFF9C7A4A));
		}
		if (state.hasProperty(BlockStateProperties.LEVEL_HONEY)) {
			bars.add(new Bar(Component.translatable("orbit_cosmetic.hud.look.honey"), state.getValue(BlockStateProperties.LEVEL_HONEY) / 5F, 0xFFFFC23D));
		}
	}

	/** Redstone: the power a block gives or gets, a repeater's delay, a comparator's mode, a note block's note. */
	private static void stats(Level level, BlockPos pos, BlockState state, List<Component> stats) {
		if (state.hasProperty(BlockStateProperties.POWER)) {
			stats.add(Component.translatable("orbit_cosmetic.hud.look.power", state.getValue(BlockStateProperties.POWER)));
		} else if (state.isSignalSource()) {
			int power = 0;
			for (Direction direction : Direction.values()) {
				power = Math.max(power, state.getSignal(level, pos, direction));
			}
			stats.add(Component.translatable("orbit_cosmetic.hud.look.power", power));
		} else {
			int received = level.getBestNeighborSignal(pos);
			if (received > 0) {
				stats.add(Component.translatable("orbit_cosmetic.hud.look.receiving", received));
			}
		}
		if (state.hasProperty(BlockStateProperties.DELAY)) {
			stats.add(Component.translatable("orbit_cosmetic.hud.look.delay", state.getValue(BlockStateProperties.DELAY)));
		}
		if (state.hasProperty(BlockStateProperties.MODE_COMPARATOR)) {
			stats.add(Component.translatable("orbit_cosmetic.hud.look.comparator." + state.getValue(BlockStateProperties.MODE_COMPARATOR).getSerializedName()));
		}
		if (state.hasProperty(BlockStateProperties.NOTE)) {
			stats.add(Component.translatable("orbit_cosmetic.hud.look.note", state.getValue(BlockStateProperties.NOTE)));
		}
	}

	private static @Nullable IntegerProperty intProperty(BlockState state, String name) {
		for (Property<?> property : state.getProperties()) {
			if (property instanceof IntegerProperty integer && property.getName().equals(name)) {
				return integer;
			}
		}
		return null;
	}

	private static float fraction(BlockState state, IntegerProperty property) {
		int max = 0;
		int min = Integer.MAX_VALUE;
		for (int value : property.getPossibleValues()) {
			max = Math.max(max, value);
			min = Math.min(min, value);
		}
		return max == min ? 1 : (state.getValue(property) - min) / (float) (max - min);
	}

	// ---------------------------------------------------------------- read from the world (singleplayer)

	/** What the world holds there now (singleplayer, or a hosted world): read on the world's thread, a few times a second. */
	private static @Nullable Snapshot live(Minecraft minecraft, Place place) {
		var server = minecraft.getSingleplayerServer();
		if (server == null) {
			return null;
		}
		long now = System.currentTimeMillis();
		Long asked = ASKED.get(place);
		if (asked == null || now - asked > 250) {
			ASKED.put(place, now);
			server.execute(() -> {
				var level = server.getLevel(place.dimension());
				Snapshot read = level == null ? null : place.pos() != null ? readBlock(level.getBlockEntity(place.pos())) : readEntity(level.getEntity(place.entity()));
				if (read != null) {
					LIVE.put(place, read);
				} else {
					LIVE.remove(place);
				}
			});
		}
		Snapshot known = LIVE.get(place);
		return known != null && now - known.at() < 2000 ? known : null;
	}

	private static @Nullable Snapshot readBlock(@Nullable BlockEntity blockEntity) {
		if (!(blockEntity instanceof Container container)) {
			return null;
		}
		int[] data = null;
		String kind = "container";
		if (blockEntity instanceof AbstractFurnaceBlockEntity furnace) {
			data = values(((FurnaceDataAccessor) furnace).orbit$data(), 4);
			kind = "furnace";
		} else if (blockEntity instanceof BrewingStandBlockEntity brewing) {
			data = values(((BrewingDataAccessor) brewing).orbit$data(), 2);
			kind = "brewing";
		}
		return new Snapshot(items(container), data, kind, System.currentTimeMillis());
	}

	private static @Nullable Snapshot readEntity(@Nullable Entity entity) {
		Container container = entity instanceof net.minecraft.world.entity.vehicle.ContainerEntity holder ? holder
			: entity instanceof AbstractHorse horse ? ((AbstractHorseAccessor) horse).orbit$inventory() : null;
		if (container == null) {
			return null;
		}
		List<ItemStack> items = items(container);
		if (entity instanceof AbstractHorse && items.size() > 1) {
			// A horse's inventory starts with its saddle: the chest is the rest.
			items = items.subList(1, items.size());
		}
		return new Snapshot(items, null, "container", System.currentTimeMillis());
	}

	private static List<ItemStack> items(Container container) {
		List<ItemStack> items = new ArrayList<>();
		for (int slot = 0; slot < Math.min(container.getContainerSize(), MAX_SLOTS); slot++) {
			items.add(container.getItem(slot).copy());
		}
		return items;
	}

	private static int[] values(ContainerData data, int count) {
		int[] out = new int[count];
		for (int i = 0; i < count && i < data.getCount(); i++) {
			out[i] = data.get(i);
		}
		return out;
	}

	// ---------------------------------------------------------------- seen when opened (servers)

	/** A container screen opened: it belongs to what the player was looking at. */
	static void screenOpened(net.minecraft.client.gui.screens.@Nullable Screen screen) {
		Minecraft minecraft = Minecraft.getInstance();
		opened = null;
		if (!(screen instanceof AbstractContainerScreen<?>) || minecraft.level == null || minecraft.player == null) {
			return;
		}
		HitResult hit = minecraft.hitResult;
		if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
			opened = new Place(minecraft.level.dimension(), block.getBlockPos().immutable(), null);
		} else if (hit instanceof EntityHitResult entity) {
			opened = new Place(minecraft.level.dimension(), null, entity.getEntity().getUUID());
		}
	}

	/** While a container screen is open: what it holds now is what was last seen there. */
	static void screenDrawn(net.minecraft.client.gui.screens.Screen screen) {
		Minecraft minecraft = Minecraft.getInstance();
		Place place = opened;
		if (place == null || !(screen instanceof AbstractContainerScreen<?> containerScreen) || minecraft.player == null) {
			return;
		}
		var menu = containerScreen.getMenu();
		List<ItemStack> items = new ArrayList<>();
		for (Slot slot : menu.slots) {
			if (slot.container != minecraft.player.getInventory() && items.size() < MAX_SLOTS) {
				items.add(slot.getItem().copy());
			}
		}
		int[] data = null;
		String kind = "container";
		if (menu instanceof AbstractFurnaceMenu furnace) {
			// As fractions of the screen's arrow and flame (whole numbers of pixels before 1.21.2).
			//? if >=1.21.2 {
			float cooking = furnace.getBurnProgress();
			float lit = furnace.getLitProgress();
			//?} else {
			/*float cooking = furnace.getBurnProgress() / 24F;
			float lit = furnace.getLitProgress() / 13F;
			*///?}
			data = new int[] {Math.round(lit * 1000), 1000, Math.round(cooking * 1000), 1000};
			kind = "furnace";
		} else if (menu instanceof BrewingStandMenu brewing) {
			data = new int[] {brewing.getBrewingTicks(), brewing.getFuel()};
			kind = "brewing";
		}
		Snapshot snapshot = new Snapshot(List.copyOf(items), data, kind, System.currentTimeMillis());
		SEEN.put(place, snapshot);
		// A double chest is both its halves.
		if (place.pos() != null && menu instanceof ChestMenu && minecraft.level != null) {
			BlockState state = minecraft.level.getBlockState(place.pos());
			if (state.getBlock() instanceof ChestBlock && state.hasProperty(BlockStateProperties.CHEST_TYPE)
				&& state.getValue(BlockStateProperties.CHEST_TYPE) != net.minecraft.world.level.block.state.properties.ChestType.SINGLE) {
				SEEN.put(new Place(place.dimension(), place.pos().relative(ChestBlock.getConnectedDirection(state)), null), snapshot);
			}
		}
	}

	/** Leaving a world or server: what was seen there is forgotten. */
	static void forget() {
		SEEN.clear();
		LIVE.clear();
		ASKED.clear();
		opened = null;
	}
}
