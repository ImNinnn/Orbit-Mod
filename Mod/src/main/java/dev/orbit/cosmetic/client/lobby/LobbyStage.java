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
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.ParticlesRenderState;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import dev.orbit.cosmetic.client.mixin.ParticleEngineAccessor;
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
	/** The tags of the game's own registries (blocks, items...), read with them (see create). */
	private static @Nullable List<net.minecraft.core.Registry.PendingTags<?>> builtInTags;
	/** The last server's: kept, so nothing has to be read from the packs. */
	private static RegistryAccess.@Nullable Frozen lastRegistries;

	private @Nullable LobbyWorld world;

	private LobbyStage(ClientPacketListener connection, RegistryAccess access) {
		// (Not Peaceful: monsters could not be made there, and the lobby shows what was around.)
		//? if >=26.4 {
		/*super(connection, new ClientLevelData(Difficulty.NORMAL, false, false), Level.OVERWORLD, type(access), 2, 2, Minecraft.getInstance().levelExtractor, 63);
		*///?} else if >=26.2 {
		super(connection, new ClientLevelData(Difficulty.NORMAL, false, false), Level.OVERWORLD, type(access), 2, 2, Minecraft.getInstance().levelExtractor, false, 0, 63);
		//?} else
		/*super(connection, new ClientLevelData(Difficulty.NORMAL, false, false), Level.OVERWORLD, type(access), 2, 2, Minecraft.getInstance().levelRenderer, false, 0, 63);*/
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
			// Before any world was joined, blocks have no tags yet, and weather mods ask for them (sand for
			// sandstorms): given the ones a world would give them (a world joined later gives its own).
			List<net.minecraft.core.Registry.PendingTags<?>> tags = builtInTags;
			builtInTags = null;
			if (tags != null && Minecraft.getInstance().level == null
				&& !net.minecraft.world.level.block.Blocks.SAND.builtInRegistryHolder().is(net.minecraft.tags.BlockTags.SAND)) {
				tags.forEach(net.minecraft.core.Registry.PendingTags::apply);
			}
		}
		Minecraft minecraft = Minecraft.getInstance();
		CommonListenerCookie cookie = new CommonListenerCookie(new LevelLoadTracker(), minecraft.getGameProfile(), telemetry(minecraft),
			//? if >=26.4 {
			/*access, FeatureFlags.DEFAULT_FLAGS, null, null, null, Map.of(), null, Map.of(), ServerLinks.EMPTY, Map.of(), false, net.minecraft.commands.SuggestionBox.EMPTY);
			*///?} else {
			access, FeatureFlags.DEFAULT_FLAGS, null, null, null, Map.of(), null, Map.of(), ServerLinks.EMPTY, Map.of(), false);
			//?}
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
		// As a world's: with a datapack folder (none here), so the mod loader adds the mods' data (their tags) too.
		java.nio.file.Path folder = dev.orbit.cosmetic.client.OrbitClient.get().paths().lobbyWorld().resolveSibling("datapacks");
		PackRepository packs = ServerPacksSource.createPackRepository(folder, Minecraft.getInstance().directoryValidator());
		return CompletableFuture.supplyAsync(() -> {
			var resources = new WorldLoader.PackConfig(packs, WorldDataConfiguration.DEFAULT, false, true).createResourceManager().getSecond();
			try (resources) {
				LayeredRegistryAccess<RegistryLayer> layers = RegistryLayer.createRegistryAccess();
				var tags = TagLoader.loadTagsForExistingRegistries(resources, layers.getLayer(RegistryLayer.STATIC));
				builtInTags = tags;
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
		// As it was when the world was left: weather mods ask the world itself.
		setRainLevel(world == null ? 0 : world.rain);
		setThunderLevel(world == null ? 0 : world.thunder);
	}

	// ---------------------------------------------------------------- what weather mods ask

	@Override
	public int getHeight(net.minecraft.world.level.levelgen.Heightmap.Types type, int x, int z) {
		LobbyWorld in = world;
		if (in == null) {
			return getMinY();
		}
		// Where rain lands as the scene is shown (through what was left out for the players).
		int landing = in.landing(x, z);
		return landing == Integer.MIN_VALUE ? in.y0 : landing + 1;
	}

	@Override
	public boolean isLoaded(BlockPos pos) {
		LobbyWorld in = world;
		return in != null && in.contains(pos.getX(), in.y0, pos.getZ());
	}

	@Override
	public Holder<net.minecraft.world.level.biome.Biome> getBiome(BlockPos pos) {
		LobbyWorld in = world;
		String id = in == null ? null : in.biome(pos.getX(), pos.getZ());
		var parsed = id == null ? null : net.minecraft.resources.Identifier.tryParse(id);
		if (parsed != null) {
			var found = registryAccess().lookupOrThrow(Registries.BIOME).get(net.minecraft.resources.ResourceKey.create(Registries.BIOME, parsed));
			if (found.isPresent()) {
				return found.get();
			}
		}
		return super.getBiome(pos);
	}

	// ---------------------------------------------------------------- Particle Rain

	/**
	 * Particle Rain (when installed) makes its weather here as it does in a world: its spawner is run on this world,
	 * with the game's world, particle engine and camera entity standing in for this one's while it runs (it asks the
	 * game for them). Off for good after its first failure (another version of it).
	 */
	private static boolean modWeatherFailed;
	/** Errors so far: one may come from a moment the mod was not ready, so it is tried again (a while later) a few times. */
	private static int modWeatherErrors;
	private static long modWeatherRetryAt;
	private static final int MOD_WEATHER_TRIES = 3;
	private static boolean modWeather;
	/** Nobody: what the game's camera follows while Particle Rain runs here (it asks how fast it moves). */
	private net.minecraft.world.entity.@Nullable Entity watcher;
	/** While Particle Rain runs here: who the game's camera follows then (see LobbyMinecraftMixin). */
	private static net.minecraft.world.entity.@Nullable Entity camera;

	/** Whether Particle Rain makes the weather here (then the scene draws none of its own). */
	static boolean modWeather() {
		return modWeather;
	}

	public static net.minecraft.world.entity.@Nullable Entity cameraStandIn() {
		return camera;
	}

	private static final boolean PARTICLE_RAIN = dev.orbit.cosmetic.client.platform.OrbitPlatform.isModLoaded("particlerain");

	/** Runs something with the game's world, particle engine, camera entity and camera standing in for this world's. */
	private void asTheGame(Runnable run) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null) {
			return;
		}
		if (watcher == null) {
			//? if >=26.2 {
			watcher = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityTypes.MARKER, this);
			//?} else
			/*watcher = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, this);*/
		}
		LobbyWorld in = world;
		if (in != null) {
			watcher.setPos(in.feetX, in.feetY + 1.6, in.feetZ);
		}
		ParticleEngine before = minecraft.particleEngine;
		var game = (dev.orbit.cosmetic.client.mixin.MinecraftParticlesAccessor) minecraft;
		// The game's camera too: Particle Rain's particles go away when they are far from it.
		//? if >=26.2 {
		var view = (dev.orbit.cosmetic.client.mixin.CameraPositionAccessor) minecraft.gameRenderer.mainCamera();
		//?} else
		/*var view = (dev.orbit.cosmetic.client.mixin.CameraPositionAccessor) minecraft.gameRenderer.getMainCamera();*/
		net.minecraft.world.phys.Vec3 viewBefore = view.orbit$position();
		try {
			minecraft.level = this;
			game.orbit$setParticleEngine(engine);
			camera = watcher;
			view.orbit$setPosition(watcher.position());
			run.run();
		} finally {
			minecraft.level = null;
			game.orbit$setParticleEngine(before);
			camera = null;
			view.orbit$setPosition(viewBefore);
		}
	}

	/**
	 * Whether Particle Rain can run: the game has finished loading (the mod reads its weather while resources load,
	 * which takes a while with many mods) and no earlier error asks to wait.
	 */
	private static boolean modWeatherReady() {
		//? if >=26.2 {
		boolean loading = Minecraft.getInstance().gui.overlay() != null;
		//?} else
		/*boolean loading = Minecraft.getInstance().getOverlay() != null;*/
		if (loading || System.currentTimeMillis() < modWeatherRetryAt) {
			return false;
		}
		try {
			var particles = Class.forName("pigcart.particlerain.ParticleLoader").getField("particles");
			return particles.get(null) != null;
		} catch (ReflectiveOperationException | LinkageError e) {
			// Another version of the mod: tried as it is.
			return true;
		}
	}

	private void modWeatherError(Throwable e) {
		modWeather = false;
		modWeatherErrors++;
		if (modWeatherErrors >= MOD_WEATHER_TRIES) {
			modWeatherFailed = true;
			log("Particle Rain's weather is not shown", e);
		} else {
			modWeatherRetryAt = System.currentTimeMillis() + 10_000;
			OrbitClient.LOGGER.info("Lobby: Particle Rain's weather failed, tried again in 10 seconds ({})", e.toString());
		}
	}

	private void tickModWeather() {
		LobbyWorld in = world;
		if (!PARTICLE_RAIN || modWeatherFailed || in == null || !modWeatherReady()) {
			modWeather = false;
			return;
		}
		try {
			Class<?> spawner = Class.forName("pigcart.particlerain.ParticleSpawner");
			Class<?> wind = Class.forName("pigcart.particlerain.WindManager");
			var tick = spawner.getMethod("tick", ClientLevel.class, net.minecraft.world.phys.Vec3.class);
			var windTick = wind.getMethod("tick", ClientLevel.class);
			net.minecraft.world.phys.Vec3 eyes = new net.minecraft.world.phys.Vec3(in.feetX, in.feetY + 1.6, in.feetZ);
			RuntimeException[] failed = new RuntimeException[1];
			asTheGame(() -> {
				try {
					tick.invoke(null, this, eyes);
					windTick.invoke(null, this);
				} catch (ReflectiveOperationException e) {
					failed[0] = new IllegalStateException(e);
				}
			});
			if (failed[0] != null) {
				throw failed[0];
			}
			modWeather = true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			modWeatherError(e);
		}
	}

	/** The blocks given a tick of particles this tick, for Particle Rain (dust along sand, ripples on water...). */
	private final List<BlockPos.MutableBlockPos> modBlocks = new java.util.ArrayList<>();
	private final List<BlockState> modStates = new java.util.ArrayList<>();
	private java.lang.reflect.@Nullable Method blockFx;

	/** Particle Rain's particles of blocks, as the game's world gives it the blocks it ticks. */
	private void tickModBlocks() {
		if (modBlocks.isEmpty() || !modWeather) {
			modBlocks.clear();
			modStates.clear();
			return;
		}
		try {
			if (blockFx == null) {
				blockFx = Class.forName("pigcart.particlerain.ParticleSpawner").getMethod("tickBlockFX", BlockPos.MutableBlockPos.class, BlockState.class, RandomSource.class);
			}
			java.lang.reflect.Method fx = blockFx;
			RuntimeException[] failed = new RuntimeException[1];
			asTheGame(() -> {
				try {
					for (int i = 0; i < modBlocks.size(); i++) {
						fx.invoke(null, modBlocks.get(i), modStates.get(i), blockRandom);
					}
				} catch (ReflectiveOperationException e) {
					failed[0] = new IllegalStateException(e);
				}
			});
			if (failed[0] != null) {
				throw failed[0];
			}
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			modWeatherError(e);
		} finally {
			modBlocks.clear();
			modStates.clear();
		}
	}

	// ---------------------------------------------------------------- particles

	/** The particles here: the game's own engine, with the game's particle types, apart from the one of worlds. */
	private final ParticleEngine engine = new ParticleEngine(this, ((ParticleEngineAccessor) Minecraft.getInstance().particleEngine).orbit$resources());
	private final RandomSource blockRandom = RandomSource.create();
	private static final int SPREAD = 14;
	private static final int TRIES = 500;
	/** How far from the feet raindrops splash. */
	private static final int SPLASH = 16;

	/** A tick of the particles: blocks give off theirs (torches, portals, campfires), the air of the biome its own. */
	void tickParticles(List<BlockEntity> blockEntities) {
		LobbyWorld in = world;
		if (in != null) {
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int i = 0; i < TRIES; i++) {
				pos.set(in.feetX + blockRandom.nextInt(SPREAD * 2) - SPREAD, in.feetY + blockRandom.nextInt(SPREAD * 2) - SPREAD + 2, in.feetZ + blockRandom.nextInt(SPREAD * 2) - SPREAD);
				if (in.isCut(pos.getX(), pos.getY(), pos.getZ())) {
					continue;
				}
				BlockState state = getBlockState(pos);
				try {
					state.getBlock().animateTick(state, this, pos, blockRandom);
				} catch (RuntimeException e) {
					OrbitClient.LOGGER.debug("Lobby: {} gives off no particles", state, e);
				}
				if (modWeather) {
					modBlocks.add(new BlockPos.MutableBlockPos(pos.getX(), pos.getY(), pos.getZ()));
					modStates.add(state);
				}
				if (!state.isCollisionShapeFullBlock(this, pos)) {
					for (var particle : in.particles) {
						if (particle.canSpawn(blockRandom)) {
							addParticle(particle.particle(), pos.getX() + blockRandom.nextDouble(), pos.getY() + blockRandom.nextDouble(), pos.getZ() + blockRandom.nextDouble(), 0, 0, 0);
						}
					}
				}
			}
			// Raindrops splash on what they fall on. Particle Rain makes its own (and changes the game's splashes, which
			// fail before it is ready): none from here while it is installed and works.
			boolean splashes = !PARTICLE_RAIN || modWeatherFailed;
			for (int i = 0; i < (splashes ? Math.round(in.rain * in.rain * 24) : 0); i++) {
				int x = (int) Math.floor(in.feetX) + blockRandom.nextInt(SPLASH * 2 + 1) - SPLASH;
				int z = (int) Math.floor(in.feetZ) + blockRandom.nextInt(SPLASH * 2 + 1) - SPLASH;
				int landing = in.falls(x, z) == 1 ? in.landing(x, z) : Integer.MIN_VALUE;
				if (landing != Integer.MIN_VALUE) {
					pos.set(x, landing, z);
					BlockState state = getBlockState(pos);
					double height = state.getFluidState().isEmpty() ? state.getCollisionShape(this, pos).max(net.minecraft.core.Direction.Axis.Y) : state.getFluidState().getHeight(this, pos);
					addParticle(net.minecraft.core.particles.ParticleTypes.RAIN, x + blockRandom.nextDouble(), landing + Math.max(0, height) + 0.02, z + blockRandom.nextDouble(), 0, 0, 0);
				}
			}
			for (var each = blockEntities.iterator(); each.hasNext();) {
				BlockEntity entity = each.next();
				try {
					tick(entity);
				} catch (RuntimeException e) {
					OrbitClient.LOGGER.debug("Lobby: a block entity does not move", e);
					each.remove();
				}
			}
		}
		// The game's time goes on here too (weather mods spawn once a tick of it).
		getLevelData().setGameTime(getGameTime() + 1);
		tickModWeather();
		tickModBlocks();
		if (modWeather) {
			// Its particles make more of their own as they move, through the game's engine.
			asTheGame(engine::tick);
		} else {
			engine.tick();
		}
	}

	/** What a block entity does by itself (a campfire smokes, an enchanting table's book turns). */
	@SuppressWarnings("unchecked")
	private <T extends BlockEntity> void tick(T entity) {
		BlockState state = entity.getBlockState();
		if (state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block) {
			var ticker = (net.minecraft.world.level.block.entity.BlockEntityTicker<T>) block.getTicker(this, state, entity.getType());
			if (ticker != null) {
				ticker.tick(this, entity.getBlockPos(), state, entity);
			}
		}
	}

	ParticlesRenderState particles(net.minecraft.client.Camera camera, float partialTick) {
		// The groups keep their states: emptied first, or the last frames' particles stay in them.
		particleState.reset();
		//? if >=26.3 {
		if (modWeather) {
			// Its particles ask the game's camera how it moves as they are drawn.
			asTheGame(() -> engine.extract(particleState, EVERYTHING, camera, partialTick));
		} else {
			engine.extract(particleState, EVERYTHING, camera, partialTick);
		}
		//?} else {
		/*// Before 26.3 the game draws its particles apart from the picture they are in: drawn as shapes of it here.
		LobbyParticles quads = new LobbyParticles();
		for (var group : ((ParticleEngineAccessor) engine).orbit$particles().values()) {
			for (Object particle : ((dev.orbit.cosmetic.client.mixin.ParticleGroupAccessor) group).orbit$all()) {
				if (particle instanceof net.minecraft.client.particle.SingleQuadParticle quad) {
					if (modWeather) {
						asTheGame(() -> quad.extract(quads, camera, partialTick));
					} else {
						quad.extract(quads, camera, partialTick);
					}
				}
			}
		}
		particleState.add(quads);
		*///?}
		return particleState;
	}

	private final ParticlesRenderState particleState = new ParticlesRenderState();

	/** Sees everything: what is off the screen is cheap. */
	private static final Frustum EVERYTHING = new Frustum(new org.joml.Matrix4f(), new org.joml.Matrix4f()) {
		@Override
		public boolean pointInFrustum(double x, double y, double z) {
			return true;
		}

		@Override
		public boolean isVisible(net.minecraft.world.phys.AABB box) {
			return true;
		}
	};

	@Override
	public void addParticle(ParticleOptions particle, double x, double y, double z, double xd, double yd, double zd) {
		addParticle(particle, false, false, x, y, z, xd, yd, zd);
	}

	@Override
	public void addParticle(ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow, double x, double y, double z, double xd, double yd, double zd) {
		ParticleStatus shown = Minecraft.getInstance().options.particles().get();
		boolean always = overrideLimiter || particle.getType().getOverrideLimiter();
		if (always || shown == ParticleStatus.ALL || shown == ParticleStatus.DECREASED && blockRandom.nextInt(3) != 0) {
			engine.createParticle(particle, x, y, z, xd, yd, zd);
		}
	}

	@Override
	public void addAlwaysVisibleParticle(ParticleOptions particle, double x, double y, double z, double xd, double yd, double zd) {
		addParticle(particle, true, true, x, y, z, xd, yd, zd);
	}

	@Override
	public void addAlwaysVisibleParticle(ParticleOptions particle, boolean overrideLimiter, double x, double y, double z, double xd, double yd, double zd) {
		addParticle(particle, true, true, x, y, z, xd, yd, zd);
	}

	// The blocks that give off particles also make sounds (portals, campfires): the menu stays quiet.
	@Override
	public void playLocalSound(double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch, boolean distanceDelay) {
	}

	@Override
	public void playLocalSound(net.minecraft.world.entity.Entity entity, SoundEvent sound, SoundSource source, float volume, float pitch) {
	}

	@Override
	public void playSeededSound(net.minecraft.world.entity.@Nullable Entity except, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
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
		//? if >=26.4 {
		/*private boolean floating;

		@Override
		public boolean isInWater() {
			return floating || super.isInWater();
		}

		@Override
		public boolean isUnderWater() {
			return floating || super.isUnderWater();
		}

		@Override
		public boolean isEyeInFluid(net.minecraft.tags.TagKey<net.minecraft.world.level.material.Fluid> type) {
			return floating && type == net.minecraft.tags.FluidTags.WATER || super.isEyeInFluid(type);
		}
		*///?}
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

		void act(boolean sneaking, boolean inAir, boolean floating) {
			// Floating: as someone keeping still under water does in the game, sinking slowly (model packs animate
			// that: swimming down).
			//? if >=26.4 {
			/*// (Since 26.4 the water an entity is in is worked out apart: the queries below answer for it.)
			this.floating = floating;
			*///?} else {
			wasTouchingWater = floating;
			wasEyeInWater = floating;
			//?}
			setShiftKeyDown(sneaking);
			setPose(sneaking ? net.minecraft.world.entity.Pose.CROUCHING : net.minecraft.world.entity.Pose.STANDING);
			setOnGround(!inAir && !floating);
			setDeltaMovement(0, floating ? -0.02 : 0, 0);
			if (floating) {
				yo = yOld = getY() + 0.02;
			}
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
