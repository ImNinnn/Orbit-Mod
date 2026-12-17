package dev.orbit.cosmetic.client.anim;

import dev.orbit.cosmetic.common.anim.MiningTracker;
import org.jspecify.annotations.Nullable;
import net.minecraft.resources.Identifier;
import dev.orbit.cosmetic.client.render.BakedCosmetic;
import dev.orbit.cosmetic.client.render.RenderPiece;
import dev.orbit.cosmetic.common.anim.AnimationPlayer;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.MotionInput;
import dev.orbit.cosmetic.common.anim.MotionTracker;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.PhysicsState;
import dev.orbit.cosmetic.common.anim.PoseBuffer;
import dev.orbit.cosmetic.common.anim.RandomSchedule;
import dev.orbit.cosmetic.common.anim.molang.MolangContext;
import dev.orbit.cosmetic.common.emote.BodyPose;
import dev.orbit.cosmetic.common.emote.EmoteAnimation;
import dev.orbit.cosmetic.common.protocol.AssetId;
import dev.orbit.cosmetic.common.protocol.EquippedCosmetic;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

import dev.orbit.cosmetic.common.armor.ArmorDress;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.armor.ArmorWorn;
import dev.orbit.cosmetic.common.model.ArmsPart;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/**
 * Everything Orbit tracks for one player: what they wear, how their animations and physics are configured, the
 * emote they play, and the motion state that drives them. Times are ticks of the
 * {@link dev.orbit.cosmetic.common.anim.AnimationClock}.
 */
public final class Wearer {
	/** An emote being played. Its file may still be downloading; it starts showing once it is available. */
	public static final class Emote {
		public final AssetId asset;
		public final boolean mobile;
		public final int seq;
		/** Its particles; a menu editing them changes them while it plays. */
		public List<ParticleSettings> particles;
		/** Clock time the emote was received, and how far into it the player already was (seconds). */
		final double receivedAt;
		final double age;
		/** Clock time the emote started; set once its file is available. */
		double startTime = Double.NaN;
		EmoteAnimation resolved;
		BakedCosmetic boundTo;
		PoseBuffer props;
		/** A mobile emote's state animations (walk, crouch, attackR...) for this wearer, or null. */
		dev.orbit.cosmetic.common.anim.AnimationPlayer states;

		public Emote(AssetId asset, boolean mobile, int seq, List<ParticleSettings> particles, double receivedAt, double age) {
			this.asset = asset;
			this.mobile = mobile;
			this.seq = seq;
			this.particles = List.copyOf(particles);
			this.receivedAt = receivedAt;
			this.age = age;
		}

		/** Its animated textures as the player set them (null: as the emote file has them). */
		public Emote withTextures(@Nullable List<dev.orbit.cosmetic.common.anim.TextureAnimation> value) {
			textures = value;
			return this;
		}

		private @Nullable List<dev.orbit.cosmetic.common.anim.TextureAnimation> textures;
		private List<dev.orbit.cosmetic.common.anim.TextureAnimation> fileTextures = List.of();

		List<dev.orbit.cosmetic.common.anim.TextureAnimation> textures() {
			return textures != null ? textures : fileTextures;
		}

		/** The emote file as loaded, or null while it is not available yet. */
		public BakedCosmetic baked() {
			return boundTo;
		}

		/** Seconds since the emote started, or -1 while its file is not available yet. */
		public double elapsed(double time) {
			return Double.isNaN(startTime) ? -1 : (time - startTime) / 20.0;
		}

		/** True once an emote that plays once has ended. */
		public boolean isFinished(double time) {
			return resolved != null && resolved.isFinished(elapsed(time));
		}

		/** True once it ended, or (for one that loops) once it has looped for {@code loopSeconds}: for showing emotes in turn. */
		public boolean hasShown(double time, double loopSeconds) {
			return isFinished(time) || resolved != null && resolved.loops() && elapsed(time) > resolved.playSeconds() + loopSeconds;
		}
	}

	/** One worn cosmetic. Animation state survives configuration updates for the same asset. */
	public static final class Worn {
		final AssetId asset;
		List<AnimationSettings> settings;
		List<PhysicsLink> physicsLinks;
		int style;
		List<ParticleSettings> particles;
		/** The player's parts it hides (see EquippedCosmetic#replaces); 0 for none. */
		int replaces;
		/** Its animated textures (see EquippedCosmetic#textures). */
		List<dev.orbit.cosmetic.common.anim.TextureAnimation> textures = List.of();
		/** Its armor parts (see EquippedCosmetic#armor). */
		List<ArmorPart> armor = List.of();
		/** How much bigger the player looks with it (see EquippedCosmetic#scale). */
		float scale = 1;
		/** How much the wearer's cape swings with it (see EquippedCosmetic#cape). */
		float cape = 1;
		/** Its parts for one kind of arms only (see EquippedCosmetic#arms), and what they hide on this wearer. */
		List<ArmsPart> arms = List.of();
		private java.util.@Nullable BitSet gone;
		private List<ArmsPart> goneFrom;
		private BakedCosmetic goneFor;
		private boolean goneSlim;
		AnimationPlayer player;
		final PhysicsState physics = new PhysicsState();
		/** Its parts that bend away from blocks. */
		final BlockAvoidance avoid = new BlockAvoidance();
		BakedCosmetic boundTo;
		PoseBuffer pose;

		Worn(AssetId asset, List<AnimationSettings> settings, List<PhysicsLink> physicsLinks, int style, List<ParticleSettings> particles) {
			this.asset = asset;
			this.settings = settings;
			this.physicsLinks = physicsLinks;
			this.style = style;
			this.particles = particles;
		}

		public AssetId asset() {
			return asset;
		}

		/** Its parts that do not show with these arms (see ArmsPart#hidden), worked out again only when something changed. */
		java.util.@Nullable BitSet gone(BakedCosmetic baked, boolean slim) {
			if (goneFor != baked || goneSlim != slim || goneFrom != arms) {
				goneFor = baked;
				goneSlim = slim;
				goneFrom = arms;
				gone = ArmsPart.hidden(baked.model(), arms, slim);
			}
			return gone;
		}

		public List<PhysicsLink> physicsLinks() {
			return physicsLinks;
		}

		public PhysicsState physics() {
			return physics;
		}

		/** The parts that move, with the groups inside parts that pass their movement on (PhysicsLink#expand); kept until the settings or the model change. */
		private List<PhysicsLink> movingFrom;
		private BakedCosmetic movingFor;
		private List<PhysicsLink> moving = List.of();

		List<PhysicsLink> moving(BakedCosmetic baked) {
			if (movingFor != baked || !physicsLinks.equals(movingFrom)) {
				movingFrom = physicsLinks;
				movingFor = baked;
				int bones = baked.model().bones().size();
				moving = PhysicsLink.expand(physicsLinks.stream().filter(link -> link.bone() < bones).toList(), baked.model().bones());
			}
			return moving;
		}
	}

	public final UUID id;
	public boolean showIcon;
	private final MotionTracker motion = new MotionTracker();
	private final MolangContext molang = new MolangContext();
	private List<Worn> worn = List.of();
	private double groundSpeed;
	private double forwardSpeed;
	private double verticalSpeed;
	private PhysicsState.Input movement = PhysicsState.Input.REST;
	/** For the DAMAGE and ATTACK triggers: the hurt time last tick, and when the player last swung and attacked. */
	private int lastHurtTime;
	private long lastSwing = Long.MIN_VALUE / 2;
	private long lastAttack = Long.MIN_VALUE / 2;
	private InteractionHand lastSwingHand = InteractionHand.MAIN_HAND;
	private int clockGeneration;
	private Emote emote;
	/** The body pose of the emote for the last frame drawn (see {@link #pieces}). */
	private final BodyPose body = new BodyPose();
	/** This player's particles, which live in the world once they appear. */
	private final ParticleSystem particles = new ParticleSystem();

	public Wearer(UUID id) {
		this.id = id;
	}

	public List<Worn> worn() {
		return worn;
	}

	/** How much bigger the player looks, from the last cosmetic drawn by {@link #pieces} that scales them (1 without). */
	private float bodyScale = 1;

	public float bodyScale() {
		return bodyScale;
	}

	/** How much the wearer's cape swings: as little as any worn cosmetic wants (1: as usual). */
	public float capeMovement() {
		float least = 1;
		for (Worn w : worn) {
			least = Math.min(least, w.cape);
		}
		return least;
	}

	public Emote emote() {
		return emote;
	}

	public ParticleSystem particles() {
		return particles;
	}

	/** Plays an emote (replacing the current one), or stops with null. The same start (seq) is not restarted. */
	public void setEmote(Emote next) {
		if (next != null && emote != null && emote.asset.equals(next.asset) && emote.seq == next.seq) {
			return;
		}
		emote = next;
		body.reset();
	}

	/** The emote's offsets for the six body parts in the last frame drawn; empty without an emote. */
	public BodyPose body() {
		return body;
	}

	/** Replaces the worn list, keeping animation and physics state of assets that are still worn. */
	public void setWorn(List<EquippedCosmetic> cosmetics) {
		Map<AssetId, Worn> previous = new HashMap<>();
		for (Worn w : worn) {
			previous.put(w.asset, w);
		}
		List<Worn> updated = new ArrayList<>(cosmetics.size());
		for (EquippedCosmetic cosmetic : cosmetics) {
			Worn existing = previous.get(cosmetic.asset());
			if (existing == null) {
				existing = new Worn(cosmetic.asset(), cosmetic.animations(), cosmetic.physics(), cosmetic.style(), cosmetic.particles());
				existing.replaces = cosmetic.replaces();
				existing.textures = cosmetic.textures();
				existing.armor = cosmetic.armor();
				existing.scale = cosmetic.scale();
				existing.cape = cosmetic.cape();
				existing.arms = cosmetic.arms();
			} else {
				if (!existing.settings.equals(cosmetic.animations())) {
					existing.settings = cosmetic.animations();
					if (existing.player != null) {
						existing.player.setSettings(cosmetic.animations().toArray(new AnimationSettings[0]));
						existing.player.restart();
					}
				}
				existing.physicsLinks = cosmetic.physics();
				existing.style = cosmetic.style();
				existing.particles = cosmetic.particles();
				existing.replaces = cosmetic.replaces();
				existing.textures = cosmetic.textures();
				existing.armor = cosmetic.armor();
				existing.scale = cosmetic.scale();
				existing.cape = cosmetic.cape();
				existing.arms = cosmetic.arms();
			}
			updated.add(existing);
		}
		worn = List.copyOf(updated);
	}

	/**
	 * Advances motion state, animation triggers and physics by one game tick.
	 *
	 * @param time the animation clock's time, which follows the game time shared by every client
	 * @param generation the clock's generation; when it changes (new server or level), animations restart
	 */
	public void tick(Player player, double time, int generation, boolean localFlying, Function<AssetId, BakedCosmetic> lookup) {
		boolean newTimeline = generation != clockGeneration;
		clockGeneration = generation;
		double dx = player.getX() - player.xo;
		double dz = player.getZ() - player.zo;
		double dy = player.getY() - player.yo;
		groundSpeed = Math.sqrt(dx * dx + dz * dz);
		verticalSpeed = dy;
		movement = PhysicsState.Input.fromMovement(dx, dy, dz, player.yBodyRot, Mth.wrapDegrees(player.yBodyRot - player.yBodyRotO));
		boolean flying = localFlying;
		// The movement towards where the player looks: negative when walking backwards.
		double look = Math.toRadians(player.getYRot());
		forwardSpeed = -dx * Math.sin(look) + dz * Math.cos(look);
		motion.update(input(player, dy, flying));
		for (Worn w : worn) {
			BakedCosmetic baked = lookup.apply(w.asset);
			if (baked == null) {
				continue;
			}
			if (w.boundTo != baked) {
				long seed = RandomSchedule.seed(id, w.asset.hex(), 0);
				w.player = baked.model().hasAnimations() ? new AnimationPlayer(baked.model().animations(), w.settings.toArray(new AnimationSettings[0]), seed) : null;
				w.pose = new PoseBuffer(baked.model().bones().size());
				w.boundTo = baked;
			}
			List<PhysicsLink> parts = w.moving(baked);
			w.physics.setLinks(parts);
			w.avoid.setLinks(parts);
			if (w.player != null) {
				if (newTimeline) {
					w.player.restart();
				}
				w.player.tick(time, motion);
			}
			w.physics.tick(movement, motion.active());
		}
		tickEmote(time, newTimeline, lookup);
	}

	/** True on the tick the player gets hurt (every client sees it: the game shows every hurt player flash red). */
	private boolean tookDamage(Player player) {
		boolean hurt = player.hurtTime > lastHurtTime;
		lastHurtTime = player.hurtTime;
		return hurt;
	}

	/** Swings at most this many ticks before a creature or player near it is hurt count as hitting it. */
	private static final int ATTACK_WINDOW = 3;
	private static final double ATTACK_REACH = 6;

	/**
	 * What the player does this tick, for the animation triggers. "Right" and "left" are the hands on the model: the
	 * main hand is the left one for a left-handed player.
	 */
	private MotionInput input(Player player, double dy, boolean flying) {
		MotionInput in = new MotionInput();
		in.onGround = player.onGround();
		in.deltaY = dy;
		in.horizontalSpeed = groundSpeed;
		in.forwardSpeed = forwardSpeed;
		in.sprinting = player.isSprinting();
		in.crouching = player.getPose() == Pose.CROUCHING;
		in.swimming = player.isVisuallySwimming();
		in.inLiquid = player.isInWater() || player.isInLava();
		in.underWater = player.isUnderWater();
		in.gliding = player.isFallFlying();
		in.creativeFlying = flying;
		in.riptide = player.isAutoSpinAttack();
		in.sleeping = player.isSleeping();
		in.climbing = player.onClimbable();
		in.webbed = player.level().getBlockState(player.blockPosition()).getBlock() instanceof WebBlock;
		in.riding = player.isPassenger();
		Entity vehicle = player.getVehicle();
		in.passenger = vehicle != null && vehicle.getControllingPassenger() != player;
		in.dead = player.isDeadOrDying();
		in.hurt = tookDamage(player);

		boolean rightHanded = player.getMainArm() == HumanoidArm.RIGHT;
		InteractionHand rightHand = rightHanded ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
		ItemStack right = player.getItemInHand(rightHand);
		ItemStack left = player.getItemInHand(rightHanded ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		in.holdRight = !right.isEmpty();
		in.holdLeft = !left.isEmpty();
		in.usingItem = player.isUsingItem();
		if (in.usingItem) {
			MotionInput.ItemUse use = MotionInput.ItemUse.fromGame(player.getUseItem().getUseAnimation().name());
			if (player.getUsedItemHand() == rightHand) {
				in.useRight = use;
			} else {
				in.useLeft = use;
			}
		}
		in.chargedRight = right.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(right);
		in.chargedLeft = left.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(left);
		InteractionHand attackHand = attackHand(player);
		in.attackRight = attackHand == rightHand;
		in.attackLeft = attackHand != null && attackHand != rightHand;
		// Blocks are broken with the main hand.
		boolean mining = MiningTracker.isMining(player.getId(), player.level().getGameTime());
		in.mineRight = mining && rightHanded;
		in.mineLeft = mining && !rightHanded;
		return in;
	}

	/**
	 * The hand the player hits something with this tick, or null: it swung that hand and a creature or player within
	 * reach was just hurt. Swinging alone also places blocks or opens doors, and other players' attacks only reach
	 * this client as a swing and a hurt creature, so this is the same for everyone.
	 */
	private @Nullable InteractionHand attackHand(Player player) {
		long now = player.level().getGameTime();
		InteractionHand swinging = dev.orbit.cosmetic.client.compat.Compat.swingingHand(player);
		if (swinging != null) {
			lastSwing = now;
			lastSwingHand = swinging;
		}
		if (now - lastSwing > ATTACK_WINDOW || now - lastAttack <= ATTACK_WINDOW + 1) {
			return null;
		}
		boolean hit = !player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(ATTACK_REACH),
			entity -> entity != player && entity.hurtTime > 0 && entity.hurtTime >= entity.hurtDuration - 1).isEmpty();
		if (!hit) {
			return null;
		}
		lastAttack = now;
		return lastSwingHand;
	}

	/**
	 * Advances animations for a player standing still, for previews in menus (where there is no player entity).
	 * Call once per game tick of {@code time}.
	 */
	public void tickStill(double time, Function<AssetId, BakedCosmetic> lookup) {
		tickMoving(time, PhysicsState.Input.REST, lookup);
	}

	/** Players run faster than this (blocks per second); walking is about 4.3. */
	private static final double SPRINT_SPEED = 5;

	/**
	 * Like {@link #tickStill}, for a preview player moving at a made-up speed (blocks per second, relative to its
	 * body), so its animations and movement physics react as if it really moved.
	 */
	public void tickMoving(double time, PhysicsState.Input moving, Function<AssetId, BakedCosmetic> lookup) {
		double horizontal = Math.hypot(moving.forward(), moving.sideways());
		groundSpeed = horizontal / 20;
		verticalSpeed = moving.vertical() / 20;
		forwardSpeed = moving.forward() / 20;
		movement = moving;
		MotionInput input = MotionInput.moving(moving.vertical() == 0, verticalSpeed, groundSpeed, forwardSpeed);
		input.sprinting = horizontal > SPRINT_SPEED;
		motion.update(input);
		for (Worn w : worn) {
			BakedCosmetic baked = lookup.apply(w.asset);
			if (baked == null) {
				continue;
			}
			if (w.boundTo != baked) {
				long seed = RandomSchedule.seed(id, w.asset.hex(), 0);
				w.player = baked.model().hasAnimations() ? new AnimationPlayer(baked.model().animations(), w.settings.toArray(new AnimationSettings[0]), seed) : null;
				w.pose = new PoseBuffer(baked.model().bones().size());
				w.boundTo = baked;
			}
			List<PhysicsLink> parts = w.moving(baked);
			w.physics.setLinks(parts);
			w.avoid.setLinks(parts);
			if (w.player != null) {
				w.player.tick(time, motion);
			}
			w.physics.tick(movement, motion.active());
		}
		tickEmote(time, false, lookup);
	}

	/** Resolves the emote once its file is available, and ends it when it finished. Also used without a player (menus). */
	public void tickEmote(double time, boolean newTimeline, Function<AssetId, BakedCosmetic> lookup) {
		Emote current = emote;
		if (current == null) {
			return;
		}
		if (newTimeline) {
			// A new level and clock: the start time no longer means anything. Other players' emotes come back with
			// the next presence update.
			emote = null;
			body.reset();
			return;
		}
		BakedCosmetic baked = lookup.apply(current.asset);
		if (baked == null) {
			return;
		}
		if (current.boundTo != baked) {
			current.boundTo = baked;
			current.fileTextures = dev.orbit.cosmetic.common.anim.TextureAnimation.defaults(baked.model().textures());
			current.resolved = EmoteAnimation.of(baked.model());
			current.props = new PoseBuffer(baked.model().bones().size());
			if (current.resolved == null) {
				emote = null;
				return;
			}
			current.states = current.mobile ? current.resolved.newStates(RandomSchedule.seed(id, current.asset.hex(), 0)) : null;
			if (Double.isNaN(current.startTime)) {
				// Catch up with the player, but show most of a short emote even when it arrived late.
				double offset = current.resolved.loops() ? current.age : Math.max(0, Math.min(current.age, current.resolved.playSeconds() - 1.5));
				current.startTime = current.receivedAt - offset * 20;
			}
		}
		if (current.isFinished(time)) {
			emote = null;
			body.reset();
			return;
		}
		if (current.states != null) {
			current.states.tick(time, motion);
		}
	}

	/**
	 * Builds this frame's render pieces.
	 *
	 * @param moving how the player moves and looks, or null when drawing first-person arms
	 * @param skin the player's skin texture, drawn on cosmetics' PLAYER/SKIN textures (null: unknown)
	 * @param slim whether the player's model has slim arms, for the parts made for one kind
	 * @param time animation clock time for this frame
	 * @param partialTick progress from the last tick to the next one (0-1)
	 * @param animate false to draw the rest pose (animations disabled, or the player is far away)
	 * @param faceBudget maximum faces to draw for this player
	 */
	public List<RenderPiece> pieces(@Nullable PlayerMotion moving, @Nullable Identifier skin, boolean slim, double time, float partialTick, boolean animate, int faceBudget, Function<AssetId, BakedCosmetic> lookup) {
		return pieces(moving, skin, slim, null, time, partialTick, animate, faceBudget, lookup);
	}

	/**
	 * {@link #pieces}, with what the wearer wears for the cosmetics' armor parts (see ArmorDress); null draws them
	 * as modelled (menu previews of a cosmetic).
	 */
	public List<RenderPiece> pieces(@Nullable PlayerMotion moving, @Nullable Identifier skin, boolean slim, @Nullable ArmorWorn equipment, double time, float partialTick, boolean animate, int faceBudget,
		Function<AssetId, BakedCosmetic> lookup) {
		List<RenderPiece> pieces = new ArrayList<>(worn.size() + 1);
		int faces = 0;
		boolean contextReady = false;
		Emote current = emote;
		body.reset();
		if (current != null && current.resolved != null && current.boundTo != null && !current.boundTo.isReleased()) {
			double elapsed = current.elapsed(time);
			if (elapsed >= 0) {
				fillContext(moving, time);
				contextReady = true;
				current.resolved.evaluate(elapsed, current.states, time, molang, current.props, body);
				// Its props (if it has any) and its particles.
				faces += current.boundTo.model().quadCount();
				pieces.add(new RenderPiece(current.boundTo, current.props, 0, spawning(current.particles)).asEmote()
					.withSkin(skin)
					.withFrames(dev.orbit.cosmetic.common.anim.TextureAnimation.transforms(current.boundTo.model().textures(), current.textures(), time))
					.withAnimations(current.textures()));
			}
		}
		// The player's size: the last cosmetic put on that changes it.
		float scale = 1;
		for (int index = 0; index < worn.size(); index++) {
			Worn w = worn.get(index);
			BakedCosmetic baked = lookup.apply(w.asset);
			if (baked == null) {
				continue;
			}
			faces += baked.model().quadCount();
			if (faces > faceBudget) {
				break;
			}
			PoseBuffer pose = null;
			boolean cape = moving != null && baked.capeBones().length > 0;
			if (animate && w.boundTo == baked && (w.player != null || !w.physics.isEmpty() || cape)) {
				if (w.player != null) {
					if (!contextReady) {
						fillContext(moving, time);
						contextReady = true;
					}
					w.player.setSmoothing(dev.orbit.cosmetic.client.OrbitClient.get().config().smoothAnimations);
					w.player.evaluate(time, molang, w.pose);
				} else {
					w.pose.reset();
				}
				w.physics.apply(partialTick, w.pose);
				w.avoid.apply(w.pose);
				if (cape) {
					CapeSwing.apply(baked.model().bones(), baked.capeBones(), moving, w.pose);
				}
				pose = w.pose;
			}
			ArmorDress dress = equipment == null ? null : ArmorDress.of(baked.model(), w.armor, equipment);
			java.util.BitSet gone = w.gone(baked, slim);
			RenderPiece piece = new RenderPiece(baked, pose, w.style, spawning(w.particles)).withSkin(skin)
				.withFrames(w.textures.isEmpty() ? null : dev.orbit.cosmetic.common.anim.TextureAnimation.transforms(baked.model().textures(), w.textures, time))
				.withArmor(dress)
				.without(gone)
				.withAvoid(pose == null || w.avoid.isEmpty() ? null : w.avoid)
				.withAnimations(w.textures);
			// The player's parts it hides: only those it draws something in place of (every client checks that).
			int hides = w.replaces & baked.hideableParts(gone, dress);
			pieces.add(hides != 0 ? piece.hiding(hides) : piece);
			if (w.scale != 1) {
				scale = w.scale;
			}
		}
		bodyScale = scale;
		return pieces;
	}

	/** Emitters as they spawn now: those whose condition does not hold with what the wearer does are quiet. */
	private List<ParticleSettings> spawning(List<ParticleSettings> particles) {
		if (particles.stream().allMatch(p -> p.when().isAlways())) {
			return particles;
		}
		List<ParticleSettings> result = new java.util.ArrayList<>(particles.size());
		for (ParticleSettings p : particles) {
			result.add(p.enabled() && !p.when().holds(motion.active()) ? p.withEnabled(false) : p);
		}
		return result;
	}

	private void fillContext(@Nullable PlayerMotion moving, double time) {
		molang.lifeTime = time / 20.0;
		molang.groundSpeed = groundSpeed * 20;
		molang.verticalSpeed = verticalSpeed * 20;
		molang.onGround = motion.last() == null || motion.last().onGround;
		molang.sprinting = motion.last() != null && motion.last().sprinting;
		if (moving == null) {
			return;
		}
		molang.distanceMoved = moving.distanceMoved();
		molang.moveSpeed = moving.moveSpeed();
		molang.headXRotation = moving.headXRotation();
		molang.headYRotation = moving.headYRotation();
		molang.sneaking = moving.sneaking();
		molang.swimming = moving.swimming();
		molang.flying = moving.flying();
		molang.inWater = moving.inWater();
	}
}
