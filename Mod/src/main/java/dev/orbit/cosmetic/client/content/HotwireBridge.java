package dev.orbit.cosmetic.client.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.platform.OrbitPlatform;
import org.jspecify.annotations.Nullable;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Hotwire (a separate mod, "irenehotwire" on Modrinth) adds, updates and turns off Fabric mods while the game runs.
 * When the player has it, the mods changed in Orbit's Content screen can be brought into the running game through
 * its API instead of waiting for a restart.
 * <p>
 * Orbit still writes the mods folder itself, as without Hotwire: that is what the next start loads. Hotwire only makes
 * the running game match it, and the player sees its plan and accepts it, as Hotwire's rules ask.
 * <p>
 * Every use of Hotwire's classes is in {@link Calls}, which only loads when Hotwire is installed. Hotwire is Fabric
 * only, for Minecraft 1.21.1 and later (its API is built for Java 21), so the other projects get none of it.
 */
public final class HotwireBridge {
	/** Hotwire's opening prompt went through Orbit (shown or accepted already) in this game. */
	private static boolean prompted;

	private HotwireBridge() {
	}

	/** Hotwire's text the player reads before Orbit may switch mods through it (once, until Hotwire's next big update). */
	public record Prompt(String title, List<String> lines, int waitSeconds, String accept, Runnable accepted) {
	}

	/** A change Hotwire worked out: what it would do, said in its own lines, and whether it can do it now. */
	public interface Plan {
		List<String> lines();

		boolean canApply();

		/** The world gets saved and opened again around it. */
		boolean needsReopen();

		void accept(Consumer<Result> done);

		void cancel();
	}

	/** What Hotwire would do (null: nothing), and the mods that need nothing: the running game has them as the folder does. */
	public record Planned(List<String> settled, @Nullable Plan plan) {
	}

	/** How a change went: Hotwire's message, and the mods it changed now and those waiting for the next start. */
	public record Result(boolean done, String message, List<String> now, List<String> later) {
	}

	/** Hotwire is installed. */
	public static boolean present() {
		//? if fabric && >=1.21.1 {
		return OrbitPlatform.isModLoaded("hotwire");
		//?} else {
		/*return false;
		*///?}
	}

	/** Hotwire is installed and ready to change the running game. */
	public static boolean ready() {
		//? if fabric && >=1.21.1 {
		return present() && Calls.ready();
		//?} else {
		/*return false;
		*///?}
	}

	/** Hotwire's opening prompt, while the player has not accepted it yet. */
	public static @Nullable Prompt prompt() {
		//? if fabric && >=1.21.1 {
		return present() ? Calls.prompt() : null;
		//?} else {
		/*return null;
		*///?}
	}

	/**
	 * Asks Hotwire to bring the running game in line with the mods folder: by mod id, the jar a mod is in now (empty:
	 * it is off or deleted). Completes on the game thread.
	 */
	public static void plan(Map<String, Optional<Path>> changes, Consumer<Planned> done) {
		//? if fabric && >=1.21.1 {
		if (!present()) {
			done.accept(new Planned(List.of(), null));
			return;
		}
		Calls.plan(changes, done);
		//?} else {
		/*done.accept(new Planned(List.of(), null));
		*///?}
	}

	/** A Fabric mod jar's id, and its version: what fabric.mod.json says (null when it is not a Fabric mod). */
	public static String @Nullable [] modId(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			ZipEntry entry = zip.getEntry("fabric.mod.json");
			if (entry == null) {
				return null;
			}
			try (InputStream in = zip.getInputStream(entry)) {
				JsonObject json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
				return json.has("id") ? new String[] {json.get("id").getAsString(), json.has("version") ? json.get("version").getAsString() : ""} : null;
			}
		} catch (Exception e) {
			OrbitClient.LOGGER.debug("Hotwire: no mod id in {}: {}", jar, e.toString());
			return null;
		}
	}

	//? if fabric && >=1.21.1 {
	/** Hotwire's API, only touched when Hotwire is installed (its classes are not there otherwise). */
	private static final class Calls {
		private static dev.moon.hotwire.api.HotwireApi api() {
			return dev.moon.hotwire.api.HotwireApi.getInstance();
		}

		static boolean ready() {
			return api().getStatus().state() == dev.moon.hotwire.api.ApiStatus.State.READY;
		}

		static @Nullable Prompt prompt() {
			dev.moon.hotwire.api.OpeningPrompt prompt = api().findOpeningPrompt();
			// Reading it counts as showing it (Hotwire asks for that before any switch), even once accepted.
			prompted = true;
			if (prompt == null) {
				return null;
			}
			return new Prompt(prompt.getTitle(), List.copyOf(prompt.getLines()), prompt.getWaitSeconds(), prompt.getAcceptText(), prompt::accept);
		}

		static void plan(Map<String, Optional<Path>> changes, Consumer<Planned> done) {
			dev.moon.hotwire.api.HotwireApi api = api();
			if (!prompted) {
				prompt();
			}
			dev.moon.hotwire.api.ChangeRequest request = new dev.moon.hotwire.api.ChangeRequest().tag(OrbitClient.MOD_ID);
			List<String> off = new ArrayList<>();
			List<String> on = new ArrayList<>();
			List<String> settled = new ArrayList<>();
			boolean any = false;
			for (Map.Entry<String, Optional<Path>> change : changes.entrySet()) {
				String id = change.getKey();
				dev.moon.hotwire.api.ModState state = api.findMod(id).orElse(null);
				if (change.getValue().isEmpty()) {
					// Off or deleted: only a mod running now has anything to turn off.
					if (state != null && state.on()) {
						off.add(id);
						any = true;
					} else {
						settled.add(id);
					}
					continue;
				}
				Path jar = change.getValue().get();
				String[] read = modId(jar);
				if (state != null && state.on() && read != null && read[1].equals(state.version())) {
					// Already running, as it is in the folder.
					settled.add(id);
					continue;
				}
				if (state != null && !state.on() && read != null && read[1].equals(state.version())) {
					// Turned off earlier (here or since a launch): back from its jar.
					on.add(id);
				} else {
					// New, or another version than the one running: Hotwire adds it, or updates the running one.
					request = request.jar(jar);
				}
				any = true;
			}
			if (!any) {
				done.accept(new Planned(settled, null));
				return;
			}
			// (A request is a value: each call gives a new one.)
			request = request.off(off).on(on);
			api.planChange(request).thenAccept(plan -> done.accept(new Planned(settled, new Plan() {
				@Override
				public List<String> lines() {
					return plan.getLines();
				}

				@Override
				public boolean canApply() {
					return plan.canApply();
				}

				@Override
				public boolean needsReopen() {
					return plan.needsReopen();
				}

				@Override
				public void accept(Consumer<Result> result) {
					plan.accept().thenAccept(switched -> result.accept(new Result(switched.isDone(), switched.message(), switched.appliedNow(), switched.atNextStart())));
				}

				@Override
				public void cancel() {
					plan.cancel();
				}
			})));
		}
	}
	//?}
}
