package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The entities of the lobby's world, made in its stage from what was kept when the world was left. Mobs wander a
 * little, never more than {@link #REACH} blocks from where they were; vehicles, decorations, items, what sits, sleeps or
 * is tied up, and what was ridden stay where they were. What the player rode carries them again, and the party in its
 * other seats.
 */
final class LobbyCritters {
	/** How far a mob goes from where it was (blocks). */
	private static final int REACH = 10;
	private static final int STILL = 0;
	private static final int WALK = 1;
	private static final int FLY = 2;
	private static final int SWIM = 3;
	private static final Random RANDOM = new Random();
	/** The entities' numbers (as a world gives them: models ask), below the players'. */
	private static int nextId = -1_000_000;

	/** An entity of the scene and how it moves. */
	private static final class Critter {
		final Entity entity;
		final int moves;
		final double homeX;
		final double homeY;
		final double homeZ;
		boolean going;
		double toX;
		double toY;
		double toZ;
		int idle = RANDOM.nextInt(100);

		Critter(Entity entity, int moves) {
			this.entity = entity;
			this.moves = moves;
			homeX = entity.getX();
			homeY = entity.getY();
			homeZ = entity.getZ();
		}
	}

	/** An entity to draw this frame, from the feet of the scene (blocks). */
	record Shown(EntityRenderState state, float x, float y, float z) {
	}

	final LobbyStage stage;
	private final LobbyWorld world;
	private final List<Critter> critters = new ArrayList<>();
	/** What the player rode, or null. */
	final @Nullable Entity ridden;
	/** The kinds that could not be drawn (left out from then on, told once). */
	private final Set<EntityType<?>> failed = new HashSet<>();

	private LobbyCritters(LobbyWorld world, LobbyStage stage) {
		this.world = world;
		this.stage = stage;
		Entity rode = null;
		for (int i = 0; i < world.entities.size(); i++) {
			CompoundTag tag = world.entities.get(i);
			Entity entity;
			try {
				var input = TagValueInput.create(ProblemReporter.DISCARDING, stage.registryAccess(), tag);
				entity = EntityType.loadEntityRecursive(input, stage, EntitySpawnReason.LOAD, made -> made);
			} catch (RuntimeException e) {
				LobbyStage.log("an entity cannot be made (" + tag.getStringOr("id", "?") + ")", e);
				continue;
			}
			if (entity == null) {
				continue;
			}
			if (i == world.ridden) {
				rode = entity;
			}
			add(entity, rode == entity);
		}
		ridden = rode;
	}

	/** The entity and its riders (who sit where they sit). */
	private void add(Entity entity, boolean ridden) {
		entity.setId(--nextId);
		if (entity instanceof LivingEntity living) {
			// (Bodies are not kept: they face where the entity does.)
			living.yBodyRot = living.yBodyRotO = entity.getYRot();
			living.yHeadRot = living.yHeadRotO = entity.getYRot();
		}
		settle(entity);
		critters.add(new Critter(entity, ridden ? STILL : moves(entity)));
		for (Entity rider : entity.getPassengers()) {
			entity.positionRider(rider);
			add(rider, false);
		}
	}

	/** Where it is now is also where it was (nothing to draw in between). */
	private static void settle(Entity entity) {
		entity.xo = entity.xOld = entity.getX();
		entity.yo = entity.yOld = entity.getY();
		entity.zo = entity.zOld = entity.getZ();
		entity.yRotO = entity.getYRot();
		entity.xRotO = entity.getXRot();
	}

	static LobbyCritters make(LobbyWorld world, LobbyStage stage) {
		return new LobbyCritters(world, stage);
	}

	private int moves(Entity entity) {
		if (!(entity instanceof Mob mob) || mob.isNoAi() || mob.isVehicle() || mob.isPassenger() || mob.isLeashed() || mob.isSleeping()
			|| mob instanceof TamableAnimal pet && (pet.isOrderedToSit() || pet.isInSittingPose())
			|| mob instanceof net.minecraft.world.entity.ambient.Bat bat && bat.isResting()) {
			return STILL;
		}
		if (water(entity.blockPosition()) && (mob instanceof net.minecraft.world.entity.animal.fish.WaterAnimal || !mob.onGround())) {
			return SWIM;
		}
		// (Flyers find their way through the air: bees, parrots, allays...)
		boolean flies = mob.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.FlyingPathNavigation
			|| mob.getMoveControl() instanceof net.minecraft.world.entity.ai.control.FlyingMoveControl || mob instanceof net.minecraft.world.entity.ambient.Bat
			|| mob instanceof net.minecraft.world.entity.monster.Ghast || mob instanceof net.minecraft.world.entity.animal.happyghast.HappyGhast || mob.isNoGravity();
		if (flies || !mob.onGround() && Double.isNaN(stand(mob.getX(), mob.getZ(), mob.getY(), mob.getBbHeight(), false))) {
			return FLY;
		}
		return WALK;
	}

	// ---------------------------------------------------------------- moving

	void tick() {
		for (Critter critter : critters) {
			Entity entity = critter.entity;
			settle(entity);
			entity.tickCount++;
			if (entity instanceof LivingEntity living) {
				living.yBodyRotO = living.yBodyRot;
				living.yHeadRotO = living.yHeadRot;
			}
			try {
				switch (critter.moves) {
					case WALK -> walk(critter);
					case FLY -> fly(critter, false);
					case SWIM -> fly(critter, true);
					default -> {
					}
				}
				if (entity instanceof LivingEntity living) {
					living.calculateEntityAnimation(critter.moves == FLY || critter.moves == SWIM);
				}
			} catch (RuntimeException e) {
				// (A mod's mob that needs more of a world than the stage has: it stays where it is.)
				critter.going = false;
				critter.idle = Integer.MAX_VALUE;
			}
		}
	}

	private void walk(Critter critter) {
		Entity entity = critter.entity;
		if (!critter.going && !rest(critter)) {
			for (int tries = 0; tries < 12 && !critter.going; tries++) {
				double x = critter.homeX + (RANDOM.nextDouble() * 2 - 1) * REACH;
				double z = critter.homeZ + (RANDOM.nextDouble() * 2 - 1) * REACH;
				if (Mth.lengthSquared(x - critter.homeX, z - critter.homeZ) <= REACH * REACH
					&& !Double.isNaN(stand(x, z, critter.homeY + 3, entity.getBbHeight(), false))) {
					critter.going = true;
					critter.toX = x;
					critter.toZ = z;
				}
			}
			if (!critter.going) {
				critter.idle = 40;
			}
			return;
		}
		if (!critter.going) {
			return;
		}
		double dx = critter.toX - entity.getX();
		double dz = critter.toZ - entity.getZ();
		double distance = Math.hypot(dx, dz);
		if (distance < 0.3) {
			stop(critter);
			return;
		}
		if (!turn(entity, (float) Math.toDegrees(Math.atan2(dz, dx)) - 90)) {
			return;
		}
		double step = Math.min(distance, speed(entity, 0.42, 0.03, 0.14));
		double x = entity.getX() + dx / distance * step;
		double z = entity.getZ() + dz / distance * step;
		double y = stand(x, z, entity.getY(), entity.getBbHeight(), false);
		if (Double.isNaN(y)) {
			stop(critter);
			return;
		}
		entity.setPos(x, y, z);
	}

	/** Flying (or swimming: only through water) from place to place around where it was. */
	private void fly(Critter critter, boolean swims) {
		Entity entity = critter.entity;
		if (!critter.going && !rest(critter)) {
			for (int tries = 0; tries < 16 && !critter.going; tries++) {
				double x = critter.homeX + (RANDOM.nextDouble() * 2 - 1) * REACH;
				double z = critter.homeZ + (RANDOM.nextDouble() * 2 - 1) * REACH;
				double y = critter.homeY + (RANDOM.nextDouble() * 2 - 1) * (swims ? 3 : 4);
				if (Mth.lengthSquared(x - critter.homeX, z - critter.homeZ) <= REACH * REACH && free(x, y, z, entity.getBbHeight(), swims)) {
					critter.going = true;
					critter.toX = x;
					critter.toY = y;
					critter.toZ = z;
				}
			}
			if (!critter.going) {
				critter.idle = 30;
			}
			return;
		}
		if (!critter.going) {
			return;
		}
		double dx = critter.toX - entity.getX();
		double dy = critter.toY - entity.getY();
		double dz = critter.toZ - entity.getZ();
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance < 0.3) {
			stop(critter);
			return;
		}
		if (!turn(entity, (float) Math.toDegrees(Math.atan2(dz, dx)) - 90)) {
			return;
		}
		double step = Math.min(distance, swims ? 0.07 : speed(entity, 0.6, 0.06, 0.16));
		double x = entity.getX() + dx / distance * step;
		double y = entity.getY() + dy / distance * step;
		double z = entity.getZ() + dz / distance * step;
		if (!free(x, y, z, entity.getBbHeight(), swims)) {
			stop(critter);
			return;
		}
		entity.setPos(x, y, z);
	}

	/** Whether it waits this tick (looking about now and then). */
	private static boolean rest(Critter critter) {
		if (critter.idle <= 0) {
			return false;
		}
		critter.idle--;
		if (critter.entity instanceof LivingEntity living && RANDOM.nextInt(60) == 0) {
			living.yHeadRot = living.yBodyRot + RANDOM.nextInt(90) - 45;
		}
		return true;
	}

	private static void stop(Critter critter) {
		critter.going = false;
		critter.idle = 40 + RANDOM.nextInt(160);
	}

	/** Turns towards a direction (degrees), a little each tick; whether it faces it enough to go. */
	private static boolean turn(Entity entity, float towards) {
		float off = Mth.wrapDegrees(towards - entity.getYRot());
		float yaw = entity.getYRot() + Math.max(-14, Math.min(14, off));
		entity.setYRot(yaw);
		if (entity instanceof LivingEntity living) {
			living.yBodyRot = yaw;
			living.yHeadRot = yaw;
		}
		return Math.abs(off) < 50;
	}

	/** Blocks a tick, from its walking speed as the game gives it. */
	private static double speed(Entity entity, double scale, double least, double most) {
		double speed = 0.25;
		if (entity instanceof LivingEntity living && living.getAttributes().hasAttribute(Attributes.MOVEMENT_SPEED)) {
			speed = living.getAttributeValue(Attributes.MOVEMENT_SPEED);
		}
		return Math.max(least, Math.min(most, speed * scale));
	}

	/**
	 * Where something walking from {@code fromY} stands on the column of (x, z): the top of what it can step up on (a
	 * block) or down to (three), with room for its height above. NaN for a wall, a drop, water or lava, or no room.
	 */
	private double stand(double x, double z, double fromY, float height, boolean wet) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int by = Mth.floor(fromY + 1.05); by >= Mth.floor(fromY) - 3; by--) {
			if (!world.contains(bx, by, bz)) {
				continue;
			}
			pos.set(bx, by, bz);
			BlockState state = stage.getBlockState(pos);
			VoxelShape shape = state.getCollisionShape(stage, pos);
			if (shape.isEmpty()) {
				if (!wet && !state.getFluidState().isEmpty()) {
					return Double.NaN;
				}
				continue;
			}
			double top = by + shape.max(Direction.Axis.Y);
			if (top > fromY + 1.05) {
				return Double.NaN;
			}
			for (int above = Mth.floor(top + 0.01); above < top + height; above++) {
				if (above != by && !roomAt(bx, above, bz)) {
					return Double.NaN;
				}
			}
			return top;
		}
		return Double.NaN;
	}

	/** Whether something of a height can be there in the air (or in water, swimming): nothing solid around its middle. */
	private boolean free(double x, double y, double z, float height, boolean swims) {
		int bx = Mth.floor(x);
		int bz = Mth.floor(z);
		for (int by = Mth.floor(y); by <= Mth.floor(y + Math.max(0.5F, height * 0.8F)); by++) {
			if (!world.contains(bx, by, bz) || !roomAt(bx, by, bz) || swims != water(new BlockPos(bx, by, bz))) {
				return false;
			}
		}
		return true;
	}

	private boolean roomAt(int x, int y, int z) {
		BlockPos pos = new BlockPos(x, y, z);
		return stage.getBlockState(pos).getCollisionShape(stage, pos).isEmpty();
	}

	private boolean water(BlockPos pos) {
		return stage.getFluidState(pos).is(FluidTags.WATER);
	}

	// ---------------------------------------------------------------- riding

	/**
	 * Seats a player of the lobby on what the player rode, if there is a seat left for them (the player first: they are
	 * seated first); where they sit (blocks from the feet), or null.
	 */
	float @Nullable [] seat(LobbyStage.Actor actor) {
		Entity vehicle = ridden;
		if (vehicle == null) {
			return null;
		}
		if (actor.getVehicle() != vehicle) {
			if (actor.isPassenger()) {
				actor.stopRiding();
			}
			if (!actor.startRiding(vehicle)) {
				return null;
			}
		}
		vehicle.positionRider(actor);
		return new float[] {(float) (actor.getX() - world.feetX), (float) (actor.getY() - world.feetY), (float) (actor.getZ() - world.feetZ)};
	}

	/** Takes off whoever is no longer in the lobby (their seat is free again). */
	void unseat(Collection<LobbyStage.Actor> present) {
		Entity vehicle = ridden;
		if (vehicle != null) {
			for (Entity rider : List.copyOf(vehicle.getPassengers())) {
				if (rider instanceof LobbyStage.Actor actor && !present.contains(actor)) {
					actor.stopRiding();
				}
			}
		}
	}

	/** Where the riders face: as what they ride. */
	float riddenFacing() {
		Entity vehicle = ridden;
		if (vehicle instanceof LivingEntity living) {
			return living.yBodyRot;
		}
		return vehicle == null ? 0 : vehicle.getYRot();
	}

	/** How wide what the player rode is (blocks): the others stand beside it. */
	float riddenWidth() {
		Entity vehicle = ridden;
		return vehicle == null ? 0 : vehicle.getBbWidth();
	}

	// ---------------------------------------------------------------- drawing

	/** This frame's entities, as the game draws them (without names or shadows). */
	List<Shown> shown(Camera camera, float partialTick) {
		List<Shown> out = new ArrayList<>();
		EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
		dispatcher.prepare(camera, null);
		for (Critter critter : critters) {
			Entity entity = critter.entity;
			if (failed.contains(entity.getType())) {
				continue;
			}
			try {
				EntityRenderState state = dispatcher.extractEntity(entity, partialTick);
				state.nameTag = null;
				state.shadowPieces.clear();
				out.add(new Shown(state, (float) (state.x - world.feetX), (float) (state.y - world.feetY), (float) (state.z - world.feetZ)));
			} catch (RuntimeException e) {
				failed.add(entity.getType());
				LobbyStage.log(entity.getType() + " cannot be drawn", e);
			}
		}
		return out;
	}
}
//?}
