package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

/** A project on a source (a mod, resource pack, shader or datapack), as search results and lists show it. */
public record ContentProject(String source, String id, String slug, String title, String author, String summary, @Nullable String iconUrl,
	long downloads, ContentKind kind, @Nullable String pageUrl) {
}
