package dev.orbit.cosmetic.client.lobby;
//? if >=26.1 {

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.level.storage.TagValueInput;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * The entities of the lobby's world, made in its stage from what was kept when the world was left. Everything stays
 * where it was, as in the panorama and the world itself; mobs look around now and then, as an idle mob does in the
 * game, turning their head and then their body after it. What sits, sleeps, is tied up or was ridden only breathes.
 * What the player rode carries them again, and the party in its other seats.
 */
final class LobbyCritters {
	private static final Random RANDOM = new Random();
	/** The entities' numbers (as a world gives them: models ask), below the players'. */
	private static int nextId = -1_000_000;
	/** How far the body lets the head turn before it follows (degrees), as the game's mobs. */
	private static final float NECK = 50;

	/** An entity of the scene and where it looks. */
	private static final class Critter {
		final Entity entity;
		final boolean looks;
		/** When it next looks elsewhere (ticks), and where (degrees, and up or down). */
		int nextLook = 20 + RANDOM.nextInt(140);
		float lookYaw;
		float lookPitch;

		Critter(Entity entity, boolean looks) {
			this.entity = entity;
			this.looks = looks;
			lookYaw = entity instanceof LivingEntity living ? living.yHeadRot : entity.getYRot();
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
		critters.add(new Critter(entity, !ridden && looks(entity)));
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

	/** Whether it looks around: a mob that is awake and free, not sitting, tied up or carrying someone. */
	private static boolean looks(Entity entity) {
		return entity instanceof Mob mob && !mob.isNoAi() && !mob.isVehicle() && !mob.isPassenger() && !mob.isLeashed() && !mob.isSleeping()
			&& !(mob instanceof TamableAnimal pet && (pet.isOrderedToSit() || pet.isInSittingPose()))
			&& !(mob instanceof net.minecraft.world.entity.ambient.Bat bat && bat.isResting());
	}

	// ---------------------------------------------------------------- looking around

	void tick() {
		for (Critter critter : critters) {
			Entity entity = critter.entity;
			settle(entity);
			// (What moves by itself goes on: wings, tails, breathing.)
			entity.tickCount++;
			if (!(entity instanceof LivingEntity living)) {
				continue;
			}
			living.yBodyRotO = living.yBodyRot;
			living.yHeadRotO = living.yHeadRot;
			if (critter.looks) {
				lookAround(critter, living);
			}
		}
	}

	/**
	 * As the game's idle mobs: now and then the head turns somewhere else (slowly), and the body turns after it once it
	 * is turned far, or after a while.
	 */
	private static void lookAround(Critter critter, LivingEntity living) {
		if (--critter.nextLook <= 0) {
			critter.nextLook = 60 + RANDOM.nextInt(180);
			critter.lookYaw = living.yBodyRot + (RANDOM.nextFloat() * 2 - 1) * 110;
			critter.lookPitch = RANDOM.nextInt(4) == 0 ? 0 : (RANDOM.nextFloat() * 2 - 1) * 25;
		}
		float headOff = Mth.wrapDegrees(critter.lookYaw - living.yHeadRot);
		living.yHeadRot += Math.max(-10, Math.min(10, headOff * 0.2F));
		living.setXRot(living.getXRot() + (critter.lookPitch - living.getXRot()) * 0.15F);
		float neck = Mth.wrapDegrees(living.yHeadRot - living.yBodyRot);
		if (Math.abs(neck) > NECK) {
			// The body follows a head turned too far, a little each tick.
			living.yBodyRot += Math.signum(neck) * Math.min(Math.abs(neck) - NECK + 2, 6);
		} else if (Math.abs(headOff) < 2 && Math.abs(neck) > 5 && critter.nextLook < 40) {
			// Looking somewhere for a while: the body turns that way too.
			living.yBodyRot += neck * 0.06F;
		}
		living.setYRot(living.yBodyRot);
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
