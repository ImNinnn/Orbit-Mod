package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** A place content comes from: Modrinth, Gravity (Orbit Cloud's catalogue) or CurseForge. */
public interface ContentSource {
	/** Its ID ("modrinth", "gravity", "curseforge"), kept with installed files. */
	String id();

	SearchPage search(String text, ContentKind kind, ContentFilter filter, int offset, int limit) throws IOException;

	/** The project's versions for a game (null: every version, for picking an older one), newest first. */
	List<ContentVersion> versions(String projectId, ContentKind kind, @Nullable ContentQuery game) throws IOException;

	/** The categories of a kind of content, to filter on. */
	List<ContentCategory> categories(ContentKind kind) throws IOException;

	/** Projects by ID (for names and icons of installed files and dependencies). */
	Map<String, ContentProject> projects(Collection<String> ids, ContentKind kind) throws IOException;

	/** Which versions installed files are, by their SHA-1 (files this source does not know are left out). */
	Map<String, ContentVersion> identify(Collection<FileHashes> files) throws IOException;
}
