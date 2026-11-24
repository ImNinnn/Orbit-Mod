package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What the Content menu's Browse tab searches for (Galaxy Launcher's filters): the Minecraft version and loader (this
 * game's by default), categories, the sides a mod runs on, open source projects only, release types for the version
 * installed, Modrinth's disclosures to leave out, and the order. Sources use what they support.
 */
public final class ContentFilter {
	/** The order of results. */
	public enum Sort {
		RELEVANCE("relevance", 1), DOWNLOADS("downloads", 6), FOLLOWS("follows", 2), NEWEST("newest", 11), UPDATED("updated", 3);

		/** Modrinth's index, and CurseForge's sort field. */
		public final String modrinth;
		public final int curseForge;

		Sort(String modrinth, int curseForge) {
			this.modrinth = modrinth;
			this.curseForge = curseForge;
		}
	}

	/** Release types of versions (Modrinth's names; CurseForge's 1, 2 and 3). */
	public static final String RELEASE = "release";
	public static final String BETA = "beta";
	public static final String ALPHA = "alpha";
	/** Modrinth's disclosure types players can leave out. */
	public static final String[] DISCLOSURES = {"ai_content", "advertisements", "epilepsy_triggers", "system_interactions", "telemetry", "paid_features"};

	public String minecraft;
	/** Mods: the mod loader; shaders: the shader loader (iris, optifine, canvas...); null: any. */
	public @Nullable String loader;
	public Sort sort = Sort.RELEVANCE;
	public final Set<String> categories = new LinkedHashSet<>();
	/** Mods that run on that side (both: on both). */
	public boolean client;
	public boolean server;
	public boolean openSource;
	public boolean hideInstalled;
	/** The release types a version may be (empty: any). */
	public final Set<String> releaseTypes = new LinkedHashSet<>();
	public final Set<String> exclusions = new LinkedHashSet<>();

	public ContentFilter(String minecraft, @Nullable String loader) {
		this.minecraft = minecraft;
		this.loader = loader;
	}

	/** The game versions are picked for. */
	public ContentQuery query(ContentQuery game) {
		return new ContentQuery(minecraft, loader != null ? loader : game.loader());
	}

	public boolean allows(ContentVersion version) {
		return releaseTypes.isEmpty() || releaseTypes.contains(version.type());
	}

	/** Whether this filter's game differs from the running one (what it finds may not load). */
	public boolean otherGame(ContentQuery game, ContentKind kind) {
		return !minecraft.equals(game.minecraft()) || kind.usesLoader() && loader != null && !loader.equals(game.loader());
	}
}
