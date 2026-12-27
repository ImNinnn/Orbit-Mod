package dev.orbit.cosmetic.common.content;

import java.net.URI;
import java.util.Locale;

/**
 * Where the files of each source may come from. Gravity's and (without a key of one's own) CurseForge's addresses are
 * told by Orbit Cloud, so a download is only taken from where those sources keep their files, whatever it says.
 */
public final class DownloadHosts {
	private DownloadHosts() {
	}

	/** Whether a source's file may be downloaded from an address ({@code orbitCloud}: Orbit Cloud's own). */
	public static boolean allowed(String source, URI address, String orbitCloud) {
		String host = address.getHost();
		if (host == null || !"https".equalsIgnoreCase(address.getScheme()) || address.getUserInfo() != null) {
			return false;
		}
		host = host.toLowerCase(Locale.ROOT);
		return switch (source) {
			case "modrinth" -> host.equals("modrinth.com") || host.endsWith(".modrinth.com");
			case "curseforge" -> host.equals("forgecdn.net") || host.endsWith(".forgecdn.net");
			case "gravity" -> host.equalsIgnoreCase(URI.create(orbitCloud).getHost());
			default -> false;
		};
	}

	/**
	 * Whether a project is the one a mod was shown as: its title, or its own short name on its source ("iris" for "Iris
	 * Shaders"; no two projects share one), has the same letters and digits as the name shown, whatever the case and the
	 * loader's name in it ("Sodium (Fabric)").
	 */
	public static boolean sameName(String shown, String title, String slug) {
		return plain(shown).equals(plain(title)) || plain(shown).equals(plain(slug));
	}

	private static String plain(String name) {
		String kept = name.toLowerCase(Locale.ROOT).replaceAll("[(\\[]\\s*(neoforge|forge|fabric|quilt)([/, &]+(neoforge|forge|fabric|quilt))*\\s*[)\\]]", "")
			.replaceAll("[^\\p{L}\\p{N}]", "");
		return kept.isEmpty() ? name.trim() : kept;
	}
}
