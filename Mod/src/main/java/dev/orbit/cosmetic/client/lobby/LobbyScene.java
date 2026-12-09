package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import com.mojang.authlib.GameProfile;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.anim.Wearer;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.cosmetic.client.config.ClientConfig;
import dev.orbit.cosmetic.client.gfx.OrbitGraphics;
import dev.orbit.cosmetic.client.gfx.OrbitSkin;
import dev.orbit.cosmetic.client.gfx.PlayerState;
import dev.orbit.cosmetic.client.gui.ui.Theme;
import dev.orbit.cosmetic.client.mixin.GuiGraphicsExtractorAccessor;
import dev.orbit.cosmetic.client.render.PlayerFrame;
import dev.orbit.cosmetic.client.render.RenderPiece;
import dev.orbit.cosmetic.client.social.Social;
import dev.orbit.cosmetic.common.anim.PhysicsState;
import dev.orbit.cosmetic.common.emote.BodyPose;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** What the lobby shows: the captured world, the player and their party in it, and the camera. Render thread. */
final class LobbyScene {
	/** The camera: a quarter of the way around, so blocks stand on their corners, and from above. */
	private static final float YAW = 45;
	private static final float PITCH = 35;
	/** How far apart the players stand (blocks). */
	private static final float APART = 2.1F;
	private static final int FULL_BRIGHT = 0xF000F0;

	/** Someone in the lobby. */
	private static final class Member {
		final UUID id;
		final Wearer wearer;
		final PlayerState plain = PlayerState.create();
		LobbyStage.@Nullable Actor actor;
		long lastTick = Long.MIN_VALUE;
		/** The last start of an emote shown (see EmoteSignal). */
		int seq = -1;
		/** Where the head is turned (degrees from where the body faces; up and down), and when it next looks elsewhere. */
		float headYaw;
		float headPitch;
		float aroundYaw;
		float aroundPitch;
		long aroundUntil;
		long nextAround = System.currentTimeMillis() + 4_000 + RANDOM.nextInt(9_000);
		/** In the air (blocks over the ground), now and a tick ago, and the speed. */
		float jump;
		float jumpBefore;
		float jumpSpeed;
		/** This frame's height over the ground. */
		float air;
		boolean sneaking;
		/** Nothing under them: they swim in the air. */
		boolean floating;
		/** Sitting on what the player rode (where they are is their seat). */
		boolean riding;
		/** For another player: when they last said that they sneak. */
		long sneakingSince;
		/** From the scene's middle (blocks). */
		float x;
		float y;
		float z;

		Member(UUID id) {
			this.id = id;
			this.wearer = new Wearer(id);
		}
	}

	private static final class StageCamera extends Camera {
		void at(double x, double y, double z) {
			setPosition(new Vec3(x, y, z));
		}

		void face(Quaternionf orientation) {
			rotation().set(orientation);
		}
	}

	private static final java.util.Random RANDOM = new java.util.Random();
	private static final Map<UUID, Member> MEMBERS = new HashMap<>();
	private static List<Member> standing = List.of();
	private static @Nullable LobbyWorld world;
	private static boolean loaded;
	private static @Nullable CompletableFuture<LobbyMesh> mesh;
	private static int meshFor = -1;
	/** The block models the mesh was made of. */
	private static @Nullable Object meshModels;
	private static @Nullable LobbyStage stage;
	/** The world's entities, made in the stage. */
	private static @Nullable LobbyCritters critters;
	private static boolean crittersFailed;
	/** Where the mouse was, and when it last moved (the player then looks at it, not around). */
	private static double mouseX = Double.NaN;
	private static double mouseY;
	private static long mouseMovedAt;
	private static boolean stageFailed;
	private static boolean modelsFailed;
	private static boolean particlesFailed;
	private static @Nullable List<BlockEntity> blockEntities;
	private static float shiftX;
	private static float shiftY;
	private static long lastFrame;

	private LobbyScene() {
	}

	// ---------------------------------------------------------------- the world

	/**
	 * Captures what is around the player as they leave a world; what keeps it (shown in the lobby and saved), to run
	 * once the panorama is taken there too, or null when nothing was captured.
	 */
	static @Nullable Runnable leaving() {
		Minecraft minecraft = Minecraft.getInstance();
		ClientConfig config = OrbitClient.get().config();
		if (minecraft.level == null || minecraft.player == null || config.lobby == ClientConfig.LobbyMode.NEVER && !config.saveLobbyWorld) {
			return null;
		}
		try {
			if (minecraft.getConnection() != null) {
				LobbyStage.remember(minecraft.getConnection().registryAccess());
			}
			LobbyWorld captured = LobbyWorld.capture(minecraft.level, minecraft.player);
			return () -> {
				show(captured);
				loaded = true;
				Path file = OrbitClient.get().paths().lobbyWorld();
				Util.ioPool().execute(() -> {
					try {
						captured.save(file);
					} catch (IOException | RuntimeException e) {
						LobbyStage.log("the world was not saved", e);
					}
				});
			};
		} catch (RuntimeException e) {
			LobbyStage.log("the world was not captured", e);
			return null;
		}
	}

	private static void show(@Nullable LobbyWorld captured) {
		world = captured;
		mesh = null;
		meshFor = -1;
		blockEntities = null;
		// Made anew: the players of another world's registries cannot stand in it.
		stage = null;
		critters = null;
		crittersFailed = false;
		MEMBERS.values().forEach(member -> {
			member.actor = null;
			member.riding = false;
		});
	}

	private static Quaternionf rotation(float yaw, float pitch) {
		return new Quaternionf().rotateZ((float) Math.PI).rotateX((float) Math.toRadians(-pitch)).rotateY((float) Math.toRadians(yaw));
	}

	/** What faces the camera: as the game keeps a camera's turn. */
	static Quaternionf facing(Quaternionf scene) {
		return scene.conjugate(new Quaternionf()).rotateX((float) Math.PI);
	}

	/** From the scene towards the camera. */
	private static Vector3f toCamera() {
		return rotation(YAW, PITCH).conjugate().transform(new Vector3f(0, 0, -1));
	}

	/** On the ground, what is to the right on the screen. */
	private static Vector3f toRight() {
		return rotation(YAW, PITCH).conjugate().transform(new Vector3f(1, 0, 0));
	}

	private static @Nullable LobbyMesh mesh(int players) {
		LobbyWorld now = world;
		if (now == null) {
			return null;
		}
		int wanted = Math.max(1, players);
		Object models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		if (models != meshModels) {
			// Resource packs were loaded (again): the faces point at the old textures.
			meshModels = models;
			mesh = null;
			shown = null;
		}
		if (mesh == null || meshFor != wanted && mesh.isDone()) {
			meshFor = wanted;
			List<float[]> places = new ArrayList<>();
			for (int i = 0; i < wanted; i++) {
				places.add(place(i));
			}
			now.cut(toCamera(), places);
			CompletableFuture<LobbyMesh> before = mesh;
			LobbyMesh old = before == null || before.isCompletedExceptionally() ? null : before.getNow(null);
			mesh = CompletableFuture.supplyAsync(() -> LobbyMesh.build(now, toCamera()), Util.backgroundExecutor()).exceptionally(e -> {
				LobbyStage.log("the world cannot be shown", e);
				return null;
			});
			shown = old;
		}
		LobbyMesh made = mesh.getNow(null);
		if (made != null) {
			shown = made;
		}
		return shown;
	}

	private static @Nullable LobbyMesh shown;

	// ---------------------------------------------------------------- the players

	static void tick() {
		if (!Lobby.on()) {
			return;
		}
		tickFlash();
		tickLightning();
		if (!loaded) {
			loaded = true;
			Path file = OrbitClient.get().paths().lobbyWorld();
			CompletableFuture.supplyAsync(() -> {
				try {
					return LobbyWorld.load(file);
				} catch (IOException e) {
					LobbyStage.log("the world cannot be read", e);
					return null;
				}
			}, Util.ioPool()).thenAcceptAsync(read -> {
				if (world == null) {
					show(read);
				}
			}, Minecraft.getInstance());
		}
		if (stage == null && !stageFailed) {
			try {
				stage = LobbyStage.create();
				if (stage != null) {
					stage.setWorld(world);
				}
			} catch (Throwable e) {
				stageFailed = true;
				LobbyStage.log("players show with the plain model", e);
			}
		}
		tickCritters();
		arrange();
		MEMBERS.values().forEach(member -> {
			if (member.actor != null) {
				member.actor.pass();
			}
		});
		if (stage != null && Compat.screen() != null) {
			try {
				stage.tickParticles(blockEntities == null ? List.of() : blockEntities);
			} catch (Throwable e) {
				if (!particlesFailed) {
					particlesFailed = true;
					LobbyStage.log("there are no particles", e);
				}
			}
		}
		Member me = MEMBERS.get(Minecraft.getInstance().getUser().getProfileId());
		move(me);
		long now = System.currentTimeMillis();
		for (Member member : MEMBERS.values()) {
			// Someone whose game went away does not sneak for ever (it is said again while they do).
			if (member != me && member.sneaking && now - member.sneakingSince > SNEAK_KEPT_MS) {
				member.sneaking = false;
			}
			fly(member);
		}
		tell(me);
	}

	/** Makes the world's entities once the stage is there, and moves them. */
	private static void tickCritters() {
		LobbyWorld in = world;
		LobbyStage on = stage;
		if (in == null || on == null || crittersFailed) {
			return;
		}
		try {
			if (critters == null || critters.stage != on) {
				critters = LobbyCritters.make(in, on);
			}
			critters.tick();
		} catch (Throwable e) {
			crittersFailed = true;
			critters = null;
			LobbyStage.log("the entities cannot be shown", e);
		}
	}

	/** How often the party is told of a move, at most, and how long it counts. */
	private static final long TELL_EVERY_MS = 350;
	private static final long SNEAK_AGAIN_MS = 5_000;
	private static final long SNEAK_KEPT_MS = 12_000;
	private static boolean toldSneaking;
	private static long toldSneakAt;
	private static long toldJumpAt;

	/** Tells the party that the player sneaks or stopped (the last change always arrives, however fast the key is). */
	private static void tell(@Nullable Member me) {
		long now = System.currentTimeMillis();
		if (me != null && now - toldSneakAt > TELL_EVERY_MS && (me.sneaking != toldSneaking || me.sneaking && now - toldSneakAt > SNEAK_AGAIN_MS)) {
			toldSneaking = me.sneaking;
			toldSneakAt = now;
			dev.orbit.cosmetic.client.social.PartyLink.get().lobbyMove("sneak", me.sneaking);
		}
	}

	/** Another player moved in their lobby. */
	static void moved(UUID player, String move, boolean on) {
		Member member = MEMBERS.get(player);
		if (member == null || player.equals(Minecraft.getInstance().getUser().getProfileId())) {
			return;
		}
		if (move.equals("jump")) {
			jump(member);
		} else {
			member.sneaking = on;
			member.sneakingSince = System.currentTimeMillis();
		}
	}

	private static boolean jump(Member member) {
		if (member.jump > 0) {
			return false;
		}
		member.jumpSpeed = 0.42F;
		return true;
	}

	/** A tick of a jump, as high and as long as in a world. */
	private static void fly(Member member) {
		member.jumpBefore = member.jump;
		if (member.jump > 0 || member.jumpSpeed > 0) {
			member.jump += member.jumpSpeed;
			member.jumpSpeed = (member.jumpSpeed - 0.08F) * 0.98F;
			if (member.jump <= 0) {
				member.jump = 0;
				member.jumpSpeed = 0;
			}
		}
	}

	/** The sneak and jump keys move the player, as in a world. */
	private static void move(@Nullable Member me) {
		if (me == null) {
			return;
		}
		var options = Minecraft.getInstance().options;
		var focused = Compat.screen() == null ? null : Compat.screen().getFocused();
		// Not while writing; and the key that presses a button does not jump.
		boolean typing = focused instanceof net.minecraft.client.gui.components.EditBox;
		boolean here = LobbyMenu.here() && !typing;
		me.sneaking = here && dev.orbit.cosmetic.client.gui.MenuPlayer.held(options.keyShift);
		if (me.sneaking && OrbitClient.get().emoteController().isPlaying()) {
			// As in a world.
			OrbitClient.get().emoteController().stop();
		}
		long now = System.currentTimeMillis();
		if (here && focused == null && dev.orbit.cosmetic.client.gui.MenuPlayer.held(options.keyJump) && jump(me) && now - toldJumpAt > TELL_EVERY_MS) {
			toldJumpAt = now;
			dev.orbit.cosmetic.client.social.PartyLink.get().lobbyMove("jump", true);
		}
	}

	/** Turns a player's head towards the mouse, or for a moment now and then somewhere else. */
	private static void look(Member member, int width, int height, float ease) {
		long now = System.currentTimeMillis();
		boolean me = member.id.equals(Minecraft.getInstance().getUser().getProfileId());
		// While the mouse moves, the player follows it at once and does not look around.
		boolean following = false;
		if (me) {
			Minecraft minecraft = Minecraft.getInstance();
			double x = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow());
			double y = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow());
			if (x != mouseX || y != mouseY) {
				mouseX = x;
				mouseY = y;
				mouseMovedAt = now;
			}
			following = now - mouseMovedAt < 700;
			if (following) {
				member.aroundUntil = 0;
				member.nextAround = Math.max(member.nextAround, now + 5_000 + RANDOM.nextInt(10_000));
			}
		}
		if (now > member.nextAround) {
			member.aroundUntil = now + 1_500 + RANDOM.nextInt(2_000);
			member.nextAround = member.aroundUntil + 5_000 + RANDOM.nextInt(10_000);
			member.aroundYaw = (RANDOM.nextBoolean() ? 1 : -1) * (20 + RANDOM.nextInt(45));
			member.aroundPitch = RANDOM.nextInt(26) - 14;
		}
		float yaw = member.aroundYaw;
		float pitch = member.aroundPitch;
		if (!me && now > member.aroundUntil) {
			// The others only look around, now and then straight ahead.
			member.aroundUntil = now + 2_000 + RANDOM.nextInt(3_500);
			boolean ahead = RANDOM.nextInt(3) == 0;
			member.aroundYaw = ahead ? 0 : RANDOM.nextInt(130) - 65;
			member.aroundPitch = ahead ? -10 : RANDOM.nextInt(40) - 25;
			member.nextAround = Long.MAX_VALUE;
		}
		if (me && now > member.aroundUntil) {
			Minecraft minecraft = Minecraft.getInstance();
			double mouseX = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) * width / Math.max(1, minecraft.getWindow().getGuiScaledWidth());
			double mouseY = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) * height / Math.max(1, minecraft.getWindow().getGuiScaledHeight());
			Spot spot = spot(member.id, "", member.x, member.y, member.z, width, height);
			float reach = size(height) * 4;
			// The viewer's right is the player's left; looking at the viewer is looking up a little.
			yaw = (float) -Math.toDegrees(Math.atan2(mouseX - spot.x(), reach));
			pitch = (float) Math.toDegrees(Math.atan2(mouseY - spot.headY() - size(height) * 0.3, reach)) * 0.8F - 14;
			yaw = Math.max(-65, Math.min(65, yaw));
			pitch = Math.max(-50, Math.min(40, pitch));
		}
		if (following) {
			member.headYaw = yaw;
			member.headPitch = pitch;
		} else {
			member.headYaw += (yaw - member.headYaw) * ease;
			member.headPitch += (pitch - member.headPitch) * ease;
		}
	}

	/** Who stands where: the player in the middle, the party on both sides of them. */
	private static void arrange() {
		OrbitClient orbit = OrbitClient.get();
		UUID me = Minecraft.getInstance().getUser().getProfileId();
		List<UUID> ids = new ArrayList<>(List.of(me));
		Social.Party party = orbit.social().party();
		if (party != null) {
			party.members().stream().map(Social.Person::uuid).filter(id -> !id.equals(me)).forEach(ids::add);
		}
		MEMBERS.keySet().retainAll(ids);
		List<Member> now = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			Member member = MEMBERS.computeIfAbsent(ids.get(i), Member::new);
			if (member.riding) {
				now.add(member);
				continue;
			}
			float[] at = place(i);
			member.x = at[0];
			member.y = at[1];
			member.z = at[2];
			// Nothing under them, or in water: they float as in water.
			LobbyWorld in = world;
			member.floating = at[3] > 0 || in != null && (in.water(at[0], at[1] + 0.2, at[2]) || in.water(at[0], at[1] + 1.2, at[2]));
			now.add(member);
		}
		standing = List.copyOf(now);
	}

	/** Where the player of a number stands, from the scene's middle: 0 in it, then right, left, right... five a row. */
	static float[] place(int number) {
		int row = number / 5;
		int inRow = number % 5;
		float side = (inRow + 1) / 2 * (inRow % 2 == 1 ? 1 : -1) * APART + (row % 2 == 1 ? APART / 2 : 0);
		// Beside what the player rides, not in it (those without a seat on it).
		LobbyCritters on = critters;
		if (on != null && on.ridden != null && side != 0) {
			side += Math.signum(side) * on.riddenWidth() / 2;
		}
		Vector3f right = toRight();
		Vector3f back = toCamera();
		float flat = (float) Math.hypot(back.x, back.z);
		float x = right.x * side - back.x / flat * row * APART;
		float z = right.z * side - back.z / flat * row * APART;
		LobbyWorld in = world;
		double ground = in == null ? Double.NaN : in.ground(in.feetX + x, in.feetZ + z, in.feetY);
		// Nothing to stand on: they float at the height of the others (as in water, so they swim).
		return new float[] {x, Double.isNaN(ground) ? 0 : (float) (ground - in.feetY), z, Double.isNaN(ground) ? 1 : 0};
	}

	private static OrbitSkin skin(Member member) {
		Minecraft minecraft = Minecraft.getInstance();
		OrbitClient orbit = OrbitClient.get();
		if (member.id.equals(minecraft.getUser().getProfileId())) {
			return orbit.menuSkin();
		}
		return orbit.skins().apply(member.id, orbit.social().skin(member.id, ""));
	}

	private static String name(UUID id) {
		Social.Party party = OrbitClient.get().social().party();
		if (party != null) {
			for (Social.Person person : party.members()) {
				if (person.uuid().equals(id)) {
					return person.name();
				}
			}
		}
		return Minecraft.getInstance().getUser().getName();
	}

	/** This frame's state of a player: through the game's own renderer (model packs included) where that works. */
	/** {@code turn}: where the head is turned from {@code facing} (degrees). */
	private static AvatarRenderState state(Member member, float facing, float turn, float partialTick) {
		// The body follows the head when it turns far (not on a seat).
		float yaw = member.riding ? facing : facing + Math.signum(turn) * Math.max(0, Math.abs(turn) - 35) * 0.8F;
		float head = facing + turn;
		Minecraft minecraft = Minecraft.getInstance();
		OrbitClient orbit = OrbitClient.get();
		double time = orbit.menuTime();
		long tick = (long) Math.floor(time);
		if (member.id.equals(minecraft.getUser().getProfileId())) {
			member.wearer.setWorn(orbit.equipped());
		}
		if (tick != member.lastTick) {
			member.lastTick = tick;
			member.wearer.tickMoving(tick, PhysicsState.Input.REST, orbit.registry()::get);
		}
		OrbitSkin skin = skin(member);
		PlayerState state = null;
		if (stage != null && !modelsFailed) {
			try {
				if (member.actor == null) {
					member.actor = new LobbyStage.Actor(stage, new GameProfile(member.id, name(member.id)), skin);
				}
				member.actor.setLook(skin);
				LobbyWorld in = world;
				double bx = in == null ? 0 : in.feetX;
				double by = in == null ? 0 : in.feetY;
				double bz = in == null ? 0 : in.feetZ;
				member.actor.stand(bx + member.x, by + member.y + member.air, bz + member.z, yaw, head, member.headPitch);
				member.actor.act(member.sneaking && !member.riding, member.jump > 0 && !member.riding, member.floating && !member.riding);
				StageCamera camera = new StageCamera();
				camera.at(bx + member.x + 3, by + member.y + 3, bz + member.z + 3);
				minecraft.getEntityRenderDispatcher().prepare(camera, member.actor);
				AvatarRenderState raw = (AvatarRenderState) minecraft.getEntityRenderDispatcher().extractEntity(member.actor, partialTick);
				raw.shadowPieces.clear();
				state = PlayerState.of(raw);
			} catch (Throwable e) {
				modelsFailed = true;
				LobbyStage.log("players show with the plain model", e);
			}
		}
		PlayerFrame frame = new PlayerFrame();
		if (state == null) {
			state = member.plain;
			state.poseForMenu(skin, time, 0, 0, 0);
			state.raw().bodyRot = yaw;
			state.raw().yRot = head - yaw;
			state.raw().xRot = member.headPitch;
			state.raw().isCrouching = member.sneaking;
			state.raw().isInWater = member.floating;
			frame.preview = true;
		}
		state.setNameTag(null);
		state.raw().lightCoords = FULL_BRIGHT;
		List<RenderPiece> pieces = member.wearer.pieces(state.motion(), skin.texture(), time, (float) (time - tick), orbit.config().playAnimations, orbit.config().maxFacesPerPlayer,
			orbit.registry()::get);
		frame.pieces = pieces;
		frame.particles = member.wearer.particles();
		Wearer.Emote emote = member.wearer.emote();
		state.setSkin(orbit.skinMasks().apply(skin, pieces, emote == null ? null : emote.baked()));
		BodyPose body = member.wearer.body();
		if (!body.isEmpty()) {
			BodyPose copy = new BodyPose();
			copy.copyFrom(body);
			frame.emote = copy;
		}
		state.setFrame(frame);
		return state.raw();
	}

	// ---------------------------------------------------------------- block entities

	private static List<LobbyBatch.Placed> blockEntities(float partialTick) {
		LobbyWorld in = world;
		if (in == null || stage == null) {
			return List.of();
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (blockEntities == null) {
			List<BlockEntity> made = new ArrayList<>();
			for (LobbyWorld.Stored stored : in.blockEntities) {
				BlockPos pos = stored.pos();
				double dx = pos.getX() + 0.5 - in.feetX;
				double dz = pos.getZ() + 0.5 - in.feetZ;
				if (dx * dx + dz * dz > 22 * 22) {
					continue;
				}
				try {
					BlockEntity entity = BlockEntity.loadStatic(pos, in.whole(pos.getX(), pos.getY(), pos.getZ()), stored.data(), stage.registryAccess());
					if (entity != null && minecraft.getBlockEntityRenderDispatcher().getRenderer(entity) != null) {
						entity.setLevel(stage);
						made.add(entity);
					}
				} catch (Throwable e) {
					OrbitClient.LOGGER.debug("Lobby: a block entity is left out", e);
				}
			}
			blockEntities = made;
		}
		List<LobbyBatch.Placed> out = new ArrayList<>();
		minecraft.getBlockEntityRenderDispatcher().prepare(new Vec3(in.feetX, in.feetY + 4, in.feetZ));
		for (var each = blockEntities.iterator(); each.hasNext();) {
			BlockEntity entity = each.next();
			BlockPos pos = entity.getBlockPos();
			if (in.isCut(pos.getX(), pos.getY(), pos.getZ())) {
				continue;
			}
			try {
				BlockEntityRenderState state = extract(entity, partialTick);
				if (state != null) {
					state.lightCoords = FULL_BRIGHT;
					out.add(new LobbyBatch.Placed(state, (float) (pos.getX() - in.feetX), (float) (pos.getY() - in.feetY), (float) (pos.getZ() - in.feetZ)));
				}
			} catch (Throwable e) {
				OrbitClient.LOGGER.debug("Lobby: a block entity is left out", e);
				each.remove();
			}
		}
		return out;
	}

	private static @Nullable BlockEntityRenderState extract(BlockEntity entity, float partialTick) {
		//? if >=26.2 {
		BlockEntityRenderState state = Minecraft.getInstance().getBlockEntityRenderDispatcher().tryExtractRenderState(entity, partialTick, null, false);
		//?} else
		/*BlockEntityRenderState state = Minecraft.getInstance().getBlockEntityRenderDispatcher().tryExtractRenderState(entity, partialTick, null);*/
		//? if >=26.3 {
		// A pot's sherds are items, whose data only comes with a world: in the menus it isn't there yet, and the pot's
		// renderer would throw looking up their patterns. The pot shows plain sides then.
		if (state instanceof net.minecraft.client.renderer.blockentity.state.DecoratedPotRenderState pot && !itemsReady(pot.decorations)) {
			pot.decorations = net.minecraft.world.level.block.entity.PotDecorations.EMPTY;
		}
		//?}
		return state;
	}

	//? if >=26.3 {
	private static boolean itemsReady(net.minecraft.world.level.block.entity.PotDecorations decorations) {
		for (var side : List.of(decorations.back(), decorations.left(), decorations.right(), decorations.front())) {
			if (side.isPresent() && !side.get().item().areComponentsBound()) {
				return false;
			}
		}
		return true;
	}
	//?}

	// ---------------------------------------------------------------- where things are on the screen

	/** A player on the screen: across, their head and feet; or (no id) where someone can be invited. */
	record Spot(@Nullable UUID id, String name, int x, int headY, int feetY) {
	}

	static List<Spot> spots(int width, int height) {
		List<Spot> out = new ArrayList<>();
		for (Member member : standing) {
			out.add(spot(member.id, name(member.id), member.x, member.y + member.air, member.z, width, height));
		}
		if (dev.orbit.cosmetic.client.gui.PlayerMenu.canInvite() && standing.size() < 10) {
			float[] at = place(standing.size());
			out.add(spot(null, "", at[0], at[1], at[2], width, height));
		}
		return out;
	}

	private static Spot spot(@Nullable UUID id, String name, float x, float y, float z, int width, int height) {
		float[] feet = onScreen(x, y, z, width, height);
		float[] head = onScreen(x, y + 1.95F, z, width, height);
		return new Spot(id, name, Math.round(feet[0]), Math.round(head[1]), Math.round(feet[1]));
	}

	/** Where a point of the scene (blocks from the feet) is on the screen, seen in perspective as LobbyRenderer draws it. */
	static float[] onScreen(float x, float y, float z, int width, int height) {
		Vector3f at = rotation.transform(new Vector3f(x, y, z)).mul(size(height));
		at.y += down(height);
		// (Towards the viewer is -z.)
		float near = distance(height) / Math.max(1, distance(height) + at.z);
		return new float[] {width / 2F + at.x * near, height / 2F + at.y * near};
	}

	/** Half the height of the camera's view at most: 20 degrees high (little perspective, nothing stretched at the corners). */
	private static final double HALF_VIEW = Math.tan(Math.toRadians(10));
	/** How many blocks the camera is from the feet at least: as far as that view is when not zoomed. */
	private static final float CAMERA_BLOCKS = (float) (0.5 / (0.085 * HALF_VIEW));

	/**
	 * How far the camera is from the feet (GUI pixels). Zooming in narrows the view (as a long lens does), zooming out
	 * moves the camera back (what is near it would grow too big in a wider view).
	 */
	static float distance(int height) {
		return Math.max(size(height) * CAMERA_BLOCKS, (float) (height / 2.0 / HALF_VIEW));
	}

	private static Quaternionf rotation = rotation(YAW, PITCH);

	static Wearer.@Nullable Emote emoteOf(UUID player) {
		Member member = MEMBERS.get(player);
		return member == null ? null : member.wearer.emote();
	}

	static boolean hasPlayed(UUID player, int seq) {
		Member member = MEMBERS.get(player);
		return member == null || member.seq == seq;
	}

	static void played(UUID player, int seq) {
		Member member = MEMBERS.get(player);
		if (member != null) {
			member.seq = seq;
		}
	}

	/** Plays an emote on someone in the lobby, {@code age} seconds into it. */
	static void emote(UUID player, Wearer.@Nullable Emote emote) {
		Member member = MEMBERS.get(player);
		if (member != null) {
			member.wearer.setEmote(emote);
		}
	}

	static void worn(UUID player, List<dev.orbit.cosmetic.common.protocol.EquippedCosmetic> cosmetics) {
		Member member = MEMBERS.get(player);
		if (member != null) {
			member.wearer.setWorn(cosmetics);
		}
	}

	static void assetsInUse(java.util.Set<dev.orbit.cosmetic.common.protocol.AssetId> inUse) {
		for (Member member : MEMBERS.values()) {
			member.wearer.worn().forEach(worn -> inUse.add(worn.asset()));
			if (member.wearer.emote() != null) {
				inUse.add(member.wearer.emote().asset);
			}
		}
	}

	// ---------------------------------------------------------------- drawing

	/** GUI pixels a block (zoomed with the mouse wheel). */
	static float size(int height) {
		return height * 0.085F * zoomShown;
	}

	// ---------------------------------------------------------------- zoom

	private static final float LEAST_ZOOM = 0.5F;
	private static final float MOST_ZOOM = 3;
	/** How close the camera is (1 as at first), and how close it is shown now, on its way there. */
	private static float zoom = 1;
	private static float zoomShown = 1;

	/** The mouse wheel turned over the lobby: closer (up) or farther (down). */
	static void scroll(double amount) {
		zoom = (float) Math.max(LEAST_ZOOM, Math.min(MOST_ZOOM, zoom * Math.pow(1.15, amount)));
	}

	// ---------------------------------------------------------------- the sky behind

	private static final net.minecraft.resources.Identifier END_SKY = net.minecraft.resources.Identifier.withDefaultNamespace("textures/environment/end_sky.png");
	private static final net.minecraft.resources.Identifier END_FLASH = net.minecraft.resources.Identifier.withDefaultNamespace("textures/environment/celestial/end_flash.png");
	/** The End's sky, as dark as the game draws it. */
	private static final int END_SKY_TINT = 0xFF282828;
	/** The colour an End flash lights the scene with. */
	private static final int FLASH_LIGHT = 0xA77BFF;
	/** The End's flashes, as the game times them (one about every half a minute), and the lobby's own ticks for them. */
	private static final net.minecraft.client.renderer.EndFlashState FLASH = new net.minecraft.client.renderer.EndFlashState();
	private static long flashTicks;
	/** When the flash's sound is heard (it comes after the light, as in the game); -1 for none. */
	private static long flashSoundAt = -1;

	private static boolean inEnd() {
		LobbyWorld in = world;
		return in != null && in.sky == LobbyWorld.END_SKY;
	}

	private static void tickFlash() {
		if (!inEnd()) {
			return;
		}
		FLASH.tick(++flashTicks);
		if (FLASH.flashStartedThisTick()) {
			flashSoundAt = flashTicks + net.minecraft.client.renderer.EndFlashState.SOUND_DELAY_IN_TICKS;
		}
		if (flashTicks == flashSoundAt) {
			flashSoundAt = -1;
			if (LobbyMenu.here()) {
				Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
					//? if >=26.4 {
					/*net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.WEATHER_END_FLASH), 1, 0.5F));
					*///?} else {
					net.minecraft.sounds.SoundEvents.WEATHER_END_FLASH, 1, 0.5F));
					//?}
			}
		}
	}

	/**
	 * Behind the scene: the sky of the world as it was left (the Overworld's from overhead to the horizon, the Nether's
	 * fog, the End's sky and its flashes), with Orbit's grid over it; Orbit's dark background before any world was left.
	 * {@code shown} (0 to 1) fades it all in over Minecraft's panorama when the menus switch.
	 */
	private static void background(OrbitGraphics graphics, int width, int height, float partialTick, float shown) {
		LobbyWorld in = world;
		if (in == null) {
			graphics.fill(0, 0, width, height, Theme.faded(Theme.BACKGROUND, shown));
		} else if (in.sky == LobbyWorld.END_SKY) {
			int tint = Theme.faded(END_SKY_TINT, shown);
			int tile = 128;
			for (int x = 0; x < width; x += tile) {
				for (int y = 0; y < height; y += tile) {
					graphics.texture(END_SKY, x, y, 0, 0, tile, tile, tile, tile, tint);
				}
			}
			float flash = FLASH.getIntensity(partialTick);
			if (flash > 0.001F) {
				// Where the game would have it: around the scene, and from the horizon (the middle) up.
				int size = Math.round(height * 0.45F);
				int x = Math.round(width / 2F + FLASH.getYAngle() / 180F * width / 2F) - size / 2;
				int y = Math.round(height / 2F + FLASH.getXAngle() / 90F * height / 2F) - size / 2;
				graphics.texture(flashTexture(), x, y, 0, 0, size, size, size, size, Theme.faded(0xFFFFFFFF, flash * shown));
			}
		} else if (in.sky == LobbyWorld.OVERWORLD_SKY) {
			// A lightning bolt lights the sky up for as long as it strikes, as in the game.
			float lit = skyLit > 0 ? 0.45F : 0;
			graphics.fillGradient(0, 0, width, height, Theme.faded(0xFF000000 | brighter(in.skyColor, lit), shown),
				Theme.faded(0xFF000000 | brighter(in.fogColor, lit), shown));
		} else {
			graphics.fill(0, 0, width, height, Theme.faded(0xFF000000 | in.fogColor, shown));
		}
		Theme.grid(graphics, 0, 0, width, height, OrbitClient.get().config().gridStyle, shown);
	}

	/** Over the scene: the light of an End flash or of a lightning bolt, as it lights the world in the game. */
	static void flashLight(OrbitGraphics graphics, int width, int height, float partialTick, float shown) {
		float flash = inEnd() ? FLASH.getIntensity(partialTick) : 0;
		if (flash > 0.001F) {
			graphics.fill(0, 0, width, height, Theme.faded(0xFF000000 | FLASH_LIGHT, flash * 0.22F * shown));
		}
		if (skyLit > 0) {
			graphics.fill(0, 0, width, height, Theme.faded(0xFFFFFFFF, 0.16F * shown));
		}
	}

	private static int brighter(int rgb, float by) {
		int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
		return (int) (r + (255 - r) * by) << 16 | (int) (g + (255 - g) * by) << 8 | (int) (b + (255 - b) * by);
	}

	/** The End flash's picture made see-through where it is dark (see #flashTexture). */
	private static final net.minecraft.resources.Identifier FLASH_GLOW = net.minecraft.resources.Identifier.fromNamespaceAndPath(OrbitClient.MOD_ID, "lobby/end_flash");
	private static boolean flashGlowTried;
	private static boolean flashGlowMade;

	/**
	 * The End flash's picture to draw. The game's is black around the glow and is added onto the sky (black adds
	 * nothing); drawn over it as it is, the black would show as a square. Its copy is as see-through as it is dark,
	 * which looks the same over the End's dark sky.
	 */
	private static net.minecraft.resources.Identifier flashTexture() {
		if (!flashGlowTried) {
			flashGlowTried = true;
			try {
				dev.orbit.cosmetic.client.gfx.OrbitImage image = dev.orbit.cosmetic.client.gfx.OrbitTextures.pixels(END_FLASH);
				if (image != null) {
					for (int y = 0; y < image.height(); y++) {
						for (int x = 0; x < image.width(); x++) {
							int argb = image.pixel(x, y);
							int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255;
							int most = Math.max(r, Math.max(g, b));
							int alpha = most * (argb >>> 24) / 255;
							image.setPixel(x, y, most == 0 ? 0 : alpha << 24 | r * 255 / most << 16 | g * 255 / most << 8 | b * 255 / most);
						}
					}
					dev.orbit.cosmetic.client.gfx.OrbitTextures.register(FLASH_GLOW, "Orbit lobby End flash", image);
					flashGlowMade = true;
				}
			} catch (IOException | RuntimeException e) {
				LobbyStage.log("the End flash cannot be made see-through", e);
			}
		}
		return flashGlowMade ? FLASH_GLOW : END_FLASH;
	}

	// ---------------------------------------------------------------- lightning

	/** A bolt striking the scene in a thunderstorm, timed as the game's: it flickers a few times, a new shape each. */
	private static final class Bolt {
		final float x;
		final float y;
		final float z;
		int life = 2;
		int flashes;
		long seed;

		Bolt(float x, float y, float z) {
			this.x = x;
			this.y = y;
			this.z = z;
		}
	}

	private static final net.minecraft.util.RandomSource STRIKES = net.minecraft.util.RandomSource.create();
	/** About how many ticks between bolts in a full thunderstorm (about a minute: now and then, without sound). */
	private static final int BOLT_EVERY = 1200;
	/** How far from the feet bolts strike (blocks), so they are seen. */
	private static final int BOLT_REACH = 14;
	private static @Nullable Bolt bolt;
	/** Ticks the sky stays lit by a bolt. */
	private static int skyLit;

	private static void tickLightning() {
		if (skyLit > 0) {
			skyLit--;
		}
		Bolt striking = bolt;
		if (striking != null) {
			// As LightningBolt#tick.
			striking.life--;
			if (striking.life < 0) {
				if (striking.flashes == 0) {
					bolt = null;
				} else if (striking.life < -STRIKES.nextInt(10)) {
					striking.flashes--;
					striking.life = 1;
					striking.seed = STRIKES.nextLong();
				}
			}
			if (bolt != null && striking.life >= 0) {
				skyLit = 2;
			}
			return;
		}
		LobbyWorld in = world;
		if (in == null || in.thunder < 0.1F || Lobby.switching() >= 0 || !LobbyMenu.here() || STRIKES.nextInt(Math.round(BOLT_EVERY / in.thunder)) != 0) {
			return;
		}
		// Somewhere it rains (not under a roof, not where it snows).
		for (int tries = 0; tries < 30; tries++) {
			int x = (int) Math.floor(in.feetX) + STRIKES.nextInt(BOLT_REACH * 2 + 1) - BOLT_REACH;
			int z = (int) Math.floor(in.feetZ) + STRIKES.nextInt(BOLT_REACH * 2 + 1) - BOLT_REACH;
			int y = in.falls(x, z) == 1 ? in.landing(x, z) : Integer.MIN_VALUE;
			if (y == Integer.MIN_VALUE) {
				continue;
			}
			Bolt struck = new Bolt((float) (x + 0.5 - in.feetX), (float) (y + 1 - in.feetY), (float) (z + 0.5 - in.feetZ));
			struck.flashes = STRIKES.nextInt(3) + 1;
			struck.seed = STRIKES.nextLong();
			bolt = struck;
			skyLit = 2;
			return;
		}
	}

	/** The bolt striking now, as the game draws one; null for none. */
	private static LobbyBatch.@Nullable Struck struck() {
		Bolt striking = bolt;
		if (striking == null) {
			return null;
		}
		net.minecraft.client.renderer.entity.state.LightningBoltRenderState state = new net.minecraft.client.renderer.entity.state.LightningBoltRenderState();
		//? if >=26.2 {
		state.entityType = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT;
		//?} else
		/*state.entityType = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT;*/
		state.seed = striking.seed;
		return new LobbyBatch.Struck(state, striking.x, striking.y, striking.z);
	}

	/** The stage's particles to draw; none for good after one could not be drawn (a mod's that needs a real world). */
	private static net.minecraft.client.renderer.state.level.@Nullable ParticlesRenderState particles(StageCamera camera, float partialTick) {
		if (stage == null || particlesFailed) {
			return null;
		}
		try {
			return stage.particles(camera, partialTick);
		} catch (RuntimeException e) {
			particlesFailed = true;
			LobbyStage.log("there are no particles", e);
			return null;
		}
	}

	private static float down(int height) {
		return height * 0.1F;
	}

	/** The scene; {@code shown} (0 to 1, 1 but while the menus switch) is how far it has come in (see LobbyMesh#grown). */
	static void draw(OrbitGraphics graphics, int width, int height, float partialTick, float shown) {
		background(graphics, width, height, partialTick, shown);
		// The scene over the sky for sure: in one layer the game sorts pictures by texture, not by order.
		graphics.layer();
		Minecraft minecraft = Minecraft.getInstance();
		// Follows the mouse a little.
		double mx = minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) / Math.max(1, minecraft.getWindow().getGuiScaledWidth()) - 0.5;
		double my = minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) / Math.max(1, minecraft.getWindow().getGuiScaledHeight()) - 0.5;
		long now = Util.getNanos();
		float ease = (float) (1 - Math.exp(-Math.min(0.25, (now - lastFrame) / 1.0e9) * 4));
		lastFrame = now;
		shiftX += ((float) Math.max(-0.5, Math.min(0.5, mx)) - shiftX) * ease;
		shiftY += ((float) Math.max(-0.5, Math.min(0.5, my)) - shiftY) * ease;
		zoomShown += (zoom - zoomShown) * Math.min(1, ease * 2.5F);
		rotation = rotation(YAW + shiftX * 5, PITCH + shiftY * 3);
		Vector3f to = toCamera();
		// Everyone faces the camera.
		float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
		List<LobbyBatch.Standing> players = new ArrayList<>();
		LobbyMesh drawn = mesh(standing.size());
		if (drawn != null) {
			drawn.keepAnimated();
		}
		LobbyCritters on = critters;
		List<LobbyStage.Actor> actors = new ArrayList<>();
		for (Member member : standing) {
			look(member, width, height, ease);
			// On what the player rode, while there is a seat (the player first, then the party in order).
			float[] seat = null;
			if (on != null && on.ridden != null && member.actor != null) {
				try {
					seat = on.seat(member.actor);
				} catch (RuntimeException e) {
					LobbyStage.log("nobody can ride " + on.ridden.getType(), e);
				}
				actors.add(member.actor);
			}
			member.riding = seat != null;
			float facing = yaw;
			float turn = member.headYaw;
			if (seat != null) {
				member.x = seat[0];
				member.y = seat[1];
				member.z = seat[2];
				member.floating = false;
				member.air = 0;
				// Facing as what they ride, the head turned where it would be (as far as a neck turns).
				facing = on.riddenFacing();
				turn = Math.max(-75, Math.min(75, net.minecraft.util.Mth.wrapDegrees(yaw + member.headYaw - facing)));
			} else {
				// (Floating, they hold still: animation packs read moving up and down as swimming up and down.)
				member.air = member.jumpBefore + (member.jump - member.jumpBefore) * partialTick;
			}
			players.add(new LobbyBatch.Standing(state(member, facing, turn, partialTick), member.x, member.y + member.air, member.z));
		}
		if (on != null) {
			on.unseat(actors);
		}
		LobbyWorld in = world;
		StageCamera camera = new StageCamera();
		camera.at(in == null ? 0 : in.feetX, in == null ? 0 : in.feetY, in == null ? 0 : in.feetZ);
		camera.face(facing(rotation));
		List<LobbyCritters.Shown> entities = List.of();
		if (on != null) {
			try {
				entities = on.shown(camera, partialTick);
			} catch (RuntimeException e) {
				crittersFailed = true;
				critters = null;
				LobbyStage.log("the entities cannot be shown", e);
			}
		}
		((GuiGraphicsExtractorAccessor) graphics.raw()).orbit$guiRenderState().addPicturesInPictureState(
			new LobbyBatch(0, 0, width, height, drawn, List.copyOf(players), blockEntities(partialTick),
				particles(camera, partialTick), standing.stream().map(member -> member.wearer.particles()).filter(java.util.Objects::nonNull).toList(),
				camera.position().x, camera.position().y, camera.position().z, size(height), new Quaternionf(rotation), down(height), shown, struck(), entities, distance(height)));
	}
}
//?}
