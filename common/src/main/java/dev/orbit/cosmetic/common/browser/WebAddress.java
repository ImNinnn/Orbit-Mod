package dev.orbit.cosmetic.common.browser;

import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Addresses for the in-game browser: what was typed in its address bar, and which pages it may show. */
public final class WebAddress {
	/** "example.com", "play.example.com:8080/page", "192.168.1.1", "[::1]:80": an address typed without https://. */
	private static final Pattern BARE = Pattern.compile(
		"(?:localhost|\\[[0-9a-fA-F:.]+]|\\d{1,3}(?:\\.\\d{1,3}){3}|(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]*[\\p{L}\\p{N}])?\\.)+(?:\\p{L}{2,}|xn--[a-zA-Z0-9-]+))\\.?(?::\\d{1,5})?(?:[/?#]\\S*)?");
	/** Pages where one signs in: always in the player's own browser, where their accounts and password manager are. */
	private static final Set<String> SIGN_IN_HOSTS = Set.of("login.live.com", "account.live.com", "login.microsoftonline.com", "login.microsoft.com",
		"accounts.google.com");

	private WebAddress() {
	}

	/** The page for what was typed in the address bar: an address as it is, anything else as a search. */
	public static String of(String typed, SearchEngine engine) {
		String text = typed.strip();
		if (isWeb(text) && text.chars().noneMatch(Character::isWhitespace)) {
			return text;
		}
		return BARE.matcher(text).matches() ? "https://" + text : engine.search(text);
	}

	/** Web pages only: not files, programs ("steam:") or the browser's own pages. */
	public static boolean isWeb(String address) {
		String lower = address.toLowerCase(Locale.ROOT);
		return lower.startsWith("https://") && lower.length() > 8 || lower.startsWith("http://") && lower.length() > 7;
	}

	/** An address as the start page and tabs show it: the site, without "www.". */
	public static String site(String address) {
		try {
			String host = URI.create(address).getHost();
			if (host != null) {
				return host.startsWith("www.") ? host.substring(4) : host;
			}
		} catch (IllegalArgumentException e) {
			// (Not one Java can read: shown as it is.)
		}
		return address;
	}

	/** Whether the page is for signing in to an account (Microsoft, Discord, Google, GitHub). */
	public static boolean isSignIn(URI uri) {
		String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
		String path = uri.getPath() == null ? "" : uri.getPath().toLowerCase(Locale.ROOT);
		host = host.startsWith("www.") ? host.substring(4) : host;
		return SIGN_IN_HOSTS.contains(host)
			|| host.equals("microsoft.com") && (path.startsWith("/link") || path.startsWith("/devicelogin"))
			|| (host.equals("discord.com") || host.equals("discordapp.com")) && (path.startsWith("/login") || path.contains("/oauth2/"))
			|| host.equals("github.com") && path.startsWith("/login");
	}
}
