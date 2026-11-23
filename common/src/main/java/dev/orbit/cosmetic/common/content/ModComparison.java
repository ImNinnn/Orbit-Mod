package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Several players' mod lists side by side: one row per mod, with what each player has of it. A mod is the same one
 * in two lists when it is the same project on a source, or has the same ID (a mod found on Modrinth in one list and
 * only by its ID in another). The first list is the player's own.
 */
public final class ModComparison {
	/** What the rows shown are. */
	public enum Filter {
		/** Every mod. */
		ALL,
		/** The mods others have and the player does not. */
		MISSING,
		/** The mods only the player has. */
		ONLY_MINE,
		/** The mods not everyone has, or not in the same version. */
		DIFFERENT
	}

	/** A mod and what each player has of it ({@code mods[i]} is list i's, or null). */
	public record Row(String name, ModList.@Nullable Mod[] mods) {
		public boolean has(int player) {
			return mods[player] != null;
		}

		public boolean everyone() {
			for (ModList.Mod mod : mods) {
				if (mod == null) {
					return false;
				}
			}
			return true;
		}

		public boolean sameVersions() {
			String version = null;
			for (ModList.Mod mod : mods) {
				if (mod != null) {
					if (version != null && !version.equals(mod.version())) {
						return false;
					}
					version = mod.version();
				}
			}
			return true;
		}

		/** A copy of the mod someone has, to download (one with its project known), or null. */
		public ModList.@Nullable Mod downloadable() {
			for (ModList.Mod mod : mods) {
				if (mod != null && mod.downloadable()) {
					return mod;
				}
			}
			return null;
		}

		/** The icon one of the copies has, or null. */
		public @Nullable String icon() {
			for (ModList.Mod mod : mods) {
				if (mod != null && mod.icon() != null) {
					return mod.icon();
				}
			}
			return null;
		}

		public boolean matches(Filter filter) {
			switch (filter) {
				case MISSING:
					return !has(0);
				case ONLY_MINE:
					if (!has(0)) {
						return false;
					}
					for (int i = 1; i < mods.length; i++) {
						if (has(i)) {
							return false;
						}
					}
					return true;
				case DIFFERENT:
					return !everyone() || !sameVersions();
				default:
					return true;
			}
		}
	}

	private final List<ModList> lists;
	private final List<Row> rows;

	public ModComparison(List<ModList> lists) {
		this.lists = List.copyOf(lists);
		this.rows = build(this.lists);
	}

	public List<ModList> lists() {
		return lists;
	}

	public List<Row> rows() {
		return rows;
	}

	public List<Row> rows(Filter filter) {
		return rows.stream().filter(row -> row.matches(filter)).toList();
	}

	public long count(Filter filter) {
		return rows.stream().filter(row -> row.matches(filter)).count();
	}

	/** Whether the lists differ: another game, or mods not everyone has (versions alone do not count). */
	public boolean differs() {
		for (ModList list : lists) {
			if (!list.sameGame(lists.get(0))) {
				return true;
			}
		}
		return rows.stream().anyMatch(row -> !row.everyone());
	}

	private static List<Row> build(List<ModList> lists) {
		List<ModList.Mod[]> found = new ArrayList<>();
		Map<String, Integer> byProject = new HashMap<>();
		Map<String, Integer> byId = new HashMap<>();
		for (int player = 0; player < lists.size(); player++) {
			for (ModList.Mod mod : lists.get(player).mods()) {
				String project = mod.downloadable() ? mod.source() + "/" + mod.project() : null;
				String id = mod.id().toLowerCase(Locale.ROOT);
				Integer row = project != null ? byProject.get(project) : null;
				if (row == null) {
					row = byId.get(id);
				}
				if (row == null || found.get(row)[player] != null) {
					row = found.size();
					found.add(new ModList.Mod[lists.size()]);
				}
				found.get(row)[player] = mod;
				if (project != null) {
					byProject.putIfAbsent(project, row);
				}
				byId.putIfAbsent(id, row);
			}
		}
		List<Row> rows = new ArrayList<>();
		for (ModList.Mod[] mods : found) {
			String name = null;
			for (ModList.Mod mod : mods) {
				if (mod != null && name == null) {
					name = mod.name();
				}
			}
			rows.add(new Row(name == null ? "?" : name, mods));
		}
		rows.sort(Comparator.comparing(row -> row.name().toLowerCase(Locale.ROOT)));
		return rows;
	}
}
