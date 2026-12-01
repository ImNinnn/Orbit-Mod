package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import com.mojang.authlib.GameProfile;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.gfx.OrbitSkin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.CommonListenerCookie;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.LayeredRegistryAccess;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.RegistryDataLoader;
import net.minecraft.server.RegistryLayer;
import net.minecraft.server.ServerLinks;
import net.minecraft.server.WorldLoader;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.server.packs.repository.ServerPacksSource;
import net.minecraft.tags.TagLoader;
import net.minecraft.util.Util;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * A world that is none: in the menu no world is loaded, but player models (and the mods that animate them, EMF with its
 * packs) and block entities need one to be in. It holds nothing but the captured blocks, is never ticked, and the game
 * does not know of it.
 */
final class LobbyStage extends ClientLevel {
	private static @Nullable CompletableFuture<RegistryAccess.Frozen> registries;
	/** The last server's: kept, so nothing has to be read from the packs. */
	private static RegistryAccess.@Nullable Frozen lastRegistries;

	private @Nullable LobbyWorld world;

	private LobbyStage(ClientPacketListener connection, RegistryAccess access) {
		//? if >=26.2 {
		super(connection, new ClientLevelData(Difficulty.PEACEFUL, false, false), Level.OVERWORLD, type(access), 2, 2, Minecraft.getInstance().levelExtractor, false, 0, 63);
		//?} else
		/*super(connection, new ClientLevelData(Difficulty.PEACEFUL, false, false), Level.OVERWORLD, type(access), 2, 2, Minecraft.getInstance().levelRenderer, false, 0, 63);*/
	}

	private static Holder<net.minecraft.world.level.dimension.DimensionType> type(RegistryAccess access) {
		return access.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
	}

	static void remember(RegistryAccess.Frozen access) {
		lastRegistries = access;
	}

	/** Makes the stage when its data is there (asked for in the background the first time); null until then. */
	static @Nullable LobbyStage create() throws ReflectiveOperationException {
		RegistryAccess.Frozen access = lastRegistries;
		if (access == null) {
			if (registries == null) {
				registries = load();
			}
			if (!registries.isDone()) {
				return null;
			}
			access = registries.join();
		}
		Minecraft minecraft = Minecraft.getInstance();
		CommonListenerCookie cookie = new CommonListenerCookie(new LevelLoadTracker(), minecraft.getGameProfile(), telemetry(minecraft),
			access, FeatureFlags.DEFAULT_FLAGS, null, null, null, Map.of(), null, Map.of(), ServerLinks.EMPTY, Map.of(), false);
		return new LobbyStage(new ClientPacketListener(minecraft, new Connection(PacketFlow.CLIENTBOUND), cookie), access);
	}

	private static net.minecraft.client.telemetry.WorldSessionTelemetryManager telemetry(Minecraft minecraft) {
		// Never started, so it sends nothing.
		//? if >=26.2 {
		return minecraft.getTelemetryManager().createWorldSessionManager(false, null, null, UUID.randomUUID());
		//?} else
		/*return minecraft.getTelemetryManager().createWorldSessionManager(false, null, null);*/
	}

	/** The registries a world has (dimensions, biomes...), read from the game's and the mods' data as a new world would. */
	private static CompletableFuture<RegistryAccess.Frozen> load() {
		PackRepository packs = new PackRepository(new ServerPacksSource(Minecraft.getInstance().directoryValidator()));
		return CompletableFuture.supplyAsync(() -> {
			var resources = new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true).createResourceManager().getSecond();
			try (resources) {
				LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
				var tags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
				//? if >=26.3 {
				RegistryLayer layer = RegistryLayer.WORLD;
				var wanted = RegistryDataLoader.WORLD_REGISTRIES;
				//?} else {
				/*RegistryLayer layer = RegistryLayer.WORLDGEN;
				var wanted = RegistryDataLoader.WORLDGEN_REGISTRIES;
				*///?}
				List<HolderLookup.RegistryLookup<?>> context = TagLoader.buildUpdatedLookups(layers.getAccessForLoading(layer), tags);
				RegistryAccess.Frozen loaded = RegistryDataLoader.load(resources, context, wanted, Util.backgroundExecutor()).join();
				return layers.replaceFrom(layer, loaded).compositeAccess();
			}
		}, Util.ioPool());
	}

	void setWorld(@Nullable LobbyWorld world) {
		this.world = world;
	}

	@Override
	public BlockState getBlockState(BlockPos pos) {
		return world == null ? Blocks.AIR.defaultBlockState() : world.whole(pos.getX(), pos.getY(), pos.getZ());
	}

	@Override
	public FluidState getFluidState(BlockPos pos) {
		return getBlockState(pos).getFluidState();
	}

	@Override
	public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
		return null;
	}

	@Override
	public int getBrightness(LightLayer layer, BlockPos pos) {
		return 15;
	}

	/** Someone standing in the lobby. */
	static final class Actor extends RemotePlayer {
		private static int nextId = -70_000;
		private OrbitSkin skin;

		Actor(LobbyStage stage, GameProfile profile, OrbitSkin skin) {
			super(stage, profile);
			this.skin = skin;
			setId(--nextId);
			getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, (byte) 0x7F);
			setOnGround(true);
		}

		void setLook(OrbitSkin value) {
			skin = value;
		}

		/** Stands there, its body and head turned so (degrees). */
		void stand(double x, double y, double z, float body, float head, float pitch) {
			setPos(x, y, z);
			xo = xOld = x;
			yo = yOld = y;
			zo = zOld = z;
			setYRot(head);
			yRotO = head;
			setXRot(pitch);
			xRotO = pitch;
			yBodyRot = yBodyRotO = body;
			yHeadRot = yHeadRotO = head;
		}

		void act(boolean sneaking, boolean inAir) {
			setShiftKeyDown(sneaking);
			setPose(sneaking ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
			setOnGround(!inAir);
		}

		/** A tick passed: what moves by itself (breathing, packs' idle animations) goes on. */
		void pass() {
			tickCount++;
		}

		@Override
		protected @Nullable PlayerInfo getPlayerInfo() {
			return null;
		}

		@Override
		public PlayerSkin getSkin() {
			return skin == null ? super.getSkin() : skin.raw();
		}

		@Override
		public boolean isInvisibleTo(net.minecraft.world.entity.player.Player player) {
			return false; // there is no player to ask
		}

		@Override
		public boolean shouldShowName() {
			return false;
		}

		@Override
		public boolean isSpectator() {
			return false;
		}

		@Override
		public boolean isCreative() {
			return false;
		}
	}

	static void log(String what, Throwable e) {
		OrbitClient.LOGGER.warn("Lobby: {}", what, e);
	}
}
//?}
