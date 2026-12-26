package dev.orbit.cosmetic.common.waypoint;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/** A place the player saved: its name, where it is (dimension and block), its colour, and whether it shows. */
public final class Waypoint {
	public final UUID id;
	public String name;
	public String dimension;
	public int x;
	public int y;
	public int z;
	public int color;
	public boolean shown = true;
	/** The player's party sees it too (while they play in the same place). */
	public boolean shared = true;
	/** Gone when the player gets there, or leaves the world. */
	public boolean temporary;
	/** Where the player died: a skull marks it. */
	public boolean death;
	/** Placed where the map knows nothing: at the player's own height ("~") until the ground there is seen. */
	public boolean floating;
	/** For a temporary one: the player was away from it, so getting near it is arriving (not kept in files). */
	public boolean leftBehind;
	/** The party member it is from, and their name; null for the player's own. */
	public @Nullable UUID owner;
	public String ownerName = "";

	public Waypoint(UUID id, String name, String dimension, int x, int y, int z, int color) {
		this.id = id;
		this.name = name;
		this.dimension = dimension;
		this.x = x;
		this.y = y;
		this.z = z;
		this.color = color & 0xFFFFFF;
	}

	/** "10, 64, -20", or "10, ~, -20" while its height is not known. */
	public String place() {
		return x + ", " + (floating ? "~" : y) + ", " + z;
	}

	public double distance(double px, double py, double pz) {
		double dx = x + 0.5 - px;
		double dy = y - py;
		double dz = z + 0.5 - pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Which way it is from a place, as Minecraft counts (0 south, 90 west, 180 north, -90 east). */
	public double yawFrom(double px, double pz) {
		return Math.toDegrees(Math.atan2(-(x + 0.5 - px), z + 0.5 - pz));
	}

	/** "84 m", "1.2 km". */
	public static String distanceText(double distance) {
		return distance < 1000 ? Math.round(distance) + " m" : String.format(java.util.Locale.ROOT, "%.1f km", distance / 1000);
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("id", id.toString());
		json.addProperty("name", name);
		json.addProperty("dimension", dimension);
		json.addProperty("x", x);
		json.addProperty("y", y);
		json.addProperty("z", z);
		json.addProperty("color", color);
		json.addProperty("shown", shown);
		json.addProperty("shared", shared);
		if (death) {
			json.addProperty("death", true);
		}
		if (floating) {
			json.addProperty("floating", true);
		}
		return json;
	}

	public static @Nullable Waypoint fromJson(JsonObject json) {
		try {
			Waypoint waypoint = new Waypoint(UUID.fromString(json.get("id").getAsString()), json.get("name").getAsString(), json.get("dimension").getAsString(),
				json.get("x").getAsInt(), json.get("y").getAsInt(), json.get("z").getAsInt(), json.get("color").getAsInt());
			waypoint.shown = !json.has("shown") || json.get("shown").getAsBoolean();
			waypoint.shared = !json.has("shared") || json.get("shared").getAsBoolean();
			waypoint.death = json.has("death") && json.get("death").getAsBoolean();
			waypoint.floating = json.has("floating") && json.get("floating").getAsBoolean();
			return waypoint;
		} catch (RuntimeException e) {
			return null;
		}
	}
}
