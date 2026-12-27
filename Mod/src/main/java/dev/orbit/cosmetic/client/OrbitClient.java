package dev.orbit.cosmetic.client;

import net.minecraft.world.phys.Vec3;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.gfx.PlayerBody;
import dev.orbit.cosmetic.client.gfx.OrbitCanvas;
import dev.orbit.cosmetic.client.gfx.OrbitSkin;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.orbit.cosmetic.client.anim.Wearer;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.emote.EmoteController;
import dev.orbit.cosmetic.client.gui.EmoteWheelScreen;
import dev.orbit.cosmetic.client.gui.MenuPlayer;
import dev.orbit.cosmetic.client.gui.OrbitMenuScreen;
import dev.orbit.cosmetic.client.gui.TermsScreen;
import dev.orbit.cosmetic.client.library.CosmeticLibrary;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.client.library.FolderWatcher;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.library.OrbitState;
import dev.orbit.cosmetic.common.cloud.AssetCache;
import dev.orbit.cosmetic.client.net.BackendSync;
import dev.orbit.cosmetic.client.net.RemotePlayers;
import dev.orbit.cosmetic.client.render.CosmeticRegistry;
import dev.orbit.cosmetic.client.render.CosmeticRenderer;
import dev.orbit.cosmetic.client.render.RenderPiece;
import dev.orbit.cosmetic.client.render.ArmorLookup;
import dev.orbit.cosmetic.client.skin.CapeLibrary;
import dev.orbit.cosmetic.client.skin.OrbitSkins;
import dev.orbit.cosmetic.client.skin.SkinLibrary;
import dev.orbit.cosmetic.client.skin.SkinTextures;
import dev.orbit.cosmetic.common.anim.AnimationClock;
import dev.orbit.cosmetic.common.emote.BodyPose;
import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.protocol.AssetId;
import dev.orbit.cosmetic.common.protocol.EquippedCosmetic;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
//? if >=1.21.9
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import dev.orbit.cosmetic.client.render.SkinMasks;
import dev.orbit.cosmetic.client.render.ParticleRenderer;
import dev.orbit.cosmetic.client.render.BakedCosmetic;
import dev.orbit.cosmetic.client.anim.ParticleSystem;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.model.Bone;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The hub connecting the libraries, Orbit Cloud, emotes, animation and rendering. Started by the loader's entrypoint
 * (platform/OrbitFabric on Fabric).
 */
public final class OrbitClient {
	public static final String MOD_ID = "orbit_cosmetic";
	public static final Logger LOGGER = LoggerFactory.getLogger("Orbit");

	/**
	 * The Orbit icon and a 1-unit gap, placed before the name inside the nameplate background. Mods that draw
	 * their own icon beside the measured name text (such as Essential) therefore end up to the left of it.
	 */
	private static final Component NAMEPLATE_ICON = Component.literal("")
		//? if >=1.21.9 {
		.withStyle(style -> style.withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath(MOD_ID, "nameplate"))).withColor(ChatFormatting.WHITE));
		//?} else {
		/*.withStyle(style -> style.withFont(Identifier.fromNamespaceAndPath(MOD_ID, "nameplate")).withColor(ChatFormatting.WHITE));
		*///?}
	private static final long MENU_EPOCH = System.nanoTime();

	private static OrbitClient instance;

	private ClientConfig config;
	private OrbitPaths paths;
	private OrbitState state;
	/** Ticks in a world towards the next minute of time played. */
	private int playTicks;
	private CosmeticLibrary library;
	private EmoteLibrary emotes;
	private CosmeticRegistry registry;
	private final SkinMasks skinMasks = new SkinMasks();
	private final dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary screenshots = new dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary();
	private final dev.orbit.cosmetic.client.social.Social social = new dev.orbit.cosmetic.client.social.Social();
	private RemotePlayers remotes;
	private BackendSync backend;
	private AssetCache cache;
	private EmoteController emoteController;
	private OrbitSkins skins;
	private KeyMapping openMenu;
	private KeyMapping emoteWheel;
	private Wearer localWearer;
	private LocalCosmetic preview;
	private long clientTicks;
	/** Animation time; follows the level's game time smoothly (see AnimationClock). */
	private final AnimationClock clock = new AnimationClock();
	private ClientLevel clockLevel;
	/** Own cosmetics already announced as shared (or worn when the Orbit Cloud session started). */
	private Supplier<OrbitSkin> menuSkin;

	public static OrbitClient get() {
		return instance;
	}

	/** Starts Orbit, once, when the game starts. */
	public void start() {
		instance = this;
		OrbitLog.install();
		Minecraft minecraft = Minecraft.getInstance();
		paths = new OrbitPaths(minecraft.gameDirectory.toPath());
		try {
			paths.create();
		} catch (IOException e) {
			LOGGER.error("Could not create {}", paths.root(), e);
		}
		config = ClientConfig.load(minecraft.gameDirectory.toPath().resolve("config").resolve("orbit_cosmetic.json"));
		// The settings library's screens follow the player's menu settings, and its buttons can show their face.
		dev.orbit.settings.impl.UiPreferences.set(new dev.orbit.settings.impl.UiPreferences() {
			@Override
			public boolean menuAnimations() {
				return config.menuAnimations;
			}

			@Override
			public boolean vanillaButtons() {
				return config.vanillaButtons;
			}

			@Override
			public boolean gridBackground() {
				return config.gridBackground;
			}

			@Override
			public dev.orbit.settings.ui.GridStyle gridStyle() {
				return config.gridStyle;
			}
		});
		// Videos on settings pages play with the ffmpeg Orbit found or downloaded.
		dev.orbit.settings.impl.VideoProgram.set(arguments -> {
			var ffmpeg = dev.orbit.cosmetic.client.video.VideoTools.ffmpeg();
			return ffmpeg == null ? null : ffmpeg.process(arguments);
		});
		// Orbit's own settings, first in the library's list of mods and behind its Configure button.
		dev.orbit.cosmetic.client.gui.OrbitSettingsPages.mod();
		dev.orbit.settings.ui.FlatButton.drawnIcon(dev.orbit.settings.ui.FlatButton.OWN_FACE, (graphics, x, y, color) -> {
			net.minecraft.client.User user = Minecraft.getInstance().getUser();
			dev.orbit.cosmetic.client.gfx.Faces.face(graphics, social().skin(user.getProfileId(), user.getName()), x, y, 9);
		});
		state = new OrbitState(paths.stateFile());
		registry = new CosmeticRegistry();
		cache = new AssetCache(paths.cache());
		library = new CosmeticLibrary(paths, state);
		emotes = new EmoteLibrary(paths, state);
		remotes = new RemotePlayers(this, cache);
		backend = new BackendSync(this, remotes);
		emoteController = new EmoteController(this);
		skins = new OrbitSkins(state, new SkinLibrary(paths.skins()), new CapeLibrary(paths.capes()), new SkinTextures(paths.cache().resolve("skins")), backend::markDirty);
		registry.setLocalModels(id -> {
			LocalCosmetic local = library.find(id);
			if (local != null && local.model() != null) {
				return local.model();
			}
			EmoteLibrary.EmoteFile emote = emotes.findFile(id);
			return emote != null ? emote.model() : null;
		});
		library.addListener(() -> {
			updateLocalWearer();
			backend.markDirty();
		});

		OrbitPlatform.onJoin(() -> {
			backend.onJoin();
			updateLocalWearer();
		});
		OrbitPlatform.onLeave(() -> {
			emoteController.stop();
			backend.onDisconnect();
			clockLevel = null;
			localWearer = null;
		});

		OrbitPlatform.registerRenderers();

		openMenu = OrbitPlatform.key("open_menu", InputConstants.KEY_B);
		emoteWheel = OrbitPlatform.key("emote_wheel", InputConstants.KEY_R);
		dev.orbit.cosmetic.client.zoom.Zoom.setKey(OrbitPlatform.key("zoom", InputConstants.KEY_C));
		dev.orbit.cosmetic.client.camera.UnlockedCamera.setKey(OrbitPlatform.key("unlock_camera", InputConstants.KEY_LALT));
		OrbitKeys.register();

		OrbitPlatform.onTick(() -> tick(minecraft));
		// Particles live in the world, so they are drawn with it rather than with their player.
		OrbitPlatform.onWorldDraw(this::submitParticles);
		OrbitPlatform.onStopping(() -> {
			dev.orbit.cosmetic.client.video.Recorder.get().close();
			backend.onStop();
			backend.shutdown();
			registry.releaseAll();
		});
		MenuPlayer.register();
		dev.orbit.cosmetic.client.map.WorldMap.register();
		TermsScreen.register();
		dev.orbit.cosmetic.client.gui.TutorialScreen.register();
		dev.orbit.cosmetic.client.gui.servers.ServerTabs.register();
		dev.orbit.cosmetic.client.screenshot.ScreenshotToasts.register();
		// The components' HUD layer first: the chat windows' goes right above it.
		// Under the components.
		dev.orbit.cosmetic.client.waypoint.Waypoints.register();
		dev.orbit.cosmetic.client.chat.ChatBubbles.register();
		dev.orbit.cosmetic.client.hud.HudRenderer.register();
		dev.orbit.cosmetic.client.chat.EmojiInput.register();
		dev.orbit.cosmetic.client.social.PartyBanner.register();
		dev.orbit.cosmetic.client.social.FloatingChats.register();
		dev.orbit.cosmetic.client.browser.BrowserWindow.register();
		dev.orbit.cosmetic.client.chat.ChatTabs.register();
		dev.orbit.cosmetic.client.social.SocialPopups.register();

		library.reload();
		emotes.reload();
		skins.library().reload();
		skins.capes().reload();
		skins.capes().addListener(backend::markDirty);
		// Files added, removed or changed outside the game show up without a restart.
		new FolderWatcher(List.of(paths.cosmetics(), paths.emotes(), paths.featuredCosmetics(), paths.featuredEmotes(), paths.skins(), paths.capes()), () -> {
			library.reload();
			emotes.reload();
			skins.library().reload();
			skins.capes().reload();
		}).start();
		// What a crash cut short is saved now.
		net.minecraft.util.Util.ioPool().execute(dev.orbit.cosmetic.client.video.Recorder.get()::recover);
		LOGGER.info("Orbit {} ready on {}; folder: {}", OrbitPlatform.version(), OrbitPlatform.gameName(), paths.root());
	}

	/** What Orbit Cloud keeps for the signed-in account (a copy in gg.orbit.mod, for when it cannot be reached). */
	public OrbitData.Account account() {
		return OrbitData.account(Minecraft.getInstance().getUser().getProfileId());
	}

	public ClientConfig config() {
		return config;
	}

	public OrbitPaths paths() {
		return paths;
	}

	public dev.orbit.cosmetic.client.social.Social social() {
		return social;
	}

	public dev.orbit.cosmetic.client.screenshot.ScreenshotLibrary screenshots() {
		return screenshots;
	}

	public CosmeticLibrary library() {
		return library;
	}

	public EmoteLibrary emotes() {
		return emotes;
	}

	public CosmeticRegistry registry() {
		return registry;
	}

	public SkinMasks skinMasks() {
		return skinMasks;
	}

	public RemotePlayers remotes() {
		return remotes;
	}

	public AssetCache cache() {
		return cache;
	}

	public BackendSync backend() {
		return backend;
	}

	public EmoteController emoteController() {
		return emoteController;
	}

	/** Skins and capes; null only while the mod starts. */
	public OrbitSkins skins() {
		return skins;
	}

	/** The state file: equipped cosmetics, emote wheels, skin and cape, outfits. */
	public OrbitState state() {
		return state;
	}

	public KeyMapping openMenuKey() {
		return openMenu;
	}

	public KeyMapping emoteWheelKey() {
		return emoteWheel;
	}

	/** The local player as Orbit tracks it, or null outside a world. */
	public Wearer localWearer() {
		return localWearer;
	}

	/** The animation clock's current time (game ticks), for emotes started now. */
	public double clockTime() {
		return clock.time();
	}

	/** Time for menus (ticks since the game started), which keeps running without a world. */
	public double menuTime() {
		return (System.nanoTime() - MENU_EPOCH) / 50_000_000.0;
	}

	/** The local player's skin (with the skin and cape chosen in Orbit), for previews in menus. */
	public OrbitSkin menuSkin() {
		return skins.own(accountSkin());
	}

	/**
	 * The player switched account (Orbit's Account screen): the new account wears its own skin and cape (as it last
	 * did in Orbit), and its Minecraft profile is looked up again.
	 */
	public void accountChanged(java.util.UUID oldAccount, java.util.UUID newAccount) {
		state.switchLook(oldAccount.toString(), newAccount.toString());
		state.save();
		menuSkin = null;
		skins.account().accountChanged();
		backend.accountChanged();
	}

	/** The local player's skin as their Minecraft account has it. */
	public OrbitSkin accountSkin() {
		if (menuSkin == null) {
			Minecraft minecraft = Minecraft.getInstance();
			menuSkin = OrbitSkin.lookup(minecraft.getGameProfile());
		}
		return menuSkin.get();
	}

	/** What the local player wears right now, for previews. */
	public List<EquippedCosmetic> equipped() {
		Map<AssetId, EquippedCosmetic> worn = new LinkedHashMap<>();
		for (LocalCosmetic entry : library.loaded()) {
			worn.putIfAbsent(entry.asset(), entry.toEquipped());
		}
		return List.copyOf(worn.values());
	}

	// ---------------------------------------------------------------- local wearer

	/** Shows a cosmetic on the local player while a menu previews it, without equipping it. */
	public void setPreview(LocalCosmetic entry) {
		preview = entry;
		updateLocalWearer();
	}

	public LocalCosmetic preview() {
		return preview;
	}

	private void updateLocalWearer() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			localWearer = null;
			return;
		}
		if (localWearer == null || !localWearer.id.equals(minecraft.player.getUUID())) {
			localWearer = new Wearer(minecraft.player.getUUID());
		}
		Map<AssetId, EquippedCosmetic> worn = new LinkedHashMap<>();
		for (EquippedCosmetic cosmetic : equipped()) {
			worn.put(cosmetic.asset(), cosmetic);
		}
		if (preview != null && preview.isUsable()) {
			worn.putIfAbsent(preview.asset(), preview.toEquipped());
		}
		localWearer.setWorn(List.copyOf(worn.values()));
	}

	// ---------------------------------------------------------------- ticking

	private void tick(Minecraft minecraft) {
		dev.orbit.cosmetic.client.account.Accounts.get().tick();
		social.tick();
		dev.orbit.cosmetic.client.content.ModLists.tick();
		backend.refreshAnnouncement();
		dev.orbit.cosmetic.client.host.Hosting.tick();
		if (minecraft.level != null && !minecraft.isPaused() && ++playTicks >= 1200) {
			playTicks = 0;
			state.addPlayed(60);
			social.addPlayed(60);
			state.save();
		}
		dev.orbit.cosmetic.client.video.RecordKey.tick();
		dev.orbit.cosmetic.client.social.FloatingChats.tick();
		dev.orbit.cosmetic.client.chat.ChatTabs.tick();
		dev.orbit.cosmetic.client.lobby.Lobby.tick();
		dev.orbit.cosmetic.client.gui.MenuPlayer.tick();
		OrbitKeys.tick(minecraft);
		dev.orbit.cosmetic.client.browser.Browser.tick();
		dev.orbit.cosmetic.client.waypoint.Waypoints.tick();
		dev.orbit.cosmetic.client.map.WorldMap.tick();
		DiscordPresence.tick(minecraft);
		DiscordVoice.tick(minecraft);
		while (openMenu.consumeClick()) {
			if (Compat.screen() == null) {
				Compat.setScreen(new OrbitMenuScreen(null));
			}
		}
		while (emoteWheel.consumeClick()) {
			if (Compat.screen() == null && minecraft.player != null) {
				// The wheel stays open while the key is held and plays the chosen emote when it is released.
				Compat.setScreen(new EmoteWheelScreen());
			}
		}
		clientTicks++;
		LocalPlayer player = minecraft.player;
		boolean flying = player != null && player.getAbilities().flying;
		backend.tick(minecraft);
		remotes.tick();
		if (player != null && minecraft.level != null) {
			if (localWearer == null || !localWearer.id.equals(player.getUUID())) {
				updateLocalWearer();
			}
			if (minecraft.level != clockLevel) {
				// Joined a server, changed dimension or switched subserver: a new level and timeline.
				clockLevel = minecraft.level;
				clock.reset();
				emoteController.newLevel();
			}
			clock.tick(minecraft.level.getGameTime());
			double time = clock.time();
			int generation = clock.generation();
			localWearer.tick(player, time, generation, flying, registry::get);
			emoteController.tick(minecraft);
			double maxDistanceSq = (double) config.renderDistance * config.renderDistance;
			for (Wearer wearer : remotes.wearers().values()) {
				Player other = minecraft.level.getPlayerByUUID(wearer.id);
				if (other != null && other.distanceToSqr(player) <= maxDistanceSq) {
					wearer.tick(other, time, generation, false, registry::get);
				}
			}
		}
		if (clientTicks % 100 == 0) {
			Set<AssetId> inUse = new HashSet<>(remotes.assetsInUse());
			if (localWearer != null) {
				localWearer.worn().forEach(worn -> inUse.add(worn.asset()));
			}
			for (LocalCosmetic entry : library.entries()) {
				if (entry.isLoaded() && entry.asset() != null) {
					inUse.add(entry.asset());
				}
			}
			for (EmoteLibrary.EmoteFile file : emotes.files()) {
				if (file.asset() != null) {
					inUse.add(file.asset());
				}
			}
			if (skins.orbitCape() != null) {
				inUse.add(skins.orbitCape().asset());
			}
			dev.orbit.cosmetic.client.lobby.Lobby.assetsInUse(inUse);
			MenuPlayer.assetsInUse(inUse);
			dev.orbit.cosmetic.client.social.SocialScreen.assetsInUse(inUse);
			dev.orbit.cosmetic.client.gui.StatsScreen.assetsInUse(inUse);
			registry.collect(inUse);
			skinMasks.collect();
		}
	}

	/** The coloured status of a cosmetic in the Orbit menu: not equipped, local, shared, restricted or broken. */
	public CosmeticStatus cosmeticStatus(LocalCosmetic entry) {
		return CosmeticStatus.of(entry, backend);
	}

	/** Whether another player's cosmetics are hidden: everyone's, theirs, or they are blocked. */
	public boolean isHidden(java.util.UUID player) {
		return !config.showOtherPlayers || account().isHidden(player) || social.isBlocked(player);
	}

	// ---------------------------------------------------------------- rendering hooks

	/**
	 * Whether a player is shown with Orbit's icon (by their name, in the tab list): the player themselves while Orbit
	 * Cloud is used, others who use Orbit and show it; never with the icons turned off in the settings.
	 */
	public boolean showsIcon(java.util.UUID id) {
		if (!config.showNameplateIcons) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && id.equals(minecraft.player.getUUID())) {
			return backend.isActive() && !backend.isFullBan();
		}
		Wearer wearer = remotes.wearers().get(id);
		return wearer != null && wearer.showIcon;
	}

	/** Called from the player renderer after it extracted a player's render state. */
	public void extract(AbstractClientPlayer player, PlayerState state, float partialTicks) {
		state.setFrame(null);
		if (dev.orbit.cosmetic.client.lobby.Lobby.isActor(player)) {
			return; // the lobby dresses its players itself
		}
		Minecraft minecraft = Minecraft.getInstance();
		boolean local = minecraft.player != null && player.getUUID().equals(minecraft.player.getUUID());
		Wearer wearer = local ? localWearer : remotes.wearers().get(player.getUUID());
		if (state.nameTag() != null && showsIcon(player.getUUID())) {
			state.setNameTag(Component.empty().append(NAMEPLATE_ICON).append(state.nameTag()));
		}
		// Blocked players' cosmetics are hidden too.
		if (wearer == null || !local && isHidden(wearer.id)) {
			return;
		}
		double distanceSq = state.distanceToCameraSq();
		if (!local && distanceSq > (double) config.renderDistance * config.renderDistance) {
			return;
		}
		Wearer.Emote emote = wearer.emote();
		if (wearer.worn().isEmpty() && emote == null) {
			return;
		}
		boolean animate = config.playAnimations && distanceSq <= (double) config.animationDistance * config.animationDistance;
		OrbitSkin skin = state.skin();
		// A cosmetic may keep the cape from swinging (into a backpack).
		float cape = config.renderCosmetics ? wearer.capeMovement() : 1;
		if (cape != 1) {
			state.limitCape(cape);
		}
		List<RenderPiece> pieces = wearer.pieces(state.motion(), skin == null ? null : skin.texture(), skin != null && skin.slim(), ArmorLookup.of(player), clock.at(partialTicks), partialTicks, animate,
			config.maxFacesPerPlayer, registry::get);
		if (!config.renderCosmetics) {
			// Cosmetics hidden: only an emote's own props are drawn.
			pieces = pieces.stream().filter(piece -> emote != null && piece.baked() == emote.baked()).toList();
		}
		PlayerFrame frame = new PlayerFrame();
		if (!pieces.isEmpty()) {
			frame.pieces = pieces;
			frame.particles = wearer.particles();
			// The skin's outer layer would poke through cosmetics that sit close to the body.
			if (skin != null) {
				state.setSkin(skinMasks.apply(skin, pieces, emote == null ? null : emote.baked()));
			}
		}
		BodyPose body = wearer.body();
		if (!body.isEmpty()) {
			BodyPose copy = new BodyPose();
			copy.copyFrom(body);
			frame.emote = copy;
		}
		for (RenderPiece piece : pieces) {
			frame.hiddenEquipment |= piece.hiddenEquipment();
		}
		frame.scale = wearer.bodyScale();
		frame.capeMovement = cape;
		frame.partShifts = RenderPiece.partShifts(pieces);
		if (frame.hiddenEquipment != 0) {
			state.hideArmor(frame.hiddenEquipment);
		}
		if (!pieces.isEmpty() || frame.emote != null || frame.scale != 1) {
			state.setFrame(frame);
		}
	}

	/** Whether the local player's own nameplate should be drawn (third person only, as other players see it). */
	public boolean shouldShowOwnNameplate(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return config.showOwnNameplate
			&& entity == minecraft.player
			&& entity == minecraft.getCameraEntity()
			&& !minecraft.options.getCameraType().isFirstPerson()
			&& !Compat.hudHidden()
			&& !entity.isInvisible()
			&& !entity.isVehicle();
	}

	/** The skin texture for the first-person arms: without the sleeve pixels that arm cosmetics cover. */
	public Identifier firstPersonSkin(Identifier skin) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!config.renderCosmetics || !config.showInFirstPerson || localWearer == null || localWearer.worn().isEmpty() || minecraft.player == null) {
			return skin;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		List<RenderPiece> pieces = localWearer.pieces(null, null, OrbitSkin.of(minecraft.player).slim(), ArmorLookup.of(minecraft.player), clock.at(partial), partial, config.playAnimations, config.maxFacesPerPlayer,
			registry::get);
		Wearer.Emote emote = localWearer.emote();
		Identifier masked = skinMasks.texture(skin, OrbitSkin.of(minecraft.player).slim(), pieces, emote == null ? null : emote.baked());
		return masked == null ? skin : masked;
	}

	/** Draws every player's particles in the world (and starts the local player's in first person, where they are not drawn). */
	private void submitParticles(OrbitCanvas canvas, PoseStack poseStack, Vec3 camera, Quaternionf orientation) {
		if (Minecraft.getInstance().options.getCameraType().isFirstPerson() && localWearer != null) {
			emitFirstPerson();
		}
		Vector3f right = new Vector3f(1, 0, 0).rotate(orientation);
		Vector3f up = new Vector3f(0, 1, 0).rotate(orientation);
		Matrix4f identity = new Matrix4f();
		List<Wearer> wearers = new ArrayList<>(remotes.wearers().values());
		if (localWearer != null) {
			wearers.add(localWearer);
		}
		for (Wearer wearer : wearers) {
			ParticleSystem system = wearer.particles();
			system.update();
			if (!system.isEmpty()) {
				// Lit from above in the world, like the top of a block.
				ParticleRenderer.submit(system, camera.x, camera.y, camera.z, identity, right, up, new Vector3f(0, 1, 0), poseStack, canvas);
			}
		}
	}

	/**
	 * In first person the player's body is not drawn, so their emitters are not seen: they spawn where they were last
	 * seen relative to the player (or, before that, where they rest).
	 */
	private void emitFirstPerson() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || !config.renderCosmetics) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double x = Mth.lerp(partial, player.xo, player.getX());
		double y = Mth.lerp(partial, player.yo, player.getY());
		double z = Mth.lerp(partial, player.zo, player.getZ());
		float bodyRot = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot);
		Quaternionf turn = new Quaternionf().rotationY((float) Math.toRadians(180 - bodyRot));
		ParticleSystem system = localWearer.particles();
		for (RenderPiece piece : localWearer.pieces(null, null, OrbitSkin.of(minecraft.player).slim(), clock.at(partial), partial, config.playAnimations, config.maxFacesPerPlayer, registry::get)) {
			BakedCosmetic baked = piece.baked();
			for (ParticleSettings settings : piece.particles()) {
				if (!settings.enabled() || settings.texture() < 0 || settings.bone() >= baked.model().bones().size()) {
					continue;
				}
				String key = baked.id().hex() + ":" + settings.bone();
				Vector3f offset = system.lastOffset(key);
				Vector3f at = turn.transform(offset != null ? new Vector3f(offset) : restOffset(baked.model().bones(), settings.bone()));
				system.emit(key, settings, x + at.x, y + at.y, z + at.z, bodyRot, baked, baked.texture(settings.texture(), piece.style()),
					piece.sheet(settings.texture()), system.lastLight(),
					CosmeticRenderer.emitterRate(baked, piece.pose(), settings.bone()), null);
			}
		}
	}

	/** Where a group rests relative to the player's feet, facing -Z (blocks, Blockbench axes). */
	private static Vector3f restOffset(List<Bone> bones, int index) {
		Bone bone = bones.get(index);
		Anchor anchor = bone.anchor();
		// Model space: the neck at 0, Y down; the anchor's joint, then the pivots down to the group.
		float mx = -anchor.pivotX();
		float my = 24 - anchor.pivotY();
		float mz = anchor.pivotZ();
		for (int b = index; b >= 0; b = bones.get(b).parent()) {
			mx += bones.get(b).pivotX();
			my += bones.get(b).pivotY();
			mz += bones.get(b).pivotZ();
		}
		return new Vector3f(-mx / 16, (24 - my) / 16, mz / 16);
	}

	/** The local player's cosmetics for a first-person arm, with their skin; empty when none are drawn there. */
	private List<RenderPiece> firstPersonPieces(Anchor arm) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!config.renderCosmetics || !config.showInFirstPerson || localWearer == null || localWearer.worn().isEmpty() || minecraft.player == null) {
			return List.of();
		}
		if (arm != Anchor.RIGHT_ARM && arm != Anchor.LEFT_ARM) {
			return List.of();
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Identifier skin = OrbitSkin.of(minecraft.player).texture();
		return localWearer.pieces(null, null, OrbitSkin.of(minecraft.player).slim(), ArmorLookup.of(minecraft.player), clock.at(partial), partial, config.playAnimations, config.maxFacesPerPlayer, registry::get).stream()
			.map(piece -> piece.withSkin(skin)).toList();
	}

	/** Whether a cosmetic hides this first-person arm ({@link Anchor#RIGHT_ARM} or LEFT_ARM; then only the cosmetics are drawn). */
	public boolean replacesFirstPersonArm(Anchor arm) {
		return firstPersonPieces(arm).stream().anyMatch(piece -> (piece.hiddenParts() & 1 << arm.ordinal()) != 0);
	}

	/** Called after the first-person hand was submitted (or instead of it); draws cosmetics attached to that arm. */
	public void renderFirstPersonArm(PlayerBody model, PoseStack poseStack, OrbitCanvas canvas, int light, Anchor arm) {
		List<RenderPiece> pieces = firstPersonPieces(arm);
		if (pieces.isEmpty()) {
			return;
		}
		poseStack.pushPose();
		model.moveToAlone(arm, poseStack);
		CosmeticRenderer.submit(pieces, model, poseStack, canvas, light, arm);
		poseStack.popPose();
	}
}
