package dev.orbit.settings.api;

import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * One entry of a list ({@link Page#checklist}, {@link Page#packList}): its id, which the mod keeps, and what the
 * player sees. Each method gives the entry with that part added.
 */
public record ListEntry(String id, Component name, @Nullable Component description, @Nullable Icon icon, boolean isLocked) {
	public static ListEntry of(String id, Component name) {
		return new ListEntry(id, name, null, null, false);
	}

	/** A smaller line under the name. */
	public ListEntry description(Component description) {
		return new ListEntry(id, name, description, icon, isLocked);
	}

	public ListEntry icon(Icon icon) {
		return new ListEntry(id, name, description, icon, isLocked);
	}

	/** The player cannot change it: it keeps its tick, or its place, and shows a lock. */
	public ListEntry locked() {
		return new ListEntry(id, name, description, icon, true);
	}
}
