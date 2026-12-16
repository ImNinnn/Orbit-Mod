package dev.orbit.cosmetic.common.anim;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * When a movement part moves or an emitter spawns particles: always, only while the wearer does one of some actions
 * (gliding, flying...), or except while they do. Actions are worked out from the animation triggers every client
 * already follows for each player, so everyone sees the same.
 *
 * @param mode always, only while, or except while
 * @param actions the actions, as bits of {@link Action#bit}
 */
public record ActionCondition(Mode mode, int actions) {
	public static final ActionCondition ALWAYS = new ActionCondition(Mode.ALWAYS, 0);

	public ActionCondition {
		if (mode == null) {
			mode = Mode.ALWAYS;
		}
		actions &= Action.ALL;
	}

	public enum Mode {
		ALWAYS,
		/** Only while the wearer does one of the actions. */
		ONLY,
		/** Except while the wearer does one of the actions. */
		EXCEPT
	}

	/**
	 * What a wearer can be doing. Ordinals are part of the network protocol ({@code EquipCodec}): append only.
	 */
	public enum Action {
		STILL("still", AnimationTrigger.IDLE, AnimationTrigger.CROUCH),
		WALKING("walking", AnimationTrigger.WALK, AnimationTrigger.WALKBACK, AnimationTrigger.CROUCHWALK, AnimationTrigger.CROUCHWALKBACK),
		SPRINTING("sprinting", AnimationTrigger.SPRINT, AnimationTrigger.SPRINTJUMPUP, AnimationTrigger.SPRINTJUMPDOWN),
		CROUCHING("crouching", AnimationTrigger.CROUCH, AnimationTrigger.CROUCHWALK, AnimationTrigger.CROUCHWALKBACK, AnimationTrigger.CROUCHJUMPUP,
			AnimationTrigger.CROUCHJUMPDOWN, AnimationTrigger.CROUCHFALL, AnimationTrigger.WATERCROUCH, AnimationTrigger.WATERCROUCHWALK,
			AnimationTrigger.WATERCROUCHWALKBACK, AnimationTrigger.WATERCROUCHUP, AnimationTrigger.WATERCROUCHDOWN, AnimationTrigger.CLIMBCROUCH,
			AnimationTrigger.CLIMBCROUCHWALK),
		/** Jumping or falling. */
		IN_AIR("in_air", AnimationTrigger.JUMPUP, AnimationTrigger.JUMPDOWN, AnimationTrigger.WALKJUMPUP, AnimationTrigger.WALKJUMPDOWN,
			AnimationTrigger.SPRINTJUMPUP, AnimationTrigger.SPRINTJUMPDOWN, AnimationTrigger.FALL, AnimationTrigger.CROUCHJUMPUP,
			AnimationTrigger.CROUCHJUMPDOWN, AnimationTrigger.CROUCHFALL),
		/** Creative (or spectator-like) flight. */
		FLYING("flying", AnimationTrigger.FLY, AnimationTrigger.FLYWALK, AnimationTrigger.FLYWALKBACK, AnimationTrigger.FLYSPRINT, AnimationTrigger.FLYUP,
			AnimationTrigger.FLYDOWN),
		/** With an elytra. */
		GLIDING("gliding", AnimationTrigger.ELYTRA, AnimationTrigger.ELYTRADOWN),
		SWIMMING("swimming", AnimationTrigger.SWIM),
		IN_WATER("in_water", AnimationTrigger.WATER, AnimationTrigger.WATERWALK, AnimationTrigger.WATERWALKBACK, AnimationTrigger.WATERUP,
			AnimationTrigger.WATERDOWN, AnimationTrigger.WATERCROUCH, AnimationTrigger.WATERCROUCHWALK, AnimationTrigger.WATERCROUCHWALKBACK,
			AnimationTrigger.WATERCROUCHUP, AnimationTrigger.WATERCROUCHDOWN, AnimationTrigger.SWIM),
		CRAWLING("crawling", AnimationTrigger.CRAWL, AnimationTrigger.CRAWLSTILL),
		CLIMBING("climbing", AnimationTrigger.CLIMB, AnimationTrigger.CLIMBSTILL, AnimationTrigger.CLIMBDOWN, AnimationTrigger.CLIMBCROUCH,
			AnimationTrigger.CLIMBCROUCHWALK),
		RIDING("riding", AnimationTrigger.SIT, AnimationTrigger.SITMOVE, AnimationTrigger.SITMOVEBACK, AnimationTrigger.SITJUMPUP, AnimationTrigger.SITJUMPDOWN,
			AnimationTrigger.SITPASS),
		SLEEPING("sleeping", AnimationTrigger.SLEEP),
		/** Spinning with a Riptide trident. */
		RIPTIDE("riptide", AnimationTrigger.TRIDENT);

		static final int ALL = (1 << 14) - 1;

		private final String id;
		private final AnimationTrigger[] triggers;

		Action(String id, AnimationTrigger... triggers) {
			this.id = id;
			this.triggers = triggers;
		}

		public String id() {
			return id;
		}

		public int bit() {
			return 1 << ordinal();
		}

		/** Whether the wearer does this now, from their active animation triggers. */
		public boolean active(TriggerSet active) {
			for (AnimationTrigger trigger : triggers) {
				if (active.contains(trigger)) {
					return true;
				}
			}
			return false;
		}

		public static Action byId(String id) {
			for (Action action : values()) {
				if (action.id.equals(id)) {
					return action;
				}
			}
			return null;
		}
	}

	/** Whether the part moves (the emitter spawns) with these triggers active; always true with none known. */
	public boolean holds(TriggerSet active) {
		if (mode == Mode.ALWAYS || actions == 0 || active == null) {
			return true;
		}
		boolean doing = false;
		for (Action action : Action.values()) {
			if ((actions & action.bit()) != 0 && action.active(active)) {
				doing = true;
				break;
			}
		}
		return mode == Mode.ONLY ? doing : !doing;
	}

	public boolean isAlways() {
		return mode == Mode.ALWAYS || actions == 0;
	}

	public Set<Action> actionSet() {
		Set<Action> result = EnumSet.noneOf(Action.class);
		for (Action action : Action.values()) {
			if ((actions & action.bit()) != 0) {
				result.add(action);
			}
		}
		return result;
	}

	public ActionCondition withMode(Mode value) {
		return new ActionCondition(value, actions);
	}

	public ActionCondition with(Action action, boolean on) {
		return new ActionCondition(mode, on ? actions | action.bit() : actions & ~action.bit());
	}

	/** {@code {"mode": "only"|"except", "actions": ["gliding", ...]}} in settings files; null for always. */
	public com.google.gson.JsonObject toJson() {
		if (isAlways()) {
			return null;
		}
		com.google.gson.JsonObject json = new com.google.gson.JsonObject();
		json.addProperty("mode", mode.name().toLowerCase(Locale.ROOT));
		com.google.gson.JsonArray list = new com.google.gson.JsonArray();
		for (Action action : actionSet()) {
			list.add(action.id());
		}
		json.add("actions", list);
		return json;
	}

	/** Reads {@link #toJson}'s form; anything else is always. */
	public static ActionCondition fromJson(com.google.gson.JsonElement element) {
		if (element == null || !element.isJsonObject()) {
			return ALWAYS;
		}
		com.google.gson.JsonObject json = element.getAsJsonObject();
		Mode mode = Mode.ALWAYS;
		if (json.has("mode") && json.get("mode").isJsonPrimitive()) {
			String name = json.get("mode").getAsString().toUpperCase(Locale.ROOT);
			for (Mode m : Mode.values()) {
				if (m.name().equals(name)) {
					mode = m;
				}
			}
		}
		int actions = 0;
		if (json.has("actions") && json.get("actions").isJsonArray()) {
			List<String> ids = new ArrayList<>();
			json.getAsJsonArray("actions").forEach(item -> {
				if (item.isJsonPrimitive()) {
					ids.add(item.getAsString());
				}
			});
			for (String id : ids) {
				Action action = Action.byId(id);
				if (action != null) {
					actions |= action.bit();
				}
			}
		}
		return new ActionCondition(mode, actions);
	}
}
