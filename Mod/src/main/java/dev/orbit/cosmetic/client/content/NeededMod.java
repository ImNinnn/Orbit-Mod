package dev.orbit.cosmetic.client.content;

import dev.orbit.cosmetic.common.content.ContentKind;
import dev.orbit.cosmetic.common.content.ContentSource;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * An optional mod one of Orbit's features works through (e4mc for hosting, MCEF for the browser), installed from Modrinth by a button where
 * the feature is, without looking it up in the Content menu.
 */
public final class NeededMod {
	public enum State {
		MISSING,
		INSTALLING,
		/** In the mods folder: it works once Minecraft restarts. */
		INSTALLED
	}

	public static final NeededMod E4MC = new NeededMod("qANg5Jrr", "e4mc", "https://modrinth.com/mod/e4mc");

	/** The in-game browser's Chromium. */
	public static final NeededMod MCEF = new NeededMod("YJFfu5pH", "MCEF Modern", "https://modrinth.com/mod/mcef-modern");

	private final String project;
	private final String title;
	private final String page;
	private State state = State.MISSING;
	private @Nullable String error;

	private NeededMod(String project, String title, String page) {
		this.project = project;
		this.title = title;
		this.page = page;
	}

	public String title() {
		return title;
	}

	public String page() {
		return page;
	}

	public State state() {
		return state;
	}

	/** Why the last try failed, or null. */
	public @Nullable String error() {
		return error;
	}

	/** How far its download is, 0 to 1 (0 while it is looked up). */
	public float progress() {
		return Math.max(0, ContentManager.get().progress(ContentManager.get().modrinth().id() + "/" + project));
	}

	/** Installs it with what it needs, or turns it on again when it is in the mods folder but off. */
	public void install() {
		if (state != State.MISSING) {
			return;
		}
		state = State.INSTALLING;
		error = null;
		ContentManager content = ContentManager.get();
		// The mods folder is looked through first: a library already there (Fabric API) is not installed twice.
		content.refresh(ContentKind.MOD, () -> {
			ContentSource source = content.modrinth();
			List<ContentManager.Installed> copies = content.list(ContentKind.MOD).stream()
				.filter(mod -> source.id().equals(mod.entry().source) && project.equals(mod.entry().projectId)).toList();
			if (copies.stream().anyMatch(mod -> mod.item().enabled())) {
				state = State.INSTALLED;
			} else if (!copies.isEmpty()) {
				content.setEnabled(copies.get(0), true, () -> {
					boolean on = content.list(ContentKind.MOD).stream()
						.anyMatch(mod -> project.equals(mod.entry().projectId) && mod.item().enabled());
					finished(on ? null : "its file could not be turned on");
				});
			} else {
				content.project(source, project, ContentKind.MOD).thenCompose(found -> content.install(source, found))
					.whenComplete((names, failure) -> Minecraft.getInstance().execute(() -> finished(failure == null ? null : ContentManager.message(failure))));
			}
		});
	}

	private void finished(@Nullable String failure) {
		error = failure;
		state = failure == null ? State.INSTALLED : State.MISSING;
	}
}
